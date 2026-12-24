# AntiScrol

Udělá za scrollováním tečku. Používáš dál **oficiální aplikace** a běžný prohlížeč, AntiScrol nic nezakrývá.
Jen tě vrátí, když se začneš propadat.

| Kde | Co se dá omezit |
|---|---|
| Instagram | Reels, příspěvky pod stories, Objevovat |
| YouTube | Shorts, domovská stránka |
| Facebook | Reels, příspěvky |
| X, Threads, Reddit | příspěvky |
| Snapchat | Spotlight |
| Prohlížeč | tytéž weby a k nim TikTok |

- **Příspěvky** mají tři stupně: volně, kousek (asi dvě obrazovky a zpátky nahoru), vůbec (stránka se nepohne).
- **Krátká videa** se buď pouštějí, nebo hned zavřou. Video z odkazu či zprávy se přehraje vždycky, ale jen to jedno.
- Zprávy, stories, profily, hledání, komentáře a běžná videa zůstávají beze změny.
- Hlídané prohlížeče: Chrome, Samsung Internet, Firefox, Edge, Brave, Vivaldi, Opera, DuckDuckGo.
- Aplikace TikTok se neomezuje: nic než nekonečná videa v ní není, stačí ji odinstalovat.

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

Neznámou obrazovku AntiScrol nechá být. Když něco po aktualizaci některé aplikace přestane fungovat, skutečné názvy
ukáže záznam (**Poslat záznam** v aplikaci).

## Moduly
- `youtube-core` – rozhodování bez závislosti na Androidu, pokryté testy.
- `youtube` – služba Usnadnění přístupu a obrazovka aplikace.
- `youtube-fake`, `instagram-fake`, `social-fake` – náhrady jen pro test na emulátoru, nikdy se nevydávají.

Balíček `cz.antiscrol.shorts` a třída `ShortsService` se nesmí přejmenovat: Android by zapomněl udělené povolení.
Písma Yrsa a Familjen Grotesk mají licenci SIL Open Font License (`src/main/assets/font-licenses.txt`).

## Vydání
Zvyš číslo ve `youtube/version.txt` a nahraj změnu, jejíž popis začíná slovem „Release“. Když projdou testy, GitHub Actions vytvoří vydání `v…` označené jako
„latest“, na které vede odkaz ke stažení z webu.

Neoficiální aplikace, s uvedenými službami není nijak spojená.
