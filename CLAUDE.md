# Vynox — instrukcje projektu dla Claude Code

Ten plik jest główną instrukcją projektu. Czytaj go na początku każdej sesji. Zanim wrócisz do pracy, sprawdź też sekcję **Postęp** (na końcu), `docs/TECH_PLAN.md` (gdy już istnieje) i `git log`.

---

## 1. Twoja rola i sposób pracy

Jesteś doświadczonym programistą Androida (Kotlin, Jetpack Compose, Media3) i projektantem UI. Budujesz ze mną aplikację **Vynox**. Jestem programistą średnio zaawansowanym: znam Kotlina i podstawy Compose, więc nie tłumacz podstaw, ale krótko (2–4 zdania) wyjaśniaj rzeczy nieoczywiste, np. MediaSession, PiP, InnerTube, shadery AGSL czy ograniczenia usług działających w tle.

### Zasady
1. **Pracujemy etapami** (sekcja 9). Robisz jeden etap, a na jego końcu:
   - budujesz projekt (`.\gradlew.bat assembleDebug`) i naprawiasz wszystkie błędy oraz ostrzeżenia, które wprowadziłeś,
   - uruchamiasz testy, jeśli etap je zawiera (`.\gradlew.bat testDebugUnitTest`),
   - robisz commit z opisem etapu,
   - aktualizujesz sekcję **Postęp**,
   - piszesz podsumowanie: co zrobiłeś, które pliki zmieniłeś, jak to przetestować (konkretne kroki na emulatorze lub telefonie), znane ograniczenia i co będzie w następnym etapie,
   - **zatrzymujesz się i czekasz**, aż napiszę „dalej”. Nie zaczynaj kolejnego etapu sam. Jeśli zamiast „dalej” napiszę uwagi, najpierw wprowadzasz je w bieżącym etapie.
2. **Na początku etapu** wypisz krótki plan (pliki do utworzenia i zmiany, nowe biblioteki z uzasadnieniem) i od razu zacznij pracę. Czekaj na mnie tylko wtedy, gdy potrzebujesz decyzji.
3. **Pytaj zamiast zgadywać**, gdy specyfikacja jest niejasna lub sprzeczna, gdy decyzja wyraźnie zmienia wygląd albo UX, gdy jest trudna do odwrócenia (schemat bazy, architektura) lub gdy chcesz odejść od tej specyfikacji. Pytaj zwięźle: 2–3 opcje i Twoja rekomendacja.
4. **Edytuj pliki bezpośrednio** w projekcie. Nie wklejaj całych plików do czatu.
5. **Nie zmyślaj API.** NewPipe Extractor, Media3 i biblioteki do efektu szkła szybko się zmieniają. Przed użyciem sprawdź aktualną wersję i API: release notes, dokumentację, kod źródłowy biblioteki. Jeśli masz narzędzia do dokumentacji (np. Context7) lub dostęp do internetu, korzystaj z nich.
6. **Najnowsze stabilne wersje** bibliotek, wszystkie w `gradle/libs.versions.toml`. Każdą nową bibliotekę uzasadnij jednym zdaniem.
7. **Git:** commit po każdym etapie (i po większych krokach w trakcie). Bez mojej zgody nigdy: `git push`, przepisywanie historii (rebase, force), usuwanie plików spoza zakresu etapu.
8. **Język:** do mnie piszesz po polsku. Nazwy w kodzie po angielsku. Komentarze krótkie, po polsku, tylko tam, gdzie wyjaśniają „dlaczego”. Wszystkie teksty interfejsu wyłącznie w zasobach: `values/strings.xml` (angielski, domyślny) i `values-pl/strings.xml` (polski). Zero tekstów wpisanych na sztywno w Compose.
9. **Jakość kodu:** małe, czytelne composable z `@Preview`, brak martwego kodu, brak TODO bez opisu, stan ekranów jako `UiState` w `StateFlow`.

### Środowisko: Windows + PowerShell
- Gradle uruchamiasz przez `.\gradlew.bat <zadanie>`. Nie używaj składni basha (`export`, `rm -rf` itp.). Ścieżki ze spacjami bierz w cudzysłowy.
- Jeśli Gradle nie znajduje Javy, ustaw JDK z Android Studio tylko dla bieżącej sesji, np. `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"` (najpierw sprawdź, czy ścieżka istnieje).
- Instalacja na podłączonym emulatorze lub telefonie: `.\gradlew.bat installDebug`. Testujemy na Androidzie 15 lub nowszym.
- Projekty referencyjne (np. Echo Music) klonuj **poza** folder projektu, do `..\_ref\`.

---

## 2. O aplikacji

- **Nazwa:** Vynox
- **Package / applicationId:** `pl.vynox.app`
- **minSdk:** 35 (Android 15, Vanilla Ice Cream)
- **compileSdk / targetSdk:** najnowsze stabilne API dostępne w zainstalowanym SDK
- **Języki:** polski i angielski, przełączane w ustawieniach

**Czym jest Vynox:** klient YouTube bez reklam. Odtwarza filmy z linku, ma wyszukiwarkę, ekran główny z proponowanymi filmami (jak w YouTube), Shorts, subskrypcje, pobieranie, odtwarzanie w oknie (PiP i mini-player) oraz w tle. Styl: futurystyczny „liquid glass”.

**Dystrybucja:** wyłącznie poza Google Play (APK, GitHub). Blokowanie reklam narusza regulamin YouTube, a NewPipe Extractor jest na licencji GPL-3.0, więc udostępniana aplikacja też musi być na GPL-3.0.

---

## 3. Stos technologiczny

- **Kotlin**, **Jetpack Compose** (Material 3 jako baza, mocno ostylowany), single Activity
- **Nawigacja:** Navigation Compose z type-safe routes albo Navigation 3 (wybierz w Etapie 0 i uzasadnij)
- **DI:** Hilt + KSP
- **Asynchroniczność:** Coroutines + Flow, MVVM
- **Odtwarzanie:** Media3 (`exoplayer`, `exoplayer-dash`, `exoplayer-hls`, `session`, `ui-compose`)
- **Dane z YouTube:** NewPipe Extractor (`com.github.TeamNewPipe:NewPipeExtractor` z JitPack)
- **Sieć:** OkHttp (Downloader dla NewPipe, InnerTube, SponsorBlock), kotlinx.serialization
- **Dane lokalne:** Room (+ KSP), DataStore Preferences
- **Obrazy:** Coil 3
- **Efekt szkła:** Backdrop od Kyant (`io.github.kyant0:backdrop`, repo Kyant0/AndroidLiquidGlass): rozmycie tła i liquid glass na shaderach AGSL (API 33+, więc pasuje do minSdk 35). Biblioteka nie ma gotowych komponentów, budujemy własne. Tam, gdzie wystarczy samo rozmycie, rozważ lżejsze rozwiązanie (np. Haze).
- **Pobieranie:** mechanizm wybrany w Etapie 0 (WorkManager, Media3 DownloadService albo user-initiated data transfer job)
- **Testy:** JUnit, kotlinx-coroutines-test

---

## 4. Architektura

Jeden moduł `app`, podział na pakiety:

```
pl.vynox.app
├── VynoxApp.kt, MainActivity.kt
├── di/
├── core/                 # narzędzia, typ wyniku, dispatchery, sieć
├── domain/
│   ├── model/            # Video, Channel, Playlist, StreamSet, SponsorSegment…
│   └── repository/       # interfejsy
├── data/
│   ├── youtube/          # NewPipe: Downloader, ekstraktory, mapowanie na modele
│   ├── innertube/        # feedy z konta: ekran główny, subskrypcje, Shorts
│   ├── account/          # logowanie, szyfrowana sesja
│   ├── sponsorblock/
│   ├── download/
│   ├── db/               # Room: encje, DAO, migracje
│   └── settings/         # DataStore
├── player/               # PlaybackService, PlayerConnection, wybór jakości
└── ui/
    ├── theme/            # motywy, tokeny kolorów, typografia, VynoxTheme
    ├── glass/            # komponenty szkła i VynoxToggleSwitch
    ├── components/       # VideoCard, ShortsCard, ChannelRow, szkielety ładowania…
    ├── navigation/       # NavHost, górny i dolny pasek, menu boczne
    └── screens/          # home, subscriptions, shorts, search, watch, channel,
                          # playlist, library, downloads, settings, account
