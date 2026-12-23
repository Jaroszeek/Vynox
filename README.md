# Vynox

Klient YouTube na Androida bez reklam, w stylu „liquid glass”.

- odtwarzanie z linku (także ze schowka), wyszukiwarka z podpowiedziami i filtrami
- ekran główny z propozycjami (odświeżenie daje inne filmy niż przed chwilą), Shorts w pionowym przewijaniu (także w widoku minimalistycznym), subskrypcje
- „Odkryj”: półki świeżych filmów, których jeszcze nie oglądaliśmy (polecane, nowe z oglądanych kanałów, te, które się wybiły, oraz tematy: podróże, kosmos, nauka, technologia, historia i inne), każda przewijana w bok
- LiveTV: transmisje z Twitcha bez logowania i bez reklam wklejanych w obraz: na żywo, w języku aplikacji, kategorie, wyszukiwarka, obserwowane kanały (lista w telefonie) i czat do czytania
- odtwarzacz z wyborem jakości (do 4K), prędkością, napisami, ścieżkami audio, trybem „tylko audio”, gestami, mini-playerem, PiP i odtwarzaniem w tle
- napisy: czytelne kwestie także z napisów automatycznych (bez powtórzonych linii), włączane same w preferowanym języku, z przyciskiem CC (dotknięcie przełącza, przytrzymanie wybiera ścieżkę); nie zasłaniają kontrolek i nie zatrzymują filmu, gdy się nie wczytają; własny wygląd (presety, rozmiar, czcionka, kolor, krawędź, tło, pozycja) z podglądem na żywo, tryb „Słowo po słowie”, ukrywanie opisów dźwięków i tłumaczenie automatyczne YouTube, o ile YouTube go nie odmówi; napisy w pobranych filmach (bez sieci), w Shorts i na telewizorze, a do tego transkrypcja z wyszukiwarką
- komentarze pod filmem z sortowaniem i odpowiedziami
- Chromecast: wysyłanie filmu na telewizor i z powrotem bez utraty miejsca, z napisami wybranymi w odtwarzaczu
- powiadomienia o nowych filmach z kanałów z włączonym dzwonkiem, a przy premierach i zapowiedzianych transmisjach z terminem i drugie przy starcie
- historia (osobno filmy i Shorts), ulubione, własne playlisty i kolejka (w pamięci telefonu), kopia zapasowa do pliku i import subskrypcji z Google Takeout i NewPipe
- SponsorBlock: pomijanie sponsorów, intro, przypomnień o subskrypcji itd.
- pobieranie filmów i dźwięku do oglądania bez internetu (pobrane Shorts w pionowym przewijaniu)
- opcjonalne konto Google: propozycje, subskrypcje i Shorts z Twojego konta YouTube; zaimportowane subskrypcje trafiają też na konto, a po włączeniu w Ustawieniach historia oglądania synchronizuje się z kontem w obie strony, razem z miejscem przerwania filmu
- motywy (także „prawdziwa czerń” i własny kolor akcentu), język polski i angielski
- aktualizacje w aplikacji: nowa wersja z wydań na GitHubie sama się proponuje, pobiera i instaluje

Vynox nie jest powiązany z YouTube, Google ani Twitchem. Blokowanie reklam narusza regulaminy YouTube i Twitcha, dlatego aplikacja jest rozpowszechniana wyłącznie poza Google Play.

## Prywatność

- Bez analityki i telemetrii. Usługi Google Play służą wyłącznie do Chromecasta (Google Cast SDK); bez nich aplikacja działa, tylko przycisk Cast się nie pokazuje.
- Podczas Cast telewizor pobiera film przez telefon (lokalny serwer w sieci Wi-Fi, tylko na czas sesji, z losowym tokenem w adresie), bo serwery YouTube nie wpuszczają odbiornika Cast bezpośrednio. Telefon musi być w tej samej sieci co telewizor. Pobrane filmy telefon podaje telewizorowi z własnych plików, bez pobierania z YouTube.
- Dane trafiają tylko do YouTube i Google (treści, opcjonalne logowanie) oraz do SponsorBlock (`sponsor.ajay.app`, tylko skrót identyfikatora filmu, a nie sam identyfikator; wyłączony SponsorBlock nie wysyła nic).
- LiveTV łączy się z Twitchem bez konta: Twitch widzi adres IP oraz oglądane kanały i wyszukiwane frazy. Bez wejścia do LiveTV Vynox się z nim nie łączy. Obserwowane kanały zostają w telefonie (i w kopii zapasowej).
- Aktualizacje: przy otwarciu aplikacji, najwyżej raz na godzinę, Vynox pyta GitHub (`api.github.com`) o listę wydań i stamtąd pobiera nową wersję. Zapytanie nie zawiera danych użytkownika (tylko numer wersji aplikacji w nagłówku). Automatyczne sprawdzanie da się wyłączyć w Ustawieniach.
- Logowanie jest nieoficjalne: odbywa się na stronie Google w aplikacji, hasło nie przechodzi przez kod Vynox, a sesja jest szyfrowana kluczem z Android Keystore. YouTube może taką metodę w każdej chwili zablokować albo ograniczyć konto.
- Synchronizacja historii z kontem jest domyślnie wyłączona. Po włączeniu Vynox zgłasza YouTube oglądane filmy i miejsce, w którym je przerwano (tak jak oficjalny odtwarzacz), oraz czyta historię konta; wstrzymanie historii oglądania zatrzymuje jedno i drugie.

