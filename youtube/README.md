# AntiScrol Plus (prototyp)

Omezí nekonečná videa v **oficiálních aplikacích Instagram a YouTube**. Nic nezakrývá: všechno zůstává vidět,
jen tě AntiScrol vrátí zpět. Přihlašuješ se normálně v těch aplikacích.

| Kde | Co se stane |
|---|---|
| Instagram: záložka Reels | vrátí tě na záložku, ze které jsi přišel |
| Instagram: reel z feedu nebo z Objevovat | hned se zavře |
| Instagram: reel ze zprávy, z odkazu, z profilu, ze story | přehraje se; přejetí na další tě vrátí |
| Instagram: feed a Objevovat | asi po dvou obrazovkách tě vrátí nahoru |
| Instagram: zprávy, stories, profily, hledání, komentáře | beze změny |
| YouTube: záložka Shorts a Short uvnitř YouTube | hned se zavře |
| YouTube: Short z odkazu v jiné aplikaci | přehraje se; přejetí na další ho zavře |
| YouTube: běžná videa, miniaturní přehrávač, obraz v obraze | beze změny |

Reels, feed, Objevovat a Shorts mají každý svůj vypínač.

## Zapnutí
1. Nainstaluj `AntiScrolPlus.apk` a otevři ji. Je to aktualizace AntiScrol Shorts 0.1.0, povolení zůstane.
2. Při první instalaci: **Otevřít Usnadnění přístupu** → **AntiScrol Plus** → zapnout a potvrdit.
3. Hlásí-li Android 13+ „Omezené nastavení“: Informace o aplikaci → ⋮ → **Povolit omezená nastavení** a bod 2 zopakovat.

## Návrat ke staré verzi
Odinstaluj AntiScrol Plus a nainstaluj vydání `shorts-v0.1.0`. Původní AntiScrol pro Instagram (vlastní okno
s přihlášením) je samostatná aplikace a tohle se jí nedotýká.

## Soukromí
Aplikace nemá oprávnění k internetu (kontroluje se při každém sestavení). V Instagramu a YouTube se ptá jen na názvy
prvků na obrazovce, texty nečte. U ostatních aplikací zjišťuje název balíčku, aby poznala, že video otevřel odkaz.
Záznam pro řešení potíží je jen v paměti a odejde, jen když ho sám někomu pošleš.

## Když to po aktualizaci přestane fungovat
Obrazovky se poznají podle vnitřních názvů prvků. Jsou na konci `InstagramGuard.kt` a `YouTubeGuard.kt`
v `youtube-core/src/main/kotlin/cz/antiscrol/shorts/core/`. Skutečné názvy ukáže záznam (**Poslat záznam** v aplikaci).
Neznámou obrazovku AntiScrol nechá být.

## Moduly
- `youtube-core` – rozhodování bez závislosti na Androidu, pokryté testy.
- `youtube` – služba Usnadnění přístupu a obrazovka aplikace.
- `youtube-fake`, `instagram-fake` – náhrady jen pro test na emulátoru (`tools/youtube-smoke-test.sh`), nikdy se nevydávají.

Balíček `cz.antiscrol.shorts` a třída `ShortsService` se nesmí přejmenovat: Android by zapomněl udělené povolení.

## Vydání
Zvyš číslo ve `youtube/version.txt` a nahraj změnu. Když projdou testy, GitHub Actions vytvoří vydání `plus-v…`. Nesmí být
označené jako „latest“: na to vede odkaz ke stažení AntiScrol pro Instagram.