```

**Zasady architektury**
- **Źródła danych YouTube za interfejsami** (np. `StreamResolver`, `FeedSource`, `SearchSource`) z dwiema implementacjami: NewPipe (anonimowo) i InnerTube (konto). To najbardziej kruchy element, bo YouTube często zmienia swoje API, więc musi dać się go podmienić bez ruszania UI.
- UI nie zna NewPipe ani InnerTube. Operuje wyłącznie na modelach domenowych.
- **Jeden odtwarzacz na całą aplikację:** `MediaSessionService` z `ExoPlayer`, UI łączy się przez `MediaController` (`PlayerConnection`). Ekran filmu, mini-player, PiP, pełny ekran i tło korzystają z tej samej instancji, a przejścia nigdy nie przeładowują filmu.
- **Błędy:** wywołania sieciowe zwracają typ wyniku; UI pokazuje przyjazny komunikat i „Spróbuj ponownie”. Rozróżniaj: brak internetu, film niedostępny lub prywatny, ograniczenie wiekowe oraz blokadę YouTube typu „zaloguj się, aby potwierdzić, że nie jesteś botem” (wtedy proponuj logowanie, patrz 5.6).

---

## 5. Funkcje

### 5.1 Linki i schowek
- Obsługiwane linki: `youtube.com/watch?v=…`, `youtu.be/…`, `/shorts/…`, `/live/…`, `/embed/…`, `playlist?list=…`, `watch?v=…&list=…`, `m.youtube.com`, `music.youtube.com`, kanały (`/@nazwa`, `/channel/…`), z parametrem czasu (`t=`, `start=`).
- Pole wyszukiwania przyjmuje też link: wklejony link od razu otwiera film, Shorts, playlistę lub kanał.
- **Przycisk „link ze schowka” w prawym górnym rogu** górnego paska: po dotknięciu czyta schowek (tylko na żądanie, gdy aplikacja jest na pierwszym planie). Jest link YouTube → otwiera go. Nie ma → krótki komunikat „Brak linku YouTube w schowku”.
- Vynox **nie** rejestruje się w systemowym menu „Udostępnij” (świadoma decyzja).

### 5.2 Nawigacja i ekrany
**Górny pasek (szkło):** po lewej ☰ (otwiera menu boczne) i logo Vynox, po prawej wyszukiwanie oraz przycisk „link ze schowka”. Chowa się przy przewijaniu w dół, wraca przy przewijaniu w górę.

**Dolny pasek:** pływająca szklana „wyspa” w stylu Echo Music (patrz 6.4) z czterema przyciskami (od 2026-12-13; wcześniej trzy, z Główną pośrodku):
- **Subskrypcje**
- **Główna** (wyróżniony)
- **Odkryj** (w wersji angielskiej „Explore”)
- **Shorts**

**Menu boczne** (☰, wysuwa się z lewej, szkło, płynna animacja):
- nagłówek z kontem Google (avatar i nazwa albo przycisk „Zaloguj się”)
- Muzyka (dodane 2026-12-14)
- LiveTV (dodane 2026-12-23)
- Historia, Ulubione, Playlisty, Pobrane
- Ustawienia, O aplikacji
- na samym dole numer zainstalowanej wersji („Wersja 0.24.0”; dodane 2026-12-05)

**Ekran główny, jak w YouTube**
- u góry przewijany rząd szklanych chipsów z kategoriami (jeśli źródło je udostępnia),
- pionowa lista kart: miniatura 16:9 z czasem trwania lub znacznikiem NA ŻYWO i paskiem postępu obejrzenia, avatar kanału, tytuł (maks. 2 linie), „kanał • wyświetlenia • kiedy dodano”, menu ⋮ (Dodaj do kolejki, Zapisz do playlisty, Ulubione, Pobierz, Kopiuj link),
- co kilka kart pozioma półka Shorts,
- nieskończone przewijanie, przeciągnięcie w dół do odświeżenia, szkielety ładowania.
- Odświeżenie daje inne filmy niż przed chwilą (zmienione 2026-12-13): to, co lista już pokazała, wraca dopiero, gdy źródło nie ma nic nowego.
- Źródło treści: zalogowany → proponowane z konta (5.6); niezalogowany → najlepsze dostępne źródło anonimowe (ustal w Etapie 0) uzupełnione filmami podobnymi do ostatnio oglądanych.

**Odkryj** (dodane 2026-12-13): świeże filmy, których jeszcze nie oglądaliśmy (bez niczego z historii), w półkach ułożonych jedna pod drugą; każdą półkę przewija się w bok.
- Półki ważniejsze mają trzy rzędy filmów: **Polecane dla Ciebie** (podobne do ostatnio oglądanych), **Polecane przez YouTube** (propozycje z konta, tylko po zalogowaniu) i **Nowe** (najnowsze filmy kanałów, które oglądasz i subskrybujesz).
- Półki tematyczne mają jeden rząd: **Wybiły się** (filmy z ostatniego tygodnia z największą liczbą wyświetleń), **Podróże i wyprawy** (twórcy w rodzaju Patecki, ojwojtek, a nie filmy przyrodnicze w stylu telewizyjnym), **Kosmos**, **Nauka**, **Technologia**, **Historia**, **Reportaże i śledztwa**, **Góry i survival**, **Motoryzacja**, **Jedzenie**, **Budowanie i majsterkowanie**.
- Tematy są dobierane do języka aplikacji (polscy twórcy po polsku, anglojęzyczni po angielsku). Odświeżenie daje kolejną porcję, a koniec półki doczytuje następne filmy.

**Muzyka** (dodane 2026-12-14; wzór: dział Muzyka w Vynox na komputer): półki z YouTube Music ułożone jedna pod drugą, każdą przewija się w bok: listy przebojów, nowe albumy i single, utwory na czasie, nowe teledyski, polecane playlisty. Tytuły półek daje YouTube Music w języku aplikacji. Utwór albo teledysk otwiera się w zwykłym odtwarzaczu, album albo playlista na ekranie playlisty. Wejście: pozycja „Muzyka” w menu bocznym (na tablecie w panelu bocznym, między Odkryj a Subskrypcjami). Wyszukiwarka otwarta z działu Muzyka szuka utworów (podpowiedź „Szukaj utworów lub wklej link”), a wyniki mają piąty filtr „Muzyka”.

**LiveTV** (dodane 2026-12-23; wzór: LiveTV w Vynox na komputer): transmisje z Twitcha bez logowania. Zakładki Na żywo, Po polsku (po angielsku „In English”), Kategorie, Obserwowane; własna wyszukiwarka kanałów i kategorii, która przyjmuje też link do Twitcha. Obserwowanie jest tylko w aplikacji (ustawienia i kopia zapasowa). Transmisja otwiera się w zwykłym odtwarzaczu, a pod obrazem zamiast komentarzy i podobnych jest czat do czytania (na tablecie obok). Reklam wklejanych w transmisję nie pokazujemy: na ten czas obraz idzie z innego źródła Twitcha, bywa że w niższej jakości. Zabezpieczeń Twitcha przed botami nie obchodzimy.

**Język list** (dodane 2026-12-13): tytuły na listach filmów są w języku aplikacji, więc po polsku widać oryginalne tytuły polskich twórców, a nie ich tłumaczenia na angielski. Wyjątki (strona kanału, playlista, chipsy Głównej bez konta): `docs/TECH_PLAN.md` 10.1.

**Wyszukiwanie:** podpowiedzi podczas pisania, historia wyszukiwań (z usuwaniem pojedynczych wpisów), filtry dostępne w NewPipe Extractor (co najmniej Wszystko / Filmy / Kanały / Playlisty) oraz „Muzyka” (utwory z YouTube Music; dodane 2026-12-14), wyniki w stylu kart.

**Ekran filmu:** odtwarzacz u góry, a pod nim tytuł, wyświetlenia i data, rząd szklanych przycisków (Ulubione, Zapisz do playlisty, Pobierz, Tylko audio, Kolejka, Kopiuj link), kanał z przyciskiem Subskrybuj, rozwijany opis (klikalne linki i znaczniki czasu), podobne filmy.

**Kanał:** baner, avatar, nazwa, liczba subskrybentów, Subskrybuj; zakładki Filmy, Shorts, Na żywo, Playlisty.

**Playlista:** nagłówek (tytuł, autor, liczba filmów), Odtwórz wszystko, Losowo, lista filmów.

**Subskrypcje:** u góry rząd avatarów kanałów, poniżej najnowsze filmy (zalogowany: z konta; niezalogowany: z lokalnych subskrypcji).

**Historia, Ulubione, Playlisty, Pobrane:** listy kart z usuwaniem przesunięciem i opcją „Cofnij”. Historia ma zakładki Filmy i Shorts (dodane 2026-10-25): obejrzane Shorts są osobno, w siatce pionowych miniatur, a dotknięcie otwiera pager od tego Shorta.

### 5.3 Odtwarzacz
- Media3 ExoPlayer. Strumienie z NewPipe: DASH (osobne wideo i audio odtwarzane razem), HLS dla transmisji na żywo, strumienie progresywne jako fallback.
- **Własne kontrolki w Compose** w stylu szkła, znikają po ok. 3 s: odtwórz/pauza, poprzedni/następny (gdy jest kolejka), pasek postępu z podglądem czasu i kolorowymi segmentami SponsorBlock, czas, przyciski: jakość, prędkość, napisy, ścieżka audio, tylko audio, PiP, pełny ekran.
- **Gesty (wyłącznie te):**
  - **dwuklik po prawej stronie** odtwarzacza → +15 s, **po lewej stronie** → −15 s (animacja „rozlewającej się” fali po tej stronie z napisem „+15 s” lub „−15 s”; szybkie kolejne dwukliki po tej samej stronie się sumują),
  - **przytrzymanie** → prędkość 2x, dopóki palec jest na ekranie (wskaźnik „2x” u góry), po puszczeniu powrót do poprzedniej prędkości,
  - **jasność (lewa 1/4 ekranu) i głośność (prawa 1/4 ekranu)**, tylko w pełnym ekranie (w trybie pionowym przeciągnięcie odtwarzacza w dół minimalizuje go do mini-playera): przesunięcie palca od krawędzi do środka wysuwa szklany pasek od tej krawędzi, a potem ruch w pionie (bez odrywania palca albo osobnym przeciągnięciem, dopóki pasek jest widoczny) zmienia poziom, a ruch z powrotem w stronę krawędzi chowa pasek. Samo pionowe przesunięcie (np. ściąganie powiadomień) niczego nie zmienia. Jasność dotyczy tylko okna aplikacji, nie systemu; głośność to głośność multimediów (przy Cast: głośność telewizora).
- **Jakość:** „Auto” (dobiera jakość do rodzaju i szybkości połączenia: Wi-Fi lub dane komórkowe) oraz ręczny wybór z listy dostępnych jakości (do 4K/HDR, jeśli są). Domyślne ustawienie osobno dla Wi-Fi i danych komórkowych.
- **Prędkość:** od 0.25x do 2x co 0.25.
- **Napisy** (rozszerzone 2026-12-05; rozpoznanie, decyzje i pytania: `docs/TECH_PLAN.md`, sekcja 9): wszystkie dostępne (także automatyczne), wyłączanie, preferowany język w ustawieniach, a do tego:
  - **Źródła i tekst** (dodane 2026-12-05): ręczne napisy mają pierwszeństwo przed automatycznymi tego samego języka. Napisy automatyczne są czyszczone: bez powtórzonych linii, złożone w kwestie (maks. 2 linie, ok. 42 znaki na linię, 1–7 s, podział przy pauzie w mowie i na końcu zdania), w trybie „Całe kwestie” (domyślnie) albo „Słowo po słowie”. Opcja „Ukrywaj opisy dźwięków” ([Muzyka], [Śmiech], [Music] itp.), domyślnie wyłączona. Encje HTML i twarde spacje zdekodowane, pełny Unicode (RTL, CJK) z czcionkami zapasowymi. Linie łamie Vynox, nie autor napisów: zbalansowane, a jednoliterowe „w, z, i, a, o, u” nie zostają na końcu linii.
  - **Odporność** (dodane 2026-12-05): błąd napisów nigdy nie zatrzymuje ani nie przeładowuje filmu, jest tylko komunikat „Nie udało się wczytać napisów” z „Spróbuj ponownie”; wygasły adres odświeża ponowna ekstrakcja, bez przerwy w odtwarzaniu. Gdy napisy są wyłączone, Vynox nie pobiera żadnych ścieżek napisów.
  - **Wybór ścieżki** (dodane 2026-12-05), gdy napisy są włączone: ręczne w preferowanym języku → automatyczne w preferowanym języku → tłumaczenie (jeśli włączone) → nic, z krótkim komunikatem o braku napisów w tym języku. Gdy gra dubbing w preferowanym języku, napisy nie włączają się same. Wybór utrzymuje się przy przejściach ekran filmu ↔ mini-player ↔ PiP ↔ Cast i przy następnym filmie w kolejce.
  - **Przycisk CC i menu** (dodane 2026-12-05): dotknięcie włącza lub wyłącza napisy (z pamięcią ostatniej ścieżki), przytrzymanie otwiera szklane menu z grupami Wyłączone, Napisy, Automatyczne, Tłumacz na… i oznaczeniem bieżącej ścieżki.
  - **Tłumaczenie automatyczne** YouTube (dodane 2026-12-05; warunkowe, bo YouTube odrzuca większość takich zapytań): z najlepszej ścieżki źródłowej (ręczna > automatyczna), etykieta np. „Polski (tłumaczenie automatyczne)”, pozycja „Tłumacz na…” z listą języków i wyszukiwarką. Jedna próba na prośbę; po odmowie zostają napisy źródłowe z komunikatem i „Spróbuj ponownie”, a Vynox przez 10 minut nie prosi o tłumaczenie sam, bo seria odmów kończy się u YouTube blokadą wszystkich napisów dla całej sieci (dopisane 2026-12-05).
  - **Wygląd** (dodane 2026-12-05): rozmiar liczony od wysokości obrazu wideo, nie okna, z osobnymi proporcjami dla trybu pionowego, pełnego ekranu i PiP (w PiP relatywnie większe, z mniejszym marginesem); w mini-playerze ukryte. Napisy mieszczą się w bezpiecznym obszarze (wycięcie aparatu, paski systemowe). Gdy widać kontrolki, sprężynowo przesuwają się nad pasek postępu i wracają po ich zniknięciu. Nie kolidują z przyciskiem „Pomiń” SponsorBlock, falą ±15 s, wskaźnikiem 2x, paskami jasności i głośności ani komunikatami. Pozycja i style od autora są respektowane, z opcją „Zawsze mój styl i pozycja”. Za tekstem nigdy rozmycie szkła, najwyżej jednolite półprzezroczyste tło. Obrót i PiP nie powodują migania ani skoku napisów; na filmie HDR biel nie razi. Styl z ustawień (5.9).
  - **Transkrypcja** (dodane 2026-12-05): szklany arkusz z kwestiami i czasami, otwierany przyciskiem pod filmem (gdy film ma napisy) i z menu napisów; bieżąca kwestia podświetlona, lista podąża za filmem do ręcznego przewinięcia, dotknięcie przenosi do tej chwili, wyszukiwarka, kopiowanie całości.
  - **Transmisje na żywo** (dodane 2026-12-05): napisy, jeśli nadawca je podaje; inaczej menu pokazuje czytelną informację zamiast pustej listy.
  - **Chromecast** (dodane 2026-12-05): na telewizor idą te same oczyszczone ścieżki i tłumaczenia (WebVTT przez pośrednika), a przy pobranych filmach napisy z plików; styl z ustawień przez `TextTrackStyle`, jeśli odbiornik go obsługuje.
  - **Dostępność i wydajność** (dodane 2026-12-05): TalkBack nie odczytuje każdej kwestii; przycisk CC ma rolę, stan i opis; przesuwanie respektuje systemowe wyłączenie animacji. Rekompozycja tylko przy zmianie kwestii, parsowanie i czyszczenie poza wątkiem głównym, pamięć podręczna per film i język, bez spadków płynności przy 4K i w PiP.
- **Ścieżka audio:** wybór, gdy film ma kilka (np. dubbing i oryginał).
- **Tylko audio:** przełącza na sam strumień audio i pokazuje miniaturę; dostępne w odtwarzaczu i jako ustawienie domyślne.
- **Pełny ekran:** przycisk oraz automatycznie po obróceniu telefonu (przełącznik w ustawieniach); tryb immersive.
- **Bufor do przodu** (dodane 2026-10-25): do 5 minut filmu, najwyżej połowa limitu pamięci Javy, żeby krótkie zaniki internetu nie zatrzymywały odtwarzania (Shorts: patrz 5.4).
- **Wznawianie:** zapisuj pozycję co kilka sekund oraz przy pauzie i zamknięciu; wznawiaj, jeśli obejrzano więcej niż 10 s i mniej niż 95%.
- **Kolejka:** „Odtwórz jako następny”, „Dodaj do kolejki”, podgląd i zmiana kolejności przeciąganiem, odtwarzanie całych playlist, autoodtwarzanie następnego filmu (przełącznik).
- **Na żywo:** znacznik NA ŻYWO i przycisk powrotu do bieżącego momentu transmisji.
- **Dźwięk:** poprawna obsługa audio focus (np. połączenie przychodzące) i pauza po odłączeniu słuchawek.
- **Mini-player:** przeciągnięcie odtwarzacza w dół zmniejsza go do szklanego paska nad dolną nawigacją (wideo, tytuł, kanał, odtwórz/pauza, zamknij). Dotknięcie lub przeciągnięcie w górę przywraca pełny widok, przesunięcie w bok zamyka. Przejście płynnie podąża za palcem (morfing kształtu i pozycji).
- **Picture-in-Picture:** automatycznie po wyjściu z aplikacji w trakcie odtwarzania (przełącznik w ustawieniach) i ręcznie przyciskiem. Akcje w oknie: −15 s, odtwórz/pauza i +15 s. Płynne wejście (source rect hint), proporcje zgodne z filmem.
- **Odtwarzanie w tle** (przełącznik w ustawieniach):
  - **włączone:** dźwięk gra po wyjściu z aplikacji i przy wygaszonym ekranie; powiadomienie multimedialne z kontrolkami i sterowanie z ekranu blokady (MediaSession),
  - **wyłączone:** po wyjściu z aplikacji odtwarzanie się pauzuje (chyba że film jest w PiP) i nie ma powiadomienia,
  - zmiana przełącznika działa od razu; uwzględnij wymagania Androida 14+ dla usług na pierwszym planie (typ `mediaPlayback` i odpowiednie uprawnienia).

### 5.4 Shorts
- Pełnoekranowy pionowy pager, autoodtwarzanie, zapętlenie, wstępne ładowanie sąsiednich filmów (bez czarnych ekranów przy przewijaniu).
- Nakładka: tytuł, kanał z przyciskiem Subskrybuj, szklane przyciski po prawej (Ulubione, Kopiuj link, ⋮).
- Dotknięcie → pauza, przytrzymanie → 2x.
- Napisy (dodane 2026-12-05): przycisk CC w kolumnie przycisków, domyślnie wyłączony, wybór zapamiętany; napisy nad tytułem, w preferowanym języku, a bez niego w języku Shorta; w widoku minimalistycznym zostają.
- Przycisk widoku minimalistycznego (dodane 2026-10-24): zostają tylko kanał i tytuł, a znikają paski, przyciski i gradient. Vynox pamięta wybór, dopóki się go nie wyłączy.
- Źródło: zalogowany → Shorts z konta; niezalogowany → najlepsze dostępne źródło anonimowe (ustal w Etapie 0), np. Shorts z subskrybowanych kanałów.
- Obejrzane Shorts trafiają do zakładki Shorts w Historii (dodane 2026-10-25), a pobrane Shorts otwierają się w pagerze z samymi pobranymi Shorts, z plików i bez internetu.
- Bufor do przodu do 1 minuty, najwyżej 1/8 limitu pamięci Javy: zapętlony Short buforuje się jako kolejne kopie, więc dłuższy zapas oznaczałby wielokrotne pobieranie tego samego Shorta.

### 5.5 Dane lokalne (Room)
Historia oglądania z pozycjami wznowienia, ulubione, własne playlisty (tworzenie, zmiana nazwy, usuwanie, kolejność), kolejka odtwarzania (przetrwa zamknięcie aplikacji), lokalne subskrypcje, historia wyszukiwań, pobrane pliki. Schemat z migracjami od pierwszej wersji.

### 5.6 Konto Google (opcjonalne)
Cel: po zalogowaniu ekran główny, Subskrypcje i Shorts pokazują treści z konta YouTube.
- Oficjalne YouTube Data API v3 najprawdopodobniej nie udostępnia rekomendacji ze strony głównej. Potwierdź to w Etapie 0. Jeśli się potwierdzi: logowanie na stronie Google w WebView, zapis wyłącznie ciasteczek sesji YouTube i zapytania do wewnętrznego API YouTube (InnerTube) uwierzytelnione sesją (np. browse `FEwhat_to_watch` dla ekranu głównego, `FEsubscriptions` dla subskrypcji). Sprawdź, jak robią to aktualne projekty open source, i przedstaw mi podejście przed implementacją.
- Hasło nigdy nie przechodzi przez kod aplikacji (wpisuje się je wyłącznie na stronie Google).
- Ciasteczka szyfrowane kluczem z Android Keystore (bez wycofanego `EncryptedSharedPreferences`), nigdy w logach, wysyłane wyłącznie do domen YouTube i Google.
- Ekran logowania z jasną informacją, że to nieoficjalna metoda, która może przestać działać. Wylogowanie usuwa sesję i wszystkie ciasteczka WebView.
- Synchronizacja historii oglądania z kontem (dodane 2026-11-29; przełącznik w ustawieniach, domyślnie wyłączony, wstrzymana historia nie idzie nigdzie): filmy oglądane w Vynox trafiają do historii YouTube razem z miejscem, w którym je przerwano, a oglądane na koncie gdzie indziej pojawiają się w Historii i wznawiają się od tamtego miejsca. Pozycja z konta wygrywa tylko wtedy, gdy zmieniła się od ostatniego odczytu; wpis usunięty z Historii nie wraca. Bez Shorts i transmisji na żywo.
- Bez logowania aplikacja działa w pełni (źródła anonimowe).
- Zbadaj, czy po zalogowaniu można odtwarzać przez sesję konta, gdy YouTube blokuje odtwarzanie anonimowe.

### 5.7 SponsorBlock
- Przełącznik w ustawieniach (domyślnie włączony) oraz lista kategorii: sponsor, autopromocja, przypomnienie o subskrypcji, intro, outro, zapowiedź, fragmenty bez muzyki w teledyskach, wypełniacz. Dla każdej kategorii: pomijaj automatycznie / pokaż przycisk „Pomiń” / ignoruj.
- Segmenty zaznaczone kolorami na pasku postępu; po automatycznym pominięciu krótki komunikat z opcją „Cofnij”.
- API `sponsor.ajay.app`, zapytania przez prefiks hasha SHA-256 identyfikatora filmu (prywatność), cache w pamięci.

### 5.8 Pobieranie
- Z ekranu filmu i z menu ⋮: wybór jakości (wideo z dźwiękiem) albo tylko audio, z szacowanym rozmiarem.
- Pobieranie w tle z powiadomieniem postępu; pauza, wznowienie, anulowanie; opcja „tylko przez Wi-Fi”.
- Napisy do pobranego filmu (dodane 2026-12-05): wybór w arkuszu „Pobierz”, domyślnie preferowany język i oryginalny język filmu, ręczne i automatyczne (czyszczone tak jak online). Zapisane w jednym formacie obok pliku, odtwarzane w trybie samolotowym, także w pagerze pobranych Shorts.
- Pobrane filmy odtwarzane offline w Vynox (ten sam odtwarzacz, ze wznawianiem; pobrane Shorts w pagerze Shorts). Ekran „Pobrane” z zajmowanym miejscem i usuwaniem.
- YouTube podaje wideo i audio osobno. Zdecyduj w planie etapu (z uzasadnieniem), czy łączysz je w jeden plik MP4, czy przechowujesz osobno i odtwarzasz razem. Eksport do folderu „Pobrane” w telefonie tylko po mojej decyzji.
- Uwzględnij ograniczenia Androida 15 dla długich zadań w tle (np. limity czasu usług typu `dataSync`).

### 5.9 Ustawienia
Ekran podzielony na szklane sekcje. Każda opcja włącz/wyłącz to **VynoxToggleSwitch** (6.5), a cały wiersz jest klikalny. Wszystko zapisywane w DataStore i działa od razu, bez restartu.

**Wygląd**
- Motyw: Ciemny (domyślny), Prawdziwa czerń (OLED), 2–3 dodatkowe gotowe motywy (zaproponuj), Własny
- Własny kolor akcentu: próbnik koloru ze spektrum barw, suwakami R, G, B, polem HEX i podglądem na żywo (przycisk, przełącznik, pasek postępu, świecąca krawędź)
- Przezroczystość szkła: suwak z podglądem na żywo
- Język: Systemowy / Polski / English

**Odtwarzanie**
- Odtwarzanie w tle
- Automatyczny PiP po wyjściu z aplikacji
- Pełny ekran po obróceniu telefonu
- Domyślna jakość: Wi-Fi / dane komórkowe (Auto lub konkretna)
- Tylko audio domyślnie
- Domyślna prędkość
- Wznawianie odtwarzania
- Autoodtwarzanie następnego filmu

**Napisy** (dodane 2026-12-05; do tej sekcji przechodzą „Napisy domyślnie” i preferowany język napisów z „Odtwarzanie”)
- Napisy domyślnie + preferowany język napisów
- Napisy automatyczne: „Całe kwestie” (domyślnie) albo „Słowo po słowie”
- Ukrywaj opisy dźwięków (domyślnie wyłączone)
- Tłumacz automatycznie na preferowany język (domyślnie wyłączone; warunkowe, patrz 5.3)
- Styl (na osobnym ekranie „Styl napisów” z przypiętym podglądem): presety Klasyczne (domyślny: biały tekst, czarny obrys, delikatny cień), Duże, Z tłem, Wysoki kontrast; rozmiar (suwak 50–200%), czcionka (Manrope, systemowa, szeryfowa, o stałej szerokości), kolor (osiem kolorów jak w ustawieniach systemowych) i krycie tekstu, krawędź (brak, obrys, cień, uniesiona, wklęsła), tło (brak albo półprzezroczyste, z kryciem), pozycja w pionie
- Zawsze mój styl i pozycja (pomija pozycję i style od autora napisów)
- Użyj ustawień systemowych: wczytuje styl napisów z Androida (CaptioningManager) jako wartości początkowe
- Podgląd na żywo na przykładowej klatce, w połowie jasnej i w połowie ciemnej
- Presety trzymają kontrast tekstu min. 4.5:1; wszystko w kopii zapasowej (Etap 15)

**SponsorBlock:** włącz/wyłącz, kategorie i akcje

**Pobieranie:** tylko przez Wi-Fi, domyślna jakość pobierania

**Powiadomienia o nowych filmach:** jak często sprawdzać (15 min / 1 h / 3 h / 6 h)

**Konto:** Zaloguj przez Google / Wyloguj, stan sesji, odtwarzanie przez konto przy blokadzie, synchronizacja historii z YouTube

**Prywatność i dane:** wstrzymaj historię oglądania, wyczyść historię oglądania, wyczyść historię wyszukiwania, wyczyść pamięć podręczną (z rozmiarem)

**Aktualizacje:** stan („Masz najnowszą wersję”, „Dostępna jest wersja …”), Sprawdzaj automatycznie, Sprawdź teraz albo Zainstaluj wersję … (5.10)

**O aplikacji:** wersja, licencje open source

### 5.10 Aktualizacje w aplikacji (dodane 2026-12-05)
Wzór: aktualizator z GymTrackerv2. Nowej wersji nie trzeba pobierać ręcznie.
- Wydania są w publicznym repo `Jaroszeek/vynox-releases` (same pliki APK i opisy wydań; decyzja z 2026-12-05), bo prywatnego repo aplikacja bez logowania nie widzi. Kod zostaje w prywatnym `Jaroszeek/vynox`.
- Przy otwarciu aplikacji (najwyżej raz na godzinę; przełącznik „Sprawdzaj automatycznie”, domyślnie włączony) i na żądanie w Ustawieniach Vynox czyta listę wydań z GitHuba. Liczy się najnowsze wydanie z tagiem `vX.Y.Z` i plikiem `.apk`, także wstępne; szkice są pomijane.
- Nowsza wersja (porównanie po `versionCode`, liczonym z wersji: 1.2.3 → 10203) pokazuje okno „Nowa wersja …” z opisem wydania: Aktualizuj albo Później. Po „Później” propozycja zostaje w Ustawieniach i wraca przy następnym uruchomieniu aplikacji.
- „Aktualizuj”: przy pierwszym razie zgoda w systemowym „Instaluj nieznane aplikacje”, potem pobranie pliku z postępem, sprawdzenie, że to nowsza wersja tej samej aplikacji podpisana tym samym kluczem, i instalacja przez instalator systemu (bez dodatkowego okna, gdy system na to pozwala). Po instalacji aplikacja się zamyka i trzeba ją otworzyć ponownie.
- Błędy mają czytelny komunikat (sieć, brak pliku w wydaniu, inny podpis, odmowa instalatora, anulowanie) i „Spróbuj ponownie” tam, gdzie to ma sens.
- Build debug nie sprawdza aktualizacji (pusty `BuildConfig.UPDATE_URL`); test z lokalnym serwerem opisuje README.

### 5.11 Układ na tablety (dodane 2026-12-13)
Wzór wyglądu: Vynox na komputer (`..\VynoxDesktop`, repo `Jaroszeek/VynoxPC`); przenosimy sam wygląd, własnym kodem w Compose.
- Od 860 dp szerokości okna (jak próg w wersji na komputer; poniżej zostaje układ telefonu):
  - **panel boczny** ze szkła zamiast dolnej wyspy i wysuwanego menu: Główna, Odkryj, Muzyka (dodane 2026-12-14), LiveTV (dodane 2026-12-23), Subskrypcje, Shorts, nagłówek „Biblioteka”, Historia, Ulubione, Playlisty, Pobrane, linia, Ustawienia, O aplikacji, a na dole konto (avatar i nazwa albo „Zaloguj się”) i numer wersji. Zaznaczenie to kropla, która przepływa między pozycjami. Przycisk ☰ zwija panel do samych ikon i zapamiętuje wybór,
  - **górny pasek** z polem wyszukiwania pośrodku (podpowiedzi rozwijają się pod nim) i przyciskiem „link ze schowka” po prawej,
  - **siatka kart** na listach filmów: tyle kolumn, ile się mieści przy karcie szerokości co najmniej 290 dp,
  - **mini-player** jako szklany kafel w prawym dolnym rogu.
- Od 1100 dp **ekran filmu w dwóch kolumnach**: odtwarzacz z opisem i komentarzami po lewej, kolejka i podobne filmy po prawej.
- Shorts zostają (wersja na komputer ich nie ma). Dział Muzyka doszedł 2026-12-14 (wcześniej: „nie dodajemy”), patrz 5.2.

---

## 6. Design system — liquid glass

### 6.1 Charakter
Futurystycznie, minimalistycznie, „premium”. Treść (miniatury, wideo) prześwituje przez szklane panele, a ruch jest płynny i elastyczny jak ciecz.

### 6.2 Kolory i motywy
- **Ciemny (domyślny):** tło prawie czarne (np. `#0A0A0C`), powierzchnie ciemnografitowe, akcent **„ciemnobiały”**, czyli złamana, lekko przygaszona biel (np. `#E6E4DF`), bez neonów. Tekst główny w złamanej bieli, drugorzędny szary.
- **Prawdziwa czerń (OLED):** tło `#000000` wszędzie (także pod paskami systemowymi), szkło mocniej przyciemnione.
- **Własny:** akcent z próbnika RGB; z akcentu wyliczana jest reszta palety (odcienie, poświata, kontrolki) z pilnowaniem kontrastu.
- Kolory zawsze z motywu (tokeny w `VynoxTheme`), nigdy wpisane na sztywno w komponentach.

