# Browser KX

Własna przeglądarka internetowa na telewizor z Google TV i telefon z Androidem, na silniku Firefoksa (GeckoView).
Telewizor i telefon instalują ten sam plik `BrowserKX.apk`, a aplikacja sama rozpoznaje telewizor.

| Etap | Co zawiera | Stan |
|---|---|---|
| 1 | Telewizor i telefon: pilot, kafelki, karty, historia, pobieranie, blokada reklam, mikrofon | gotowe |
| 2 | Przełącznik Tora | gotowe do sprawdzenia |
| 3 | Przełącznik VPN | w planie |
| 4 | Windows | w planie |

**VPN-u jeszcze nie ma.** Gdy Tor jest wyłączony, strony widzą Twój zwykły adres IP, także w karcie prywatnej.

## Instalacja na telewizorze

1. Zainstaluj na telewizorze ze Sklepu Play darmową aplikację **Downloader**.
2. Wpisz w niej adres: `github.com/XXXKX-KK/browser-kx/releases/latest/download/BrowserKX.apk`
3. Za pierwszym razem telewizor zapyta o zgodę na instalowanie z tego źródła. Zezwól i wróć.

Adresu nie trzeba wpisywać pilotem: aplikacja **Google TV** na telefonie ma pilota z klawiaturą,
w której można go wkleić.

Kolejne wersje pobiera i instaluje sama przeglądarka: Menu → Ustawienia → **Sprawdź aktualizację**. Nowa wersja pokaże się
też na ekranie startowym. Za pierwszym razem system zapyta o zgodę na instalowanie z Browser KX.

## Instalacja na telefonie

Pobierz [BrowserKX.apk](https://github.com/XXXKX-KK/browser-kx/releases/latest/download/BrowserKX.apk),
otwórz go i zezwól na instalowanie z tego źródła.

## Pilot

| Klawisz | Na stronie | Na pełnym ekranie (film) |
|---|---|---|
| Strzałki | ruszają kursorem | lewo i prawo przewijają o 10 s, góra i dół pokazują kursor |
| Strzałka przy krawędzi ekranu | przewija stronę | |
| OK | klika | pauza i wznowienie |
| Przytrzymane OK | menu, a na linku także „Otwórz w nowej karcie” | |
| Wstecz | poprzednia strona, potem ekran startowy | wyjście z pełnego ekranu |

Przytrzymanie OK na kafelku pozwala go przesunąć, nazwać inaczej albo usunąć.

## Tor

Przełącznik jest na ekranie startowym i w menu. Nic więcej nie trzeba instalować. Wymaga Androida 10 lub nowszego.

- Strony nie widzą Twojego adresu, a dostawca internetu nie widzi, co otwierasz. Widzi tylko, że używasz Tora.
- Dopóki Tor się nie połączy, i zawsze gdy przestanie działać, **strony nie wczytują się wcale**. Nigdy nie idą zwykłym łączem.
- Karty Tora są osobne i zielone. Po wyłączeniu znikają razem z ciasteczkami, a wracają zwykłe karty.
- Otwierają się też strony `.onion`.
- Po ponownym uruchomieniu Tor zostaje włączony, jeśli go nie wyłączysz.
- Mikrofon jest wtedy ukryty, bo mowę rozpoznaje Google. Rozmowy wideo i filmy z zabezpieczeniem DRM też nie działają.

Czego Tor nie zrobi:

- Jest wolniejszy, a część stron go blokuje albo każe przepisywać kody.
- Gdy zalogujesz się na swoje konto, strona wie, że to Ty.
- Otwarty plik albo inna aplikacja łączą się już bez Tora. Przeglądarka przed tym ostrzega.
- To nie jest Tor Browser. Adres jest ukryty tak samo, ale tamta przeglądarka lepiej utrudnia rozpoznanie urządzenia
  po jego cechach i używa osobnej trasy dla każdej strony. Gdy od anonimowości zależy Twoje bezpieczeństwo, używaj jej.

## Mikrofon

Naciśnij mikrofon na pasku wyszukiwania i powiedz, czego szukasz, albo podaj adres. Strona otworzy się sama,
a Wstecz przerywa słuchanie. Mowę rozpoznaje usługa z Twojego urządzenia, zwykle Google, i to do niej trafia nagranie.
Gdy urządzenie nie ma takiej usługi, przycisku nie widać. Przycisk mikrofonu na pilocie nadal otwiera asystenta Google.

## Wygląd

Na telefonie z Androidem 13 lub nowszym szkło jest przezroczyste i wygina obraz przy krawędziach jak soczewka.
Telewizory i starsze telefony tylko rozmywają to, co jest pod panelem, bo soczewka byłaby dla nich za ciężka.
Jeśli urządzenie zwalnia, wyłącz szkło w menu: Ustawienia → Efekt szkła.

Ikonę strony dodanej do ulubionych przeglądarka pobiera prosto z tej strony i zapisuje na urządzeniu.
Logotypy należą do ich właścicieli. Rysunki większości z nich pochodzą ze zbioru [Simple Icons](https://simpleicons.org) (CC0).

## Co warto wiedzieć

- Netflix, Disney+ i podobne serwisy mogą nie działać. Używaj ich własnych aplikacji.
- Podczas pobierania dużego pliku nie wychodź z przeglądarki, bo system może przerwać pobieranie.
- Przeglądarka nie zapisuje haseł do stron.
- Aktualizuj aplikację: nowe wersje zawierają poprawki bezpieczeństwa silnika.

Tor to program [Tor Project](https://www.torproject.org) z biblioteki
[tor-android](https://github.com/guardianproject/tor-android) (licencja BSD). Browser KX nie jest z nimi związany.

## Dla programisty

Wymagany JDK 21 i Android SDK. Wszystkie polecenia w katalogu `android/`:

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease   # testy i lint
./gradlew :app:assembleRelease                      # APK na telewizor i telefon
./gradlew :app:assembleRelease -Pkx.abis=x86_64     # APK do emulatora
./gradlew :fakespeech:assembleDebug                 # udawana mowa do testu na emulatorze
python3 e2e/run.py tv KATALOG_Z_APK zrzuty          # potrzebuje obu plików: app-release.apk i fakespeech-debug.apk
```

`e2e/run.py` instaluje APK na emulatorze i przechodzi całą aplikację samymi klawiszami pilota (`tv`)
albo dotykiem (`phone`). GitHub Actions robi to przy każdej zmianie.
Krok `phone_tor` podsłuchuje przy tym cały ruch emulatora i sprawdza, czy w trybie Tor nie wychodzą nazwy otwieranych stron.

**Podpis.** Klucz jest w pliku `keystore.properties` (lokalnie) albo w sekretach `KX_KEYSTORE_BASE64`
i `KX_KEYSTORE_PASSWORD` (GitHub). Nigdy nie trafia do repozytorium. Bez klucza powstaje APK z podpisem
deweloperskim, który nadaje się tylko do testów.

**Wydanie.** Podnieś `versionCode` i `versionName`, a potem na GitHubie: Actions → Android → „Run workflow”.
Po testach jednostkowych powstaje wydanie z podpisanymi plikami: `BrowserKX.apk` do pierwszej instalacji (oba silniki)
oraz `KX-aktualizacja-32.apk` i `KX-aktualizacja-64.apk`, o połowę mniejsze, które pobiera sama przeglądarka.
