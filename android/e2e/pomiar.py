#!/usr/bin/env python3
"""Ile pamięci i czasu zajmuje przeglądarka na telewizorze z 2 GB, zależnie od ustawień silnika.

Każdy wariant zaczyna od czystej aplikacji. Ustawienia silnika podaje plik, który GeckoView czyta tylko wtedy,
gdy system uważa aplikację za właśnie testowaną, więc mierzone jest zwykłe wydanie.

Użycie: pomiar.py KATALOG_Z_APK KATALOG_NA_DZIENNIKI
"""
import http.server
import re
import subprocess
import sys
import threading
import time
from pathlib import Path

PACKAGE = "pl.kx.browser"
CONFIG = f"/data/local/tmp/{PACKAGE}-geckoview-config.yaml"
VARIANTS = [
    ("nowa wersja", {"kx.pomiar": "true"}),
    ("bez uBlock", {"xpinstall.enabled": "false"}),
    # Powtórka pokazuje, czy wynik nie zależy od kolejności.
    ("nowa wersja, drugi raz", {"kx.pomiar": "true"}),
]
SITES = ["https://www.onet.pl/", "https://www.youtube.com/"]
opened = threading.Event()
APKS, LOGS = Path(sys.argv[1]), Path(sys.argv[2])


class Page(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        body = b"<!doctype html><title>Start</title><h1>Start</h1><script>fetch('/gotowe',{method:'POST'})</script>"
        self.send_response(200)
        self.send_header("Content-Type", "text/html")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        opened.set()
        self.send_response(204)
        self.end_headers()

    def log_message(self, *_):
        pass


def shell(command):
    return subprocess.run(["adb", "shell", command], capture_output=True, timeout=120).stdout.decode(errors="replace")


def visit(url):
    shell(f"am start -a android.intent.action.VIEW -d '{url}' -n {PACKAGE}/.MainActivity")


def memory():
    report = shell("dumpsys meminfo")
    by_process = report[report.find("Total PSS by process"):report.find("Total PSS by OOM")]
    found = re.findall(rf"([\d,]+)K: ({re.escape(PACKAGE)}\S*)", by_process)
    sizes = sorted(((int(size.replace(",", "")) // 1024, name.removeprefix(PACKAGE)) for size, name in found), reverse=True)
    free = re.search(r"Free RAM:\s*([\d,]+)K", report)
    free = int(free[1].replace(",", "")) // 1024 if free else "?"
    return f"{sum(s for s, _ in sizes)} MB w {len(sizes)} procesach, wolne {free} MB  " + ", ".join(f"{n or 'główny'} {s}" for s, n in sizes)


def measure(name, prefs):
    print(f"\n== {name}", flush=True)
    shell(f"am force-stop {PACKAGE}; pm clear {PACKAGE}")
    lines = "\n".join(["prefs:"] + [f"  {key}: {value}" for key, value in prefs.items()])
    subprocess.run(["adb", "shell", f"cat > {CONFIG}; chmod 644 {CONFIG}"], input=lines.encode(), check=True)
    subprocess.run(["adb", "logcat", "-c"])
    open_start("pierwsze uruchomienie", name)
    # W tym czasie pobiera się i przygotowuje blokada reklam.
    time.sleep(40)
    shell(f"am force-stop {PACKAGE}")
    time.sleep(3)
    open_start("kolejne uruchomienie", name)
    for site in SITES:
        visit(site)
        time.sleep(30)
        print(f"{site}: {memory()}", flush=True)
    kills = re.findall(rf"lowmemorykiller.*{re.escape(PACKAGE)}.*", shell("logcat -d -b all"))
    print("ubite przez system:", len(kills), flush=True)


def open_start(what, variant):
    opened.clear()
    start = time.time()
    visit("http://localhost:8766/")
    if opened.wait(90):
        print(f"{what}, do pierwszej strony: {time.time() - start:.1f} s", flush=True)
    else:
        print(f"{what}: strona nie wczytała się w 90 s", flush=True)
        name = f"{variant} {what}".replace(",", "").replace(" ", "-")
        (LOGS / f"{name}.txt").write_text(shell("logcat -d"))
        picture = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout
        (LOGS / f"{name}.png").write_bytes(picture)


def main():
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 8766), Page)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    subprocess.run(["adb", "wait-for-device"], check=True)
    subprocess.run(["adb", "reverse", "tcp:8766", "tcp:8766"], check=True)
    subprocess.run(["adb", "install", "-r", str(APKS / "app-release.apk")], check=True)
    shell(f"settings put global hide_error_dialogs 1; am set-debug-app --persistent {PACKAGE}")
    print(shell("head -3 /proc/meminfo"), flush=True)
    LOGS.mkdir(exist_ok=True)
    for name, prefs in VARIANTS:
        measure(name, prefs)


main()