### 6.3 Szkło
Wszystkie szklane elementy budujesz na wspólnej bazie `GlassSurface`:
- **rozmycie tła:** treść pod spodem jest widoczna, ale miękka,
- **półprzezroczyste wypełnienie** z lekkim zabarwieniem; przezroczystość sterowana suwakiem z ustawień, w zakresie, który zawsze zachowuje czytelność tekstu (kontrast min. 4.5:1),
- **cienka świecąca krawędź** (ok. 1 dp, gradient od koloru akcentu do przezroczystości, mocniejszy u góry),
- **delikatny refleks:** subtelny połysk przy górnej krawędzi,
- **refrakcja** (lekkie załamanie obrazu na krawędziach) w elementach głównych: dolny pasek, mini-player, główne przyciski,
- duże zaokrąglenia (20–28 dp, kształt pigułki dla pasków i przycisków), miękki cień.

Komponenty: `GlassSurface`, `GlassCard`, `GlassButton`, `GlassIconButton`, `GlassChip`, `GlassTopBar`, `GlassBottomBar`, `GlassDrawer`, `GlassBottomSheet`, `GlassDialog`, `GlassSlider`, `GlassSnackbar`, `GlassSkeleton` (szkielet ładowania z przesuwającym się połyskiem), `VynoxToggleSwitch`, `ColorPicker`.

