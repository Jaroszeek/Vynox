# Vynox

Klient YouTube na Androida bez reklam: odtwarzanie z linku, wyszukiwarka, ekran główny z propozycjami, Shorts, subskrypcje, pobieranie, okno PiP i odtwarzanie w tle. Interfejs w stylu „liquid glass”.

> Projekt w budowie. Postęp etapów jest w [CLAUDE.md](CLAUDE.md) (sekcja „Postęp”), a decyzje techniczne w [docs/TECH_PLAN.md](docs/TECH_PLAN.md).

Vynox nie jest powiązany z YouTube ani Google. Blokowanie reklam narusza regulamin YouTube, dlatego aplikacja jest rozpowszechniana wyłącznie poza Google Play.

## Wymagania

- Telefon lub emulator z Androidem 15 lub nowszym
- Do budowania: Android Studio (Gradle korzysta z dołączonego JDK) i Android SDK z platformą API 37

## Budowanie (Windows, PowerShell)

```powershell
# tylko jeśli Gradle nie znajduje Javy
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

.\gradlew.bat assembleDebug       # APK: app\build\outputs\apk\debug\
.\gradlew.bat installDebug        # instalacja na podłączonym urządzeniu
.\gradlew.bat testDebugUnitTest   # testy jednostkowe
```

## Licencja

GPL-3.0, patrz [LICENSE](LICENSE). Wynika to z użycia [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor), który jest na tej samej licencji.
