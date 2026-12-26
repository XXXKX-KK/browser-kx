#!/usr/bin/env python3
"""Test całej aplikacji na emulatorze: instaluje gotowy plik APK i używa go tak jak człowiek.

Na telewizorze wysyła wyłącznie klawisze pilota, na telefonie dotyka ekranu. Lokalny serwer
udaje stronę internetową i zapisuje, co naprawdę do niej dotarło, więc wynik nie zależy od internetu.

Użycie: run.py tv|phone KATALOG_Z_APK KATALOG_NA_ZRZUTY
"""
import http.server
import json
import re
import struct
import subprocess
import sys
import threading
import time
import traceback
import zlib
import xml.etree.ElementTree as ElementTree
from pathlib import Path

PACKAGE = "pl.kx.browser"
PORT = 8765
GREEN = (0, 200, 83)
SITE = f"http://localhost:{PORT}"
MODE, APKS, SHOTS = sys.argv[1], Path(sys.argv[2]), Path(sys.argv[3])

PAGE = """<!doctype html><html lang="pl"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Strona testowa</title>
<link rel="apple-touch-icon" href="/ikona.png">
<style>
 body{margin:0;font:20px sans-serif;background:#fff;color:#111;height:4000px}
 #big{position:fixed;inset:35% 30%;background:#ddd;display:grid;place-items:center;font-size:32px}
 #link{position:fixed;left:0;right:0;top:0;height:18%;background:#cde;display:grid;place-items:center}
 #menu{position:fixed;left:0;top:35%;bottom:35%;width:28%;background:#eee}
 #menu:hover{background:#8f8}
</style>
<a id="link" href="/druga">Link do drugiej strony</a>
<div id="menu">menu</div>
<div id="big">Kliknij</div>
<script>
 const log=(name,data={})=>fetch('/log',{method:'POST',body:JSON.stringify({name,...data})});
 big.onclick=()=>{big.style.background='#fc6';log('klik')};
 menu.onmouseenter=()=>log('najechanie');
 let t;addEventListener('scroll',()=>{clearTimeout(t);t=setTimeout(()=>log('scroll',{y:scrollY}),200)});
 // Dopiero po narysowaniu: wcześniej silnik celowo pomija kliknięcia, bo człowiek jeszcze nic nie widzi.
 new PerformanceObserver(()=>log('otwarta',{width:innerWidth,dpr:devicePixelRatio,ua:navigator.userAgent}))
  .observe({type:'paint',buffered:true});
 addEventListener('resize',()=>log('rozmiar',{width:innerWidth,dpr:devicePixelRatio}));
 // Niezależnie od zdarzenia, żeby było wiadomo, czy zawiodło powiększanie, czy tylko powiadomienie o nim.
 let w=innerWidth;setInterval(()=>{if(innerWidth!==w)log('szerokosc',{width:w=innerWidth})},500);
</script></html>"""

SECOND = """<!doctype html><html lang="pl"><meta charset="utf-8"><title>Druga strona</title>
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>body{margin:0;font:24px sans-serif}a,select,input{display:grid;place-items:center;width:100%;height:30vh;
 font-size:30px;box-sizing:border-box}</style>
<a href="/plik" id="dl">Pobierz plik</a>
<select id="s" onchange="log('wybrano',{value:s.value})"><option>Jeden<option>Dwa<option>Trzy</select>
<input id="i" placeholder="Wpisz coś" oninput="log('wpisano',{value:i.value})">
<script>const log=(name,data={})=>fetch('/log',{method:'POST',body:JSON.stringify({name,...data})});log('druga')</script></html>"""

VIDEO = """<!doctype html><html lang="pl"><meta charset="utf-8"><title>Film</title>
<style>body{margin:0;background:#224}div{height:100vh;display:grid;place-items:center;color:#fff;font-size:40px}</style>
<div id="v">Pełny ekran</div>
<script>const log=(name,data={})=>fetch('/log',{method:'POST',body:JSON.stringify({name,...data})});
v.onclick=()=>v.requestFullscreen().catch(e=>log('blad',{e:String(e)}));
document.onfullscreenchange=()=>log(document.fullscreenElement?'pelny':'zwykly');
addEventListener('keydown',e=>log('klawisz',{key:e.key}));log('film')</script></html>"""

NEW_TAB = """<!doctype html><meta charset="utf-8"><title>Duży plik</title>
<meta name="viewport" content="width=device-width,initial-scale=1">
<a href="/duzy" target="_blank" style="display:grid;place-items:center;height:90vh;font-size:40px">Pobierz duży</a>
<script>fetch('/log',{method:'POST',body:JSON.stringify({name:'nowa-karta'})})</script>"""