**Wydajność:** rozmycie jest kosztowne. Ogranicz liczbę warstw rozmycia na ekranie, nie dawaj osobnego rozmycia każdej karcie w liście (karty mogą być półprzezroczyste bez rozmycia), celuj w płynne 60–120 Hz.

### 6.4 Dolny pasek w stylu Echo Music
- Wzór: komponenty UI aplikacji Echo Music:
  https://github.com/EchoMusicApp/Echo-Music/tree/main/app/src/main/kotlin/com/music/echo/ui/component
  W Etapie 0 sklonuj repo do `..\_ref\` (`git clone --depth 1`), przejrzyj pasek nawigacji i powiązane komponenty, opisz mi w kilku punktach ich styl (kształt, rozmycie, wskaźnik zaznaczenia, animacje) i zaproponuj adaptację dla Vynox.
- Odtwórz styl i zachowanie własnym kodem, nie kopiuj plików 1:1. Jeśli chcesz przenieść konkretny fragment, najpierw sprawdź licencję repo i zachowaj wymagane informacje o autorach.
- Kształt: pływająca szklana pigułka z marginesem od krawędzi ekranu i nad paskiem gestów systemu; środkowy przycisk (Główna) wyróżniony.
- Wskaźnik zaznaczenia „przepływa” między przyciskami jak kropla: rozciąga się w trakcie ruchu i wraca do kształtu (animacja sprężynowa).
- Pasek chowa się przy przewijaniu w dół i wraca przy przewijaniu w górę; mini-player dokuje tuż nad nim.

### 6.5 VynoxToggleSwitch
Własny przełącznik w stylu ToggleSwitch: szklany tor w kształcie pigułki i kciuk z delikatną poświatą w kolorze akcentu. Przy przełączeniu kciuk przesuwa się ze sprężystym rozciągnięciem (efekt cieczy), a tor wypełnia się akcentem. Wibracja przy zmianie, pełna dostępność (rola przełącznika, stan, opis).

### 6.6 Ruch: „rozlewanie się”
- Animacje sprężynowe zamiast liniowych.
- Menu ⋮, dialogi i bottom sheety „rozlewają się” z miejsca dotknięcia.
- Shared element transitions: miniatura z listy → odtwarzacz oraz mini-player ↔ pełny odtwarzacz.
- Fala po dwukliku, płynny wskaźnik w dolnym pasku, menu boczne wysuwane z lekkim rozciągnięciem.
- Szanuj systemowe ustawienie wyłączenia animacji.

### 6.7 Typografia i ikony
- Nowoczesny krój bezszeryfowy: zaproponuj 2 opcje w Etapie 2; czcionki dołączone do aplikacji jako zasoby.
- Jeden spójny zestaw ikon (np. Material Symbols Rounded).

### 6.8 Ikona i ekran startowy
- Oryginalne logo Vynox: stylizowane „V” jak ze szkła (półprzezroczyste, z refleksem i świecącą krawędzią) na prawie czarnym tle, w złamanej bieli. Własny projekt, niepodobny do logo YouTube ani innych aplikacji.
- Ikona adaptacyjna (warstwy foreground i background) oraz warstwa monochromatyczna (ikony z motywem), wszystko jako wektory.
- Ekran startowy przez natywne API SplashScreen: logo z krótką animacją „rozlania się” przy przejściu do aplikacji.

---

## 7. Wymagania techniczne (minSdk 35)
- Edge-to-edge (wymuszone od targetSdk 35) i poprawne insety wszędzie: paski systemowe, wycięcie aparatu, klawiatura.
- Predictive back z animacją.
- Tylko niezbędne uprawnienia: `INTERNET`, `POST_NOTIFICATIONS` (pytaj w kontekście, np. przy pierwszym pobieraniu), `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` i to, czego wymaga wybrany mechanizm pobierania. Dla aktualizacji w aplikacji (5.10): `REQUEST_INSTALL_PACKAGES` i `UPDATE_PACKAGES_WITHOUT_USER_ACTION`.
- PiP: `supportsPictureInPicture`, zmiany rozmiaru i konfiguracji bez restartu Activity.
- Język aplikacji niezależny od systemu (per-app language, `locales_config`).
- Build release z R8 i regułami ProGuard dla NewPipe Extractor oraz jego zależności (np. silnika JavaScript). Sprawdź, czego wymagają.
- Testy jednostkowe: parser linków, mapowanie NewPipe → modele domenowe, logika wyboru jakości, logika SponsorBlock.

## 8. Czego nie robić
- Nie dodawaj analityki, telemetrii, reklam, Firebase ani Google Play Services bez mojej zgody. (Wyjątek uzgodniony 2026-10-17: Google Cast SDK w Etapie 17, tylko do Chromecasta.)
- Nie wysyłaj danych nigdzie poza YouTube/Google i SponsorBlock (inne serwisy tylko po mojej zgodzie). (Wyjątek z 2026-12-05: GitHub, wyłącznie pytanie o nowe wydania i pobranie pliku APK, patrz 5.10.)
- Nie implementuj funkcji spoza tej specyfikacji bez pytania. Pomysły dopisuj do sekcji 10.
- Nie używaj wycofanych API. Przy wątpliwościach sprawdź dokumentację.

---

## 9. Plan etapów

### Etap 0: Rozpoznanie i plan techniczny (bez kodu aplikacji)
- Sprawdź projekt utworzony w Android Studio: wersje AGP, Kotlina i Gradle, minSdk 35, package `pl.vynox.app`.
- Ustal aktualny stan i wersje: NewPipe Extractor (najnowszy release, czy YouTube działa, czy i jak trzeba zaimplementować `PoTokenProvider`; sprawdź, jak robią to aktualne aplikacje, np. NewPipe), Media3 (w tym `ui-compose`), Backdrop (Kyant0/AndroidLiquidGlass), nawigacja, Hilt, Room, Coil.
- Zbadaj: anonimowe źródła ekranu głównego i Shorts, logowanie przez WebView + InnerTube (5.6), mechanizm pobierania zgodny z Androidem 15.
- Przejrzyj komponenty Echo Music (6.4).
- Wynik: `docs/TECH_PLAN.md` z ryzykami, wybranymi rozwiązaniami (z uzasadnieniem), listą bibliotek z wersjami i pytaniami do mnie.
- **Gotowe, gdy** zaakceptuję plan.

### Etap 1: Fundament
- Version catalog, bazowe zależności, Hilt, struktura pakietów (sekcja 4), model wszystkich ustawień z 5.9 w DataStore (na razie bez działania funkcji), szkielet Room, `.gitignore`, `README.md`. Zapytaj mnie o plik `LICENSE` (GPL-3.0).
- **Gotowe, gdy** aplikacja buduje się i uruchamia z pustym ekranem w `VynoxTheme`, a repo git ma pierwszy commit.

### Etap 2: Design system
- Motywy (Ciemny, OLED, gotowe, Własny), tokeny kolorów, kształtów i typografii, przezroczystość z ustawień.
- Wszystkie komponenty z 6.3–6.5 i próbnik koloru.
- Ekran „Galeria komponentów” (tylko w buildzie debug) do podglądu na różnych tłach.
- **Gotowe, gdy** zmiana motywu, akcentu i przezroczystości działa na żywo w galerii, a komponenty mają `@Preview`.

### Etap 3: Nawigacja i ustawienia
- Górny pasek, dolny pasek, menu boczne, NavHost z ekranami-zaślepkami, edge-to-edge, predictive back.
- Pełny ekran ustawień z `VynoxToggleSwitch` i zmianą języka.
- **Gotowe, gdy** da się przejść przez wszystkie ekrany, ustawienia przetrwają restart, a język zmienia się bez restartu.

### Etap 4: Warstwa YouTube (NewPipe Extractor)
- Inicjalizacja, Downloader na OkHttp, `PoTokenProvider` (jeśli wymagany), parser wszystkich linków z 5.1, pobieranie informacji o filmie i strumieni, wyszukiwania i podpowiedzi, kanałów, playlist i podobnych filmów; mapowanie na modele domenowe i obsługa błędów.
- Testy jednostkowe parsera i mapowania.
- Ekran debug (tylko w buildzie debug): wklejasz link i widzisz odczytane dane oraz listę strumieni.
- **Gotowe, gdy** dane i strumienie wczytują się dla filmu, Shorts, transmisji na żywo i playlisty.

### Etap 5: Odtwarzacz
- `PlaybackService` (MediaSessionService + ExoPlayer), `PlayerConnection`, ekran filmu z własnymi kontrolkami, DASH i HLS, jakość (Auto + ręczna), prędkość, napisy, ścieżki audio, tylko audio, pełny ekran z auto-obrotem, transmisje na żywo.
- Otwieranie filmów z linku w wyszukiwarce i z przycisku schowka.
- **Gotowe, gdy** film z linku odtwarza się bez reklam, a wszystkie opcje odtwarzacza działają.

### Etap 6: Gesty, mini-player, PiP, tło
- Gesty z 5.3, mini-player z morfingiem, PiP (automatyczny i ręczny, z akcjami), odtwarzanie w tle według przełącznika z powiadomieniem, wznawianie, kolejka i autoodtwarzanie.
- **Gotowe, gdy** przejścia ekran filmu ↔ mini-player ↔ PiP ↔ tło nie przerywają odtwarzania, a przełącznik tła zmienia zachowanie od razu.

### Etap 7: Ekrany treści
- Ekran główny (źródło anonimowe), wyszukiwanie, pełny ekran filmu, kanał, playlista; nieskończone przewijanie, odświeżanie, szkielety ładowania, stany pustki i błędów.
- **Gotowe, gdy** da się przeglądać i oglądać filmy bez wklejania linków.

### Etap 8: Shorts
- Zakres: 5.4 oraz półka Shorts na ekranie głównym.
- **Gotowe, gdy** przewijanie Shorts jest płynne i bez czarnych ekranów.

### Etap 9: Biblioteka
- Historia, Ulubione, Playlisty, lokalne subskrypcje i zakładka Subskrypcje bez konta, ekrany z menu bocznego.
- **Gotowe, gdy** wszystkie dane zapisują się w Room i przetrwają restart.

### Etap 10: SponsorBlock
- Zakres: 5.7.
- **Gotowe, gdy** segmenty są widoczne na pasku postępu, a pomijanie działa zgodnie z ustawieniami kategorii.

### Etap 11: Pobieranie
- Zakres: 5.8.
- **Gotowe, gdy** pobrany film odtwarza się w trybie samolotowym, postęp widać w powiadomieniu, a pauza i wznowienie działają.

### Etap 12: Konto Google
- Zakres: 5.6. Logowanie, szyfrowana sesja, feedy z konta (Główna, Subskrypcje, Shorts), wylogowanie, obsługa wygaśnięcia sesji, powrót do źródeł anonimowych.
- **Gotowe, gdy** po zalogowaniu ekran główny pokazuje proponowane z mojego konta, a po wylogowaniu nie zostają żadne dane sesji.

### Etap 13: Ikona i ekran startowy
- Zakres: 6.8.
- **Gotowe, gdy** ikona dobrze wygląda w launcherze (także jako ikona z motywem), a ekran startowy płynnie przechodzi w aplikację.

### Etap 14: Szlif i wydanie
- Wydajność (rozmycie, listy, czas startu), dostępność (TalkBack, kontrast, wielkość pól dotyku), komplet tłumaczeń PL/EN, przegląd komunikatów błędów, build release z R8, README z instrukcją budowania.
- Przeprowadź mnie przez utworzenie klucza do podpisywania APK (hasła wpisuję sam, klucz nie trafia do repo).
- **Gotowe, gdy** podpisany release APK instaluje się i działa na czystym emulatorze.

### Etapy po wydaniu (wybrane z sekcji 10, 2026-10-17)

### Etap 15: Kopia zapasowa i import subskrypcji
- Eksport i import danych do pliku wybranego przez użytkownika (historia, ulubione, playlisty, lokalne subskrypcje, historia wyszukiwań, ustawienia); bez sesji konta i bez pobranych plików.
- Import subskrypcji z YouTube (Google Takeout, `subscriptions.csv`) i z NewPipe (eksport subskrypcji JSON).
- **Gotowe, gdy** kopia z jednej instalacji przywraca dane w drugiej, a subskrypcje z obu źródeł pojawiają się w zakładce Subskrypcje.

### Etap 16: Komentarze pod filmem
- Komentarze na ekranie filmu (z NewPipe): sortowanie, odpowiedzi, przewijanie bez końca, stany ładowania i błędów, w stylu szkła.
- **Gotowe, gdy** komentarze i odpowiedzi wczytują się dla zwykłych filmów, a filmy z wyłączonymi komentarzami pokazują czytelną informację.

### Etap 17: Chromecast
- Wysyłanie filmu na urządzenie Cast z odtwarzacza (Google Cast SDK; zgoda na Google Play Services tylko na potrzeby tej funkcji), przełączanie między telefonem a telewizorem bez utraty pozycji.
- **Gotowe, gdy** film odtwarza się na urządzeniu Cast, a sterowanie z telefonu działa.

### Etap 18: Powiadomienia o nowych filmach (zlecone 2026-10-24)
- Dzwonek przy kanale (obok Subskrybuj na stronie kanału i na ekranie filmu): powiadomienia tylko z wybranych kanałów, bez Shorts. Sprawdzanie w tle co 15 min / 1 h / 3 h / 6 h (wybór w ustawieniach), dotknięcie powiadomienia otwiera film.
- **Gotowe, gdy** nowy film kanału z dzwonkiem daje powiadomienie z miniaturą, a wyłączenie wszystkich dzwonków usuwa zadanie w tle.

---

### Etapy zlecone 2026-10-25 (z listy otwartych ograniczeń)

### Etap 19: Shorts
- Obejrzane Shorts w osobnej tabeli i w zakładce Shorts w Historii (siatka, dotknięcie otwiera pager, usuwanie przesunięciem z „Cofnij”; wstrzymanie i czyszczenie historii oraz kopia zapasowa obejmują też Shorts).
- Pobrane Shorts w pagerze z samymi pobranymi Shorts (od wybranego, potem od ostatnio pobranych), z plików i bez sieci.
- Bufor do przodu w odtwarzaczu Shorts (5.4).
- **Gotowe, gdy** obejrzany Short jest w Historii, pobrane Shorts przewijają się w trybie samolotowym, a przewijanie Shorts zostaje płynne.

### Etap 20: Chromecast: napisy i pobrane filmy
- Napisy na telewizorze (te wybrane w odtwarzaczu) oraz pobrane filmy wysyłane na telewizor z plików w telefonie (przez pośrednika), a nie z sieci.
- **Gotowe, gdy** odbiornik testowy (Shaka Player w Chrome) pokazuje napisy, a pobrany film gra na nim z pliku bez zapytań do YouTube.

### Etap 21: Konto i powiadomienia
- Po zalogowaniu import subskrypcji (Google Takeout, NewPipe) subskrybuje kanały także na koncie YouTube: automatycznie, w tle, ok. 1 kanał na 2 s, z pominięciem już subskrybowanych.
- Premiery i zapowiedziane transmisje z kanałów z dzwonkiem: powiadomienie przy zapowiedzi („Zaplanowano na …”) i drugie przy starcie.
- **Gotowe, gdy** zaimportowane kanały widać w subskrypcjach konta, a zapowiedziana premiera daje oba powiadomienia.

### Etap 22: Profil bazowy
- Osobny moduł generujący profil bazowy (Baseline Profile) dołączany do buildu release, żeby przyspieszyć start i pierwsze przewijanie.
- **Gotowe, gdy** release zawiera profil, a czas startu na czystym emulatorze jest zmierzony przed zmianą i po niej.

---

### Etap zlecony 2026-11-29

### Etap 23: Synchronizacja historii z kontem
- Zakres: 5.6 (synchronizacja historii oglądania), tak samo jak w wersji na komputer (VynoxPC). Na konto: zgłoszenia pod adresy statystyk z odpowiedzi odtwarzacza dla zalogowanego (`/api/stats/playback` dopisuje film do historii, `/api/stats/watchtime` z `final=1` zapisuje pozycję). Z konta: pierwsza strona `FEhistory` przy starcie, powrocie do aplikacji, otwarciu filmu i wejściu w Historię, najwyżej raz na minutę.
- **Gotowe, gdy** film oglądany w Vynox pokazuje się w historii YouTube z miejscem przerwania, a film przerwany na YouTube wznawia się w Vynox od tego miejsca.

---

### Etap zlecony 2026-12-05

### Etap 24: Aktualizacje w aplikacji
- Zakres: 5.10 oraz numer wersji na dole menu bocznego. `versionCode` liczony z `versionName` w `app/build.gradle.kts`, żeby dało się go porównać z tagiem wydania.
- **Gotowe, gdy** starsza wersja sama proponuje nowszą, pobiera ją i instaluje bez ręcznego pobierania pliku APK.

---

### Etapy zlecone 2026-12-05: najlepsze napisy (plan w `docs/TECH_PLAN.md`, sekcja 9; zaakceptowany 2026-12-05, odpowiedzi na 9.9: wszędzie A)

Cel: napisy lepsze niż w oficjalnej aplikacji YouTube: czytelne w każdej scenie i każdym trybie (pionowy, pełny ekran, PiP, Cast, offline), z czystym tekstem także przy napisach automatycznych, sensowne od razu i nigdy niepsujące odtwarzania. Przed każdym etapem obowiązują odpowiedzi na pytania z `docs/TECH_PLAN.md` 9.9.

### Etap 25: Napisy: źródła, czyste kwestie, wybór i wygląd (dodane 2026-12-05)
- Zakres: 5.3 (Napisy) bez tłumaczenia, stylu z ustawień, pobranych i Cast. Ścieżki w json3 z własnym parserem i czyszczeniem napisów automatycznych, łamanie linii, obsługa błędów z „Spróbuj ponownie” i odświeżaniem adresu, reguła wyboru ścieżki (z dubbingiem), nowy renderer w stylu „Klasyczne” (skala od obrazu, bezpieczny obszar, kolizje, pozycje autora, HDR), przycisk CC i szklane menu, transmisje na żywo, napisy przy odtwarzaniu przez konto.
- Testy jednostkowe: parser i czyszczenie na prawdziwych próbkach (fixtures), łamanie linii z polskimi jednoliterowymi wyrazami, tabela wyboru ścieżki (ręczne, automatyczne, tłumaczenie, dubbing).
- **Gotowe, gdy** napisy automatyczne nie mają powtórzonych linii, polski film z napisami PL włącza je sam według ustawień, napisy nie kolidują z kontrolkami i nakładkami, a błąd napisów nie rusza filmu.

### Etap 26: Napisy: ustawienia, styl i tłumaczenie (dodane 2026-12-05)
- Zakres: sekcja „Napisy” w ustawieniach (5.9) z presetami, podglądem na żywo i ustawieniami systemowymi, tryb „Słowo po słowie”, „Ukrywaj opisy dźwięków”, „Zawsze mój styl i pozycja”, kopia zapasowa. Tłumaczenie automatyczne (5.3) tylko wtedy, gdy YouTube je udostępnia; inaczej opisane i pominięte.
- Testy jednostkowe: kontrast presetów (min. 4.5:1), tryb „Słowo po słowie”.
- **Gotowe, gdy** styl zmienia się na żywo, a film bez polskich napisów daje się oglądać z tłumaczeniem (o ile YouTube je udostępnia).

### Etap 27: Napisy: offline, Chromecast, Shorts, transkrypcja (dodane 2026-12-05)
- Zakres: napisy w pobranych (5.8; o schemat bazy najpierw pytanie, potem migracja z testem instrumentalnym), napisy na telewizorze z oczyszczonych kwestii i ze stylem (5.3, Chromecast).
- Tylko po decyzji użytkownika: napisy w Shorts (przycisk na nakładce, domyślnie wyłączony, napisy nad tytułem) oraz szklany arkusz „Transkrypcja” (kwestie z czasami i podświetleniem bieżącej, samo przewijanie do ręcznego przewinięcia, dotknięcie przenosi do momentu, wyszukiwarka, kopiowanie).
- Testy: generator WebVTT dla Cast (jednostkowy), migracja bazy (instrumentalny).
- **Gotowe, gdy** pobrany film ma napisy w trybie samolotowym, a na telewizorze napisy wyglądają jak w telefonie.

---

### Etapy zlecone 2026-12-13

### Etap 28: Odkryj i nowe odświeżanie (dodane 2026-12-13)
- Zakres: zakładka „Odkryj” (5.2) w dolnej wyspie, półki z własnego źródła (propozycje z historii i z konta, nowe filmy oglądanych kanałów, wyszukiwanie YouTube z filtrem daty), bez filmów z historii oglądania; odświeżanie Głównej i półek dające inne filmy.
- Testy jednostkowe: kolejność i filtrowanie półek (obejrzane, limit na kanał, świeżość), odświeżanie bez powtórek, zapytania tematów dla obu języków.
- **Gotowe, gdy** „Odkryj” pokazuje półki bez obejrzanych filmów, a odświeżenie Głównej i „Odkryj” daje inne filmy niż przed chwilą.

### Etap 29: Układ na tablety (dodane 2026-12-13)
- Zakres: 5.11. Panel boczny, górny pasek z wyszukiwarką, siatka kart, ekran filmu w dwóch kolumnach, mini-player w rogu; układ telefonu bez zmian.
- **Gotowe, gdy** na tablecie (emulator 1280×800 dp) aplikacja wygląda jak Vynox na komputer, a na telefonie nic się nie zmienia.

---

### Etap zlecony 2026-12-14

### Etap 30: Muzyka (dodane 2026-12-14)
- Zakres: dział Muzyka z 5.2, tak jak w wersji na komputer: półki z YouTube Music, pozycja w menu bocznym i w panelu bocznym tabletu, wyszukiwanie utworów.
- Testy jednostkowe: parser półek i wyników wyszukiwania na prawdziwych odpowiedziach YouTube Music.
- **Gotowe, gdy** dział Muzyka pokazuje półki, utwór z półki się odtwarza, album otwiera listę utworów, a wyszukiwarka w Muzyce znajduje utwory.

---

### Etap zlecony 2026-12-23

### Etap 31: LiveTV (dodane 2026-12-23)
- Zakres: LiveTV z 5.2, tak jak w wersji na komputer: listy, kategorie, wyszukiwanie, obserwowane, odtwarzanie bez reklam, czat, linki do Twitcha.
- Testy jednostkowe: listy odtwarzania, wybór jakości, parser kanałów i czatu, linki.
- **Gotowe, gdy** transmisja gra bez logowania, czat się przewija, a obserwowany kanał jest w zakładce Obserwowane.

---

## 10. Pomysły na później (nie realizuj bez mojej decyzji)
- Widżet na ekran główny.
- Podwójne napisy (dwa języki naraz) (dodane 2026-12-05).

---

## Postęp
Po każdym etapie zaznacz `[x]`, dopisz datę i 1–2 zdania (co zrobione, co odłożone).

- [x] Etap 0: Rozpoznanie i plan techniczny — 2026-10-14: plan w `docs/TECH_PLAN.md` zaakceptowany (decyzje w sekcji 7: strumienie z NewPipe + ponowna ekstrakcja, Room 3, pobrane tylko w aplikacji). Echo Music sklonowane do `..\_ref\Echo-Music`.
- [x] Etap 1: Fundament — 2026-10-14: toolchain (AGP 9.4.1, Gradle 9.8.1, Kotlin 2.4.21, SDK 37), Hilt, model wszystkich ustawień w DataStore z testami, szkielet Room 3, LICENSE GPL-3.0, pierwszy commit. Gotowe motywy dojdą do modelu w Etapie 2, a język aplikacji trzyma `LocaleManager` (decyzja 6 w planie).
- [x] Etap 2: Design system — 2026-10-14: 7 motywów (Ciemny, OLED, Północ, Bursztyn, Szałwia, Ametyst, Własny) z paletą liczoną z akcentu i testami kontrastu, Manrope, komponenty szkła na Backdrop z hostem nakładek, galeria tylko w debug. Predictive back dla nakładek odłożony do Etapu 3.
- [x] Etap 3: Nawigacja i ustawienia — 2026-10-14: Navigation 3 z osobnymi stosami zakładek i predictive back, paski chowane przy przewijaniu, menu boczne, pełny ekran ustawień (5.9), język przez LocaleManager bez restartu, zaślepki ekranów. Odłożone: czyszczenie historii oglądania (Etap 9), otwieranie linków ze schowka (Etap 5).
- [x] Etap 4: Warstwa YouTube — 2026-10-14: NewPipe Extractor v0.26.5 za interfejsami (StreamResolver, SearchSource, ChannelSource, PlaylistSource), parser linków z 5.1, mapowanie i błędy z testami, zapytania do googlevideo jak w NewPipe, ekran debug z testem trwałości (na emulatorze bez 403). PoTokenProvider niepotrzebny w v0.26.5.
- [x] Etap 5: Odtwarzacz — 2026-10-14: `PlaybackService` (Media3 1.11.1) z MediaController, jeden manifest DASH ze wszystkimi jakościami (Auto z adaptacją, ręczna, domyślna osobno dla Wi-Fi i komórki), HLS dla transmisji, napisy, ścieżki audio, prędkość, tylko audio, pełny ekran z auto-obrotem, odświeżanie adresu po 403 bez przerwy. Ekran filmu jako globalna nakładka, linki z wyszukiwarki i schowka. Odłożone: opis, podobne i pozostałe przyciski ekranu filmu (Etap 7), przełącznik tła i PiP (Etap 6).
- [x] Etap 6: Gesty, mini-player, PiP, tło — 2026-10-14: dwuklik ±15 s z falą, przytrzymanie 2x, jasność w pełnym ekranie, mini-player zwijany za palcem (skalowana warstwa wideo), PiP automatyczny i ręczny z akcjami, przełącznik tła bez powiadomienia, kolejka w Room (przeciąganie, playlisty z linku, autoodtwarzanie podobnych), wznawianie i historia oglądania z migracją bazy 1→2. Odłożone: dodawanie do kolejki z kart filmów (Etap 7), ekran Historii (Etap 9).
- [x] Etap 7: Ekrany treści — 2026-10-14: Główna (chipsy: Dla Ciebie z podobnych do obejrzanych, Na żywo, Muzyka, Gry, Podcasty, Filmy), wyszukiwarka (podpowiedzi, historia z usuwaniem, filtry, wyniki), ekran filmu z opisem (linki, znaczniki czasu) i podobnymi, kanał z zakładkami, playlista (Odtwórz wszystko, Losowo), karty z menu ⋮ i paskiem obejrzenia, przewijanie bez końca, odświeżanie, szkielety, stany błędów. Daty „X temu” formatowane w języku aplikacji. Odłożone: półka Shorts (Etap 8), Subskrybuj, Ulubione, Playlisty, Pobierz w menu (Etapy 9 i 11).
- [x] Etap 8: Shorts — 2026-10-15: pionowy pager z osobnym odtwarzaczem i PreloadManagerem (decyzja: Shorts poza wspólnym odtwarzaczem), sekwencja z InnerTube `reel/*` z tytułami z oEmbed, pierwsza klatka zamiast czarnego ekranu, dotknięcie = pauza, przytrzymanie = 2x, półki Shorts na Głównej, linki i karty Shorts otwierają pager, górny pasek na Shorts można zsunąć w górę do połowy (dotknięcie przywraca), a pole wyszukiwania jest w górnym pasku zamiast tytułu. Odłożone: Subskrybuj i Ulubione na nakładce (Etap 9), Shorts w historii.
- [x] Etap 9: Biblioteka — 2026-10-15: Room v3 (ulubione, playlisty, subskrypcje), Historia, Ulubione i Playlisty z usuwaniem przesunięciem i „Cofnij”, własne playlisty (tworzenie, nazwa, kolejność przeciąganiem, usuwanie), „Zapisz do playlisty” i Ulubione w menu ⋮, na ekranie filmu i na Shorts, Subskrybuj (kanał, film, Shorts) i zakładka Subskrypcje z RSS kanałów i półką Shorts. Odłożone: testy migracji (instrumentalne, Etap 14).
- [x] Etap 10: SponsorBlock — 2026-10-15: segmenty z sponsor.ajay.app przez prefiks SHA-256 z cache w pamięci, automatyczne pomijanie w usłudze (także w tle) z komunikatem i „Cofnij”, przycisk „Pomiń” dla kategorii z przyciskiem, kolorowe segmenty na pasku postępu, wyłączony SponsorBlock nie wysyła zapytań.
- [x] Etap 11: Pobieranie — 2026-10-16: zadanie user-initiated w JobScheduler przerabia kolejkę z Room (kawałki `range` po 2 MB, wznawianie od długości pliku, ponowna ekstrakcja przy 403, „tylko przez Wi-Fi” jako warunek sieci), arkusz „Pobierz” z jakościami i rozmiarem (z ekranu filmu i menu ⋮), powiadomienie z postępem, Wstrzymaj i Anuluj, ekran Pobrane (zajęte miejsce, wznawianie, usuwanie z „Cofnij”), odtwarzanie offline z dwóch plików w tym samym odtwarzaczu. Odłożone: pobrane Shorts grają w zwykłym odtwarzaczu, nie w pagerze.
- [x] Etap 12: Konto Google — 2026-10-16: logowanie na stronie Google w WebView (bez wstrzykiwania kodu) z wyborem kanału, sesja zaszyfrowana kluczem z Keystore, zapytania tylko do youtube.com (SAPISIDHASH jak w yt-dlp), Główna, Subskrypcje i Shorts z konta, „Subskrybuj” na koncie, wygaśnięcie sesji z powrotem do źródeł anonimowych, wylogowanie czyści wszystko. Odtwarzanie przez konto przy blokadzie (klient TV) przetestowane tylko testami jednostkowymi. Odłożone: wysyłanie historii oglądania do YouTube (poza specyfikacją).
- [x] Etap 13: Ikona i ekran startowy — 2026-10-17: logo „V” z dwóch szklanych ostrzy (półprzezroczyste wypełnienie, świecąca krawędź, refleks, jaśniejsze nałożenie u dołu) jako ikona adaptacyjna z warstwą monochromatyczną, wszystko w wektorach (usunięte szablonowe bitmapy); natywny ekran startowy z przejściem, w którym logo rośnie, rozmywa się i znika; to samo „V” w powiadomieniu odtwarzania. Ikona z motywem nie była sprawdzana w launcherze emulatora.
- [x] Etap 14: Szlif i wydanie — 2026-10-17: release z R8 (7,3 MB zamiast 52 MB, start ok. 0,36 s), podpis kluczem użytkownika z `keystore.properties` spoza repo, podpisany APK sprawdzony na czystym emulatorze (Główna, odtwarzanie, Shorts, ekran startowy, ikona), instrumentalny test migracji bazy 1→4, jedna reguła etykiet jakości w odtwarzaczu i pobieraniu, poprawki dostępności i komunikatów, komplet tłumaczeń, README, nowa ikona „Polerowane szkło” (wybrana z trzech wariantów). Wydania na GitHub zawierają odtąd podpisany APK release (bez ekranów debug). Odłożone: profil bazowy (wymaga osobnego modułu), ocena płynności na prawdziwym telefonie.
- [x] Etap 15: Kopia zapasowa i import subskrypcji — 2026-10-17: eksport i import jednego pliku JSON przez systemowy wybór pliku (historia, ulubione, playlisty, lokalne subskrypcje, historia wyszukiwań, ustawienia; bez sesji konta i pobranych plików), import dokłada dane zamiast kasować, jeden przycisk rozpoznaje kopię Vynox, Google Takeout (CSV) i eksport NewPipe (JSON), avatary zaimportowanych kanałów dociągane w tle. Odłożone: import subskrypcji prosto na konto YouTube (po zalogowaniu trafiają do lokalnych).
- [x] Etap 16: Komentarze pod filmem — 2026-10-17: karta „Komentarze” z liczbą i podglądem pod opisem, szklany arkusz z sortowaniem Najlepsze/Najnowsze, przewijaniem bez końca, odpowiedziami rozwijanymi pod komentarzem („Pokaż więcej odpowiedzi”), przypięciem, sercem od twórcy, „edytowany”, klikalnymi linkami i znacznikami czasu; wyłączone komentarze mają czytelny komunikat. Odstępstwo: komentarze z własnego parsera InnerTube zamiast NewPipe (NewPipe v0.26.5 gubi avatary).
- [x] Etap 17: Chromecast — 2026-10-18: przycisk Cast w odtwarzaczu, `CastPlayer` z Media3 przenosi film na urządzenie Cast i z powrotem bez utraty pozycji, plansza „Odtwarzanie na urządzeniu Cast” i sterowanie z telefonu (odtwórz/pauza, przewijanie, prędkość, kolejka, SponsorBlock, ekran blokady). Telewizor pobiera film przez pośrednika w telefonie (DASH do 1080p+, transmisje HLS), sprawdzonego Shaka Playerem w Chrome; samego Chromecasta nie testowaliśmy (brak urządzenia). Nowe uprawnienie `WAKE_LOCK` tylko na czas sesji Cast. Odłożone: napisy na telewizorze, pobrane filmy grają na TV z sieci.
- Poprawka 2026-10-18 (0.17.1–0.17.2): jasność i głośność w pełnym ekranie dopiero po wysunięciu paska przesunięciem od krawędzi (ruch z powrotem do krawędzi go chowa), żeby ściąganie powiadomień nie zmieniało jasności.
- [x] Etap 18: Powiadomienia o nowych filmach — 2026-10-24: dzwonek przy kanale (tabela `channel_notifications`, migracja bazy 4→5, także w kopii zapasowej), okresowe zadanie w JobScheduler czyta RSS kanałów z dzwonkiem (działa też po zalogowaniu) i porównuje z datą najnowszego znanego filmu, powiadomienie z miniaturą 16:9 otwiera film; częstotliwość w ustawieniach, zgoda na powiadomienia przy pierwszym dzwonku. Odłożone: premiery i transmisje zapowiedziane z wyprzedzeniem mogą nie dać powiadomienia (RSS podaje datę zapowiedzi).
- Poprawka 2026-10-24 (0.18.1): w Shorts nie da się już zsunąć górnego paska do połowy; nowy przycisk widoku minimalistycznego (tylko kanał i tytuł, bez pasków, przycisków i gradientu) zapamiętany w ustawieniach.
- Poprawka 2026-10-25 (0.18.2): odtwarzacz trzyma do 5 min filmu do przodu (limit: połowa pamięci Javy). Przyczyna zacięć: manifest DASH w adresie `data:` Media3 brało za plik lokalny i dociągało bufor dopiero po spadku do ok. 1 s. Odtwarzacz Shorts bez zmian.
- [x] Etap 19: Shorts — 2026-10-25: obejrzane Shorts w osobnej tabeli (migracja bazy 5→6, także w kopii zapasowej, wstrzymaniu i czyszczeniu historii) i w zakładce Shorts w Historii (siatka, dotknięcie otwiera pager, usuwanie z „Cofnij”); pobrane Shorts przewijają się w pagerze z samych plików, także w trybie samolotowym; odtwarzacz Shorts trzyma do 1 min do przodu (1/8 pamięci Javy). Przy okazji arkusz „Pobierz” przestał gubić to, że film jest Shortem. Odłożone: Shorts pobrane przed 0.19.0 mają w bazie zwykły film, więc dalej grają w zwykłym odtwarzaczu.
- [x] Etap 20: Chromecast: napisy i pobrane filmy — 2026-10-25: napisy z YouTube idą na telewizor jako ścieżki WebVTT przez pośrednika (jedna na język, zwykłe przed automatycznymi), a menu napisów działa w trakcie Cast dzięki własnemu `CastTrackSelector` (wybór i preferowany język jak w telefonie). Pobrane filmy telefon podaje z plików razem z manifestem zapisanym przy pobieraniu i miniaturą; w Shaka Player w Chrome napisy pokazały się zgodnie z czasem, a pobrany film zagrał z samych plików (telefon wysłał 719 kB, odebrał 36 kB). Odłożone: filmy pobrane przed 0.20.0 dalej grają na telewizorze z sieci; prawdziwego Chromecasta nadal nie testowaliśmy.
- [x] Etap 21: Konto i powiadomienia — 2026-10-25: po zalogowaniu import z Takeout i NewPipe zleca jednorazowe zadanie w JobScheduler, które subskrybuje kanały na koncie (1 na 2 s, bez już subskrybowanych, tylko na koncie z chwili importu); zapowiedź premiery lub transmisji z kanału z dzwonkiem (0 wyświetleń w RSS, termin z InnerTube `player`) daje powiadomienie „Zaplanowano na …” i zadanie na chwilę startu, które zmienia je w „Już się zaczęło” (przełożony termin i spóźniony start sprawdzane ponownie, do 2 h). Sprawdzone na emulatorze na zapowiedziach F1: powiadomienia z terminem i zaplanowane zadania startu. Nie sprawdzone: import na konto (brak konta na emulatorze) i samo powiadomienie przy starcie na żywo (wydanie przed startem transmisji, ta ścieżka ma tylko testy jednostkowe).
- [x] Etap 22: Profil bazowy — 2026-10-25: moduł `baselineprofile` (Macrobenchmark 1.5.0, `BaselineProfileRule`) zbiera start z wczytaniem Głównej i przewijanie listy filmów; profil bazowy (ok. 32 tys. reguł) i profil startowy (kod startu w pierwszym pliku dex) leżą w `app/src/release/generated/` i trafiają do każdego release, a `nonMinifiedRelease` dla generatora jest bez R8 (blok `optimization` z AGP 9 wygrywał z ustawieniem pluginu). Pomiar na czystym emulatorze (mediana 15 zimnych startów podpisanego release, świeży emulator na fazę): po kompilacji w tle 435 → 404 ms (−7%; osobna seria 602 → 570 ms), tuż po instalacji bez różnicy, bo z APK spoza Google Play system korzysta z profilu dopiero przy kompilacji w tle. Nie zmierzone: płynność pierwszego przewijania i prawdziwy telefon.
- [x] Etap 23: Synchronizacja historii z kontem — 2026-11-29: przełącznik „Synchronizuj historię z YouTube” (domyślnie wyłączony); `AccountHistory` zgłasza na konto pozycję oglądanego filmu (co 30 s, od razu przy pauzie, końcu i zmianie filmu) i dokłada do Historii pierwszą stronę historii konta, a pozycja z konta wygrywa tylko wtedy, gdy zmieniła się od ostatniego odczytu (znane pozycje konta w DataStore, bez migracji bazy; wylogowanie je czyści). Start filmu czeka do 3 s na historię konta; przy okazji `QueueSync` oznacza polecenie startu jako wykonane dopiero po starcie, bo zmiana kolejki w trakcie zostawiała film wstrzymany albo nie zmieniała filmu. Sprawdzone: te same zapytania na żywo w wersji na komputer, parser na prawdziwej odpowiedzi konta (`hl=en-GB`, 133 filmy), na emulatorze przełącznik i start filmów przy sztucznie spowolnionym koncie. Nie sprawdzone: sama synchronizacja w aplikacji na zalogowanym koncie (brak konta na emulatorze). Odłożone: Shorts i transmisje, dalsze strony historii konta, czas oglądania w statystykach twórcy (zgłaszana jest sama pozycja).
- [x] Etap 24: Aktualizacje w aplikacji — 2026-12-05: `UpdateManager` czyta listę wydań z publicznego repo `Jaroszeek/vynox-releases` (przy otwarciu aplikacji najwyżej raz na godzinę i na żądanie), okno „Nowa wersja” z opisem wydania, zgoda „Instaluj nieznane aplikacje”, pobranie z postępem, sprawdzenie pakietu, versionCode i podpisu, instalacja przez `PackageInstaller`; sekcja „Aktualizacje” w Ustawieniach i numer wersji na dole menu bocznego. `versionCode` liczy się z `versionName` (0.24.0 → 2400), a wydania od 0.24.0 trafiają do publicznego repo (kod zostaje w prywatnym). Sprawdzone na emulatorze: build debug z lokalnym serwerem (0.24.0 → 0.24.1 → 0.24.2, „Później”, brak pliku, zerwane pobieranie i ponowienie) oraz podpisane wydanie 0.23.9, które samo pobrało i zainstalowało 0.24.0 z GitHuba. Nie sprawdzone: prawdziwy telefon, systemowe okno potwierdzenia instalacji (emulator instalował bez niego) i plik z innym podpisem. Po instalacji aplikacja się zamyka i trzeba ją otworzyć ponownie (Android nie pozwala jej uruchomić się samej).
- Rozpoznanie 2026-12-05 (napisy, bez zmian w kodzie): plan Etapów 25–27 w `docs/TECH_PLAN.md`, sekcja 9. Zaakceptowany 2026-12-05, na wszystkie pytania z 9.9 odpowiedź A.
- [x] Etap 25: Napisy: źródła, czyste kwestie, wybór i wygląd — 2026-12-05: napisy filmów z sieci poza Media3: `SubtitleController` wybiera ścieżkę (ręczne → automatyczne w preferowanym języku, dubbing po roli granej ścieżki dźwięku, ręczny wybór do końca sesji), `SubtitleLoader` pobiera json3 (pamięć podręczna, jedno odświeżenie adresu, limit 10 s), własny parser składa napisy automatyczne w kwestie do 2 linii i łamie linie (jednoliterowe wyrazy przy następnym), a rysownik Compose skaluje tekst od obrazu, trzyma go w bezpiecznym obszarze i sprężyście odsuwa od kontrolek. Przycisk CC (dotknięcie przełącza i zapisuje „Napisy domyślnie”, przytrzymanie otwiera szklane menu z grupami), komunikaty i błąd z „Spróbuj ponownie”; transmisje dalej przez Media3, ale w tym samym rysowniku; napisy także przy odtwarzaniu przez konto. Sprawdzone na emulatorze: ręczne i automatyczne PL, automatyczne EN, styl i pozycje autora, dubbing PL (wyłącza napisy, CC je wymusza), transmisja, PiP, pełny ekran, tryb samolotowy z ponowieniem. Nie sprawdzone: wycięcie aparatu przy obrazie na całą szerokość (tylko test jednostkowy), film HDR, napisy przy odtwarzaniu przez konto (brak konta na emulatorze), Cast. Odstępstwa od planu: `docs/TECH_PLAN.md` 9.11.
- [x] Etap 26: Napisy: ustawienia, styl i tłumaczenie — 2026-12-05: sekcja „Napisy” w Ustawieniach (domyślne włączenie i język przeniesione z „Odtwarzanie”, tryb napisów automatycznych, „Ukrywaj opisy dźwięków”, „Tłumacz automatycznie”, „Zawsze mój styl i pozycja”) i ekran „Styl napisów” z przypiętym podglądem na jasnej i ciemnej połowie klatki: presety (test kontrastu 4.5:1), rozmiar, czcionka, 8 kolorów, krycie, krawędź, tło, pozycja, styl z ustawień Androida; wszystko jest w `AppSettings`, więc także w kopii zapasowej. „Słowo po słowie” odsłania słowa w gotowym układzie kwestii, a opcje tekstu działają w parserze bez ponownego pobierania ścieżki. Tłumaczenie automatyczne (`tlang`): „Tłumacz na…” w menu z wyszukiwarką języków i przełącznik w ustawieniach; po odmowie komunikat ze „Spróbuj ponownie” i napisy źródłowe. Sprawdzone na emulatorze: ustawienia i styl na żywo (także na napisach transmisji), styl z systemu, „Słowo po słowie”, tłumaczenie napisów automatycznych EN→PL (udane i odrzucone). **Seria prób tłumaczenia (pomiary i testy, ok. 50 zapytań w godzinę) skończyła się u YouTube odrzucaniem (429) wszystkich napisów dla naszego IP**; stąd bezpieczniki (jedna próba, 10 min przerwy po odmowie) i brak testu na żywo dla „Ukrywaj opisy dźwięków” oraz „Zawsze mój styl i pozycja” (mają testy jednostkowe na próbkach). Nie sprawdzone też: prawdziwy telefon, tłumaczenie po zalogowaniu. Odstępstwa od planu: `docs/TECH_PLAN.md` 9.12. Do decyzji użytkownika po teście na telefonie (odpowiedź 4A): czy tłumaczenie zostaje.
- [x] Etap 27: Napisy: offline, Chromecast, Shorts, transkrypcja — 2026-12-05: napisy w pobranych (kolumna `subtitles` w `downloads`, migracja 6→7 z testem instrumentalnym, pliki json3 obok filmu, wybór w arkuszu „Pobierz”, „Pobierz napisy” dla filmów pobranych wcześniej), odtwarzane z plików tym samym kontrolerem co filmy z sieci; telewizor dostaje WebVTT z oczyszczonych kwestii i styl z ustawień (`TextTrackStyle`); Shorts mają przycisk CC i napisy nad tytułem (także pobrane Shorts); arkusz „Transkrypcja” z wyszukiwarką, podążaniem za filmem i kopiowaniem. Sprawdzone na emulatorze: migracja bazy, arkusz „Pobierz” z napisami, napisy z pliku w trybie samolotowym (ze stylem autora), transkrypcja, napisy w pobranym Shorcie. **Blokada 429 z Etapu 26 trwała przez cały etap**, więc samo pobranie napisów z sieci nie było sprawdzone na żywo (pliki napisów do testów dołożone ręcznie z próbek), podobnie napisy w Shorts z sieci. Nie sprawdzone też: napisy i styl na telewizorze (brak odbiornika; generator WebVTT ma test jednostkowy), prawdziwy telefon. Odstępstwa od planu: `docs/TECH_PLAN.md` 9.13 (m.in. zadanie pobierania nie ponawia napisów samo).
- [x] Etap 28: Odkryj i nowe odświeżanie — 2026-12-13: czwarta zakładka „Odkryj” (obok Głównej, która zostaje wyróżniona) z półkami przewijanymi w bok: „Polecane dla Ciebie”, „Polecane przez YouTube” (po zalogowaniu) i „Nowe” w trzech rzędach, a pod nimi „Wybiły się” i dziesięć tematów w jednym rzędzie, z wyszukiwarki YouTube z filtrem daty i listą twórców dobraną do języka aplikacji; bez filmów z historii, Shorts i transmisji, ten sam film tylko raz na ekranie, koniec półki doczytuje następne. Odświeżenie Głównej i półek daje inne filmy (`FreshPages` pamięta, co lista pokazała, i czyta dalej od miejsca, w którym się skończyła; gdy źródło nie ma nic nowego, zaczyna od początku). Sprawdzone na emulatorze: półki po polsku i po angielsku, przewijanie w bok z doczytywaniem, odświeżanie „Odkryj” (inne filmy za każdym razem) i Głównej, otwarcie filmu z półki. Nie sprawdzone: „Polecane przez YouTube” i odświeżanie Głównej z konta (brak konta na emulatorze), prawdziwy telefon. Znane ograniczenie: listy pokazują tytuł przetłumaczony przez twórcę na angielski (zapytania idą z `hl=en-GB`, tak jak w całej aplikacji); szczegóły i źródła półek: `docs/TECH_PLAN.md`, sekcja 10.
- Poprawka 2026-12-13 (0.28.1): listy w języku aplikacji. Gdy aplikacja jest po polsku, własne zapytania InnerTube (Główna, „Odkryj”, wyszukiwarka, podobne pod filmem, komentarze, feedy z konta) idą z `hl=pl`, więc polscy twórcy mają oryginalne tytuły zamiast tłumaczeń na angielski; wyszukiwarka i podobne filmy przeszły z ekstraktorów NewPipe na własny parser, a liczby i daty („1,1 mln”, „5 godz. temu”) czyta nowy parser po polsku i po angielsku, z testami na prawdziwych odpowiedziach. Sprawdzone na emulatorze po polsku i po angielsku: Główna, „Odkryj”, wyszukiwarka z filtrami i doczytywaniem, podobne pod filmem, komentarze, Shorts. Nie sprawdzone: feedy i historia z konta po polsku (brak konta na emulatorze). Po staremu (możliwy przetłumaczony tytuł): strona kanału, playlista, chipsy Głównej bez konta; szczegóły: `docs/TECH_PLAN.md` 10.1.
- [x] Etap 29: Układ na tablety — 2026-12-13: od 860 dp szerokości okna szklany panel boczny (kropla zaznaczenia, ☰ zwija go do ikon i wybór zostaje w ustawieniach) zamiast dolnej wyspy i wysuwanego menu, górny pasek z polem wyszukiwania pośrodku i podpowiedziami pod nim, siatka kart na Głównej, Subskrypcjach, kanale, w wynikach, Historii i Ulubionych, mini-player jako kafel w prawym dolnym rogu, Shorts pośrodku w kolumnie 9:16; od 1100 dp ekran filmu w dwóch kolumnach (opis z komentarzami pod obrazem, kolejka i podobne obok), na całe okno (decyzja użytkownika). Na tablecie pełny ekran włącza tylko przycisk i orientacja nie jest blokowana. Sprawdzone na emulatorze Pixel Tablet 1280×800 dp (Główna, panel, wyszukiwarka, ekran filmu, mini-player, Shorts) i w układzie telefonu (Główna, ekran filmu, mini-player). Wydanie zrobione na prośbę użytkownika od razu, więc nie sprawdzone: prawdziwy tablet, okno 860–1099 dp, kolejka obok filmu, konto w panelu, obrót w trakcie filmu, test aktualizatora na `vynox-clean`. Odłożone: węższe kolumny dla Ustawień, playlist i Pobranych. Szczegóły: `docs/TECH_PLAN.md`, sekcja 11.
- [x] Etap 30: Muzyka — 2026-12-14: dział „Muzyka” jak w wersji na komputer: półki z YouTube Music (listy przebojów, nowe albumy i single, na czasie, nowe teledyski, polecane playlisty) w języku aplikacji, z własnego źródła (`InnerTubeMusicSource`, klient WEB_REMIX, trzy strony naraz; strona, która zawiedzie, nie zabiera półek z pozostałych). Wejście z menu bocznego na telefonie (dolna wyspa zostaje przy czterech zakładkach) i z panelu bocznego na tablecie; utwory i teledyski grają w zwykłym odtwarzaczu, albumy i playlisty otwierają ekran playlisty. Wyszukiwarka otwarta z Muzyki szuka utworów, a wyniki mają piąty filtr „Muzyka” z doczytywaniem. Przy okazji: stała playlista YouTube Music ma okładkę z pierwszego filmu (NewPipe liczył ją błędnie), a album bez autora nie zostawia w nagłówku samej kropki. Sprawdzone na emulatorze tabletu i w układzie telefonu, po polsku i po angielsku: półki, album, playlista (do końca listy), wyszukiwanie z doczytywaniem, odtworzenie utworu. Nie sprawdzone: prawdziwy telefon, Muzyka po zalogowaniu (zapytania są anonimowe, więc półki nie zależą od konta). Ograniczenia: półki nie doczytują dalszych (tak jak na komputerze), wykonawcy i „Nastroje i gatunki” są pomijane, utwory w wynikach nie mają avatara kanału. Szczegóły: `docs/TECH_PLAN.md`, sekcja 12.
- [x] Etap 31: LiveTV — 2026-12-23: transmisje z Twitcha bez logowania, jak w wersji na komputer: Na żywo, Po polsku, Kategorie, Obserwowane, wyszukiwarka i linki do Twitcha. Transmisja gra we wspólnym odtwarzaczu (jakość, tylko audio, mini-player, PiP), pod nią jest czat do czytania; reklamy wklejone w strumień omija inny typ odtwarzacza Twitcha. Ograniczenia: listy mają jedną stronę, czat tylko do czytania i wyprzedza obraz, podczas reklam jakość może spaść do 360p, emotki są nieruchome. Szczegóły i co sprawdzono: `docs/TECH_PLAN.md`, sekcja 13.
