# Vynox — plan techniczny (Etap 0)

Stan na **2026-10-14**. Wersje bibliotek sprawdzone w metadanych Maven Central / Google Maven, stan YouTube w kodzie źródłowym, zgłoszeniach i zapytaniach testowych z tego dnia. YouTube zmienia się co tydzień, więc przed każdym etapem sprawdzam aktualność ponownie.

Status: **zaakceptowany 2026-10-14**. Decyzje są w sekcji 7.

---

## 1. Najważniejsze w skrócie

- **Szablon z Android Studio się nie buduje:** `core-ktx 1.19.1` i `lifecycle 2.11.0` wymagają compileSdk 37, a projekt ma 36.1. Poprawka w Etapie 1: compileSdk i targetSdk **37** (Android 17 jest stabilny od 16.06.2026, platforma jest zainstalowana).
- **Kotlin 2.2.10 → 2.4.21.** Backdrop, Haze i Coil są budowane Kotlinem 2.4, a kompilator 2.2 nie odczyta ich metadanych.
- **Nawigacja: Navigation 3** (1.2.0, stabilna). Ekran filmu to globalna nakładka, nie wpis w back stacku.
- **Największe ryzyko to anonimowe odtwarzanie.** NewPipe Extractor działa dla metadanych, wyszukiwania i kanałów. Odtwarzanie bywa jednak przerywane błędem 403 po ok. 60 s, bo YouTube wymusza PoToken (token atestacji z BotGuard). Na dziś nie ma stabilnego anonimowego rozwiązania, a trwałą drogą jest SABR + PoToken. Decyzja należy do Ciebie (pytanie 1).
- **Anonimowa „Główna” w YouTube jest pusta** („Try searching to get started”). Bez konta składamy ją z filmów podobnych do ostatnio oglądanych, stron tematycznych NewPipe i nowości z lokalnych subskrypcji.
- **Anonimowe Shorts działają** przez InnerTube (`reel/reel_watch_sequence`).
- **Konto:** YouTube Data API v3 nie daje proponowanych ani Shorts, więc zostaje logowanie w WebView, ciasteczka szyfrowane kluczem z Keystore i InnerTube.
- **Pobieranie:** user-initiated data transfer job (JobScheduler) z własnym downloaderem. Wideo i audio leżą w osobnych plikach i są odtwarzane razem.
- **Szkło:** jeden silnik, Backdrop 2.0.1. Haze nie jest potrzebny.

---

## 2. Stan projektu z Android Studio

| Element | Teraz | Docelowo (Etap 1) |
|---|---|---|
| AGP | 9.2.1 (wbudowany Kotlin) | 9.4.1 |
| Gradle | 9.4.1 | 9.8.1 |
| Kotlin (plugin compose) | 2.2.10 | 2.4.21 |
| compileSdk / targetSdk / minSdk | 36.1 / 36 / 35 | 37 / 37 / 35 |
| namespace, applicationId | `pl.vynox.app` | bez zmian |
| Java (`compileOptions`) | 11 | 17 |
| Compose BOM | 2026.02.01 | 2026.09.00 |
| R8 w release | wyłączony (`optimization { enable = false }`) | włączony w Etapie 14 |
| Reguły R8 | `src/main/keepRules/rules.keep` (nowy mechanizm AGP 9) | reguły NewPipe dodam w Etapie 4 |
| Build | **nie przechodzi** (compileSdk) | naprawa w Etapie 1 |
| Git | brak repozytorium | `git init` i pierwszy commit w Etapie 1, zgodnie z planem etapów |

Środowisko: Gradle uruchamiam na JDK z Android Studio (JBR 21; systemowa Java to 25). W SDK są platformy 35, 36, 36.1 i 37.0 oraz build-tools do 37.0.0.

---

## 3. Decyzje techniczne

### 3.1 Toolchain i SDK

- **Kotlin 2.4.21 przy AGP 9:** AGP 9 ma wbudowany Kotlin 2.2.10. Nowszą wersję podpina się oficjalnie przez `buildscript { dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") } }` (opis w notach AGP 9.0). Nie dodajemy `kotlin-android` ani `kapt`, a flagi `android.builtInKotlin` i `android.newDsl` zostają domyślne.
- **AGP 9.4.1 + Gradle 9.8.1** to najnowsze stabilne wersje. Kotlin 2.4.21 jest oficjalnie testowany z AGP do 9.3.1 i Gradle do 9.7.0. Jeśli build zgłosi problem albo ostrzeżenie, schodzę na parę AGP 9.3.3 + Gradle 9.7.0.
- **KSP 2.3.12:** wersje KSP nie są już powiązane z wersją Kotlina, a wbudowany Kotlin jest obsługiwany od 2.3.1. **Hilt 2.60.1:** ≥ 2.60 jest wymagany dla Kotlina 2.4, a plugin od 2.59 wymaga AGP 9.
- **targetSdk 37.** Dla nas istotne są trzy rzeczy:
  1. Dźwięk w tle wymaga widocznej aktywności (PiP się liczy) albo usługi pierwszoplanowej uruchomionej, gdy aplikacja była widoczna. `MediaSessionService` z Media3 to spełnia. Testujemy przez `adb shell cmd audio set-enable-hardening throw`.
  2. Na ekranach ≥ 600 dp system ignoruje blokadę orientacji. Na telefonie nic się nie zmienia.
  3. Edge-to-edge i predictive back są obowiązkowe już od API 35/36, więc i tak je robimy.

### 3.2 Nawigacja: Navigation 3

Wybór: `androidx.navigation3` 1.2.0, stabilna od 11.2025.

- **Back stack to zwykła lista kluczy (`NavKey`) w naszych rękach.** Otwieranie linków (ze schowka, z wyszukiwarki) to proste dodanie klucza. Trzy zakładki z osobnymi stosami robimy według oficjalnego przepisu „multiple back stacks”.
- **Predictive back jest wbudowany**, z możliwością własnych animacji.
- **Shared elements:** od wersji 1.1 `NavDisplay` przyjmuje `SharedTransitionScope`, co daje przejście miniatura → odtwarzacz.
- **ViewModel na każdy wpis z Hilt:** dekoratory `rememberSaveableStateHolderNavEntryDecorator()` i `rememberViewModelStoreNavEntryDecorator()`. Argumenty przekazujemy przez assisted injection: `hiltViewModel<VM, VM.Factory>(creationCallback = { it.create(key) })`.
- **Koszt:** nie ma zagnieżdżonych grafów (nie potrzebujemy ich), a argumenty idą przez assisted injection zamiast `SavedStateHandle`.
- **Alternatywa:** Navigation Compose 2.10.2 (type-safe routes) jest dojrzała, ale opiera się na starszym modelu i nie daje nam nic potrzebnego, czego brakuje w Navigation 3. To Navigation 3 jest kierunkiem Google dla Compose.

**Shorts mają osobny odtwarzacz (decyzja z Etapu 8).** Płynne przewijanie wymaga wczytania sąsiednich Shorts z wyprzedzeniem, a `DefaultPreloadManager` z Media3 działa tylko z ExoPlayerem w procesie UI, nie przez `MediaController`. Każdy pager Shorts ma więc własny ExoPlayer z PreloadManagerem (`ShortsPlayer` w ViewModelu): następny Short ma wczytane 3 s, poprzedni i drugi następny wybrane ścieżki. Odtwarzacze same oddają sobie fokus audio, więc wejście w Shorts wstrzymuje zwykły film. Na Shorts mini-player się chowa (wraca po wyjściu z zakładki). Niewidoczny pager zwalnia dekodery (`stop()`), bo urządzenie ma ich ograniczoną liczbę. Shorts nie grają w tle ani w PiP i nie trafiają do kolejki ani historii.

**Ekran filmu nie jest wpisem w back stacku.** To globalna nakładka nad `NavDisplay` z czterema stanami: ukryty, mini-player, pełny widok, pełny ekran. Odtwarzacz nie jest więc nigdy komponowany od nowa przy przejściach, a nawigacja pod spodem działa normalnie, jak w aplikacji YouTube. Gest „wstecz” na pełnym odtwarzaczu zwija go do mini-playera (predictive back).

### 3.3 Dane z YouTube

| Źródło | Do czego |
|---|---|
| **NewPipe Extractor** (anonimowo) | informacje o filmie, strumienie (na start, patrz 3.4), wyszukiwanie i podpowiedzi, kanały z zakładkami, playlisty, podobne filmy, strony tematyczne (kioski), RSS kanałów |
| **Własny klient InnerTube** (OkHttp + kotlinx.serialization) | anonimowe Shorts (Etap 8: zapytania `reel/*` przez downloader NewPipe, z jego wersją klienta WEB i nagłówkami), wszystkie feedy z konta (3.6) |

UI widzi tylko interfejsy z `domain/repository`. Dwie implementacje będą miały `StreamResolver`, `HomeFeedSource`, `SubscriptionFeedSource` i `ShortsSource`. Wyszukiwanie, kanał i playlista na razie korzystają tylko z NewPipe.

**NewPipe Extractor**
- **Wersja:** v0.26.5 (15.08.2026), z JitPack jako `com.github.TeamNewPipe:NewPipeExtractor:v0.26.5`. Repo JitPack w `settings.gradle.kts`, ograniczone do grupy `com.github.TeamNewPipe`.
  - Zależności przechodnie: nanojson (też z JitPack), jsoup, protobuf-javalite, Rhino.
  - Gałąź `dev` jest 51 commitów do przodu i zawiera zmiany łamiące API. Bierzemy najnowszy release w chwili Etapu 4. Commit z `dev` tylko wtedy, gdy release nie naprawi czegoś krytycznego.
- **Inicjalizacja:** `NewPipe.init(downloader, Localization, ContentCountry)`.
  - Nasz `Downloader` na OkHttp implementuje jedną metodę `execute(Request): Response`. Odpowiedź HTTP 429 zamieniamy na `ReCaptchaException`, jak w NewPipe.
  - Ekstraktor sam czasem ustawia `Cookie: SOCS=…`. Przy dokładaniu własnych ciasteczek trzeba je scalić, a nie nadpisać.
- **Język tekstów z YouTube (Etap 7):** NewPipe v0.26.5 dla YouTube obsługuje tylko `en-GB` (inne języki są wyłączone w `YoutubeService`), bo z angielskich tekstów liczy daty. Daty „X temu” formatujemy więc sami z `uploadDate` w języku aplikacji (ICU `RelativeDateTimeFormatter`).
- **PoTokenProvider w v0.26.5 nie jest potrzebny.** Ekstraktor w ogóle go nie wywołuje, a w `dev` `setPoTokenProvider` nic nie robi „do czasu wsparcia SABR”. PoToken będzie potrzebny dopiero przy własnym odtwarzaniu SABR/web (3.4).
- **Desugaring:** przy minSdk 35 niepotrzebny (wymagany tylko poniżej API 33).
- **Reguły R8** (do `keepRules` w Etapie 4, źródło: `app/proguard-rules.pro` z NewPipe):
  ```
  -keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
  -keep class org.mozilla.javascript.* { *; }
  -keep class org.mozilla.javascript.** { *; }
  -keep class org.mozilla.javascript.engine.** { *; }
  -keep class org.mozilla.classfile.ClassFileWriter
  -dontwarn org.mozilla.javascript.JavaToJSONConverters
  -dontwarn org.mozilla.javascript.tools.**
  -keep class javax.script.** { *; }
  -dontwarn javax.script.**
  -keep class jdk.dynalink.** { *; }
  -dontwarn jdk.dynalink.**
  -keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
  ```
- **Licencja:** GPL-3.0, więc Vynox też musi być na GPL-3.0. Plik `LICENSE` dodam w Etapie 1, po Twojej zgodzie.

**Źródła anonimowe**
- **Główna.** Anonimowe zapytanie `FEwhat_to_watch` zwraca dziś pusty ekran („Try searching to get started”, sprawdzone zapytaniem 14.10.2026). Nie ma więc czego podpiąć i składamy ją sami:
  1. **Podobne do ostatnio oglądanych:** `relatedItems` kilku ostatnich filmów z historii, przeplatane i bez duplikatów. To najbliższy odpowiednik „proponowanych”.
  2. **Nowości z lokalnych subskrypcji** (RSS).
  3. **Chipsy ze stron tematycznych NewPipe:**
     - Na żywo (`live`)
     - Muzyka (`trending_music`)
     - Gry (`trending_gaming`)
     - Podcasty (`trending_podcasts_episodes`)
     - Filmy i seriale (`trending_movies_and_shows`)

     Muzyka oraz Filmy i seriale pochodzą z YouTube Charts, które nie obejmują każdego kraju. Gdy dla danego kraju dostajemy `UnsupportedContentInCountryException`, chowamy chips. Stary kiosk „Trending” nie działa, bo YouTube usunął tę stronę w 07.2025.

  Nowy użytkownik bez historii widzi na start „Na żywo” i strony tematyczne.
- **Shorts:** anonimowa sekwencja z InnerTube. Najpierw `reel/reel_item_watch` (wejście `REEL_WATCH_INPUT_TYPE_SEEDLESS`), potem `reel/reel_watch_sequence` z tokenem kontynuacji. Test 14.10 zwrócił 12, a potem 18 filmów.
  - **Stan z Etapu 8 (15.10):** porcje po ok. 9 Shorts. Każdy wpis ma ID i pierwszą klatkę (`frame0.jpg`, w proporcjach filmu), która zasłania ładowanie, więc nie ma czarnych ekranów. Tytuł i kanał bierzemy z oEmbed YouTube (jedno lekkie zapytanie na Short), a strumienie i avatar z `StreamResolver`.
  - Short otwarty z karty albo linku gra pierwszy, a po nim idzie zwykła sekwencja. `reel_item_watch` ze wskazanym filmem nie zwraca tokenu sekwencji.
  - Awaryjnie bierzemy zakładki Shorts subskrybowanych kanałów.
- **Subskrypcje bez konta:** RSS kanałów (`feeds/videos.xml?channel_id=`), czyli 15 najnowszych filmów, szybko.
  - RSS nie podaje czasu trwania ani oznaczenia Shorts. Shorts rozpoznajemy po linku `/shorts/`.
  - Pełne zakładki kanału doczytujemy na żądanie.
  - Zapytania z ograniczoną równoległością i cache.
  - **Stan z Etapu 9:** RSS przez `FeedInfo` z NewPipe, 6 kanałów naraz, wynik kanału w pamięci przez 10 min (odświeżenie przeciągnięciem go pomija). Subskrybować można tylko kanał z identyfikatorem „UC…”, bo z niego powstaje adres RSS. Avatar zapisujemy przy subskrypcji, bo RSS go nie podaje.
- **Wyszukiwanie:** filtry `all`, `videos`, `channels` i `playlists`. Są też filtry muzyczne, których nie używamy. Sortowania nie ma, a podpowiedzi daje `suggestionList`.
- **Kanał:** zakładki `videos`, `shorts`, `livestreams` i `playlists`.

### 3.4 Odtwarzanie strumieni: stan na 14.10.2026 (największe ryzyko)

