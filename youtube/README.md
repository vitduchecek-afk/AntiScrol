# AntiScrol

Udělá za scrollováním tečku. Používáš dál **oficiální aplikace** a běžný prohlížeč, AntiScrol nic nezakrývá.
Jen tě vrátí, když se začneš propadat.

| Kde | Co se dá omezit |
|---|---|
| Instagram | Reels, příspěvky pod stories, Objevovat |
| YouTube | Shorts (volně, jedno, vůbec), domovská stránka, jen hledání |
| Facebook | Reels, příspěvky |
| X, Threads, Bluesky, Tumblr, 9GAG | příspěvky |
| LinkedIn | záložka Video, příspěvky |
| Pinterest | domovská stránka |
| Snapchat | Spotlight |
| TikTok | jen celý |
| Prohlížeč | tytéž weby a k nim TikTok |

- **Příspěvky** mají tři stupně: volně, kousek (asi dvě obrazovky a zpátky nahoru), vůbec (stránka se nepohne).
- **Krátká videa** se buď pouštějí, nebo hned zavřou. Video z odkazu či zprávy se přehraje vždycky, ale jen to jedno.
- **Shorts** mají navíc volbu „jedno“: Short, na který narazíš, se přehraje, na další už nepřejedeš. Tlačítko Shorts dole se zavře.
- **Celá aplikace** se dá u každé zavřít úplně. Zavře se hned po otevření, i z odkazu, a s ní její web v prohlížeči. Přihlašování
  přes ni jinam funguje dál. Ve výchozím nastavení není zavřená žádná.
- **YouTube jen hledat**: přehraje se jen video, které si vyhledáš, nebo to z odkazu. Výsledky končí asi u desátého videa a vrátí se
  nahoru. Domovská stránka, ostatní záložky ani nic pod přehrávačem se nepohne a video nabídnuté tam se zavře.