LINKS = """<!doctype html><html lang="pl"><meta charset="utf-8"><title>Okna</title>
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>body{margin:0}a,div{display:grid;place-items:center;height:44vh;font-size:36px;background:#def}</style>
<div onclick="const w=open('');setTimeout(()=>w.location='/druga',300)">Nowe okno</div>
<a href="/dokument.pdf">Dokument PDF</a>
<script>fetch('/log',{method:'POST',body:JSON.stringify({name:'okna'})})</script></html>"""

PDF = b"""%PDF-1.4
1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj
2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj
3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj
4 0 obj<</Length 44>>stream
BT /F1 24 Tf 40 100 Td (Dokument testowy) Tj ET
endstream endobj
5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj
trailer<</Root 1 0 R>>
%%EOF"""


def green_png(size):
    """Zielony kwadrat: tego koloru test szuka potem na ekranie startowym."""
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    rows = (b"\0" + bytes(GREEN) * size) * size
    header = struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


class Site(http.server.BaseHTTPRequestHandler):
    events = []
    # Adresy wszystkich otwartych stron i plików. W trybie Tor nie może tu trafić nic.
    requests = []
    # Wersja, którą serwer podaje jako ostatnie wydanie przeglądarki.
    release = "v0.0.1"

    def do_GET(self):
        self.requests.append(self.path)
        pages = {"/": PAGE, "/druga": SECOND, "/film": VIDEO, "/nowa-karta": NEW_TAB, "/okna": LINKS}
        files = {"/plik": ("../raport testowy.zip", 300_000), "/duzy": ("duzy.zip", 20_000_000)}
        if self.path in files:
            name, size = files[self.path]
            body = b"x" * size
            self.send_response(200)
            self.send_header("Content-Type", "application/zip")
            self.send_header("Content-Disposition", f'attachment; filename="{name}"')
        elif self.path == "/dokument.pdf":
            body = PDF
            self.send_response(200)
            self.send_header("Content-Type", "application/pdf")
            self.send_header("Content-Disposition", 'attachment; filename="dokument.pdf"')
        elif self.path == "/wydanie":
            apk = {"browser_download_url": f"{SITE}/aktualizacja.apk"}
            body = json.dumps({"tag_name": self.release, "assets": [{"name": "KX-aktualizacja-64.apk", **apk}]}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
        elif self.path == "/aktualizacja.apk":
            body = (APKS / "app-release.apk").read_bytes()
            self.events.append({"name": "aktualizacja"})
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
        elif self.path == "/ikona.png":
            body = green_png(180)
            self.events.append({"name": "ikona", "cookie": self.headers["Cookie"]})
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
        elif self.path in pages:
            body = pages[self.path].encode()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
        else:
            return self.send_error(404)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        length = int(self.headers["Content-Length"])
        self.events.append(json.loads(self.rfile.read(length)))
        self.send_response(204)
        self.end_headers()

    def log_message(self, *_):
        pass


def adb(*args, check=True, binary=False):
    for _ in range(5):
        result = subprocess.run(["adb", *args], capture_output=True, timeout=180)
        # Emulator potrafi na chwilę zerwać połączenie zaraz po starcie systemu.
        if not re.search(rb"device offline|device .* not found|no devices", result.stderr):
            break
        time.sleep(5)
    if check and result.returncode:
        raise RuntimeError(f"adb {' '.join(args)}: {result.stderr.decode()} {result.stdout.decode()}")
    return result.stdout if binary else result.stdout.decode(errors="replace")


def shell(command, check=True):
    return adb("shell", command, check=check)


def key(*names, pause=0.35):
    for name in names:
        shell(f"input keyevent KEYCODE_{name}")
        time.sleep(pause)


def drag(x, start, distance, step):
    """Przesuwa palec w dół. Każdy ruch jest osobnym poleceniem, bo `input swipe` na powolnym emulatorze gubi ruchy."""
    moves = [f"input motionevent MOVE {x} {start + y}" for y in range(step, distance + 1, step)]
    begin = time.time()
    shell("; ".join([f"input motionevent DOWN {x} {start}", *moves, f"input motionevent UP {x} {start + distance}"]))
    print(f"      przeciągnięcie o {distance} px trwało {time.time() - begin:.1f} s", flush=True)


def hold(name, seconds):
    """Przytrzymuje klawisz pilota."""
    shell(f"input keyevent --duration {int(seconds * 1000)} KEYCODE_{name}")
    time.sleep(0.4)


def shot(name):
    SHOTS.mkdir(parents=True, exist_ok=True)
    (SHOTS / f"{MODE}-{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def pixel(x, y):
    """Kolor punktu na ekranie. Zrzut bez kompresji to nagłówek i cztery bajty na punkt."""
    raw = adb("exec-out", "screencap", binary=True)
    width, height = struct.unpack("<II", raw[:8])
    start = len(raw) - width * height * 4 + (y * width + x) * 4
    return tuple(raw[start:start + 3])


def nodes():
    for _ in range(5):
        shell("uiautomator dump /sdcard/ui.xml", check=False)
        text = shell("cat /sdcard/ui.xml", check=False)
        if text.startswith("<?xml"):
            return list(ElementTree.fromstring(text).iter("node"))
        time.sleep(1)
    raise RuntimeError("Nie można odczytać ekranu")


def label(node):
    return node.get("text") or node.get("content-desc") or ""


def on_screen(text):
    return [n for n in nodes() if text in label(n)]


def wait(what, condition, timeout=30):
    end = time.time() + timeout
    while time.time() < end:
        value = condition()
        if value:
            return value
        time.sleep(0.5)
    raise AssertionError(f"Nie doczekałem się: {what}. Zdarzenia: {Site.events[-6:]}")


def wait_event(name, timeout=30, **expected):
    def find():
        for event in Site.events:
            if event["name"] == name and all(event.get(k) == v for k, v in expected.items()):
                return event
        return None
    return wait(f"zdarzenie {name} {expected}", find, timeout)


def wait_text(text, timeout=30):
    return wait(f"napis „{text}”", lambda: on_screen(text), timeout)


def focused_text():
    """Napisy z elementu podświetlonego pilotem."""
    for node in nodes():
        if node.get("focused") == "true":
            return " ".join(filter(None, (label(child) for child in node.iter("node"))))
    return ""


def focus_on(text, direction="DPAD_DOWN", limit=25):
    for _ in range(limit):
        if text in focused_text():
            return
        key(direction, pause=0.15)
    if text in focused_text():
        return
    raise AssertionError(f"Pilotem nie da się dojść do „{text}”, podświetlone: „{focused_text()}”")


def center(node):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
    return (x1 + x2) // 2, (y1 + y2) // 2


def tap_node(node):
    x, y = center(node)
    shell(f"input tap {x} {y}")
    time.sleep(0.8)


def tap(text):
    tap_node(wait_text(text)[0])


def type_text(text):
    """Pisze jak człowiek: dopiero gdy pojawi się klawiatura i litera po literze."""
    wait("klawiatura na ekranie", lambda: re.search(r"mInputShown=true|mIsInputViewShown=true",
                                                    shell("dumpsys input_method", check=False)))
    time.sleep(1)
    # Świeżo włączona klawiatura odpowiada na emulatorze tak wolno, że system wysyła literę drugi raz.
    # Rozgrzewka: dwie litery, chwila przerwy i wyczyszczenie pola.
    shell("input text a")
    shell("input text a")
    time.sleep(6)
    shell("input keycombination KEYCODE_CTRL_LEFT KEYCODE_A")
    key("DEL")
    for char in text:
        shell(f"input text '{char}'")
    wait_text(text, 10)


def tap_exactly(text):
    """„Włącz” to też początek „Włączyć Tora?”."""
    tap_node(wait(f"przycisk „{text}”", lambda: [n for n in nodes() if label(n) == text])[0])


def open_url(url):
    Site.events.clear()
    shell(f"am start -W -a android.intent.action.VIEW -d '{url}' -n {PACKAGE}/.MainActivity")


def open_page():
    open_url(f"{SITE}/")
    wait_event("otwarta")
    time.sleep(1)


def launch():
    category = "LEANBACK_LAUNCHER" if MODE == "tv" else "LAUNCHER"
    shell(f"am start -W -a android.intent.action.MAIN -c android.intent.category.{category} -n {PACKAGE}/.MainActivity")


def wait_title(text, timeout):
    """Tytuł strony widać w menu."""
    def is_shown():
        key("MENU", pause=1) if MODE == "tv" else tap("Menu")
        found = on_screen(text)
        key("BACK", pause=1)
        return found
    return wait(f"strona „{text}”", is_shown, timeout)


def open_through_tor(url, title):
    """Połączenie przez Tora czasem się nie udaje i człowiek też kliknąłby drugi raz."""
    for attempt in range(1, 4):
        open_url(url)
        try:
            return wait_title(title, 75)
        except AssertionError:
            print(f"      próba {attempt}: {url} się nie wczytała", flush=True)
            shot(f"tor-proba-{attempt}")
    raise AssertionError(f"Przez Tora nie da się otworzyć {url}")


class Eavesdropper:
    """Zapisuje wszystko, co urządzenie wysyła do sieci i z niej odbiera, tak jak widzi to dostawca internetu."""
    FILE = "/data/local/tmp/ruch.pcap"

    def __enter__(self):
        # Połączeń wewnątrz urządzenia (w tym z samym Torem) i sterowania testem dostawca nie widzi.
        command = f"tcpdump -i any -s 0 -U -w {self.FILE} 'not net 127.0.0.0/8 and not host ::1 and not port 5555'"
        self.process = subprocess.Popen(["adb", "shell", command], stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
        time.sleep(3)
        if self.process.poll() is not None:
            raise RuntimeError(f"Podsłuch nie działa: {self.process.stderr.read().decode()}")
        return self

    def __exit__(self, *_):
        shell("pkill -INT tcpdump", check=False)
        self.process.wait(20)
        self.traffic = adb("exec-out", "cat", self.FILE, binary=True)
        print(f"      podsłuchano {len(self.traffic) // 1024} kB", flush=True)


def install_time():
    return re.search(r"lastUpdateTime=(.*)", shell(f"dumpsys package {PACKAGE}"))[1]


def start_update():
    """Zgodę na instalowanie z tego źródła daje się raz, w ustawieniach systemu."""
    shell(f"appops set {PACKAGE} REQUEST_INSTALL_PACKAGES allow")
    Site.release = "v9.0.0"
    Site.events.clear()
    return install_time()


def press_in_installer(*names):
    """Przycisk w systemowym oknie instalacji. Na telewizorze podświetlone jest najpierw „Anuluj” albo nic."""
    button = wait(f"przycisk {names}", lambda: [n for n in nodes() if label(n) in names], 90)[0]
    if MODE != "tv":
        return tap_node(button)
    for direction in ("DPAD_LEFT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_DOWN", "DPAD_LEFT"):
        if focused_text() in names:
            break
        key(direction)
    assert focused_text() in names, f"Podświetlone zamiast {names}: {focused_text()!r}"
    key("DPAD_CENTER")


def confirm_update(before):
    press_in_installer("Update", "Install")
    wait("nowa wersja zainstalowana", lambda: install_time() != before, 90)
    Site.release = "v0.0.1"
    # System zamyka aktualizowaną aplikację i nie otwiera jej ponownie.
    launch()
    wait_text("Szukaj lub wpisz adres", 60)
    wait_text("YouTube")


# Telewizor: tylko klawisze pilota

def tv_home():
    launch()
    wait_text("Szukaj lub wpisz adres", 60)
    wait_text("YouTube")
    assert "Szukaj" in focused_text(), f"Na starcie podświetlone: {focused_text()!r}"
    shot("1-start")
    key("DPAD_DOWN")
    focus_on("YouTube", "DPAD_LEFT", 5)
    focus_on("GitHub", "DPAD_RIGHT", 5)
    shot("2-kafelek")


def tv_voice():
    """Mikrofon pilotem: Wstecz przerywa bez otwierania strony, a dokończone zdanie otwiera ją samo."""
    shell(f"pm grant {PACKAGE} android.permission.RECORD_AUDIO")
    focus_on("Szukaj lub wpisz adres", "DPAD_UP", 3)
    focus_on("Szukaj głosem", "DPAD_RIGHT", 1)
    shot("2-mikrofon")
    key("DPAD_CENTER", pause=1)
    wait_text("Włączyć mikrofon?")
    shot("2-zgoda")
    key("DPAD_CENTER", pause=1)
    listen_and_cancel()
    Site.events.clear()
    key("DPAD_CENTER")
    wait_event("druga", 180)
    key("BACK", pause=2)
    wait_text("YouTube")


def listen_and_cancel():
    wait_text("Mów teraz")
    wait("tekst na żywo", lambda: any(label(n) == "localhost" for n in nodes()))
    shot("2-slucham")
    Site.events.clear()
    key("BACK", pause=16)
    assert not Site.events, f"Przerwane słuchanie i tak otworzyło stronę: {Site.events}"
    assert not on_screen("Mów teraz"), "Panel słuchania nie zniknął"


def tv_type_address():
    focus_on("Szukaj lub wpisz adres", "DPAD_UP", 3)
    key("DPAD_CENTER", pause=1.5)
    type_text(f"localhost:{PORT}/")
    shot("3-adres")
    Site.events.clear()
    key("ENTER")
    page = wait_event("otwarta", 180)
    assert 1200 <= page["width"] <= 1360, f"Strona na TV ma szerokość {page['width']}"
    assert "Android" not in page["ua"], page["ua"]
    time.sleep(1)
    shot("4-strona-i-kursor")


def tv_cursor():
    key("DPAD_CENTER")
    wait_event("klik")
    hold("DPAD_LEFT", 1.6)
    wait_event("najechanie")
    hold("DPAD_DOWN", 2.5)
    # Na wolnym emulatorze strona zgłasza też położenie w połowie ruchu, więc liczy się największe.
    wait("przewinięcie strony krawędzią", lambda: any(e["name"] == "scroll" and e["y"] > 200 for e in Site.events))
    shot("5-przewiniete")
    Site.events.clear()
    hold("DPAD_UP", 4)
    wait("powrót na górę strony", lambda: any(e["name"] == "scroll" and e["y"] == 0 for e in Site.events))


def tv_link_menu():
    open_page()
    hold("DPAD_UP", 2.5)  # Kursor na samą górę, czyli na link.
    hold("DPAD_CENTER", 1.3)
    wait_text("Otwórz link w nowej karcie")
    shot("6-menu-linku")
    Site.events.clear()
    key("DPAD_CENTER")
    wait_event("druga")
    key("BACK", pause=1.5)
    assert not on_screen("Otwórz link"), "Menu nie zniknęło"


def tv_menu():
    open_page()
    hold("DPAD_RIGHT", 2)
    hold("DPAD_DOWN", 0.8)
    hold("DPAD_CENTER", 1.3)
    wait_text("Dodaj do ulubionych")
    assert "Szukaj" in focused_text(), f"W menu podświetlone: {focused_text()!r}"
    shot("7-menu")
    Site.events.clear()
    before = 1280
    focus_on("−")
    focus_on("+", "DPAD_RIGHT", 1)
    key("DPAD_CENTER")
    zoomed = wait_event("rozmiar")
    assert zoomed["width"] < before, f"Powiększenie nie działa: {zoomed}"
    focus_on("−", "DPAD_LEFT", 2)
    key("DPAD_CENTER")
    focus_on("Ustawienia")
    key("DPAD_CENTER")
    wait_text("Blokada reklam")
    shot("8-ustawienia")
    choose_glass("Wyłączony")
    shot("8-bez-szkla")
    choose_glass("Automatycznie")
    key("BACK", pause=1)
    assert not on_screen("Blokada reklam"), "Ustawienia nie zniknęły"


def choose_glass(option):
    focus_on("Efekt szkła")
    key("DPAD_CENTER", pause=1)
    wait_text("Wyłączony")
    # Lista zaczyna się od obecnego wyboru.
    focus_on(option, "DPAD_DOWN" if option == "Wyłączony" else "DPAD_UP", 3)
    key("DPAD_CENTER", pause=1)
    wait(f"ustawienie „{option}”", lambda: option in focused_text())


def tv_fullscreen():
    open_url(f"{SITE}/film")
    wait_event("film")
    time.sleep(1)
    key("DPAD_CENTER")
    wait_event("pelny")
    time.sleep(1)
    key("DPAD_RIGHT")
    wait_event("klawisz", key="ArrowRight")
    shot("9-pelny-ekran")
    key("BACK")
    wait_event("zwykly")


def tv_restore():
    open_url(f"{SITE}/druga")
    wait_event("druga")
    time.sleep(2)
    key("HOME", pause=2)
    shell(f"am force-stop {PACKAGE}")
    Site.events.clear()
    launch()
    wait_event("druga", 60)


def tv_tor():
    """Tor pilotem. Strona ze zwykłej karty znika na ten czas i wraca sama."""
    open_url(f"{SITE}/druga")
    wait_event("druga")
    time.sleep(1)
    key("MENU", pause=1)
    focus_on("Tor")
    shot("10-tor-menu")
    key("DPAD_CENTER", pause=1)
    wait_text("Włączyć Tora?")
    shot("10-tor-pytanie")
    Site.requests.clear()
    key("DPAD_CENTER", pause=1)
    wait_text("Tor: Łączę")
    assert not on_screen("Szukaj głosem"), "W trybie Tor widać mikrofon"
    shot("10-tor-laczy")
    wait_text("Tor działa", 240)
    shot("10-tor-dziala")
    focus_on("Szukaj lub wpisz adres", "DPAD_UP", 3)
    key("DPAD_UP")
    focus_on("Tor: Włączony", "DPAD_LEFT", 3)
    open_through_tor("https://check.torproject.org/", "Congratulations")
    shot("10-tor-strona")
    assert not Site.requests, f"W trybie Tor coś otworzyło strony zwykłym łączem: {Site.requests}"
    Site.events.clear()
    key("MENU", pause=1)
    focus_on("Tor")
    key("DPAD_CENTER", pause=1)
    wait_text("Wyłączyć Tora?")
    key("DPAD_CENTER", pause=1)
    wait_event("druga", 60)


def tv_quick_back():
    """Wstecz naciśnięte, zanim silnik narysuje pierwszą stronę. Na czysto, bo potem ma już gotowe programy graficzne."""
    for attempt in range(1, 4):
        shell(f"pm clear {PACKAGE}")
        open_url(f"{SITE}/druga")
        wait_event("druga", 90)
        start = time.time()
        key("BACK")
        wait_text("YouTube")
        pid = shell(f"pidof {PACKAGE}").split()[0]
        frames = re.findall(r"Skipped (\d+) frames", adb("logcat", "-d", f"--pid={pid}", check=False))
        print(f"      próba {attempt}: ekran startowy po {time.time() - start:.1f} s, "
              f"najdłuższy zastój {max(map(int, frames), default=0) / 60:.1f} s", flush=True)


def tv_update():
    before = start_update()
    launch()
    wait_text("YouTube", 60)
    # Przy uruchomieniu przeglądarka sprawdza sama, więc nowa wersja może już być na ekranie startowym.
    key("MENU", pause=1)
    focus_on("Ustawienia")
    key("DPAD_CENTER", pause=1)
    wait_text("Blokada reklam")
    if "Sprawdź aktualizację" in focused_text():
        shot("10-sprawdz")
        key("DPAD_CENTER")
        wait("nowa wersja w podświetlonym wierszu", lambda: "Jest nowa wersja 9.0.0" in focused_text())
    shot("10-nowa-wersja")
    key("DPAD_CENTER")
    wait_event("aktualizacja")
    wait("systemowe pytanie o instalację", lambda: [n for n in nodes() if label(n) in ("Update", "Install")], 90)
    shot("10-instalacja")
    confirm_update(before)


# Telefon: dotyk

def phone_home():
    launch()
    wait_text("Szukaj lub wpisz adres", 60)
    wait_text("YouTube")
    shot("1-start")


def phone_voice():
    tap("Szukaj głosem")
    wait_text("Włączyć mikrofon?")
    shot("1-zgoda")
    # Dokładnie ten napis: tytuł okna też zaczyna się od „Włącz”.
    tap_node(next(n for n in nodes() if label(n) == "Włącz"))
    allow = "com.android.permissioncontroller:id/permission_allow_foreground_only_button"
    question = lambda: [n for n in nodes() if n.get("resource-id") == allow]
    wait("systemowe pytanie o mikrofon", question)

    def answered():
        # System pomija dotknięcie, gdy okno dopiero się pojawia, dlatego próbujemy, aż zniknie.
        for button in question():
            tap_node(button)
        return not question()

    wait("zamknięte pytanie o mikrofon", answered)
    listen_and_cancel()
    tap("Szukaj głosem")
    wait_event("druga", 180)
    tap("Strona startowa")
    wait_text("YouTube")


def phone_type_address():
    tap("Szukaj lub wpisz adres")
    time.sleep(1)
    type_text(f"localhost:{PORT}/")
    shot("2-adres")
    Site.events.clear()
    key("ENTER")
    page = wait_event("otwarta", 180)
    assert "Android" in page["ua"] and page["width"] < 600, page
    time.sleep(1)
    shot("3-strona")
    tap_center()
    wait_event("klik")


def tap_center(fraction=0.5):
    width, height = map(int, re.findall(r"\d+", shell("wm size"))[-2:])
    shell(f"input tap {width // 2} {int(height * fraction)}")
    time.sleep(0.8)


def phone_download():
    open_url(f"{SITE}/druga")
    wait_event("druga")
    time.sleep(1)
    tap_center(0.22)
    wait_text("Pobrać plik?")
    assert on_screen("raport testowy.zip"), "Zła nazwa pliku"
    shot("4-pobieranie")
    tap("Pobierz")
    wait_text("Pobrano")
    tap("Zamknij")
    files = shell("ls -l /sdcard/Download")
    assert "300000" in files and "raport testowy.zip" in files, files


def phone_download_in_new_tab():
    """Karta otwarta tylko dla pliku zamyka się sama i nie może przerwać pobierania."""
    open_url(f"{SITE}/nowa-karta")
    wait_event("nowa-karta")
    time.sleep(1)
    tap_center()
    wait_text("Pobrać plik?")
    tap("Pobierz")
    wait_text("Pobrano", 60)
    tap("Zamknij")
    assert on_screen("Pobierz duży"), "Po pobraniu nie wróciła strona z linkiem"
    files = shell("ls -l /sdcard/Download")
    assert "20000000" in files, files


def phone_popup():
    """Okno otwierane bez adresu, który strona podaje dopiero po chwili (np. logowanie przez Google)."""
    open_url(f"{SITE}/okna")
    wait_event("okna")
    time.sleep(1)
    tap_center(0.3)
    wait_event("druga")


def phone_pdf():
    open_url(f"{SITE}/okna")
    wait_event("okna")
    time.sleep(1)
    tap_center(0.75)
    time.sleep(8)
    shot("4-pdf")
    tap("Menu")
    tap("Zapisz PDF")
    wait_text("Pobrano")
    tap("Zamknij")
    files = shell("ls -l /sdcard/Download")
    assert "dokument.pdf" in files, files


def phone_select():
    open_url(f"{SITE}/druga")
    wait_event("druga")
    time.sleep(1)
    tap_center(0.5)
    wait_text("Trzy")
    shot("5-lista")
    tap("Trzy")
    wait_event("wybrano", value="Trzy")


def phone_sheet_gesture():
    """Menu idzie za palcem, wraca puszczone wcześnie i znika przeciągnięte na dół."""
    open_url(f"{SITE}/druga")
    wait_event("druga")
    time.sleep(1)
    tap("Menu")
    # Domek na pasku adresu nazywa się tak samo jak pozycja w menu, dlatego punktem odniesienia jest inna pozycja.
    wait_text("Nowa karta prywatna")
    time.sleep(1)
    x, start = center(wait_text("Nowa karta prywatna")[0])
    shell(f"input motionevent DOWN {x} {start}")
    for step in range(1, 7):
        shell(f"input motionevent MOVE {x} {start + step * 50}")
    moved = center(wait_text("Nowa karta prywatna")[0])[1] - start
    shot("9-przeciagane-menu")
    shell(f"input motionevent MOVE {x} {start + 60}")
    time.sleep(1)
    shell(f"input motionevent UP {x} {start + 60}")
    time.sleep(1)
    back = center(wait_text("Nowa karta prywatna")[0])[1]
    # Pierwsze piksele zjada próg, od którego system uznaje ruch za przeciąganie.
    assert 200 <= moved <= 300, f"Palec przesunął się o 300 px, a menu o {moved} px"
    assert abs(back - start) <= 3, f"Menu nie wróciło na miejsce: {back} zamiast {start}"
    # Tu ruch palca jest powolny, więc menu zamyka dopiero minięcie połowy. Szybkie machnięcie sprawdza PanelGestureTest.
    top = center(wait_text("Szukaj lub wpisz adres")[0])[1]
    drag(x, top, 1500, step=50)
    time.sleep(1.5)
    assert not on_screen("Nowa karta prywatna"), "Przeciągnięcie na dół nie zamknęło menu"


def phone_menu_and_private():
    tap("Menu")
    wait_text("Nowa karta prywatna")
    shot("6-menu")
    tap("Nowa karta prywatna")
    wait_text("Karta prywatna")
    shot("7-prywatna")
    tap("Menu")
    tap("Historia")
    wait_text("Druga strona")
    shot("8-historia")
    key("BACK")


def phone_tor():
    """Przed połączeniem, w trakcie i po zamknięciu aplikacji przez system nic nie idzie zwykłym łączem."""
    onion = "2gzyxa5ihm7nsggfxnu52rck2vv4rvmdlkiu3zzui5du4xyclen53wid.onion"
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")

    # Najpierw dowód, że podsłuch w ogóle by coś zauważył.
    with Eavesdropper() as ordinary:
        open_url("http://wyciek-zwykly.example.com/")
        time.sleep(8)
    assert b"wyciek-zwykly" in ordinary.traffic, "Podsłuch nie widzi zwykłego połączenia, więc niczego by nie dowiódł"

    launch()
    tap("Strona startowa")
    tap("Tor: Wyłączony")
    wait_text("Włączyć Tora?")
    shot("11-tor-pytanie")
    with Eavesdropper() as tor:
        Site.requests.clear()
        tap_exactly("Włącz")
        open_url(f"{SITE}/druga")
        wait_text("Potem otworzę localhost")
        assert not on_screen("Szukaj głosem"), "W trybie Tor widać mikrofon"
        shot("11-tor-laczy")
        # Adres tego urządzenia też idzie do Tora, a on takich nie otwiera.
        wait_title("Nie udało się połączyć przez Tora", 300)
        shot("11-tor-blad")
        open_through_tor("https://check.torproject.org/", "Congratulations")
        shot("11-tor-strona")
        open_through_tor(f"http://{onion}/", "Tor Project")
        shot("11-tor-onion")
        open_url("http://wyciek-tor.example.com/")
        time.sleep(10)

        shell(f"am force-stop {PACKAGE}")
        launch()
        wait("Tor włączony po ponownym uruchomieniu", lambda: on_screen("Tor: Łączę") or on_screen("Tor: Włączony"), 60)
        open_url(f"{SITE}/druga")
        wait_title("Nie udało się połączyć przez Tora", 300)
    assert not Site.requests, f"W trybie Tor coś otworzyło strony zwykłym łączem: {Site.requests}"
    for name in ("wyciek-tor", "torproject", onion.removesuffix(".onion")):
        assert name.encode() not in tor.traffic, f"Dostawca internetu widzi „{name}”"

    tap("Menu")
    tap_exactly("Tor")
    wait_text("Wyłączyć Tora?")
    tap_exactly("Wyłącz")
    wait_text("Tor: Wyłączony", 60)
    shot("11-tor-wylaczony")
    open_page()
    adb("unroot", check=False)
    time.sleep(3)
    adb("wait-for-device")
    adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")


def phone_site_icon():
    launch()
    if not on_screen("Dodaj"):
        tap("Strona startowa")
    tap("Dodaj")
    wait_text("Dodaj stronę")
    type_text(f"localhost:{PORT}")
    Site.events.clear()
    key("ENTER")
    icon = wait_event("ikona")
    assert not icon["cookie"], icon
    time.sleep(1)
    x, y = center(wait_text("localhost")[0])
    # Ikona leży nad podpisem.
    wait("ikona strony na kafelku", lambda: GREEN in [pixel(x, y - up) for up in range(60, 260, 40)], 15)
    shot("9-ikona-strony")


def phone_update():
    before = start_update()
    launch()
    tap("Menu")
    tap("Ustawienia")
    wait_text("Blokada reklam")
    shot("10-sprawdz")
    if not on_screen("Jest nowa wersja"):
        tap("Sprawdź aktualizację")
    tap("Jest nowa wersja 9.0.0")
    wait_event("aktualizacja")
    wait("systemowe pytanie o instalację", lambda: [n for n in nodes() if label(n) in ("Update", "Install")], 90)
    shot("10-instalacja")
    confirm_update(before)


STEPS = {
    "tv": [tv_home, tv_voice, tv_type_address, tv_cursor, tv_link_menu, tv_menu, tv_fullscreen, tv_restore,
           tv_tor, tv_quick_back, tv_update],
    "phone": [
        phone_home, phone_voice, phone_type_address, phone_download, phone_download_in_new_tab, phone_popup, phone_pdf,
        phone_select, phone_sheet_gesture, phone_menu_and_private, phone_tor,
        phone_site_icon, phone_update,
    ],
}


def main():
    server = http.server.ThreadingHTTPServer(("127.0.0.1", PORT), Site)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    adb("wait-for-device")
    adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")
    shell("settings put secure show_ime_with_hard_keyboard 1", check=False)
    # Powolny emulator zasłania ekran oknami o zawieszeniu innych aplikacji. Zawieszenie naszej wykryje dziennik.
    shell("settings put global hide_error_dialogs 1", check=False)
    shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS", check=False)
    adb("uninstall", PACKAGE, check=False)
    adb("install", "-r", str(APKS / "app-release.apk"))
    adb("install", "-r", "-g", str(APKS / "fakespeech-debug.apk"))
    shell("settings put secure voice_recognition_service pl.kx.fakespeech/.FakeSpeech")
    adb("logcat", "-c", check=False)

    failed = []
    for step in STEPS[MODE]:
        try:
            step()
            print(f"OK    {step.__name__}", flush=True)
        except Exception as error:
            failed.append(step.__name__)
            print(f"BŁĄD  {step.__name__}: {error}", flush=True)
            traceback.print_exc()
            shot(f"blad-{step.__name__}")

    log = adb("logcat", "-d", check=False)
    (SHOTS / f"{MODE}-logcat.txt").write_text(log)
    crashes = re.findall(r"FATAL EXCEPTION.*(?:\n.*){0,15}", log)
    if any(PACKAGE in crash for crash in crashes):
        failed.append("awaria")
        print("\n".join(crashes))
    hangs = re.findall(rf"ANR in {re.escape(PACKAGE)}.*(?:\n.*){{0,6}}", log)
    if hangs:
        failed.append("zawieszenie")
        print("BŁĄD  zawieszenie aplikacji\n" + "\n".join(hangs))
        # Tu widać, na czym stały wątki: główny i rysujący.
        traces = adb("shell", "dumpsys dropbox --print data_app_anr", check=False)
        (SHOTS / f"{MODE}-anr.txt").write_text(traces)
    sys.exit(1 if failed else 0)


main()