**Fakty**
- **NewPipe Extractor v0.26.5** bierze strumienie z dwóch klientów InnerTube: ANDROID (manifest DASH) i VISIONOS (formaty adaptacyjne oraz HLS).
  - Otwarty błąd [NewPipe#13824](https://github.com/TeamNewPipe/NewPipe/issues/13824): **HTTP 403 po ok. 60 s odtwarzania** („poToken enforcement on VISIONOS client”), bez poprawki.
  - Problem pojawia się losowo, zależnie od sesji. Ponowna ekstrakcja często pomaga, i właśnie to robi otwarty PR NewPipe#13875.
- **Przyczyna:** bez ważnego PoTokena YouTube daje ok. 60 s „okresu łaski”. Dla klientów Apple takiego tokena nie da się wygenerować.
- **yt-dlp (wzorzec dla całej sceny):**
  - 18.08 usunął klienta `android_vr` (403 na wszystkich formatach).
  - Domyślnie używa `visionos` + `web`.
  - W gałęzi master od 10.10 jest nowy `tv_samsung`: formaty https bez PoTokena, ale wymaga rozwiązywania podpisów JS. Ma dopiero kilka dni.
- **Klienci web i mweb dostają coraz częściej tylko SABR.** To nowy protokół strumieniowania YouTube, w którym jakością steruje serwer, a odpowiedzi przychodzą w kontenerze UMP.
  - Wymagają PoTokena z BotGuard (generowanego w WebView), związanego z `EVENT_ID` strony głównej.
  - SABR mają już LibreTube (Media3, ok. 2,3 tys. linii, GPL-3.0), PipePipe, SmartTube i Grayjay.
  - NewPipe Extractor nie ma nawet PR z SABR. Najpierw przepisują API strumieni.
- **Transmisje na żywo:** HLS z VISIONOS działa. Poprawka przerywania po ok. 30 s jest jednak tylko w `dev`. Bez SABR transmisje są tylko w H.264 i w niższej jakości.
- **Inne ograniczenia:**
  - Filmy „dla dzieci” w v0.26.5 grają tylko w 360p.
  - Ograniczenia wiekowego anonimowo praktycznie nie da się obejść.
  - Jeśli odpowiedź playera zawiera reklamę przed filmem, adresy wideo zwracają 403, dopóki nie minie czas reklamy.
- **Pobieranie danych z serwerów wideo:** w kawałkach ≤ 10 MB (parametr `range=`), inaczej YouTube dławi transfer.

**Strategia (zależy od pytania 1, rekomendacja A)**
- `StreamResolver` zwraca `StreamSet`: wideo, audio, HLS, napisy i czas ważności adresów. Odtwarzacz nie wie, skąd pochodzą. Resolverów może być kilka w kolejności awaryjnej, więc dołożenie SABR albo klienta TV później jest zmianą lokalną.
- **Etapy 4–5:**
  - implementacja na NewPipe Extractor,
  - własny `DataSource` dla serwerów wideo (kawałki przez `range`),
  - przy 403 ponowna ekstrakcja i wznowienie od bieżącej pozycji (1–2 próby). Użytkownik zobaczy tylko krótkie buforowanie.
  - *Zrealizowane w Etapie 5 inaczej, lepiej:* odświeżenie odbywa się w źródle danych odtwarzacza (`StreamUrls`, `YouTubeDataSource`). Odrzucony fragment jest pobierany ponownie spod nowego adresu tej samej ścieżki, więc odtwarzacz nie traci bufora i nie przeładowuje filmu. Kolejne odświeżenie tego samego filmu jest możliwe po 10 s, a wcześniejsze kończy się zwykłym błędem z przyciskiem „Spróbuj ponownie”.
- **Etap 4:** na ekranie debug test trwałości strumienia: pobieramy fragment teraz i drugi po 70 s. Tak sprawdzimy, czy problem występuje na Twoim telefonie i w Twojej sieci.
- **Jeśli problem zostanie mimo ponownej ekstrakcji: Etap 5b, SABR + PoToken.** Zakres to port rozwiązania LibreTube na Media3 oraz PoToken z WebView/BotGuard z `EVENT_ID`, jak w PipePipe. Oba projekty są na GPL-3.0, więc licencyjnie to zgodne. Szacunek: 4–8 tygodni plus stałe utrzymanie.

### 3.5 Odtwarzacz, tło, PiP

- **Architektura:** `PlaybackService : MediaSessionService` z jednym `ExoPlayer`. UI łączy się przez `MediaController` (`PlayerConnection`). Media3 1.11 wprowadził zmianę łamiącą: gettery `MediaSession` wolno wywoływać tylko z wątku aplikacji.
- **Wideo na `SurfaceView`** (domyślnie w `PlayerSurface` z `media3-ui-compose`). Zalety: HDR, mniejsze zużycie baterii, płynny PiP.
  - Konsekwencja: żadna biblioteka szkła (Backdrop ani Haze) nie rozmyje obrazu z `SurfaceView`.
  - Kontrolki nad wideo są więc „szkłem bez próbkowania”: półprzezroczyste wypełnienie, gradient, świecąca krawędź i refleks.
  - Rozmycie samego wideo wymagałoby `TextureView`, czyli rezygnacji z HDR i wyższego kosztu przy 4K.
- **Kontrolki:** `media3-ui-compose` daje `PlayerSurface`, `ContentFrame` i obiekty stanu (`rememberPlayPauseButtonState`, `rememberProgressStateWithTickInterval` i inne). Używamy ich pod własnymi szklanymi kontrolkami, a `ui-compose-material3` jest zbędne.
- **Dźwięk:** audio focus przez `setAudioAttributes(…, handleAudioFocus = true)`, pauza po odłączeniu słuchawek przez `setHandleAudioBecomingNoisy(true)`.
- **Odtwarzanie w tle:**
  - **Włączone:** domyślne zachowanie Media3, czyli usługa typu `mediaPlayback`, powiadomienie i sterowanie z ekranu blokady.
  - **Wyłączone:**
    - w `onStop()` aktywności pauzujemy, chyba że trwa zmiana konfiguracji albo PiP (wejście w PiP wywołuje tylko `onPause`),
    - `onTaskRemoved` wywołuje `pauseAllPlayersAndStopSelf()`,
    - bez powiadomienia.
  - **Zmiana przełącznika** działa od razu, bo obserwujemy DataStore.
  - **Manifest:** `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` i usługa z `foregroundServiceType="mediaPlayback"`. Powiadomienie MediaSession nie wymaga `POST_NOTIFICATIONS`.
- **PiP:** własna implementacja w Compose, bo biblioteka `core-pip` jest w alfie.
  - Manifest: `supportsPictureInPicture` oraz `configChanges="orientation|screenLayout|screenSize|smallestScreenSize"`, żeby aktywność się nie restartowała.
  - Automatyczne wejście: `setAutoEnterEnabled(odtwarza && ustawienie)`.
  - Płynne wejście: `sourceRectHint` z pozycji wideo.
  - Proporcje przycięte do zakresu 1:2,39–2,39:1. Wartość spoza zakresu crashuje aplikację.
  - Akcje −15 s, odtwórz/pauza i +15 s jako `RemoteAction`, obsługiwane przez niewyeksportowany `BroadcastReceiver`.
- **Schowek:** odczyt wyłącznie po dotknięciu przycisku (`LocalClipboard`), gdy aplikacja jest na pierwszym planie. To zgodne z ograniczeniami od Androida 10. Android 12+ sam pokaże systemowy komunikat o wklejeniu ze schowka.

### 3.6 Konto Google (5.6): proponowane podejście

**Dlaczego nie oficjalne API:** potwierdzone, że YouTube Data API v3 nie udostępnia proponowanych ze strony głównej. Parametr `home` w `activities.list` jest wycofany i od 2016 zwraca treści jak dla niezalogowanego. Feedu Shorts nie ma wcale. Do tego Google zabrania OAuth we wbudowanych przeglądarkach, a limit 10 000 jednostek dziennie jest wspólny dla wszystkich użytkowników projektu. Zostaje WebView, ciasteczka i InnerTube. Tak robią Metrolist, Echo Music, SimpMusic, Grayjay i PipePipe.

**Przebieg**
1. **Strona logowania.** WebView ładuje stronę logowania Google z przekierowaniem na `youtube.com/channel_switcher`, jak w Grayjay. Użytkownik sam wybiera kanał na stronie YouTube, także kanał marki.
2. **User-Agent:** domyślny z WebView, ale bez znacznika `; wv`, bo Google potrafi blokować logowanie we wbudowanych przeglądarkach.
3. **Zero JavaScriptu z naszej strony:** bez mostka JS i bez wstrzykiwania skryptów. Hasło i strona Google pozostają poza zasięgiem kodu aplikacji.
4. **Wykrycie końca logowania:** host `*.youtube.com` (poza `/channel_switcher`), a w ciasteczkach są `SAPISID` (lub `__Secure-3PAPISID`) i `LOGIN_INFO`.
5. **Zapis sesji:**
   - ciasteczka youtube.com szyfrujemy AES-256-GCM kluczem z Android Keystore, bez `EncryptedSharedPreferences`,
   - zaraz potem `CookieManager.removeAllCookies()`, `WebStorage.deleteAllData()` i `destroy()`,
   - jedyną kopią sesji zostaje zaszyfrowany plik.
6. **Konfiguracja sesji:** jedno pobranie strony youtube.com przez OkHttp. Z niej odczytujemy `VISITOR_DATA`, `DATASYNC_ID`, `SESSION_INDEX`, `DELEGATED_SESSION_ID` i `INNERTUBE_CLIENT_VERSION`.
7. **Uwierzytelnianie zapytań:** interceptor OkHttp dodaje nagłówki tylko dla hostów YouTube i Google (biała lista):
   - `Cookie`,
   - `Authorization` (SAPISIDHASH w aktualnym, trzyczęściowym formacie z yt-dlp),
   - `X-Origin`, `X-Goog-AuthUser`, `X-Goog-PageId`, `X-Goog-Visitor-Id`, `X-YouTube-Client-Name/Version`.
8. **Feedy** (POST `youtubei/v1/browse`):
   - `FEwhat_to_watch` – Główna,
   - `FEsubscriptions` – Subskrypcje,
   - `FEchannels` – lista subskrybowanych kanałów,
   - Shorts przez `reel/*` z sesją.

   Kolejne strony pobieramy tokenami kontynuacji. Parser musi znosić mieszankę formatów: `richItemRenderer`, `videoRenderer`, nowe `lockupViewModel` i `shortsLockupViewModel`.
9. **Wygaśnięcie sesji:** jeśli odpowiedź na zapytanie z sesją ma `loggedOut = true`, czyścimy sesję, wracamy do źródeł anonimowych i proponujemy ponowne logowanie. Nieudokumentowaną rotację ciasteczek (`RotateCookies`) dodamy tylko wtedy, gdy sesje okażą się krótkie.
10. **Wylogowanie:** usuwamy zaszyfrowaną sesję i klucz, czyścimy ciasteczka i dane WebView.

**Odtwarzanie przez sesję konta (pytanie ze specyfikacji):** technicznie możliwe. Pomaga przy „potwierdź, że nie jesteś botem” i przy ograniczeniu wiekowym, ale tylko dla konta zweryfikowanego wiekowo (w UE weryfikacja jest wymagana). Ograniczenia:
- klienci android i ios nie przyjmują ciasteczek,
- web wymaga PoTokena i SABR,
- wiki yt-dlp wprost ostrzega przed ryzykiem blokady konta.

Propozycja: domyślnie zawsze anonimowo, a sesja konta tylko awaryjnie i tylko za Twoją zgodą (pytanie 4).

**Ryzyka:** to łamie regulamin YouTube. Google może zablokować logowanie w WebView albo samo konto. Odpowiedzi dla zalogowanego nie były testowane, bo w researchu nie było konta testowego. Przed Etapem 12 ponownie sprawdzę stan i pokażę Ci finalną wersję.

**Zrealizowane w Etapie 12 (weryfikacja z 16.10.2026):**
- logowanie jak w Grayjay (`ServiceLogin` → obsługa logowania YouTube → wybór kanału), koniec po wyjściu z wyboru kanału przy ciasteczkach `SAPISID` i `LOGIN_INFO`; dane WebView czyszczone od razu po odczycie ciasteczek,
- WebView ma własną warstwę sprzętową, bo w warstwie nagrywanej pod efekt szkła gubił dolną część strony,
- SAPISIDHASH w formacie yt-dlp (`ts_hash_u`, osobno `SAPISID1PHASH` i `SAPISID3PHASH`), ciasteczka odświeżane z `Set-Cookie` odpowiedzi,
- feedy parsowane przeszukaniem drzewa odpowiedzi (stary `videoRenderer` i nowy `lockupViewModel`), żeby przesunięcia kontenerów nie psuły listy,
- po zalogowaniu „Subskrybuj” działa na koncie (`subscription/subscribe`), lokalne subskrypcje wracają po wylogowaniu,
- odtwarzanie przez konto: tylko przy blokadzie „nie jestem botem” albo ograniczeniu wiekowym i przy włączonym przełączniku; klient `tv_samsung` (domyślny w yt-dlp dla zalogowanych) z sesją, podpis i `n` rozszyfrowuje NewPipe, strumienie pobierane z User-Agentem tego klienta.

### 3.7 Pobieranie (5.8)

Decyzja: **user-initiated data transfer job (UIDT)**, czyli platformowy `JobScheduler` (API 34+), z własnym prostym downloaderem na OkHttp. Wideo i audio jako osobne pliki, odtwarzane razem.

**Dlaczego nie inne mechanizmy**
- **Media3 `DownloadService`:**
  - działa jako usługa typu `dataSync`, która od Androida 15 ma limit 6 h na dobę,
  - na API 31+ przy niespełnionym wymaganiu (np. „tylko Wi-Fi”) usługa czeka na pierwszym planie i przepala ten limit,
  - klucze cache powstają z wygasających adresów.
- **WorkManager 2.12:** nie obsługuje UIDT. Długie zadania są tam usługami pierwszoplanowymi, więc obowiązuje ten sam limit 6 h.
- **UIDT:**
  - nie podlega limitom zadań,
  - „tylko Wi-Fi” to systemowy warunek sieci `NOT_METERED`,
  - powiadomienie ustawiamy przez `setNotification`,
  - system sam wznawia zadanie po zatrzymaniu.

**Jak to zadziała**
- **Kolejka:** w Room, jedno zadanie przerabia ją po kolei.
- **Transfer:** zapytania `range` w kawałkach, jak w NewPipe i LibreTube, wznawiane od zapisanego offsetu. Gdy adres wygaśnie (403), robimy ponowną ekstrakcję i bierzemy ten sam `itag`.
- **Pauza:** zapisujemy offset i wołamy `jobFinished`.
- **Wznowienie:** ponowne zaplanowanie zadania. UIDT można planować tylko przy widocznej aplikacji, więc „Wznów” w powiadomieniu otwiera aplikację.
  - *Zrealizowane w Etapie 11:* powiadomienie ma „Wstrzymaj” i „Anuluj”; wstrzymany film nie ma powiadomienia (zadanie się kończy), a „Wznów” jest na ekranie Pobrane, który otwiera dotknięcie powiadomienia. Offset to po prostu długość pliku, kawałki po 2 MB, a stan w bazie sprawdzamy przed każdym kawałkiem i między porcjami danych. Zmiana „tylko przez Wi-Fi” planuje zadanie od nowa z nowym warunkiem. Usunięcie z „Cofnij” kasuje pliki dopiero po 15 s.
- **Anulowanie:** usunięcie zadania i niepełnych plików.
- **Odtwarzanie offline:** `MergingMediaSource` z dwóch lokalnych plików, w tym samym odtwarzaczu i ze wznawianiem.
- **Miejsce i rozmiar:** pliki w pamięci aplikacji, rozmiar szacowany z `contentLength` strumieni.

**Osobno czy w jednym MP4:** osobno.
- Nie trzeba żadnej obróbki po pobraniu.
- Nie potrzeba chwilowo dwa razy więcej miejsca.
- Każdy plik wznawia się niezależnie.

Eksportu do folderu telefonu nie będzie (decyzja 3), więc niczego nie łączymy. Gdyby kiedyś był potrzebny: Media3 Transformer w trybie transmux, bez ponownego kodowania (systemowy `MediaMuxer` nie obsługuje Opus w MP4).

**Uprawnienia:**
- `RUN_USER_INITIATED_JOBS`
- `ACCESS_NETWORK_STATE`
- `RECEIVE_BOOT_COMPLETED` (zadania przetrwają restart telefonu)
- `POST_NOTIFICATIONS` (pytamy przy pierwszym pobieraniu)

`JobService` jest chroniony uprawnieniem `BIND_JOB_SERVICE`.

**Ryzyko:** jeśli YouTube wymusi SABR dla wszystkich klientów, pobieranie zwykłych adresów przestanie działać. Wtedy pobieranie przejdzie na tę samą warstwę SABR co odtwarzacz.

### 3.8 Efekt szkła

- **Silnik: Backdrop 2.0.1** (Kyant, Apache-2.0).
  - API: `rememberLayerBackdrop()` i `Modifier.layerBackdrop()` na treści pod spodem, a na elemencie szklanym `Modifier.drawBackdrop(backdrop, shape, effects = { vibrancy(); blur(…); lens(…) }, highlight, shadow, innerShadow)`.
  - Rozmycie działa od API 31, refrakcja (`lens`, shadery AGSL) od API 33. Przy minSdk 35 mamy wszystko.
- **Haze 2.0.1 świadomie pomijam.** Backdrop robi też samo rozmycie, a druga biblioteka oznacza drugi mechanizm próbkowania tła i podwójny koszt nagrywania warstwy. Wrócę do Haze tylko wtedy, gdy pomiary w Etapie 2 wykażą problem.
- **Architektura:**
  - Jedna warstwa próbkowania (`layerBackdrop`) na treści, czyli na `NavDisplay`.
  - Paski, mini-player, menu boczne i arkusze leżą poza nią, bo szkło wewnątrz własnego źródła crashuje (Backdrop #100).
  - Karty w listach są półprzezroczyste, bez rozmycia (Backdrop #41: przycinanie w przewijanych listach).
  - Refrakcja tylko na dolnym pasku, mini-playerze i głównych przyciskach.
  - `lens` wymaga kształtu `CornerBasedShape`, więc używamy `RoundedCornerShape`.
  - Menu i dialogi robimy jako własne nakładki zamiast `Popup` (Backdrop #91: zła pozycja w Popup).
- **Parametry startowe** (z Echo Music):
  - nasycenie 1,5,
  - rozmycie 8 dp,
  - lens 24/24 dp,
  - zabarwienie 40%,
  - refleks 0,5 dp,
  - cień 24 dp.

  Przy rozmyciu ≥ 8 dp opłaca się nagrywać tło w zmniejszonej rozdzielczości (Echo używa 0,33×). Sprawdzę, czy Backdrop 2.0.1 ma to wbudowane.
- **`GlassSurface` ukrywa silnik.** Wymiana na Haze albo zwykłą półprzezroczystość to zmiana w jednym miejscu.

### 3.9 Dolny pasek: analiza Echo Music (`..\_ref\Echo-Music`, commit 51d6496)

**Styl Echo**
- **Kształt:**
  - pływająca pigułka (M3 Expressive `HorizontalFloatingToolbar`, `RoundedCornerShape(50%)`) o szerokości do 480 dp, slot 72 dp,
  - marginesy 16 dp po bokach, od dołu inset paska systemowego + 12 dp,
  - obrys 1 dp w kolorze `outline` (30%).

  Ekrany rysują się pod paskiem, żeby szkło miało co załamywać. Listy dostają dolny padding.
- **Szkło:**
  - Domyślnie wyłączone (to opcja w ustawieniach).
  - Silnikiem jest skopiowana i poprawiona biblioteka Kyant Backdrop 2.0.0, bo oficjalna wersja crashowała u nich z alfą Material3.
  - Przepis: nasycenie ×1,5 → rozmycie 8 dp → lens 24/24 dp z głębią i aberracją chromatyczną → zabarwienie 40%. Do tego refleks 0,5 dp (biały 50%) i cień 24 dp.
  - Próbkowana jest tylko warstwa z NavHost.
- **Wskaźnik zaznaczenia:** pigułka (`onSurface` 15%, zaokrąglenie 24 dp), która przesuwa się i zmienia szerokość na sprężynie (`NoBouncy`, `StiffnessMediumLow`). Zaznaczony element jest szerszy, bo pokazuje etykietę. **Efektu kropli nie ma.**
- **Animacje:**
  - zaznaczona ikona skaluje się do 1,12 (sprężyna bouncy), wciśnięta do 0,91,
  - ikona konturowa płynnie przechodzi w wypełnioną,
  - etykieta wysuwa się tylko przy zaznaczonym elemencie,
  - ponowne dotknięcie aktywnej zakładki przewija do góry.

  Domyślny pasek nie chowa się przy przewijaniu, tylko zależnie od ekranu. Alternatywny pasek w stylu iOS zwija się po 50 dp przewinięcia.
- **Mini-player:** szklana pigułka 64 dp (do 340 dp szerokości), 8 dp nad paskiem. Rozwijanie podąża za palcem (mini płynnie przechodzi w pełny widok), a pasek zjeżdża w dół proporcjonalnie.
- **Czego nie przenosimy:** animacji wskaźnika przez `offset(Dp)` (rekompozycja w każdej klatce) i logów wewnątrz kompozycji.
- **Licencja:** GPL-3.0 (kod pochodzi z Metrolist), zgodna z Vynox. Zgodnie ze specyfikacją i tak piszemy własny kod, a Backdrop bierzemy z oryginalnego repozytorium.

**Adaptacja dla Vynox**
1. **Pigułka:** ok. 64 dp wysokości, do ok. 320 dp szerokości, wyśrodkowana, marginesy 16 dp, od dołu inset + 12 dp. Pełne szkło z refrakcją, bo to element główny. Zamiast szarego obrysu cienka świecąca krawędź w kolorze akcentu, mocniejsza u góry.
2. **Sloty:** trzy równe – Subskrypcje | **Główna** | Shorts. Główna jest wyróżniona na stałe (większa ikona i lekka poświata akcentu), także gdy nie jest wybrana.
3. **Wskaźnik-kropla, czyli nowość względem Echo:**
   - lewa i prawa krawędź mają osobne sprężyny: prowadząca jest sztywna, ciągnięta miękka,
   - w ruchu wskaźnik wydłuża się w kierunku ruchu, a na końcu wraca do kształtu z lekkim przestrzeleniem,
   - podczas rozciągania lekko spłaszcza się w pionie,
   - rysujemy go w fazie rysowania (`drawBehind`), bez rekompozycji w każdej klatce.
4. **Ikony:** konturowa przechodzi w wypełnioną, skala 1,12 przy wyborze i 0,91 przy wciśnięciu, haptyka przy zmianie. Ponowne dotknięcie aktywnej zakładki przewija do góry.
5. **Chowanie przy przewijaniu** (tego Echo nie ma): sumujemy przewinięcie przez nested scroll z progiem ok. 50 dp, animacja na sprężynie bez odbicia. Pasek wraca przy przewijaniu w górę i przy zmianie zakładki. Na Shorts się nie chowa, bo pager generowałby fałszywe przewinięcia.
6. **Mini-player:** zadokowany 8 dp nad paskiem, w tej samej szklanej stylistyce. Gdy pasek się chowa, mini-player zjeżdża na jego miejsce.
7. **Wyłączone animacje systemowe:** sprężyny zastępujemy natychmiastową zmianą.

### 3.10 Dane lokalne

- **Room:** wersję wybierasz w pytaniu 2 (rekomendacja: Room 3.0.3). Schemat eksportowany do repozytorium (`schemas/`), wersja 1 od Etapu 1, migracje pokryte testami.
  - **Stan z Etapu 9:** wersja 3, automatyczne migracje 1→2 (historia, kolejka) i 2→3 (`favorites`, `playlists`, `playlist_items`, `subscriptions`). Room sprawdza je przy kompilacji ze schematów, a 2→3 sprawdziłem na emulatorze z istniejącymi danymi. Testy migracji (`MigrationTestHelper`) wymagają testów instrumentalnych, więc dojdą w Etapie 14.
  - Ulubione i pozycje playlist zapisują dane karty filmu (`VideoColumns` jako `@Embedded`), więc listy działają bez sieci. Usunięcie z listy ma „Cofnij”: ViewModel trzyma usunięty wiersz i wstawia go z powrotem.
- **DataStore Preferences:** wszystkie ustawienia z 5.9.
- **Sesja konta:** osobny zaszyfrowany plik, nigdy jawnie w DataStore.

### 3.11 Pozostałe ustalenia

- **Język aplikacji:**
  - platformowy `LocaleManager` (API 33+, bez AppCompat),
  - `locales_config` generowany przez AGP,
  - `configChanges="locale|layoutDirection"`, żeby język zmieniał się bez restartu aktywności i bez przerywania odtwarzania.
- **Ekran startowy:** platformowe API `SplashScreen` (od API 31). Biblioteka `core-splashscreen` jest przy minSdk 35 zbędna.
- **Ikony:** Material Symbols Rounded jako wektorowe `drawable` z fonts.google.com, w wersjach konturowej i wypełnionej. `material-icons-extended` nie jest już utrzymywane.
- **Sieć:** jeden `OkHttpClient` dla NewPipe, InnerTube, SponsorBlock, Coil i pobierania. Interceptor konta działa tylko dla domen YouTube i Google.
- **Kraj i język treści w NewPipe:** region z ustawień systemu, język z ustawień aplikacji.
- **Błędy:** wspólny typ wyniku z rodzajami:
  - brak internetu,
  - film niedostępny lub prywatny,
  - ograniczenie wiekowe,
  - „potwierdź, że nie jesteś botem” (z propozycją logowania),
  - inne.
- **SponsorBlock:** `GET https://sponsor.ajay.app/api/skipSegments/<prefiks SHA-256 ID filmu>` (Etap 10).
  - **Stan z Etapu 10:** 4 znaki prefiksu, wszystkie kategorie i `actionTypes=["skip"]`, segmenty filtrowane lokalnie po ID. Wynik zostaje w pamięci (64 filmy), a wyłączony SponsorBlock nie wysyła zapytań.
  - Automatyczne pomijanie działa w usłudze odtwarzacza (`SponsorSkipper`, sprawdzenie co 200 ms), więc także w tle. Pomijamy tylko segmenty zgłoszone dla filmu o tej samej długości (±2 s).
  - „Cofnij” wraca na początek segmentu, który do końca sesji się już nie pomija.
  - Ekran filmu rysuje segmenty na pasku w kolorach kategorii z oficjalnych klientów i pokazuje „Pomiń” dla kategorii z przyciskiem. Komunikat o pominięciu pojawia się w odtwarzaczu, a w mini-playerze jako snackbar.

---

## 4. Biblioteki i wersje

Wersje sprawdzone 14.10.2026. W Etapie 1 i przy dodawaniu każdej biblioteki sprawdzam je ponownie. Wszystkie trafią do `gradle/libs.versions.toml`.

| Biblioteka | Wersja | Po co | Etap |
|---|---|---|---|
| Kotlin Gradle Plugin + `plugin.compose` + `plugin.serialization` | 2.4.21 | Backdrop i Coil wymagają metadanych Kotlina 2.4; serialization do JSON | 1 |
| KSP | 2.3.12 | generowanie kodu Hilt i Room bez kapt | 1 |
| Compose BOM | 2026.09.00 (Compose 1.12.1, Material3 1.4.0) | spójne wersje Compose | 1 |
| `androidx.activity:activity-compose` | 1.13.0 | już w projekcie | 1 |
| `androidx.core:core-ktx` | 1.19.1 | już w projekcie | 1 |
| `androidx.lifecycle` (runtime-compose, viewmodel-compose) | 2.11.0 | `collectAsStateWithLifecycle` i ViewModel | 1 |
| Hilt (`hilt-android`, `hilt-compiler`, plugin) | 2.60.1 | DI wymagane przez specyfikację; ≥ 2.60 dla Kotlina 2.4 | 1 |
| `androidx.hilt:hilt-lifecycle-viewmodel-compose` | 1.4.0 | `hiltViewModel()` w Compose (`hilt-navigation-compose` jest wycofane) | 1 |
| `androidx.datastore:datastore-preferences` | 1.2.1 | ustawienia | 1 |
| Room 3 (`androidx.room3`: runtime, compiler, plugin) + sterownik z `androidx.sqlite` | 3.0.3 | baza lokalna; wybór sterownika i weryfikacja API w Etapie 1 (pytanie 2) | 1 |
| `kotlinx-coroutines-android` / `kotlinx-coroutines-test` | 1.11.0 | korutyny i ich testy | 1 |
| JUnit | 4.13.2 | testy jednostkowe | 1 |
| Backdrop `io.github.kyant0:backdrop` | 2.0.1 | rozmycie i refrakcja szkła | 2 |
| Kształty `io.github.kyant0:shapes` | 1.2.1 | narożniki o ciągłej krzywiźnie (zależność Backdrop używana bezpośrednio) | 2 |
| `androidx.navigation3` (runtime, ui) | 1.2.0 | nawigacja (3.2) | 3 |
| `androidx.lifecycle:lifecycle-viewmodel-navigation3` | 2.11.0 | ViewModel dla każdego wpisu back stacku | 3 |
| plugin `kotlin.plugin.serialization` (+ `-core` z `-json`) | 2.4.21 | serializowalne klucze nawigacji (stos przetrwa śmierć procesu) | 3 |
| OkHttp | 5.5.0 | jeden klient HTTP dla wszystkiego | 4 |
| `kotlinx-serialization-json` | 1.11.0 | JSON z InnerTube (Shorts, konto, komentarze) i SponsorBlock | 8 |
| NewPipe Extractor (JitPack) | v0.26.5 | dane z YouTube bez konta | 4 |
| nanojson (JitPack, `compileOnly`) | wersja z NewPipe | typy JSON do `YoutubeDescriptionHelper` (tekst komentarzy z linkami jako HTML); w działającej aplikacji jest kopia wnoszona przez NewPipe | 16 |
| Media3 (`exoplayer`, `exoplayer-dash`, `exoplayer-hls`, `session`, `ui-compose`) | 1.11.1 | odtwarzacz, sesja multimedialna, wideo w Compose | 5 |
| Media3 `cast` (z Google Cast SDK `play-services-cast-framework` 22.3.1 i MediaRouter) | 1.11.1 | Chromecast: `CastPlayer` przenoszący odtwarzanie, przycisk Cast w Compose; jedyny uzgodniony wyjątek od zakazu Play Services | 17 |
| Coil 3 (`coil-compose`, `coil-network-okhttp`) | 3.6.3 | miniatury i avatary na wspólnym OkHttp | 7 |
| *warunkowo:* `androidx.webkit` | 1.17.1 | tylko jeśli WebView (logowanie, PoToken) będzie wymagał funkcji spoza platformy | 5b / 12 |

**Czego nie dodajemy:**
- **Haze:** Backdrop wystarcza (3.8).
- **WorkManager:** nie obsługuje UIDT.
- **Navigation Compose:** wybraliśmy Navigation 3.
- **`core-splashscreen`:** wystarcza API platformy.
- **`material-icons-extended`:** nieutrzymywane.
- **`desugar_jdk_libs`:** zbędne przy minSdk 35.
- **`security-crypto`:** wycofane, używamy Keystore bezpośrednio.
- **`media3-ui-compose-material3`:** mamy własne kontrolki.
- **Firebase, Play Services, analityka:** zakazane w specyfikacji.
- **Testowe zależności instrumentacyjne z szablonu** (espresso, `androidx.test.ext:junit`, `ui-test-junit4`) oraz przykładowe testy: usuwam w Etapie 1, bo specyfikacja przewiduje testy JUnit i coroutines-test.

---

## 5. Ryzyka

| # | Ryzyko | Wpływ | Szansa | Co robimy |
|---|---|---|---|---|
| 1 | Anonimowe strumienie: 403 po ok. 60 s, przejście YouTube na SABR, transmisje na żywo przerywane w v0.26.5 | wysoki | wysoka | `StreamResolver`, ponowna ekstrakcja przy 403, test w Etapie 4, warunkowy Etap 5b (SABR + PoToken) |
| 2 | YouTube zmienia formaty odpowiedzi (np. `lockupViewModel`) i psuje parsowanie | średni | stała | NewPipe aktualizuje społeczność; własny parser InnerTube toleruje braki i ma testy na zapisanych odpowiedziach |
| 3 | Logowanie w WebView: blokada logowania przez Google, ryzyko blokady konta, wygasanie ciasteczek, nieprzetestowane odpowiedzi dla zalogowanego | wysoki dla funkcji konta | średnia | konto opcjonalne, wykrywanie wylogowania, ostrzeżenie na ekranie logowania, aplikacja działa w pełni bez konta |
| 4 | Bez konta nie ma prawdziwych „proponowanych”; kioski z YouTube Charts nie działają w każdym kraju | średni | pewna | mieszanka: podobne do oglądanych + kioski + subskrypcje; niedostępne chipsy ukrywamy |
| 5 | Backdrop: jeden autor, znane błędy (#100, #41, #91), wydajność | średni | średnia | Backdrop używany tylko w `GlassSurface`, karty bez rozmycia, pomiar w Etapie 2; plan B to Haze lub sama półprzezroczystość |
| 6 | Pobieranie: UIDT tylko przy widocznej aplikacji, różnice między producentami, SABR może zablokować zwykłe adresy | średni | średnia | „Wznów” otwiera aplikację, kawałki `range`, ponowna ekstrakcja; w razie potrzeby pobieranie przez SABR |
| 7 | Nowy toolchain: Kotlin 2.4 + wbudowany Kotlin w AGP 9 + KSP + Hilt + Room (znany błąd KSP #3053 z `@Parcelize` w encjach Room) | niski | średnia | weryfikacja buildem w Etapie 1, bez `@Parcelize` w encjach, awaryjnie AGP 9.3.3 |
| 8 | targetSdk 37: utwardzenie dźwięku w tle, orientacja na dużych ekranach | niski | niska | Media3 to obsługuje; test przez `set-enable-hardening throw` |
| 9 | Prawo: regulamin YouTube (blokowanie reklam, automatyczny dostęp) i obowiązki GPL-3.0 | — | pewna | dystrybucja tylko poza Google Play, kod na GPL-3.0, bez nazwy i logo YouTube w brandingu |

---

## 6. Proponowane zmiany w planie etapów

- **Etap 1:**
  - naprawa buildu (compileSdk/targetSdk 37),
  - Kotlin 2.4.21 przez `buildscript`, Java 17,
  - usunięcie przykładowych testów z szablonu.
- **Etap 4:**
  - repozytorium JitPack (razem z NewPipe Extractor),
  - test trwałości strumienia (70 s) na ekranie debug,
  - reguły R8 dla NewPipe.
- **Etap 5b (warunkowy, tylko jeśli test z Etapu 4 wykaże problem):** SABR + PoToken.
- **Etap 8:** anonimowy klient InnerTube dla Shorts (zrobione jako `InnerTubeShortsSource` w `data/youtube`, bo korzysta z downloadera i wersji klienta NewPipe; `data/innertube` powstanie przy koncie).
- **Etap 11:** jakości pobierania według etykiet YouTube („1080p”), a nie krótszego boku: przy nietypowych proporcjach krótszy bok daje obce wartości (np. 1280p zamiast 1440p). Menu jakości w odtwarzaczu wciąż liczy krótszy bok, do ujednolicenia w Etapie 14.
- **Etap 12:** przed implementacją ponowna weryfikacja podejścia (3.6), bo YouTube szybko zmienia API.
- **Etap 14:** włączenie R8 (`optimization { enable = true }`) i sprawdzenie reguł.
  - *Zrealizowane:* reguły z `keepRules/rules.keep` (NewPipe, Rhino) wystarczyły bez zmian (brak `missing_rules.txt`), APK 7,3 MB. Podpis z `keystore.properties` (poza repo), test migracji `room3-testing` na urządzeniu. Ikona zmieniona na wariant „Polerowane szkło” (jedno „V” jako gruby obrys z obwódką i refleksem), bo pierwsza wersja się nie podobała.

### Etap 15: kopia zapasowa (zrealizowane)
- Format: jeden JSON (`VynoxBackup`) z encjami Room i `AppSettings` oznaczonymi `@Serializable`; `ignoreUnknownKeys` i wartości domyślne, więc kopie działają między wersjami. Bez sesji konta (klucz zostaje w Keystore urządzenia) i bez pobranych plików.
- Zapis i odczyt przez Storage Access Framework (`CreateDocument`/`OpenDocument`), bez uprawnień do pamięci.
- Import łączy dane: historia (nowszy wpis wygrywa), playlisty rozpoznawane po nazwie i dacie utworzenia, subskrypcje bez nadpisywania istniejących, ustawienia z kopii.
- Rozpoznawanie pliku: kopia Vynox (`"app": "Vynox"`), NewPipe (`subscriptions[]` z `service_id = 0`), Google Takeout (CSV, szukamy identyfikatora „UC…” w każdym wierszu, bo nagłówek bywa przetłumaczony).
- Avatary zaimportowanych kanałów: `ChannelSource.channel()` po 3 naraz w tle.

### Etap 17: Chromecast (zrealizowane)
- `CastPlayer` z Media3 1.11 (`setLocalPlayer`): sesja ma jeden odtwarzacz, który sam przenosi kolejkę i pozycję na urządzenie Cast i z powrotem; odbiornik domyślny Media3 (CAF, Shaka).
- Odbiornik nie pobierze strumieni YouTube sam: googlevideo nie wysyła nagłówków CORS i wymaga zapytań jak z aplikacji YouTube (POST, `range`, `rn`, User-Agent). Dlatego `CastProxy`: serwer HTTP w telefonie (tylko w trakcie sesji, adres Wi-Fi, losowy token, wyłącznie hosty `googlevideo.com`), manifest DASH z adresami przez pośrednika, HLS transmisji z przepisanymi listami, fragmenty przez to samo `YouTubeDataSource` co lokalne odtwarzanie (odświeżanie po 403), typ fragmentów HLS rozpoznawany po pierwszych bajtach (TS / AAC z ID3). Tak samo robi Grayjay.
- Powrót z TV: adresy pośrednika poza sesją nie działają, więc `CastTransfer` ładuje bieżący film z kolejki od nowa w tym samym miejscu (`PlaybackQueue.reload`).
- W trakcie Cast: powiadomienie zostaje mimo wyłączonego odtwarzania w tle (usługa na pierwszym planie trzyma pośrednika), `WAKE_LOCK` na czas sesji (bez niego procesor przy wygaszonym ekranie zatrzymałby wysyłanie), brak automatycznego PiP i pauzy po wyjściu z aplikacji.
- Weryfikacja bez urządzenia Cast: Shaka Player w Chrome odtwarzał przez pośrednika z emulatora film 1080p (z przewijaniem) i transmisję HLS; ekran debug ma kartę „Pośrednik Cast” z adresem manifestu.
- Okno wyboru urządzenia na Androidzie ≤ 16 to dialog Media3 (nadpisany ciemny styl `AppThemeDialog`); od Androida 17 przy targetSdk 37 systemowy przełącznik wyjścia.

### Etap 16: komentarze (zrealizowane)
- Źródło: własny parser InnerTube (`InnerTubeCommentsSource`, klient WEB jak w NewPipe) zamiast `CommentsInfo` z NewPipe, za zgodą użytkownika: NewPipe v0.26.5 nie widzi avatarów autorów (YouTube przeniósł je do `author.avatarThumbnailUrl`). Komentarze są encjami w `frameworkUpdates`, a wątki tylko wskazują na nie kluczami (`commentKey`, `toolbarStateKey`).
- Tekst z linkami i znacznikami czasu: `YoutubeDescriptionHelper.attributedDescriptionToHtml` z NewPipe (stąd nanojson jako `compileOnly`).
- Sortowanie „Najnowsze”: token z menu sortowania w nagłówku pierwszej strony; wyłączone komentarze rozpoznajemy po braku sekcji `comments-section` w odpowiedzi `next` na film.

### Etap 18: powiadomienia o nowych filmach (zrealizowane)
- Dzwonek per kanał w osobnej tabeli `channel_notifications` (nie kolumna w `subscriptions`), bo subskrypcje po zalogowaniu żyją na koncie, a nie w bazie. Rezygnacja z subskrypcji w aplikacji wyłącza dzwonek; włączony dzwonek widać także bez subskrypcji, żeby dało się go wyłączyć.
- Sprawdzanie: okresowe zadanie w platformowym `JobScheduler` (`setPeriodic`, wymagana sieć, `setPersisted`), bez WorkManagera. Zadanie istnieje tylko, gdy jest choć jeden dzwonek; zmiana częstotliwości planuje je od nowa.
- Źródło: RSS kanałów przez `SubscriptionFeedSource` (także po zalogowaniu; feed konta podaje tylko przybliżone daty). Nowy = data filmu późniejsza niż najnowszy znany film kanału (`last_video_at`), a nie chwila sprawdzenia, bo RSS pokazuje film z opóźnieniem. Nowy dzwonek i przywrócona kopia liczą od teraz.
- Powiadomienie: jedno na film (tag = ID filmu), miniatura `hq720` (16:9) przez Coil, najwyżej 8 na sprawdzenie, Shorts pomijane; bez zgody na powiadomienia daty i tak się przesuwają.

---

## 7. Pytania do Ciebie

**Blokujące (odpowiedz przed Etapem 4, reszta planu od nich nie zależy):**

1. **Strategia odtwarzania (3.4):**
   - **A (rekomenduję):** Etapy 4–5 na strumieniach z NewPipe Extractor z automatyczną ponowną ekstrakcją przy 403. W Etapie 4 zmierzymy problem na Twoim telefonie i dopiero wtedy ewentualnie dołożymy Etap 5b (SABR + PoToken, port z LibreTube/PipePipe). Najtańszy start, a o dużej pracy decydujemy na podstawie pomiaru, nie przypuszczeń.
   - **B:** od razu SABR + PoToken w Etapie 5. Najtrwalsze, ale Etap 5 urośnie o kilka tygodni, a kod trzeba będzie utrzymywać razem ze zmianami YouTube.
   - **C:** własny resolver na kliencie TV (`tv_samsung`) z rozwiązywaniem podpisów JS w WebView. Dziś działa bez PoTokena, ale yt-dlp włączył go 4 dni temu i może zniknąć w każdej chwili.
2. **Room (Etap 1):**
   - **Room 3.0.3 (rekomenduję):** najnowsza stabilna, tylko KSP i korutyny, czyli tak jak i tak pracujemy, zgodny z Kotlinem 2.4. Wady: nowy pakiet `androidx.room3`, wymagany sterownik SQLite i mniej przykładów w sieci.
   - **Room 2.8.5:** dojrzały i dobrze opisany, ale jego procesor może nie czytać metadanych Kotlina 2.4. To niepotwierdzone, sprawdziłbym buildem.

**Na później (nie blokują):**

3. Etap 11: eksport pobranych filmów do folderu „Pobrane” w telefonie? Wtedy łączymy wideo i audio w jeden MP4.
4. Etap 12: odtwarzanie przez sesję konta jako tryb awaryjny (ryzyko blokady konta). Proponuję przełącznik domyślnie wyłączony.
5. Etap 12: czy „Subskrybuj” po zalogowaniu ma działać na koncie YouTube, czy tylko lokalnie?

**Decyzje (2026-10-14):**
1. **A:** NewPipe Extractor z ponowną ekstrakcją przy 403, test trwałości w Etapie 4, Etap 5b tylko w razie potrzeby.
2. **Room 3.0.3.**
3. **Bez eksportu do folderu telefonu.** Pobrane filmy żyją tylko w aplikacji (osobny ekran „Pobrane”), wideo i audio w osobnych plikach, bez łączenia w MP4.
4. **Odtwarzanie przez sesję konta:** przełącznik w ustawieniach konta, domyślnie wyłączony.
5. **„Subskrybuj” po zalogowaniu** działa na koncie YouTube i jednocześnie na lokalnej liście.
6. **Język aplikacji** jest przechowywany w systemowym `LocaleManager`, a nie w DataStore. To świadome odstępstwo od reguły z 5.9, zaakceptowane w Etapie 1: system jest jedynym źródłem prawdy, a język można zmienić także w ustawieniach Androida.

---

## 8. Źródła (wybór)

- NewPipe Extractor: [releases](https://github.com/TeamNewPipe/NewPipeExtractor/releases), [PoTokenProvider (v0.26.5)](https://github.com/TeamNewPipe/NewPipeExtractor/blob/v0.26.5/extractor/src/main/java/org/schabi/newpipe/extractor/services/youtube/PoTokenProvider.java), [YoutubeService – kioski](https://github.com/TeamNewPipe/NewPipeExtractor/blob/v0.26.5/extractor/src/main/java/org/schabi/newpipe/extractor/services/youtube/YoutubeService.java), [reguły R8 NewPipe](https://github.com/TeamNewPipe/NewPipe/blob/dev/app/proguard-rules.pro), [NewPipe#13824](https://github.com/TeamNewPipe/NewPipe/issues/13824), [NewPipeExtractor#858 (przebudowa API strumieni)](https://github.com/TeamNewPipe/NewPipeExtractor/issues/858)
- yt-dlp: [PO Token Guide](https://github.com/yt-dlp/yt-dlp/wiki/PO-Token-Guide), [Extractors (ciasteczka, ryzyko blokady)](https://github.com/yt-dlp/yt-dlp/wiki/Extractors#exporting-youtube-cookies), [klienci w `_base.py`](https://github.com/yt-dlp/yt-dlp/blob/2026.08.19/yt_dlp/extractor/youtube/_base.py)
- SABR: [LibreTube – player](https://github.com/libre-tube/LibreTube/tree/master/app/src/main/java/com/github/libretube/player), [PipePipeClient PR #86 (EVENT_ID)](https://github.com/InfinityLoop1308/PipePipeClient/pull/86), [LuanRT/googlevideo](https://github.com/LuanRT/googlevideo)
- Konto i InnerTube: [activities.list](https://developers.google.com/youtube/v3/docs/activities/list), [polityka OAuth (wbudowane przeglądarki)](https://developers.google.com/identity/protocols/oauth2/policies), [YouTube.js Actions](https://github.com/LuanRT/YouTube.js/blob/bad89d2657e88f907011655f199fba9fb615c339/src/core/Actions.ts), [Grayjay – konfiguracja logowania](https://github.com/futo-org/grayjay-plugin-youtube/blob/447cf876d50909546a3f77fbb2b908df26bdc1ea/YoutubeConfig.json), [Metrolist LoginScreen](https://github.com/MetrolistGroup/Metrolist/blob/76fa5a78b5110674442884b6f21c0cef51cdb782/app/src/main/kotlin/com/metrolist/music/ui/screens/LoginScreen.kt)
- Android: [UIDT](https://developer.android.com/develop/background-work/background-tasks/uidt), [limity usług pierwszoplanowych](https://developer.android.com/develop/background-work/services/fgs/timeout), [Media3 – odtwarzanie w tle](https://developer.android.com/media/media3/session/background-playback), [PiP w Compose](https://developer.android.com/develop/ui/compose/system/pip-setup), [zmiany w Androidzie 17](https://developer.android.com/about/versions/17/behavior-changes-17), [dźwięk w tle w Androidzie 17](https://developer.android.com/about/versions/17/changes/bg-audio)
- Build i biblioteki: [AGP 9.0 – nowszy Kotlin](https://developer.android.com/build/releases/agp-9-0-0-release-notes), [wbudowany Kotlin](https://developer.android.com/build/migrate-to-built-in-kotlin), [Navigation 3](https://developer.android.com/jetpack/androidx/releases/navigation3), [przepis „multiple back stacks”](https://developer.android.com/guide/navigation/navigation-3/recipes/multiple-backstacks), [Media3](https://developer.android.com/jetpack/androidx/releases/media3), [Room 3](https://developer.android.com/jetpack/androidx/releases/room3), [Backdrop](https://github.com/Kyant0/AndroidLiquidGlass), [Haze](https://github.com/chrisbanes/haze)
- Echo Music: kod w `..\_ref\Echo-Music`, głównie `app/src/main/kotlin/com/music/echo/ui/component/FloatingNavigationToolbar.kt`, `GlassEffect.kt` i `ui/player/MiniPlayer.kt`

---

## 9. Napisy (rozpoznanie 2026-12-05, plan Etapów 25–27)

Stan: **plan zaakceptowany 2026-12-05**, na wszystkie pytania z 9.9 odpowiedź A. Etapy 25 (0.25.0), 26 (0.26.0) i 27 (0.27.0) zrobione; co wyszło inaczej niż w planie, opisują 9.11–9.13.

Skąd wiem: **[na żywo]** = zapytania do YouTube z 2026-12-05 (bez konta, jedno IP; próbki w `..\_ref\subs-probe`), **[źródła]** = kod biblioteki w wersji, której używa Vynox, **[kod]** = Vynox 0.24.0, **[niesprawdzone]** = wniosek bez próby.

### 9.1 Jak napisy działają dziś [kod]

| Obszar | Dziś | Skutek |
|---|---|---|
| Źródło | NewPipe `StreamInfo.getSubtitles()` podaje adresy `youtube.com/api/timedtext` w TTML; `NewPipeMapper` robi z nich `SubtitleTrack`, automatyczne rozpoznaje po `vssId` „a.” | nazwa ścieżki to sama nazwa języka; nie ma listy języków tłumaczenia |
| Droga do odtwarzacza | `MediaItem.SubtitleConfiguration` (TTML, VTT) obok manifestu DASH w `data:` (`StreamMediaItems`); Media3 pobiera ścieżkę dopiero po jej wybraniu | po starcie filmu nie da się dołożyć ani podmienić ścieżki bez przeładowania |
| Wybór | `TrackSelectionParameters` (`TrackOptions.kt`); ustawienia „Napisy domyślnie” i język (10 pozycji) stosuje `PlaybackService` | ręczne przed automatycznymi tylko dzięki kolejności ścieżek; brak związku z dubbingiem |
| Rysowanie | `PlayerState.cues` (z `onCues`) → `Subtitles()` w `VideoPlayer.kt`: sam tekst, białe litery na czarnym tle 65%, dwa stałe rozmiary, odstęp od dołu 12 albo 72 dp | pozycja i style autora przepadają; ten sam rozmiar w PiP i mini-playerze; jedyna ochrona przed kolizją to odsunięcie od kontrolek |
| Napisy automatyczne | TTML: każda linia raz, ale 80 z 81 kwestii w próbce nachodzi na następną [na żywo]; bez czasu słów | dwie „przewijane” linie, tekst skacze |
| Błędy | Media3 po błędzie ładowania tekstu po cichu wyłącza ścieżkę, bez `onPlayerError` [źródła]; adres napisów wygasa po ok. 7 h [na żywo], a `StreamUrls` odświeża tylko wideo i audio | napisy znikają bez komunikatu i bez „Spróbuj ponownie” |
| Pobrane | nic: `offline()` nie dodaje napisów, nie ma plików ani kolumn w bazie | offline bez napisów |
| Shorts | osobny `ShortsPlayer`, bez przycisku i bez rysowania | bez napisów |
| Cast | `CastMediaItems`: ścieżki jako WebVTT przez `CastProxy` (podmiana `fmt=vtt`), jedna na język, wybór w `CastSubtitleSelector`; bez `TextTrackStyle` | surowy VTT automatycznych ma każdą linię trzy razy i kwestie po 10 ms [na żywo]; pobrane filmy na telewizorze bez napisów |
| Odtwarzanie przez konto | `AccountPlaybackResolver` zwraca pustą listę napisów | brak napisów w trybie awaryjnym |
| Transmisje | NewPipe nie zwraca żadnych ścieżek [na żywo, 6 transmisji] | przycisk napisów zwykle się nie pokazuje |

### 9.2 Formaty i parametry adresu

- NewPipe Extractor v0.26.5 zna VTT, TTML, `TRANSCRIPT1–3` (srv1–srv3) i SRT; json3 nie ma. Adres buduje przez podmianę `fmt`. `tlang` nigdy nie dodaje, a lista języków tłumaczenia jest w kodzie jako nieużyte TODO [źródła].
- `fmt`, `lang` i `kind` nie są objęte podpisem adresu, więc Vynox może sam ustawić `fmt=json3` (dziś tak samo podmienia na `vtt` dla Cast). Każdy format zwraca 200 [na żywo]:

| Format | Czas słów (automatyczne) | Pozycja | Powtórzenia w automatycznych | Rozmiar: automatyczne / ręczne |
|---|---|---|---|---|
| json3 | tak (`tOffsetMs`) | pełny model okien (`wpWinPositions`, `wsWinStyles`, `pens`) | nie (nowa linia to osobne zdarzenie) | 379 kB / 59 kB |
| srv3 | tak | to samo w XML | nie | 137 kB / 30 kB |
| VTT | tak (znaczniki w tekście) | tylko `align`, `size`, `position` | tak, każda linia 3 razy | 175 kB / 31 kB |
| TTML (dziś) | nie | `origin`, `extent`, `textAlign` | nie, ale kwestie się nakładają | 53 kB / 45 kB |
| srv1, SRT | nie | nie | nie | 41 kB / 36 kB |

- **`tlang` [na żywo]** (drugi pomiar i jego skutki: 9.12)**:** 21 z 22 prób skończyło się błędem 429 (strona „Sorry…” Google): adresy klientów Android, iOS i visionOS, każdy format, także z przerwami i w nowych sesjach. Raz przyszło poprawne tłumaczenie na polski. Zwykłe pobrania w tym samym czasie działały. To znany, otwarty problem (yt-dlp #13831, od lipca 2025); według zgłoszenia token PO nie pomaga. Z sesją konta [niesprawdzone].

### 9.3 Token PO i nagłówki

- Adresy napisów z klientów mobilnych (Android i visionOS, z nich korzysta NewPipe v0.26.5) nie mają `exp=xpe` ani `pot` i pobierają się w całości bez dodatkowych nagłówków, także z User-Agentem Media3 [na żywo].
- Klient web: adresy mają `exp=xpe`; bez tokenu odpowiedź to 200 z pustą treścią [na żywo]. yt-dlp dokleja wtedy `pot`, `potc=1` i `c=<klient>`; token jest związany z identyfikatorem filmu.
- NewPipe nie ma drogi z tokenem dla napisów (zgłoszenie #1366 otwarte, bez odpowiedzi). Gdy klient Android nie zwróci ścieżek, sięga po visionOS [źródła].
- Wniosek: dziś nic nie trzeba dodawać. Zabezpieczenia: decyzja N7 i ryzyko 1 w 9.7.

### 9.4 Media3 1.11.1 [źródła]

- Tekst wychodzi przez `Player.Listener.onCues(CueGroup)` i `Player.getCurrentCues()`. `Cue` niesie tekst ze spanami, pozycję (`line`, `position`, kotwice), rozmiar i kolor okna. Kwestia nie ma czasu końca: kończy ją następne `onCues`. Usługa i interfejs są w jednym procesie, więc `MediaController` dostaje te same obiekty.
- `media3-ui-compose` nie ma żadnego składnika napisów. `SubtitleView` jest w `media3-ui`, którego projekt nie używa.
- Parsowanie w trakcie ekstrakcji jest domyślne, a własny format podpina się przez `DefaultMediaSourceFactory.setSubtitleParserFactory`. Wbudowane parsery: WebVTT, TTML, SubRip, SSA i kilka bitmapowych. json3 i srv3 nie ma.
- Ścieżki nie da się dołożyć ani podmienić w trakcie odtwarzania: `replaceMediaItem` ze zmienionymi samymi napisami jest ignorowane, a każda inna droga ładuje film od nowa.
- Błąd ładowania tekstu nie zatrzymuje filmu, ale też nikogo o nim nie informuje.
- `RemoteCastPlayer.getCurrentCues()` zawsze zwraca pustą listę.

### 9.5 Cast i ustawienia systemowe [źródła, dokumentacja]

- Media3 nie wysyła stylu napisów. Da się go ustawić przez `RemoteMediaClient.setTextTrackStyle` albo w `MediaInfo`. `TextTrackStyle` ma skalę czcionki, kolory tekstu, tła i okna, krawędź (brak, obrys, cień, uniesiona, wklęsła) oraz rodzinę i styl czcionki.
- Dokumentacja Cast mówi, że odbiornik domyślny i stylizowany stosują styl ustawiony przez API, ale nie gwarantuje poszczególnych pól ani tego, że działa to dla WebVTT. Shaka Player w Chrome (nasz odbiornik testowy) nie jest odbiornikiem Cast, więc bez prawdziwego urządzenia tego nie sprawdzimy.
- `CaptioningManager` daje `getUserStyle()` (kolory, krawędź, czcionka), `getFontScale()` i `isEnabled()`.

### 9.6 Decyzje

**N1. Format: json3 dla każdej ścieżki filmu, ręcznej i automatycznej.** Tylko json3 i srv3 mają naraz czas słów, model pozycji i brak powtórzeń. json3 czyta kotlinx.serialization, które już mamy, i to tego formatu używa odtwarzacz YouTube w przeglądarce. TTML traci czas słów, bez którego nie da się dzielić kwestii przy pauzie ani zrobić trybu „Słowo po słowie”; VTT wymaga odkręcania powtórzeń.

**N2. Własny parser i własny model kwestii; napisy filmów idą poza Media3.** Wbudowane parsery tracą dane (nie ma parsera json3, a TTML i VTT nie niosą tego, co potrzebne), a sama droga Media3 nie spełnia wymagań:
- ścieżki nie da się dołożyć w trakcie filmu (tłumaczenie wybrane później, ponowienie po błędzie, odświeżony adres) bez przeładowania, a wymaganie brzmi „nigdy nie przeładowuje”,
- błędy są ciche, więc nie ma z czego zrobić „Spróbuj ponownie”,
- transkrypcja, zapis offline i WebVTT dla telewizora potrzebują całej listy kwestii, a Media3 podaje tylko bieżące,
- Shorts mają osobny odtwarzacz, a przy Cast lista kwestii jest pusta; własna lista działa wszędzie tak samo.

Skutek: `SubtitleConfiguration` znika z elementów filmów. Media3 zostaje tylko dla transmisji (N15).

**N3. Jeden `SubtitleController`** (singleton w procesie aplikacji): ścieżki bieżącego filmu, wybór, stan (wyłączone, wczytywanie, kwestie, błąd) i pamięć podręczna kilku ostatnich ścieżek (film + język + rodzaj). Pobiera przez OkHttp dopiero po włączeniu napisów, parsuje i czyści na `Dispatchers.Default`. Z niego korzystają ekran filmu, PiP, Cast, Shorts, transkrypcja i pobieranie.

**N4. Synchronizacja z filmem.** Bieżącą kwestię wyznacza pozycja odtwarzacza. Kontroler nie odpytuje co klatkę: czeka do najbliższej granicy kwestii (z uwzględnieniem prędkości) i przelicza przy przewinięciu, pauzie i zmianie prędkości. Stan zmienia się tylko przy zmianie kwestii, więc rekompozycja też.

**N5. Czyszczenie napisów automatycznych.** Z json3 biorę słowa z czasami (pomijam definicję okna i zdarzenia nowej linii) i składam kwestie: maks. 2 linie po ok. 42 znaki, 1–7 s, cięcie przy pauzie między słowami i po znaku końca zdania; gdy YouTube nie postawił interpunkcji, decydują pauza i długość. „Słowo po słowie” używa tego samego układu kwestii, a słowa odsłaniają się w swoim czasie, więc tekst nie przeskakuje między liniami. Progi dobieram na próbkach w testach.

**N6. Tekst.**
- Linie łamie Vynox w dwóch krokach. Logicznie: do 42 znaków, 2 linie o zbliżonej długości, „w, z, i, a, o, u” przyklejone do następnego wyrazu, podział raczej po interpunkcji, zachowany podział przed myślnikiem dialogowym. Przy rysowaniu: kontrola szerokości, a przy bardzo dużym rozmiarze trzecia linia zamiast wyjścia poza obraz.
- Pisma bez spacji (CJK) łamane po znakach, szerokie znaki liczone podwójnie. Czcionki zapasowe daje system (Manrope nie ma CJK ani arabskiego), kierunek tekstu z treści.
- „Ukrywaj opisy dźwięków” usuwa fragmenty w całości w nawiasach kwadratowych lub okrągłych oraz linie z samych nut.

**N7. Odporność.** Każdy błąd (sieć, 403, 404, 429, pusta treść przy 200, czyli objaw wymogu tokenu) kończy się stanem „błąd” w kontrolerze i komunikatem z „Spróbuj ponownie”; odtwarzacza nikt nie dotyka. Przy 403 i 404 kontroler raz odświeża adresy tą samą drogą co `StreamUrls` (`VideoRepository.invalidate` i ponowna ekstrakcja) i ponawia.

**N8. Wybór ścieżki** to czysta funkcja testowana tabelą przypadków: ręczne w preferowanym języku → automatyczne → tłumaczenie (gdy włączone) → nic, z krótkim komunikatem „Brak napisów: polski”. Język pasuje po głównym kodzie (`pl` do `pl-PL`), dokładny region ma pierwszeństwo.

**Dubbing:** decyduje ścieżka audio, która faktycznie gra. Jeśli jest dubbingiem (`AudioTrackKind.DUBBED`, także automatycznym) w preferowanym języku napisów, napisy nie włączają się same; ręczne włączenie działa zawsze. Po zmianie ścieżki audio reguła liczy się od nowa, o ile w tym filmie nikt nie wybrał napisów ręcznie. Powód: napisy w tym języku są wtedy tłumaczeniem oryginału i nie zgadzają się z tym, co mówi lektor. Oryginalny dźwięk po polsku napisów nie blokuje, więc polski film z napisami PL włącza je sam.

**N9. Renderer: własny w Compose, bez `SubtitleView`.** `SubtitleView` wymagałby dołączenia `media3-ui` i `AndroidView`, a nie umie skali per tryb, sprężyny nad kontrolki, naszego łamania ani Manrope. Rysuje zwykły `Text` z obrysem i cieniem, bez szkła.
- **Rozmiar** = ułamek wysokości prostokąta obrazu × suwak. Trzy stałe do dostrojenia na telefonie: pełny ekran ok. 5%, tryb pionowy ok. 7,5%, PiP ok. 9% z mniejszym marginesem. Przy pionowym wideo liczone od szerokości. W mini-playerze nie rysujemy.
- **Pole napisów** = część wspólna obrazu i bezpiecznego obszaru (wycięcie aparatu, paski systemowe) minus margines.
- **Kolizje:** nakładki zgłaszają zajęte pasy (kontrolki z paskiem postępu, „Pomiń” i komunikat SponsorBlock, wskaźnik 2x u góry, komunikaty), a napisy przesuwają się sprężyną poza zajęty pas; bez animacji, gdy system je wyłączył. Paski jasności i głośności oraz fala ±15 s są przy bokach, a napisy mają szerokość do ok. 80% obrazu, więc się nie stykają.
- **Pozycja i style autora** z json3 (punkt zaczepienia okna, wyrównanie, pogrubienie, kursywa, kolor) są respektowane dla ścieżek ręcznych i przycinane do pola napisów; „Zawsze mój styl i pozycja” je wyłącza. Automatyczne są zawsze na dole, w stylu użytkownika.
- **Obrót i PiP:** stan trzyma kontroler, a nie composable, więc kwestia nie znika ani nie skacze.
- **HDR:** napisy są warstwą interfejsu, więc nie powinny dostać jasności HDR [niesprawdzone, emulator nie ma ekranu HDR]. Zabezpieczenie: przy obrazie HDR biel tekstu przygaszona do ok. 85%. Do oceny na Twoim telefonie.
- **TalkBack:** tekst napisów jest poza drzewem dostępności.

**N10. Przycisk CC i menu:** układ w pytaniu 3. Menu to szklany arkusz z grupami; brak ścieżek daje komunikat zamiast pustej listy.

**N11. Ustawienia.**
- Nowe pola w `AppSettings` są prostymi wartościami, więc kopia zapasowa bierze je bez zmiany formatu: rozmiar 50–200%, czcionka, kolor i krycie tekstu (50–100%), krawędź, krycie tła (0 = brak), pozycja w pionie, „Zawsze mój styl i pozycja”, tryb napisów automatycznych, „Ukrywaj opisy dźwięków”, „Tłumacz automatycznie”.
- Czcionki: Manrope (domyślna), systemowa, szeryfowa, o stałej szerokości. Trzy ostatnie pochodzą z systemu, bez nowych plików.
- Presety to gotowe zestawy wartości (Klasyczne, Duże, Z tłem, Wysoki kontrast); test jednostkowy pilnuje kontrastu 4.5:1.
- „Użyj ustawień systemowych” to przycisk, który jednorazowo wczytuje styl z `CaptioningManager` do suwaków. Potem można je dalej zmieniać.
- „Napisy domyślnie” i język przechodzą z sekcji „Odtwarzanie” do nowej sekcji „Napisy”.
- Podgląd: dwie rysowane klatki, jasna i ciemna, bez sieci.

**N12. Tłumaczenie:** decyzja w pytaniu 4. Technicznie to ta sama ścieżka z dopisanym `tlang`; lista języków stała (kody YouTube), nazwy z systemu.

**N13. Offline.** Obok filmu zapisuję surowy json3 (kilkadziesiąt do kilkuset kB na ścieżkę), a czyszczenie robi ten sam kod przy wczytaniu. To odstępstwo od „już oczyszczone” tylko w zapisie: na ekranie efekt jest ten sam, za to ustawienia (tryb automatycznych, opisy dźwięków) działają też offline, a poprawki czyszczenia obejmą starsze pobrania. Schemat bazy: pytanie 5. Starsze pobrania: pytanie 6.

**N14. Cast.** `CastProxy` podaje WebVTT wygenerowany z oczyszczonych kwestii (nasze łamanie linii, pozycja w ustawieniach kwestii VTT), także z plików pobranego filmu. Ścieżki są deklarowane przy ładowaniu jak dziś, a treść powstaje dopiero, gdy telewizor o nią poprosi. Styl: `TextTrackStyle` z ustawień Vynox przy starcie sesji i po każdej zmianie. Ograniczenie: tłumaczenie wybrane w trakcie sesji wymaga ponownego załadowania filmu na telewizorze (ta sama pozycja, krótka przerwa).

**N15. Transmisje.** Napisy są tylko w manifeście HLS i tylko wtedy, gdy nadawca je podaje (1 z 6 sprawdzonych transmisji). Vynox gra transmisje z HLS, więc Media3 powinno pokazać je jako ścieżki tekstowe [niesprawdzone w aplikacji, to pierwszy krok Etapu 25]. Kwestie z `onCues` trafiają do tego samego renderera (styl użytkownika, pozycja nadawcy), bez składania w kwestie. Brak ścieżek daje komunikat „Ta transmisja nie ma napisów”.

**N16. Odtwarzanie przez konto:** ścieżki z `captionTracks` tej samej odpowiedzi odtwarzacza [niesprawdzone, na emulatorze nie ma konta].

**N17. Bez nowych bibliotek.** NewPipe Extractor zostaje w v0.26.5. Wersja v0.27.1 (2026-11-10) dodaje nazwę ścieżki, ale zmienia klienta dla napisów i dotyka całej ekstrakcji, więc to osobna poprawka z testem strumieni, a nie część napisów.

### 9.7 Ryzyka

| # | Ryzyko | Wpływ | Szansa | Co robimy |
|---|---|---|---|---|
| 1 | YouTube rozszerzy wymóg tokenu PO (`exp=xpe`) na klientów mobilnych | wysoki dla napisów | średnia | pusta odpowiedź to błąd z komunikatem, a nie „brak napisów”; plan B: ścieżki napisów z manifestu HLS (visionOS podaje je także dla zwykłych filmów, 64 w próbce) albo token z WebView |
| 2 | `tlang` odrzucany (429) | funkcja tłumaczenia | wysoka | pytanie 4; czytelny komunikat, napisy źródłowe zostają |
| 3 | YouTube zmieni json3 | średni | niska | parser pomija nieznane pola, testy na zapisanych próbkach, awaryjnie srv3 |
| 4 | Style autora (`pens`) niezweryfikowane: żadna próbka ich nie miała | niski | — | szukam filmu ze stylami na początku Etapu 25; bez niego mapuję pozycję i wyrównanie |
| 5 | Styl na telewizorze: nie mamy prawdziwego Chromecasta | średni | — | wysyłamy `TextTrackStyle` i oznaczamy jako niesprawdzone; tekst i łamanie linii sprawdzamy w Shaka |
| 6 | Własna synchronizacja z pozycją (dryf, przewijanie, zapętlone Shorts) | średni | niska | przeliczenie przy każdym skoku pozycji i zmianie prędkości, test jednostkowy „pozycja → kwestia” |
| 7 | Jakość składania kwestii zależy od języka (brak interpunkcji, pisma bez spacji) | średni | średnia | progi na próbkach w kilku językach; „Słowo po słowie” jako wyjście awaryjne |
| 8 | HDR i płynność przy 4K nie do sprawdzenia na emulatorze | niski | — | test na Twoim telefonie po Etapie 25 |
| 9 | Pomiary z jednego dnia i jednego IP | — | — | ponowny pomiar `tlang` przed Etapem 26 |

### 9.8 Podział na etapy

Proponuję trzy etapy zamiast dwóch. Zakres z przykładu („źródła, wybór, renderowanie, ustawienia”) to dwie duże rzeczy naraz: nowy silnik napisów i cały ekran stylu. Po rozdzieleniu dostajesz do testu na telefonie najpierw to, co najbardziej ryzykowne (czysty tekst, synchronizacja, kolizje), a styl dostrajamy już na działających napisach.

| Etap | Wersja | Zakres | Testy |
|---|---|---|---|
| **25: źródła, czyste kwestie, wybór, wygląd** | 0.25.0 | json3, parser, czyszczenie automatycznych, łamanie linii; `SubtitleController` z błędami i odświeżaniem adresu; reguła wyboru z dubbingiem; nowy renderer (skala, insety, kolizje, pozycje autora, HDR) w stylu „Klasyczne”; przycisk CC i szklane menu; transmisje; napisy przy odtwarzaniu przez konto | jednostkowe: parser i czyszczenie na próbkach, łamanie linii, tabela wyboru ścieżki, „pozycja → kwestia”; emulator: ręczne PL, automatyczne EN, dubbing, transmisja, PiP, pełny ekran z wycięciem |
| **26: ustawienia, styl, tłumaczenie** | 0.26.0 | sekcja „Napisy” (presety, suwaki, podgląd, ustawienia systemowe), „Całe kwestie” / „Słowo po słowie”, „Ukrywaj opisy dźwięków”, „Zawsze mój styl i pozycja”, kopia zapasowa; tłumaczenie według pytania 4 | jednostkowe: kontrast presetów, tryb „Słowo po słowie”; emulator: zmiana stylu na żywo, tłumaczenie |
| **27: offline, Cast, Shorts, transkrypcja** | 0.27.0 | napisy w arkuszu „Pobierz” i w plikach, migracja bazy; WebVTT z oczyszczonych kwestii i `TextTrackStyle` dla telewizora; Shorts i transkrypcja według pytań 7 i 8 | jednostkowe: generator WebVTT; instrumentalny test migracji; emulator: pobrany film w trybie samolotowym, Short, Cast przez Shaka w Chrome |

Próbki do testów: krótkie wycinki prawdziwych odpowiedzi w `app/src/test/resources`, a nie całe napisy (to cudze teksty).

### 9.9 Pytania do Ciebie (odpowiedzi 2026-12-05: wszędzie A)

1. **Podział na etapy:**
   - **A (rekomenduję):** trzy etapy jak w 9.8.
   - **B:** dwa etapy jak w Twoim przykładzie (25 i 26 z tabeli razem).
2. **Pamięć wyboru napisów:**
   - **A (rekomenduję):** włączenie i wyłączenie pamiętane na stałe (przycisk CC przestawia „Napisy domyślnie”, jak w aplikacji YouTube), a ręcznie wybrany inny język tylko do końca sesji. Jedno źródło prawdy i brak niespodzianek po restarcie.
   - **B:** wszystko tylko do końca sesji; nowa sesja zaczyna od ustawień.
   - **C:** wszystko na stałe, także ostatni język (zastępuje preferowany).
3. **Przycisk CC (zmiana wyglądu kontrolek):**
   - **A (rekomenduję):** w miejscu dzisiejszego przycisku napisów. Dotknięcie przełącza, przytrzymanie otwiera menu, a po włączeniu przez chwilę widać etykietę „Napisy: polski · przytrzymaj, aby zmienić”. Przycisk jest zawsze widoczny; gdy film nie ma napisów, jest przygaszony i otwiera menu z komunikatem.
   - **B:** przycisk CC w prawym górnym rogu odtwarzacza (jak w YouTube), a dolny rząd bez przycisku napisów.
4. **Tłumaczenie automatyczne** (YouTube odrzucił 21 z 22 prób, 9.2):
   - **A (rekomenduję):** robię je jako ostatni krok Etapu 26, z uczciwą obsługą odmowy („YouTube nie udostępnił teraz tłumaczenia”, „Spróbuj ponownie”, napisy źródłowe zostają). Po teście na Twoim telefonie, także z kontem, decydujesz, czy zostaje; jeśli zawodzi, usuwam pozycję menu i przełącznik przed wydaniem.
   - **B:** pomijamy teraz (zgodnie z zasadą ze specyfikacji) i wracamy, gdy problem zniknie.
   - **C:** inne źródło tłumaczenia (zewnętrzny serwis albo tłumaczenie w telefonie). Nie polecam: wymaga zgody z sekcji 8 (dane poza YouTube albo usługi Google Play).
5. **Schemat bazy dla napisów offline:**
   - **A (rekomenduję):** jedna nowa kolumna w `downloads` z listą wybranych ścieżek (migracja 6→7 jednym `ALTER TABLE`, test instrumentalny), a pliki napisów obok filmu. Zadanie pobierania wie, co dociągnąć i co ponowić.
   - **B:** osobna tabela `download_subtitles` (wiersz na ścieżkę ze stanem). Czyściej przy wielu ścieżkach, ale więcej kodu.
   - **C:** bez zmiany schematu: napisy pobierane od razu przy zleceniu, bez ponowień w zadaniu.
6. **Filmy pobrane wcześniej:**
   - **A (rekomenduję):** nic samo; pozycja „Pobierz napisy” w menu ⋮ pobranego filmu, z tym samym wyborem co w arkuszu.
   - **B:** dociągać automatycznie do wszystkich pobranych przy Wi-Fi (kilkadziesiąt zapytań do YouTube bez Twojej prośby).
   - **C:** nie dociągać.
7. **Napisy w Shorts:**
   - **A (rekomenduję):** przycisk CC w kolumnie przycisków, domyślnie wyłączony, wybór pamiętany tak jak widok minimalistyczny; napisy nad tytułem. W widoku minimalistycznym zostają, bo ten widok chowa obsługę, a nie treść.
   - **B:** jak A, ale w widoku minimalistycznym napisy są ukryte.
   - **C:** bez napisów w Shorts.
8. **Transkrypcja:**
   - **A (rekomenduję):** w Etapie 27; wejście z przycisku „Transkrypcja” w rzędzie pod filmem (gdy film ma napisy) i z menu napisów. Lista kwestii już będzie w pamięci, więc to głównie interfejs.
   - **B:** tylko z menu napisów, bez nowego przycisku pod filmem.
   - **C:** nie teraz, do sekcji 10.

### 9.11 Etap 25: co wyszło inaczej niż w planie

- **Cast na razie po staremu.** Odtwarzacz nie dostaje już `SubtitleConfiguration` (N2), więc ścieżki dla telewizora trzyma `StreamMediaItems` (rejestr na film), a `CastMediaItems` bierze je stamtąd i dalej podaje surowe WebVTT przez pośrednika. W trakcie Cast i przy transmisjach menu i przycisk CC działają na ścieżkach Media3 jak dotąd; oczyszczone kwestie i styl na telewizorze to Etap 27.
- **Napisy z telewizji tracą położenie w poziomie.** Okna z `ccCols` (siatka 32 kolumn) po naszym łamaniu linii stałyby w przypadkowych miejscach, więc zostaje im tylko wysokość; pozostałe pozycje autora są respektowane.
- **Przycisk CC stoi za przyciskiem ścieżki dźwięku**, który jest tylko w części filmów; inaczej przycisk napisów zmieniałby miejsce między filmami.
- **Pobranie ścieżki ma własny limit 10 s.** Wspólny klient czeka na odpowiedź do 30 s (pobieranie filmów), więc po zerwaniu sieci komunikat o błędzie przychodził po pół minucie.
- **Etykiety po zmianie napisów** („Napisy: polski · przytrzymaj, aby zmienić”) są tylko przy napisach rysowanych przez Vynox; przy transmisji i Cast stan pokazuje sam przycisk.
- **Podział japońskiego bez słownika.** Linie łamiemy po znakach przestankowych; w tekście bez interpunkcji podział może wypaść w środku wyrazu (granice wyrazów dałby `BreakIterator` z ICU, niedostępny w testach na JVM).
- Nazwy pól stylów autora (`pens`) potwierdzone na próbce: `bAttr`, `iAttr`, `fcForeColor`, `foForeAlpha`; podkreślenia (`uAttr`) nie widziałem, więc go nie ma.

### 9.12 Etap 26: co wyszło inaczej niż w planie

- **Ponowny pomiar `tlang` (2026-12-05 wieczorem, ok. 50 prób z jednego IP, skryptem i z aplikacji):** udało się 8, w tym tłumaczenie ścieżki automatycznej; resztę YouTube odrzucił (429). Sukcesy trafiały się u obu klientów (Android i visionOS), bez widocznej reguły. **Po tej serii YouTube zaczął odrzucać z tego IP także zwykłe napisy (429 na każdą ścieżkę).** Seria odrzuconych próśb o tłumaczenie szkodzi więc wszystkim napisom w całej sieci domowej.
- **Bezpieczniki tłumaczenia** (skutek pomiaru): jedna próba zamiast kilku, a po odmowie Vynox przez 10 minut nie prosi o tłumaczenie sam (wybór z menu i „Spróbuj ponownie” działają zawsze). Odpowiedź 429 nie uruchamia ponownej ekstrakcji filmu, bo nowy adres nic nie zmienia. Przełącznik „Tłumacz automatycznie” jest domyślnie wyłączony.
- **Po odmowie zostają napisy źródłowe:** kontroler pokazuje ścieżkę, z której miało powstać tłumaczenie, razem z komunikatem „YouTube nie udostępnił teraz tłumaczenia” i „Spróbuj ponownie”.
- **Tłumaczenie ścieżki automatycznej ma inny zapis:** odstęp stoi po słowie (nie przed nim), a czasy słów są rozłożone równo w linii, więc nie niosą pauz. Parser dostaje informację, że ścieżka jest tłumaczeniem, i dzieli wtedy kwestie tylko po końcu zdania i po długości.
- **Ustawienia tekstu działają przy składaniu kwestii**, nie przy rysowaniu: „Słowo po słowie”, „Ukrywaj opisy dźwięków” i „Zawsze mój styl i pozycja” są opcjami parsera (`CueOptions`). `SubtitleLoader` trzyma treść ostatnio pobranej ścieżki, więc zmiana opcji składa kwestie od nowa bez sieci.
- **„Słowo po słowie”** to te same kwestie pocięte na kroki: każdy krok ma pełny tekst i liczbę znaków, które już widać, a reszta jest przezroczysta. Dzięki temu synchronizacja z filmem i rysownik zostały bez zmian.
- **Opisy dźwięków:** znikają fragmenty w nawiasach kwadratowych i okrągłych, ale tylko z literą w środku („[ __ ]” to u YouTube wykropkowane słowo), oraz linie z samych nut i myślników. Nuty przy tekście piosenki zostają.
- **Styl na osobnym ekranie „Styl napisów”** zamiast w samej sekcji ustawień: podgląd stoi u góry i widać go przy każdym suwaku (górny pasek na tym ekranie się nie chowa). Podgląd to jedna klatka z jasną i ciemną połową zamiast dwóch klatek, w szerokości zbliżonej do odtwarzacza w trybie pionowym, więc rozmiar jest taki jak w filmie.
- **Kolor tekstu z ośmiu kolorów** jak w systemowych ustawieniach napisów (bez pełnego próbnika). Kolor obrysu, cienia i tła Vynox dobiera sam: czarny, a przy ciemnym tekście biały. Z ustawień systemowych bierze więc krycie tła, ale nie jego kolor.
- **Krycie tekstu** nakłada się na całe litery razem z krawędzią (warstwa), żeby półprzezroczysty tekst nie odsłaniał obrysu pod sobą.
- **Presety nie ruszają pozycji w pionie**, a suwaki skaczą co 5%, żeby dało się wrócić dokładnie do presetu.
- Język wybrany w „Tłumacz na…” działa jak każdy ręcznie wybrany język: do końca sesji zastępuje preferowany.

### 9.13 Etap 27: co wyszło inaczej niż w planie

- **Baza:** kolumna `subtitles` w `downloads` (tekst, klucze ścieżek po przecinku: język, a dla automatycznych z przedrostkiem „a.”), migracja 6→7 automatyczna (jeden `ALTER TABLE`), sprawdzona testem instrumentalnym. Pliki: `<film>.sub.<klucz>.json` z surowym json3 obok filmu; usuwane razem z nim.
- **Zadanie pobierania nie ponawia napisów samo.** Napisy idą na początku transferu i ich niepowodzenie nie przerywa pobierania filmu. Kolumna pamięta, co było wybrane, a brakujące pliki dociąga „Pobierz napisy”. To odstępstwo od odpowiedzi 5A („zadanie wie, co ponowić”): ponowienie jest na prośbę, żeby zablokowane napisy (429) nie trzymały filmu w kolejce.
- **„Pobierz napisy” jest w arkuszu „Pobierz”** pobranego filmu (ten sam arkusz otwiera przycisk pod filmem i „Pobierz” w menu ⋮), z tym samym rzędem ścieżek co przy pobieraniu, a nie osobną pozycją menu.
- **Wybór napisów przy pobieraniu** to przewijany rząd ścieżek nad listą jakości; z góry zaznaczona jest najlepsza ścieżka w preferowanym języku i w języku, w którym mówi się w filmie.
- **Pobrany film ma napisy z plików w tym samym kontrolerze** co film z sieci (ścieżki z adresem pliku), więc działają przycisk CC, menu, styl, „Słowo po słowie” i transkrypcja. Tłumaczenia przy pobranym filmie nie ma.
- **Cast:** pośrednik podaje `/s/<film>/<klucz>.vtt`, czyli WebVTT złożony z tych samych kwestii co w telefonie (zawsze całe kwestie; „Ukrywaj opisy dźwięków” i „Zawsze mój styl i pozycja” obowiązują), z pozycją autora w ustawieniach kwestii. Kolory i krój autora oraz tłumaczenia na telewizor nie idą. Styl z ustawień jedzie jako `TextTrackStyle` przy ładowaniu filmu, więc zmiana w trakcie obejmie dopiero następny film. Adresów serwera napisów pośrednik już nie przepuszcza. Bez odbiornika nie sprawdziłem tego na żywo; generator WebVTT ma test jednostkowy.
- **Shorts:** osobne proporcje rysownika (mniejszy tekst, węższy przy kolumnie przycisków), napisy nad blokiem kanału i tytułu. Gdy nie ma ścieżki w preferowanym języku, Short dostaje napisy w języku, w którym się w nim mówi, bo nie ma tam menu wyboru. Błędy są ciche. Przycisk jest w pełnym widoku; w minimalistycznym napisy zostają, a przycisku nie ma.
- **Transkrypcja:** przycisk w rzędzie pod filmem (gdy film ma napisy) i w nagłówku menu napisów. Zawsze całe kwestie bez pozycji autora; przy wyłączonych napisach ścieżka, która włączyłaby się sama, a bez niej źródłowa. „Kopiuj” kopiuje całość z czasami.
- **Testy na żywo przy blokadzie 429:** pobranie napisów z sieci nie dało się sprawdzić. Odtwarzanie offline (tryb samolotowy), transkrypcję i napisy w Shorts sprawdziłem na pobranych filmach, do których pliki napisów dołożyłem ręcznie z zapisanych próbek.

### 9.10 Źródła

- NewPipe Extractor v0.26.5 (`..\_ref\NewPipeExtractor`): `MediaFormat.java`, `YoutubeStreamExtractor.java` (napisy: 705–734, klienci: 935–1002), `SubtitlesStream.java`; zgłoszenie #1366 (token PO dla napisów)
- yt-dlp: [#13831 (tłumaczenie automatyczne i 429)](https://github.com/yt-dlp/yt-dlp/issues/13831), `extractor/youtube/_video.py` i `_base.py` w wydaniu 2026.11.23 (token dla napisów); FreeTube #7484 (pusta odpowiedź 200)
- Media3 1.11.1: pliki `classes.jar` z pamięci Gradle i źródła tagu `1.11.1` (`Cue`, `CueGroup`, `SubtitleView`, `SubtitlePainter`, `DefaultSubtitleParserFactory`, `DefaultMediaSourceFactory`, `RemoteCastPlayer`, `ExoPlayerImplInternal`)
- Cast: [ścieżki i styl napisów w aplikacji wysyłającej](https://developers.google.com/cast/docs/android_sender/media_tracks), [obsługiwane formaty](https://developers.google.com/cast/docs/media), `TextTrackStyle` w `play-services-cast` 22.3.1
- Próbki odpowiedzi YouTube i skrypty pomiarowe: `..\_ref\subs-probe`

---

## 10. „Odkryj” i odświeżanie (Etap 28, 2026-12-13)

**Skąd biorą się półki** (`data/explore/ExploreFeed.kt`, za interfejsem `ExploreSource`):

| Półka | Źródło |
|---|---|
| Polecane dla Ciebie | InnerTube `next` (filmy „następne”) dla 3 ostatnio oglądanych filmów na stronę, przeplatane; kolejna strona sięga dalej w historię |
| Polecane przez YouTube | `FEwhat_to_watch` z konta (to samo, co Główna po zalogowaniu); bez konta półki nie ma |
| Nowe | RSS do 16 kanałów: z 60 ostatnich wpisów historii i z lokalnych subskrypcji, filmy nie starsze niż 14 dni |
| Wybiły się, tematy | wyszukiwarka YouTube (InnerTube `search`) z zapytaniem „A\|B\|"C D"” i filtrem w `params`; tylko właściwe wyniki, bez półek wtrącanych między nie („Inni oglądali też”) |

- **Filtry wyszukiwarki** (parametr `sp` ze strony wyników, sprawdzone na żywo): `EgQIBBAB` = filmy z ostatniego miesiąca, `CAMSBAgDEAE=` = filmy z ostatniego tygodnia od najczęściej oglądanych. Operator `|` z nazwami w cudzysłowach zwraca filmy właśnie tych twórców.
- **Tematy** to stałe w `ExploreTopics.kt`, osobno po polsku i po angielsku (inne języki dostają angielskie). Nazwy twórców nadają półce charakter, hasła ją dopełniają. „Wybiły się” szuka czasowników w pierwszej osobie („kupiłem”, „I built”), bo samo sortowanie po wyświetleniach daje teledyski i zwiastuny, i wyklucza gry dla dzieci (`-roblox -minecraft …`).
- **Wspólne zasady** (`arrangeShelf`): bez filmów z historii oglądania, Shorts i transmisji; propozycje zostawiają filmy z ostatnich 60 dni, jeśli jest ich co najmniej 6; półki tematyczne biorą najwyżej 2 filmy kanału na stronę wyników i przeplatają kanały. Ten sam film jest na ekranie tylko raz (w półce, która jest wyżej).
- **Odświeżanie** (`data/home/FreshPages.kt`, używa go też Główna dla każdej kategorii): lista pamięta, co pokazała (do zamknięcia aplikacji). Odświeżenie bierze początek źródła bez pokazanych filmów, a gdy to mniej niż 8, czyta dalej od miejsca, w którym lista skończyła się ostatnio (do 2 stron). Gdy nic nowego nie ma, zaczyna od początku.

**Ograniczenia**
- Wyszukiwarka czasem dokłada film spoza tematu (np. gościnny występ twórcy z listy albo film małego kanału o tym twórcy). Widać to zwłaszcza wtedy, gdy filmy samych twórców zabrała już półka wyżej („Polecane dla Ciebie”).
- Pełne odświeżenie „Odkryj” to ok. 2 zapytania na półkę, która już się wczytała.
- Skrypty pomiarowe: `..\_ref\explore-probe` (`search.py`, `related.py`).

### 10.1 Listy w języku aplikacji (poprawka 0.28.1, 2026-12-13)

**Problem:** wszystkie zapytania szły z `hl=en-GB`, a wtedy YouTube podaje na listach tytuł przetłumaczony przez twórcę („I Spent 50 Hours in the City of Bans” zamiast „Spędziłem 50h w Mieście Zakazów”). Ekran filmu pokazywał oryginał, lista obok tłumaczenie.

**Dlaczego nie wystarczyło zmienić języka:** NewPipe czyta skróty liczb i daty tylko po angielsku (`Utils.mixedNumberWordToLong`: „1,1 mln” dałoby 1; `TimeAgoParser` nie zna „godz.”, „mies.”), a ekstraktor nowych kart ma to wprost w komentarzu („language dependant (en-GB)”). Dlatego NewPipe zostaje przy `en-GB`, a po polsku pytają tylko nasze własne zapytania, czytane naszym parserem.

**Rozwiązanie**
- `contentLocalization(endpoint)` (`data/innertube/InnerTubeText.kt`): język aplikacji polski → `hl=pl`, każdy inny → `en-GB`. Używają go oba własne zapytania InnerTube: anonimowe `postWebInnerTube` i `AccountInnerTube.post` (feedy z konta). Wyjątek: `player` zostaje po angielsku, bo z niego czytamy powody blokad i nazwy ścieżek.
- Własny parser tekstu w tym samym pliku, po polsku i po angielsku: `countOf` („1 129 890 wyświetleń”, „1,1 mln”, „34 tys.”, „1.2M views”; tysiące i jednostki YouTube rozdziela twardą spacją) i `timeAgo` („6 dni temu”, „5 godz. temu”, „Transmisja odbyła się 2 dni temu”, „3 days ago”). `timeAgo` zwraca null dla liczby wyświetleń, bo w nowych kartach data i wyświetlenia stoją w jednym wierszu i tylko tak da się je odróżnić. `historyDay` (historia z konta) zna też „Dzisiaj”, „Wczoraj”, polskie dni tygodnia i miesiące.
- Listy przeniesione z ekstraktorów NewPipe na własny parser (`data/youtube/InnerTubeLists.kt`):
  - **wyszukiwarka** (`InnerTubeSearchSource`, InnerTube `search`): filtry to te same `params`, których używa NewPipe (`YoutubeSearchQueryHandlerFactory.getSearchParameter`); `parseSearch` bierze tylko elementy leżące wprost na liście wyników: filmy (`videoRenderer`), kanały (`channelRenderer` i karta `officialCardViewModel` na górze wyników) oraz playlisty (`lockupViewModel`). Podpowiedzi zostają z NewPipe.
  - **podobne filmy** (`RelatedVideos`, InnerTube `next`): „Dla Ciebie” na Głównej bez konta (wcześniej pełna ekstrakcja każdego filmu z historii, teraz jedno lekkie zapytanie), „Polecane dla Ciebie” w „Odkryj” oraz lista pod filmem i autoodtwarzanie (`VideoRepository.detailsWithRelated`). Pod filmem zapytanie biegnie równolegle z ekstrakcją; gdy się nie uda albo nie zdąży w 2 s po niej, zostają podobne z NewPipe. Odtwarzacz, Shorts, pobieranie i odświeżanie adresów pytają jak dotąd (`details`), bez dodatkowego zapytania.
- Komentarze też przychodzą teraz w języku aplikacji (to samo zapytanie `next`); liczby i daty czyta ten sam parser.

**Co zostaje po staremu** (NewPipe, `en-GB`, więc tytuł może być przetłumaczony): strona kanału, playlista i chipsy Głównej bez konta poza „Dla Ciebie” (Na żywo, Muzyka, Gry, Podcasty, Filmy). Subskrypcje bez konta idą z RSS, gdzie tytuły są zawsze oryginalne. Przy angielskim języku aplikacji nic się nie zmienia (twórca, który podał angielski tytuł, pokazuje się po angielsku).

**Sprawdzone:** na emulatorze po polsku Główna, „Odkryj”, wyszukiwarka (wszystkie filtry, doczytywanie), podobne pod filmem i komentarze; po angielsku to samo wyrywkowo. Testy na prawdziwych odpowiedziach z `hl=pl` (`app/src/test/resources/innertube/*_pl.json`, przycięte skryptem `..\_ref\explore-probe\fixture_pl.py`).

**Nie sprawdzone:** odpowiedzi konta po polsku (Główna, Subskrypcje i historia z konta; brak konta na emulatorze). Karty filmów mają tam te same elementy, co w zapytaniach anonimowych. Nagłówki dni w historii konta przyjęte według formatu dat YouTube (takiego jak przy `en-GB`: „Today”, „Friday”, „21 Nov”), bez próbki; nieznany nagłówek dziedziczy dzień po poprzedniej sekcji.

---

## 11. Układ na tablety (Etap 29, 2026-12-13)

Wzór wyglądu: Vynox na komputer (`..\VynoxDesktop`, `public/css/app.css`, `public/js/shell.js`); przeniesione są same wymiary i układ, kod jest własny.

**Progi** (`ui/components/WindowLayout.kt`, `LocalWindowLayout`): od 860 dp szerokości okna układ szeroki (`wide`), od 1100 dp ekran filmu w dwóch kolumnach (`twoPane`). Szerokość okna z `LocalWindowInfo.containerDpSize`. Liczba kolumn siatki to `floor((miejsce − 2·16 + 18) / (290 + 18))`, gdzie miejsce to okno bez panelu bocznego; liczy się od docelowej szerokości panelu, żeby nie zmieniała się w trakcie jego animacji. Tablet w pionie (800 dp) ma więc układ telefonu.

**Powłoka** (`VynoxRoot`): w układzie szerokim `NavDisplay` dostaje odsunięcie od lewej o szerokość panelu, a w warstwie pasków stoją `Sidebar` (224 dp, zwinięty 64 dp, wybór w `AppSettings.sidebarCollapsed`) i `WideTopBar`. Dolnej wyspy i wysuwanego menu wtedy nie ma, pasek nie chowa się przy przewijaniu, a widok minimalistyczny Shorts chowa panel i pasek. Komunikaty (snackbar) stoją w dolnym rogu treści, obok mini-playera.

**Panel boczny:** pozycje to zakładki i działy (`SidebarSections`). `Navigator.openSection` otwiera dział w miejsce tego, co leżało nad pierwszym ekranem zakładki (działy nie układają się na stosie), a `currentSection` wskazuje pozycję do zaznaczenia. Zaznaczenie to kropla na `LiquidSpan` (jak w dolnej wyspie), rysowana w przewijanej kolumnie; konto stoi pod nią i ma własne, stałe zaznaczenie.

**Górny pasek:** pole wyszukiwania ma własny `SearchViewModel` w zasięgu aktywności (tylko fraza, podpowiedzi, historia), a ekran wyników dostaje frazę w `SearchRoute`; kolejna fraza zastępuje wyniki poprzedniej (`Navigator.replaceTop`). Podpowiedzi stoją pod polem, dopóki ma fokus, i kończą się nad klawiaturą.

**Siatka kart:** listy zostają na `LazyColumn`, a karty są układane w wiersze (`CardRow`, `itemCards`, `cardRows`), więc układ telefonu to dalej ta sama lista z jedną kolumną. Kanały i playlisty w wynikach zajmują cały wiersz, półka Shorts staje pod pełnym wierszem kart.

**Ekran filmu** (decyzja użytkownika: na całe okno, zasłania panel i pasek): `PanelLayout` zna położenie obrazu w pełnym widoku i w mini-playerze dla trzech układów. Telefon: bez zmian. Dwie kolumny: obraz z lewej (zaokrąglony, przypięty), pod nim przewijany opis z komentarzami wprost na liście, obok kolejka (gdy ma co najmniej dwa filmy) i podobne filmy. Układ szeroki poniżej 1100 dp: obraz wyśrodkowany, najwyżej 60% wysokości okna. Mini-player to kafel 340 dp w prawym dolnym rogu, z obrazem nad paskiem z tytułem; gesty jak w pigułce.

**Pełny ekran na tablecie** (`Fullscreen.kt`): gdy najmniejsza szerokość ekranu to co najmniej 600 dp, pełny ekran włącza tylko przycisk, a orientacja nie jest blokowana. Na telefonie otwarty film blokuje pion, co na tablecie zabierałoby układ z panelem.

**Shorts:** w układzie szerokim pager stoi pośrodku w kolumnie 9:16.

**Sprawdzone** na emulatorze Pixel Tablet (1280×800 dp, AVD `vynox-tablet`): Główna w siatce, panel rozwinięty i zwinięty, wyszukiwarka z podpowiedziami i wynikami, ekran filmu w dwóch kolumnach, mini-player w rogu, Shorts pośrodku; układ telefonu (ten sam emulator z ekranem 1080×2400): Główna, ekran filmu, mini-player.

**Nie sprawdzone:** prawdziwy tablet, okno 860–1099 dp (ekran filmu w jednej kolumnie), kolejka obok filmu, komentarze z odpowiedziami w lewej kolumnie (film testowy ich nie miał), konto w panelu po zalogowaniu, obrót tabletu w trakcie filmu, Historia i Ulubione w siatce z usuwaniem przesunięciem.

**Odłożone:** ograniczenie szerokości wąskich ekranów (Ustawienia, O aplikacji, playlisty, Pobrane rozciągają się na całą szerokość treści), „Odkryj” bez zmian (półki same dopasowują się do szerokości).

## 12. Muzyka (Etap 30, 2026-12-14)

Wzór: dział Muzyka w Vynox na komputer (`..\VynoxDesktop`, `server/youtube.js` `music()`, `server/parse.js` `parseMusicShelves`); przeniesione są źródła i reguły, kod jest własny.

**Źródło** (`data/youtube/InnerTubeMusic.kt`, `MusicSource`): anonimowe zapytania do `music.youtube.com/youtubei/v1` jako klient `WEB_REMIX`, w języku aplikacji (`hl`) i kraju z NewPipe (`gl`). Wersję klienta i nagłówki daje NewPipe (`YoutubeParsingHelper.getYoutubeMusicClientVersion()` i `getYoutubeMusicHeaders()`), tak jak własnej wyszukiwarce muzyki. Półki to trzy strony `browse` pobierane naraz: `FEmusic_charts`, `FEmusic_explore`, `FEmusic_home`; strona, która zawiedzie, nie zabiera półek z pozostałych, a półki o tym samym tytule zostają raz. Dalszych półek strony głównej (kontynuacja) nie doczytujemy.

**Parser** (`data/innertube/MusicParsing.kt`): półka to `musicCarouselShelfRenderer`. Wiersz (`musicResponsiveListItemRenderer`) z `playlistItemData.videoId` to utwór; wiersze bez niego (wykonawcy) odpadają. Kafel (`musicTwoRowItemRenderer`) z `watchEndpoint` to teledysk; z `browseId` zaczynającym się od `VL` to playlista (identyfikator bez `VL`); album (`MPREb_…`) ma własną stronę tylko w YouTube Music, więc bierzemy playlistę spod jego przycisku odtwarzania (`watchPlaylistEndpoint.playlistId`, `OLAK5uy_…`). Przyciski „Nastroje i gatunki” odpadają, a pusta półka znika. Wykonawca to pierwszy fragment opisu z linkiem do kanału (`UC…`); czas i liczba odtworzeń są czytane z pozostałych fragmentów. Kwadratowa okładka utworu ustępuje miniaturze filmu (`i.ytimg.com/vi/<id>/mqdefault.jpg`), żeby karty miały te same proporcje co reszta aplikacji.

**Wyszukiwarka:** `SearchFilter.MUSIC` to osobna wyszukiwarka (`search` w YouTube Music z parametrem filtra „Utwory”), a nie parametr zwykłej. Kolejna strona: token w adresie (`ctoken` i `continuation`), treść zapytania z samym kontekstem; wyniki są w `continuationContents.musicShelfContinuation`. Podpowiedzi podczas pisania zostają ze zwykłej wyszukiwarki.

**Albumy i playlisty** otwiera istniejący ekran playlisty przez NewPipe. Sprawdzone: album (`OLAK5uy_…`) i stała playlista YouTube Music (`RDCLAK5uy_…`). Tę drugą NewPipe bierze za składankę i liczy okładkę z identyfikatora (zły adres), więc `toDetails()` bierze okładkę pierwszego filmu; lista kończy się normalnie.

**Nawigacja:** `MusicRoute` jest działem (`SidebarSections`), nie zakładką: na telefonie pierwsza pozycja menu bocznego, na tablecie pozycja panelu między Odkryj a Subskrypcjami. Piąta zakładka w dolnej wyspie się nie mieści. `SearchRoute(music = true)` otwiera wyszukiwarkę z filtrem „Muzyka”; `NavKey.searchesMusic()` mówi górnemu paskowi tabletu, że ma szukać utworów.

**Ekran** (`ui/screens/music`): półki jedna pod drugą, każda to `LazyRow`; film jako kafel 16:9 (wspólny z „Odkryj”, `ui/components/ShelfTiles.kt`), album i playlista jako kwadratowa okładka 160 dp z tytułem i opisem od YouTube Music.

**Testy:** `MusicParsingTest` na przyciętych prawdziwych odpowiedziach z 2026-12-14 (`music_explore_pl`, `music_charts_pl`, `music_search_pl`, `music_search_more_pl`).

**Sprawdzone** na emulatorze (AVD `vynox-tablet`, także w rozmiarze telefonu), po polsku i po angielsku: półki, album, playlista do końca listy, wyszukiwanie utworów z doczytywaniem, odtworzenie utworu, podpowiedź pola wyszukiwania, pozycja w menu bocznym i w panelu.

**Ograniczenia:** bez doczytywania dalszych półek, bez stron wykonawców i gatunków, utwory w wynikach bez avatara kanału (YouTube Music go nie podaje), chips „Muzyka” na Głównej zostaje po staremu (filmy z YouTube, nie z YouTube Music).

## 13. LiveTV (Etap 31, 2026-12-23)

Wzór: LiveTV w Vynox na komputer (`..\VynoxDesktop`, `server/twitch.js`, `public/js/twitch-chat.js`); przeniesione są źródła i reguły, kod jest własny. Nowych bibliotek nie ma.

**Model:** transmisja to zwykły `Video` z identyfikatorem `twitch:<login>` (`domain/model/Live.kt`), więc kolejka, mini-player, PiP i baza zostają bez zmian. `VideoRepository` kieruje takie identyfikatory do `LiveSource`; SponsorBlock, komentarze, historia i autoodtwarzanie ich nie dotyczą.

**Dane** (`data/twitch/TwitchApi.kt`, `TwitchSource.kt`): anonimowe zapytania GraphQL do `gql.twitch.tv` z publicznym identyfikatorem strony Twitcha. Listy mają jedną stronę: dalsze Twitch chroni przed botami, a tego nie obchodzimy.

**Odtwarzanie** (`TwitchStreams.kt`, `player/TwitchDataSource.kt`): odtwarzacz dostaje adres `twitch:///<login>/master.m3u8`, a listy jakości `twitch:///<login>/<grupa>.m3u8`. Treść list podaje `TwitchStreams`, fragmenty idą prosto z `ttvnw.net`. Adres IP użytkownika, który Twitch wpisuje do listy głównej, jest wycinany.

**Reklamy** są wklejane w listę po stronie serwera (`twitch-stitched-ad`), osobno dla każdej sesji i rodzaju odtwarzacza. Gdy lista ma reklamę, `TwitchStreams` szuka czystej sesji innego rodzaju: najpierw w pełnej jakości (`popout`, `embed`), potem najwyżej 360p (`autoplay`, `picture-by-picture`), a po 45 s wraca do pełnej. Numery fragmentów są wspólne dla sesji, więc obraz idzie dalej z tego samego miejsca. Gdy żadna sesja nie jest czysta, reklama się pokaże.

**Opóźnienie:** domyślne dla HLS (trzy długości fragmentu od końca listy, u Twitcha ok. 18 s). Własne 10 s było za mało: ExoPlayer liczy je od zegara, a listę odświeża co 6 s, więc zapas spadał do zera i obraz się zacinał. Czat wyprzedza przez to obraz.

**Czat** (`TwitchChat.kt`): anonimowy odczyt IRC przez WebSocket (`justinfan…`), połączony tylko, gdy go widać. Emotki Twitcha są nieruchome, bo Coil nie ma u nas modułu GIF; emotki BTTV, FFZ i 7TV zostają tekstem.

**Obserwowane** (`LiveFollows.kt`): lista w DataStore, w kopii zapasowej jako `liveFollows`.

**Testy:** `TwitchTest`, przypadki Twitcha w `YouTubeLinkParserTest`, `CastProxyTest` i `BackupFormatTest`.

**Sprawdzone** na emulatorze (telefon i rozmiar tabletu 1280×800 dp, po angielsku): listy, kategorie, wyszukiwanie, obserwowanie, kanał, który nie nadaje, link do Twitcha, strumienie MPEG-TS i fMP4, wybór jakości, pauza i wznowienie, PiP, mini-player, pełny ekran, czat z emotkami, „wstecz” z wyników. Reklamy: na czas próby wymuszony typ `site`, który dostaje je zawsze; prawdziwa reklama na starcie została ominięta, a wymuszona zamiana w trakcie i powrót trafiły w to samo miejsce transmisji. Wydanie zainstalowało się jako aktualizacja starszego.

**Nie sprawdzone:** prawdziwy telefon, 1080p60 (dekodery emulatora go nie przyjmują, więc nie było go na liście jakości), wygląd po polsku, Chromecast z transmisją z Twitcha, przywrócenie obserwowanych z kopii na urządzeniu (jest test formatu), odtwarzanie filmów z YouTube po zmianach (YouTube odrzucał tego dnia anonimowe zapytania z tej sieci).