- **Zámek** platí 5 minut až měsíc. Do té doby se nedá nic změnit, vypnout ani odinstalovat, a to ani v nastavení telefonu.
  Posunutí hodin ani restart ho nezkrátí. Aktualizovat jde i tak. Co zámek neuhlídá, je v oddíle [Zámek](#zámek).
- Pokud si nezvolíš jinak, zůstávají zprávy, stories, profily, hledání, komentáře a běžná videa beze změny.
- Hlídané prohlížeče: Chrome, Samsung Internet, Firefox, Edge, Brave, Vivaldi, Opera, DuckDuckGo.
- Aplikace TikTok se hlídat nedá, nic než nekonečná videa v ní není. Dá se zavřít celá a dokud běží zámek, zavírá se vždycky.

## Zapnutí
1. Nainstaluj `AntiScrol.apk` a otevři ji. AntiScrol Plus a AntiScrol Shorts se tím aktualizují a povolení zůstane.
2. Při první instalaci: **Otevřít Usnadnění přístupu**, najít **AntiScrol**, zapnout a potvrdit.
3. Hlásí-li Android 13+ „Omezené nastavení“: Informace o aplikaci, ⋮, **Povolit omezená nastavení** a bod 2 zopakovat.

## Soukromí
Aplikace nemá oprávnění k internetu (kontroluje se při každém sestavení). V hlídaných aplikacích čte názvy a popisky
ovládacích prvků, v prohlížeči adresu stránky. Příspěvky ani zprávy nečte. U ostatních aplikací zjišťuje jen název
balíčku, aby poznala, že video otevřel odkaz. Záznam pro řešení potíží je jen v paměti, neobsahuje adresy a odejde,
jen když ho sám někomu pošleš.

## Jak poznává obrazovky
- Instagram a YouTube podle vnitřních názvů prvků: konec `InstagramGuard.kt` a `YouTubeGuard.kt` v
  `youtube-core/src/main/kotlin/cz/antiscrol/shorts/core/`.
- Ostatní aplikace podle vybrané záložky (první je domovská) a popisků pro čtečky: `HomeFeed.kt`, `SocialGuard.kt`.
- Weby podle adresy: `WebGuard.kt`.
- YouTube jen hledat: `OnlySearch.kt`. Výsledky pozná podle šipky zpět nahoře, video podle `watch_player`, nabídnuté video podle toho,
  odkud se otevřelo a na co se klepnulo. Kanál otevřený ze záložky vypadá stejně jako výsledky, takže se v něm dá dojet taky k desátému videu.
  Když si není jistý, video nechá. Automatické přehrávání dalšího videa nepozná.

Neznámou obrazovku AntiScrol nechá být. Když něco po aktualizaci některé aplikace přestane fungovat, skutečné názvy
ukáže záznam (**Poslat záznam** v aplikaci).

## Zámek
- Před zamčením se telefon zeptá, jestli smí AntiScrol spravovat zařízení (`LockAdmin.kt`). Správce zařízení Android neodinstaluje,
  nezastaví ani nesmaže jeho data. Žádnou další pravomoc aplikace nechce (`res/xml/lock_admin.xml`) a po odemčení se toho sama vzdá.
- Dokud zámek běží, zavírá služba v nastavení telefonu stránky o AntiScrolu, tedy ty, kde by šel vypnout (`SelfGuard.kt`).
  Seznamy, ve kterých je jen uvedený, a celý zbytek nastavení zůstávají přístupné.
- Zkratku v Usnadnění přístupu, která by službu vypnula, je potřeba zrušit před zamčením. Aplikace na to upozorní.
- Dokud zámek běží, zavírá se celý TikTok a všechny prohlížeče, které nejsou v seznamu hlídaných (`Shut.kt`), i ty nainstalované
  až během zámku. Prohlížeče jen tehdy, když se hlídá Prohlížeč.
- Neuhlídá: nouzový režim, tovární nastavení, vypnutí z počítače přes ADB, druhý telefon a jiné aplikace mimo seznam, třeba Instagram Lite.
- Názvy balíčků s nastavením od výrobců jsou v `Guarded.SETTINGS`. Vyzkoušené je čisté nastavení Androidu 14.

## Hlášení
Psaní hlášení a nápadů do e-mailu (`Report.kt`) je hotové, ale ve vydané verzi schované, dokud nebude existovat adresa
`Reports.ADDRESS`. Zapne ho `Reports.OPEN = true`.

## Moduly
- `youtube-core` – rozhodování bez závislosti na Androidu, pokryté testy.
- `youtube` – služba Usnadnění přístupu a obrazovka aplikace.
- `youtube-fake`, `instagram-fake`, `social-fake` – náhrady jen pro test na emulátoru, nikdy se nevydávají.

Balíček `cz.antiscrol.shorts` a třída `ShortsService` se nesmí přejmenovat: Android by zapomněl udělené povolení.
Písma Yrsa a Familjen Grotesk mají licenci SIL Open Font License (`src/main/assets/font-licenses.txt`).

## Vydání
Zvyš číslo ve `youtube/version.txt` a nahraj změnu, jejíž popis začíná slovem „Release“. Když projdou testy, GitHub Actions vytvoří vydání `v…` označené jako
„latest“, na které vede odkaz ke stažení z webu.

## Bezpečnost
- **Podpis:** vydané verze podepisuje `tools/youtube-sign.sh` soukromým klíčem z tajné hodnoty `ANTISCROL_KEY` na GitHubu
  (`heslo:base64 úložiště`). V repozitáři je jen jeho otisk `keystore/antiscrol-release.sha256`. Zálohu klíče má vlastník.
- Klíč `keystore/antiscrol-test.jks` je veřejný, slouží jen testům. Byly jím podepsané verze do 1.0.0. Android 9 a novější
  po aktualizaci na 1.1.0 nic podepsaného jen jím nepřijme (`tools/youtube-update-test.sh`), Android 8 výměnu klíče nezná.
- Každé sestavení ověří, že aplikace nemá jiná oprávnění, nejde ladit a neotvírá se jiným aplikacím.
- Použité GitHub Actions jsou připnuté na přesnou verzi kódu.

Neoficiální aplikace, s uvedenými službami není nijak spojená.
