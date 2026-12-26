# Browser KX

Własna przeglądarka internetowa na telewizor z Google TV i telefon z Androidem, na silniku Firefoksa (GeckoView).
Jeden plik `BrowserKX.apk` działa na obu urządzeniach i sam rozpoznaje telewizor.

| Etap | Co zawiera | Stan |
|---|---|---|
| 1 | Telewizor i telefon: pilot, kafelki, karty, historia, pobieranie, blokada reklam | gotowe do sprawdzenia |
| 2 | Przełącznik Tora | w planie |
| 3 | Przełącznik VPN | w planie |
| 4 | Windows | w planie |

**Tora i VPN-u jeszcze nie ma.** Na tym etapie strony widzą Twój zwykły adres IP, także w karcie prywatnej.

## Instalacja na telewizorze

1. Zainstaluj na telewizorze ze Sklepu Play darmową aplikację **Downloader**.
2. Wpisz w niej adres: `github.com/XXXKX-KK/browser-kx/releases/latest/download/BrowserKX.apk`
3. Za pierwszym razem telewizor zapyta o zgodę na instalowanie z tego źródła. Zezwól i wróć.

Adresu nie trzeba wpisywać pilotem: aplikacja **Google TV** na telefonie ma pilota z klawiaturą,
w której można go wkleić.

Kolejne wersje znajdziesz na ekranie startowym przeglądarki, gdy tylko się ukażą.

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

## Co warto wiedzieć

- Netflix, Disney+ i podobne serwisy mogą nie działać. Używaj ich własnych aplikacji.
- Podczas pobierania dużego pliku nie wychodź z przeglądarki, bo system może przerwać pobieranie.
- Przeglądarka nie zapisuje haseł do stron.
- Aktualizuj aplikację: nowe wersje zawierają poprawki bezpieczeństwa silnika.

## Dla programisty

Wymagany JDK 21 i Android SDK. Wszystkie polecenia w katalogu `android/`:

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease   # testy i lint
./gradlew :app:assembleRelease                      # APK na telewizor i telefon
./gradlew :app:assembleRelease -Pkx.abis=x86_64     # APK do emulatora
python3 e2e/run.py tv app/build/outputs/apk/release/app-release.apk zrzuty
```

`e2e/run.py` instaluje APK na emulatorze i przechodzi całą aplikację samymi klawiszami pilota (`tv`)
albo dotykiem (`phone`). GitHub Actions robi to przy każdej zmianie.

**Podpis.** Klucz jest w pliku `keystore.properties` (lokalnie) albo w sekretach `KX_KEYSTORE_BASE64`
i `KX_KEYSTORE_PASSWORD` (GitHub). Nigdy nie trafia do repozytorium. Bez klucza powstaje APK z podpisem
deweloperskim, który nadaje się tylko do testów.

**Wydanie.** Tag `v*` uruchamia testy, a potem publikuje podpisany `BrowserKX.apk`.
