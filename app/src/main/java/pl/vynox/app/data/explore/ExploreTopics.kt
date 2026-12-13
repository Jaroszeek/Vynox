package pl.vynox.app.data.explore

import pl.vynox.app.domain.model.ExploreShelf

// Filtry wyszukiwarki YouTube (parametr `sp`, zapis protobuf w base64); sprawdzone na żywo 2026-12-13
/** Tylko filmy z ostatniego miesiąca, od najtrafniejszych. */
private const val THIS_MONTH = "EgQIBBAB"

/** Tylko filmy z ostatniego tygodnia, od najczęściej oglądanych. */
private const val THIS_WEEK_BY_VIEWS = "CAMSBAgDEAE="

/** Zapytanie półki tematycznej: [query] łączy twórców i hasła znakiem „|” (albo), [params] to filtr daty i kolejność. */
internal class ExploreQuery(val query: String, val params: String)

// Nazwy twórców nadają półce charakter (wyprawy w stylu vlogów, a nie filmy przyrodnicze z telewizji), a hasła
// dopełniają ją, gdy twórca akurat nic nie wydał. Nazwa, której wyszukiwarka nie zna, po prostu nic nie wnosi.
// W „Wybiły się” czasowniki w pierwszej osobie wyławiają filmy twórców, a nie teledyski i zwiastuny,
// a wykluczenia („-roblox”) odsiewają gry dla dzieci, które inaczej zajmują pół półki.
private val Polish = mapOf(
    ExploreShelf.BREAKOUT to """spędziłem|kupiłem|sprawdziłem|zrobiłem|pojechałem|zbudowałem|przeżyłem|testuję -roblox -minecraft -brookhaven -fortnite -gta""",
    ExploreShelf.TRAVEL to """"Vlog Casha"|"Planeta Abstrakcja"|"elo mordo"|"JAK TO DALEKO"|"Przez Świat Na Fazie"|Patecki|ojwojtek|BezPlanu""",
    ExploreShelf.SPACE to """"Kosmiczne Opowieści"|"teleskop Webba"|Astrofaza|AstroLife|kosmos|wszechświat""",
    ExploreShelf.SCIENCE to """"Uwaga! Naukowy Bełkot"|"Nauka. To Lubię"|"doktor z tiktoka"|"Copernicus Center"|"jak to działa"|SciFun""",
    ExploreShelf.TECH to """"Kuba Klawiter"|"sztuczna inteligencja"|Tabletowo|smartfon|recenzja""",
    ExploreShelf.HISTORY to """"Historia bez cenzury"|"Irytujący Historyk"|"Historia Realna"|"Podcast Historyczny"|historia""",
    ExploreShelf.STORIES to """"Akta Zdarzeń"|"Kanał Zero"|"film dokumentalny"|Kryminatorium|reportaż|śledztwo""",
    ExploreShelf.OUTDOORS to """"Albert z lasu"|"w górach"|Szczytomaniak|survival|bushcraft|Tatry""",
    ExploreShelf.CARS to """"Zachar OFF"|"test samochodu"|"kupiłem auto"|Złomnik|MotoBieda|motoryzacja""",
    ExploreShelf.FOOD to """"Robert Makłowicz"|"street food"|"test jedzenia"|Książulo|przepis""",
    ExploreShelf.BUILDS to """"zrób to sam"|zbudowałem|renowacja|warsztat|remont""",
)

private val English = mapOf(
    ExploreShelf.BREAKOUT to """"I spent"|"I bought"|"I tested"|"I built"|"I survived"|"I tried" -roblox -minecraft -fortnite -gta""",
    ExploreShelf.TRAVEL to """"Yes Theory"|"Drew Binsky"|"Bald and Bankrupt"|"Kara and Nate"|"Indigo Traveller"|travel vlog""",
    ExploreShelf.SPACE to """"PBS Space Time"|"Scott Manley"|"Everyday Astronaut"|"James Webb"|Kurzgesagt|Astrum""",
    ExploreShelf.SCIENCE to """"Mark Rober"|"Steve Mould"|"science explained"|Veritasium|SmarterEveryDay|Vsauce""",
    ExploreShelf.TECH to """"Linus Tech Tips"|"tech review"|MKBHD|Mrwhosetheboss|Dave2D""",
    ExploreShelf.HISTORY to """"Kings and Generals"|"History Matters"|"Fall of Civilizations"|"history documentary"|OverSimplified""",
    ExploreShelf.STORIES to """"Johnny Harris"|"Wendover Productions"|investigation|documentary""",
    ExploreShelf.OUTDOORS to """"Outdoor Boys"|"solo camping"|bushcraft|survival|mountaineering""",
    ExploreShelf.CARS to """"Doug DeMuro"|"Throttle House"|"car review"|"I bought a car"|Donut""",
    ExploreShelf.FOOD to """"Joshua Weissman"|"Mark Wiens"|"Best Ever Food Review Show"|"street food"|Babish""",
    ExploreShelf.BUILDS to """"Colin Furze"|"Stuff Made Here"|"I built"|restoration|woodworking""",
)

/** Zapytanie półki w języku [language] (inne języki dostają angielskie); null dla półek, które nie biorą się z wyszukiwarki. */
internal fun exploreQuery(shelf: ExploreShelf, language: String): ExploreQuery? {
    val query = (if (language == "pl") Polish else English)[shelf] ?: return null
    return ExploreQuery(query, if (shelf == ExploreShelf.BREAKOUT) THIS_WEEK_BY_VIEWS else THIS_MONTH)
}