## Wymagania

- Telefon lub emulator z Androidem 15 lub nowszym
- Do budowania: Android Studio (Gradle korzysta z dołączonego JDK) i Android SDK z platformą API 37

## Budowanie (Windows, PowerShell)

```powershell
# tylko jeśli Gradle nie znajduje Javy
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

.\gradlew.bat assembleDebug               # APK: app\build\outputs\apk\debug\
.\gradlew.bat installDebug                # instalacja na podłączonym urządzeniu
.\gradlew.bat testDebugUnitTest           # testy jednostkowe
.\gradlew.bat connectedDebugAndroidTest   # testy na urządzeniu (migracje bazy)
.\gradlew.bat lintDebug                   # lint
```

## Wydanie (release)

Wydanie jest zmniejszane i optymalizowane przez R8 (reguły dla NewPipe Extractor są w `app/src/main/keepRules/rules.keep`).

### 1. Klucz do podpisywania (raz)

Klucz trzymaj poza repozytorium i zrób jego kopię zapasową: bez niego nie wydasz aktualizacji, którą da się zainstalować na poprzedniej wersji.

```powershell
New-Item -ItemType Directory -Force "$env:USERPROFILE\keys"
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v `
    -keystore "$env:USERPROFILE\keys\vynox-release.jks" `
    -alias vynox -keyalg RSA -keysize 4096 -validity 10000
```

`keytool` zapyta o hasło i dane właściciela; hasła wpisujesz tylko tam.

### 2. `keystore.properties`

W głównym katalogu projektu utwórz plik `keystore.properties` (jest w `.gitignore`, nie trafi do repozytorium):

```properties
storeFile=C:/Users/<użytkownik>/keys/vynox-release.jks
storePassword=<hasło magazynu>
keyAlias=vynox
keyPassword=<hasło klucza>
```

### 3. Build

```powershell
.\gradlew.bat assembleRelease   # APK: app\build\outputs\apk\release\app-release.apk
```

Bez `keystore.properties` powstaje niepodpisany `app-release-unsigned.apk`.

### Wersja i aktualizacje w aplikacji

Wersję ustawia `appVersion` w `app/build.gradle.kts`; `versionCode` liczy się z niej sam (1.2.3 → 10203, więc druga i trzecia liczba muszą być mniejsze od 100). Aplikacja czyta listę wydań z publicznego repo `Jaroszeek/vynox-releases` (są tam same pliki APK i opisy wydań, a kod jest w repo prywatnym, którego aplikacja bez logowania by nie widziała) i proponuje najnowsze, które ma tag `vX.Y.Z` (ten sam numer co `appVersion`), wyższy `versionCode` i plik `.apk` wśród załączników. Wydania wstępne też się liczą, szkice nie. Plik musi być podpisany tym samym kluczem co zainstalowana aplikacja, inaczej aktualizacja zostanie odrzucona.

Build debug nie sprawdza aktualizacji. Test na emulatorze z lokalnym serwerem zamiast GitHuba (zwykły HTTP do `10.0.2.2` jest dozwolony tylko w buildzie debug):

```powershell
.\gradlew.bat assembleDebug "-PupdateUrl=http://10.0.2.2:8000/releases" "-PappVersion=0.24.0"   # zainstaluj tę wersję
.\gradlew.bat assembleDebug "-PupdateUrl=http://10.0.2.2:8000/releases" "-PappVersion=0.24.1"   # tę skopiuj do katalogu serwera
python -m http.server 8000 --bind 127.0.0.1 --protocol HTTP/1.1                               # w katalogu serwera
```

W katalogu serwera plik `releases` udaje odpowiedź GitHuba:

```json
[{"tag_name": "v0.24.1", "draft": false, "body": "Opis wydania",
  "assets": [{"name": "vynox.apk", "size": 58000000, "url": "http://10.0.2.2:8000/vynox.apk"}]}]
```

Bez `--protocol HTTP/1.1` serwer zamyka połączenie zaraz po wysłaniu pliku, a sieć emulatora gubi wtedy jego końcówkę („Nie udało się pobrać pliku”).

### Profil bazowy

Wydanie zawiera profil bazowy (`app/src/release/generated/baselineProfiles/`), dzięki któremu start i pierwsze przewijanie Głównej nie czekają na kompilację JIT. Profil jest w repozytorium, więc `assembleRelease` nie potrzebuje urządzenia. Po większych zmianach w kodzie wygeneruj go od nowa na emulatorze z Androidem 13+ i internetem (moduł `baselineprofile`):

```powershell
$env:ANDROID_SERIAL = "emulator-5556"   # tylko gdy podłączonych jest kilka urządzeń
.\gradlew.bat :app:generateBaselineProfile
```

## Dokumentacja

Decyzje techniczne i ich uzasadnienia: [docs/TECH_PLAN.md](docs/TECH_PLAN.md). Historia etapów: [CLAUDE.md](CLAUDE.md) (sekcja „Postęp”).

## Licencja

GPL-3.0, patrz [LICENSE](LICENSE). Wynika to z użycia [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor), który jest na tej samej licencji.
