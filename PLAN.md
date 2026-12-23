# AntiScrol – plán aplikace proti scrollování na Instagramu (Android)

> Stav: **MVP (fáze 0 + 1, varianta A) je naprogramované** – viz [Stav implementace](#8-stav-implementace) na konci.
> Chování přímo na Instagramu zatím nikdo neověřil s přihlášeným účtem. Žádné poplatky, žádný backend.

## 1. Cíl

Android aplikace, která funguje jako „okleštěný Instagram“ (podobně jako Konvo na iOS):

| Povoleno ✅ | Zakázáno ⛔ |
|---|---|
| Prohlížení stories přátel | Hlavní feed (příspěvky) |
| Přidávání vlastních stories | Záložka Reels |
| Zprávy (DM) | Explore / doporučené |
| Reel nebo příspěvek, který mi někdo pošle v DM | Swipe na „další reel“ po otevření reelu z DM |
| (volitelně) profil přítele | Jakýkoli nekonečný scroll |

Princip: **obsah, který mi poslal člověk, je OK. Obsah, který mi vybírá algoritmus, je blokovaný.**

## 2. Jak se dá dostat k Instagramu – rozbor možností

| Přístup | Jde to? | Proč |
|---|---|---|
| **Oficiální API (Instagram Graph API)** | ❌ Ne | Basic Display API Meta v prosinci 2024 vypnula. Graph API je jen pro business/creator účty, neumí stories přátel a DM jen pro firemní účty. |
| **Neoficiální „private API“** (reverse-engineered, např. knihovny typu instagrapi) | ❌ Nedoporučuji | Porušuje podmínky Instagramu, hrozí **ban účtu** uživatele, aplikace by musela pracovat s heslem a každá změna API ji rozbije. |
| **A) WebView obal nad instagram.com** + skrytí částí UI | ✅ **Ano – doporučeno pro MVP** | Uživatel se přihlásí přímo na stránkách Instagramu, my jen skryjeme a zablokujeme nežádoucí části. Nikdy nevidíme heslo, nic neposíláme na vlastní server. Pravděpodobně to podobně dělá i Konvo (nedá se ověřit). |
| **B) Accessibility Service nad oficiální aplikací** | ✅ Ano, jako doplněk | Android umí sledovat, co je na obrazovce jiné aplikace. Když uživatel otevře Reels/feed v oficiální appce, vrátíme ho zpět nebo překryjeme obrazovku. Funguje jen na Androidu (iOS to nedovoluje, proto Konvo musí být samostatná appka). |

### Doporučení
**MVP = varianta A (WebView).** Odpovídá to přesně Konvo: samostatná appka s vlastním omezeným UI.
Varianta B se může přidat později jako volitelný „strážce“, který zablokuje Reels i v oficiální aplikaci (pro lidi, kteří ji nechtějí mazat).

## 3. Jak by fungovala varianta A (WebView)

```
┌────────────────────────── AntiScrol (Kotlin) ──────────────────────────┐
│  Spodní lišta:  [ Stories ]   [ Zprávy ]   [ + Přidat story ]          │
│                                                                         │
│  ┌──────────────── Android WebView (instagram.com) ──────────────────┐ │
│  │  1. Filtr URL  (shouldOverrideUrlLoading + hook na history API)    │ │
│  │  2. Injektované CSS – skryje feed, Reels, Explore, „návrhy“        │ │
│  │  3. Injektovaný JS  – MutationObserver hlídá DOM, blokuje scroll   │ │
│  └────────────────────────────────────────────────────────────────────┘ │
│  Pravidla (selektory, URL) = JSON, stahovaný zdarma z GitHub Pages      │
└─────────────────────────────────────────────────────────────────────────┘
```

### 3.1 Filtr URL (hlavní pojistka)
Instagram web je SPA – mění URL přes `history.pushState`, takže nestačí jen `shouldOverrideUrlLoading`.
Do stránky se vloží JS, který obalí `pushState`/`replaceState` a hlásí každou změnu do Kotlinu (`addJavascriptInterface`). Kotlin rozhodne:

| URL | Akce |
|---|---|
| `/accounts/login`, `/accounts/*`, `/challenge/*` | povolit (přihlášení, 2FA) |
| `/` (domů) | povolit, ale CSS ukáže **jen lištu stories**, feed pod ní skrytý |
| `/stories/*` | povolit |
| `/direct/*` | povolit |
| `/reel/{id}`, `/p/{id}` | povolit **jen pokud předchozí stránka byla `/direct/*`** (= poslal mi to kamarád) |
| `/{uživatel}/` | volitelně povolit (profil má konečnou mřížku) |
| `/reels/`, `/explore/*` a cokoliv jiného | **zablokovat** → návrat na Stories |

### 3.2 Skrytí UI (CSS + JS)
- Na `/` skrýt všechno kromě stories lišty.
- Na `/reel/{id}` z DM skrýt doporučené reely pod videem a zablokovat swipe/scroll na další (`overscroll-behavior`, odchycení `touchmove`/`wheel`).
- Skrýt ikony Reels/Explore ve spodní navigaci Instagramu (vlastní navigaci dělá appka).
- `MutationObserver` aplikuje pravidla znovu, kdykoli Instagram překreslí stránku.

### 3.3 Přidávání stories
- Mobilní web Instagramu umožňuje nahrát story z galerie / fotoaparátu.
- WebView potřebuje: `WebChromeClient.onShowFileChooser` (výběr souboru), oprávnění `CAMERA`, případně `READ_MEDIA_IMAGES/VIDEO`.
- ⚠️ **Nutno ověřit ve fázi 0** – web nemá všechny nálepky/efekty jako oficiální appka.

### 3.4 Přihlášení a soukromí
- Přihlášení probíhá na stránce Instagramu, appka heslo nevidí ani neukládá.
- Session drží `CookieManager` WebView lokálně v telefonu.
- **Žádný vlastní server, žádná analytika** → nulové náklady a jednoduché zásady ochrany osobních údajů.
- User-Agent: běžný mobilní Chrome bez značky `wv` (Meta někdy omezuje přihlášení z WebView).

### 3.5 Odolnost proti změnám Instagramu
Instagram často mění HTML (náhodné CSS třídy). Proto:
- selektory primárně podle stabilních věcí (`href`, `aria-label`, `role`, struktura), ne podle tříd;
- pravidla v souboru `rules.json` hostovaném zdarma na **GitHub Pages** → oprava bez nové verze appky;
- „bezpečný režim“: pokud se pravidla nepodaří aplikovat, appka feed raději **zakryje celý**, než aby ho ukázala.

## 4. Technologie (vše zdarma)

| Oblast | Volba | Poznámka |
|---|---|---|
| Jazyk / UI | **Kotlin + Jetpack Compose** | Nativní WebView API, nejlepší kontrola. (Flutter / React Native jsou možné, ale práce s WebView injekcemi je nativně jednodušší.) |
| Prohlížeč | Android System WebView (`androidx.webkit`) | `addDocumentStartJavaScript` pro vložení JS ještě před načtením stránky |
| Nastavení | DataStore | např. povolit profily, časový limit |
| Vzdálená pravidla | JSON na GitHub Pages | zdarma |
| Build / CI | Android Studio + GitHub Actions | zdarma pro veřejné repo |
| Distribuce | APK na GitHub Releases, F-Droid; Google Play později | Play vyžaduje jednorázový poplatek 25 USD – zatím ne |
| Varianta B | `AccessibilityService` | jen čte názvy obrazovek / ID view oficiální appky |

## 5. Postup (fáze)

### Fáze 0 – Ověření proveditelnosti (1–2 týdny) ⭐ nejdůležitější
Minimální appka = jedno WebView s instagram.com. Ověřit a zapsat výsledky:
1. Funguje přihlášení (včetně 2FA) ve WebView?
2. Jde zobrazit **jen** stories lištu na `/`?
3. Fungují DM (čtení, psaní, posílání fotek, hlasovky)?
4. Jde otevřít reel z DM a zablokovat swipe na další?
5. Jde **nahrát story** z WebView (fotka i video)?
6. Mapa všech URL, které Instagram web používá.
7. Blokuje / varuje Meta po pár dnech používání?

**Rozhodnutí po fázi 0:** pokud body 1–4 fungují → pokračovat s variantou A. Pokud ne → přejít na variantu B.

### Fáze 1 – MVP (2–4 týdny)
- Vlastní spodní navigace: Stories / Zprávy / + Story
- Filtr URL + CSS/JS pravidla
- Reel z DM bez dalšího scrollu
- Obrazovka „Tohle je zablokované 🙂“ místo feedu

### Fáze 2 – Stabilita
- `rules.json` z GitHub Pages + bezpečný režim
- Automatický test (Playwright / Espresso), který denně zkontroluje, že pravidla stále sedí
- Volitelně: denní časový limit, statistika „ušetřeného času“ (lokálně)

### Fáze 3 – Rozšíření
- Varianta B: Accessibility „strážce“ pro oficiální Instagram
- Notifikace na nové zprávy (WebView push neumí – nejlepší je nechat notifikace oficiální appky, nebo nouzově periodická kontrola)
- Distribuce (F-Droid / Play)

## 6. Rizika

| Riziko | Dopad | Zmírnění |
|---|---|---|
| Instagram změní web | Feed na chvíli prosákne / něco přestane fungovat | Vzdálená pravidla, bezpečný režim, denní test |
| Meta omezí přihlášení z WebView | Appka nepůjde použít | Ověřit ve fázi 0; záložní varianta B |
| Podmínky Instagramu | Šedá zóna (jen skrýváme UI, nepoužíváme API) | Žádný scraping, žádná automatizace akcí, nic se neodesílá mimo telefon |
| Ochranná známka | Odmítnutí v obchodě | Nepoužívat „Instagram“ v názvu ani logo |
| Google Play a Accessibility API | Varianta B může být odmítnuta | Jasné vysvětlení a souhlas uživatele; distribuce mimo Play |
| Chybějící funkce webu (nálepky, efekty u stories) | Horší UX při tvorbě stories | Tlačítko „otevřít oficiální appku jen pro vytvoření story“ |
| Žádné push notifikace | Uživatel přehlédne zprávy | Nechat notifikace z oficiální appky |

## 7. Shrnutí

- **Jde to.** Nejrealističtější cesta je **WebView nad instagram.com s filtrem URL a skrytím feedu/Reels**. Žádné API klíče, žádný server, nulové náklady.
- Oficiální API to neumí a neoficiální API ohrožuje účty uživatelů → nepoužívat.
- Android má navíc výhodu oproti iOS: **Accessibility Service** dokáže hlídat i oficiální aplikaci Instagram.
- Prvním krokem by měl být **dvoutýdenní prototyp (fáze 0)**, který odpoví na 7 otázek výše. Teprve pak má smysl stavět celé MVP.

## 8. Stav implementace

Ke stažení: <https://github.com/vitduchecek-afk/AntiScrol/releases/latest/download/AntiScrol.apk>

### Co je hotové

| Část plánu | Stav | Kde |
|---|---|---|
| Spodní navigace Stories / Zprávy / + Story (+ Nastavení) | hotovo | `app/…/ui/Components.kt`, `MainScreen.kt` |
| WebView s instagram.com, přihlášení na stránce, session v cookies | hotovo | `app/…/web/WebController.kt` |
| Filtr URL (tabulka 3.1) jako čistá Kotlin třída | hotovo, 35 unit testů (včetně limitu feedu) | `core/…/UrlPolicy.kt`, `NavGuard.kt` |
| Hlídání navigace uvnitř stránky (`pushState`/`replaceState`) | hotovo | `app/src/main/assets/antiscrol.js` |
| Skrytí feedu, zámek scrollu, bezpečný režim | hotovo | `antiscrol.js` + `docs/rules.json` |
| Reel/příspěvek jen ze zpráv, bez přechodu na další | hotovo | `UrlPolicy.kt`, `antiscrol.js` |
| Obrazovka „Tohle je zablokované 🙂“ | hotovo | `ui/Components.kt` |
| Výběr souboru + fotoaparát pro story | hotovo | `MainActivity.kt` |
| Pravidla v `rules.json`, přibalená + stahovaná z GitHub Pages | hotovo (Pages je potřeba zapnout) | `docs/rules.json`, `RulesRepository.kt` |
| Přepínač profilů v nastavení (DataStore) | hotovo | `SettingsStore.kt` |
| Sestavení a vydání APK přes GitHub Actions | hotovo | `.github/workflows/android.yml` |

### Jak to drží pohromadě

Blokované stránky hlídají tři na sobě nezávislé vrstvy:

1. `shouldOverrideUrlLoading` – klasické načtení stránky a přesměrování.
2. Vložený skript – navigace uvnitř stránky; aplikace je dotázána **dřív**, než se URL změní,
   takže blokovaná stránka se vůbec nedostane do historie (tlačítko zpět na ní nemůže skončit).
3. `doUpdateVisitedHistory` – cokoliv, co by přesto prošlo, aplikace zjistí a vrátí se zpět.

O každé URL rozhoduje jen Kotlin (`UrlPolicy`); skript rozhodnutí pouze provádí.
`rules.json` obsahuje jen data (vzory URL, CSS, selektory), nikdy spustitelný kód.

Feed na úvodní stránce je schovaný dvakrát: pravidlem CSS a neprůhledným překrytím od spodního
okraje lišty stories dolů. Když se lišta stories nenajde nebo CSS přestane fungovat, překrytí zůstává
(bezpečný režim).

### Odchylky od zadání

- **Oprávnění k fotkám (`READ_MEDIA_IMAGES/VIDEO`) aplikace nežádá.** Používá systémový výběr
  souborů, který předá jen vybrané soubory a žádné oprávnění nepotřebuje. Žádá jen o fotoaparát
  (a o mikrofon, když si ho stránka vyžádá kvůli hlasové zprávě).
- **Navigace má čtvrtou položku Nastavení**, aby byl přepínač profilů dohledatelný.
- **„+ Story“** přejde na lištu stories a pokusí se klepnout na vlastní kroužek „Váš příběh“.
  Prohlížeč ale výběr souboru bez skutečného dotyku na stránku otevřít nemusí, proto aplikace
  zároveň ukáže nápovědu, kam klepnout.
- **Se zapnutými profily** jde otevřít i příspěvek z mřížky profilu (ne jen ze zpráv).

### Co je ověřené a co ne

Ověřeno:
- unit testy `core` (všechny řádky tabulky 3.1, triky s URL, neplatná pravidla) – 27 testů,
- `tools/inject-test.js` – vložený skript v Chromiu na napodobenině stránky (45 kontrol),
- sestavení a podpis APK v GitHub Actions, stažení přes veřejný odkaz,
- `tools/smoke-test.sh` – emulátor Androidu 14 v GitHub Actions, **bez přihlášení**:
  aplikace nastartuje bez pádu, fungují záložky a Nastavení, načte se stránka Instagramu,
  skript se vloží do skutečné stránky a `/explore/`, `/reels/` i reel otevřený mimo zprávy
  skončí na obrazovce „zablokováno“; tlačítko zpět se na zablokovanou stránku nevrátí.

Test na emulátoru je nespolehlivý: launcher emulátoru se občas zasekne a jeho systémové okno
překryje aplikaci. Stejný kód tak jednou prošel celý a jednou selhal v 9 kontrolách, všechny
ve chvílích, kdy test klepal přes to okno. Lepší by bylo použít obraz bez Google launcheru.

Test odhalil skutečnou chybu: krok zpět v historii WebView (`goBackOrForward`) ze zablokované
stránky někdy neudělá nic. Od verze 0.1.2 aplikace po 1,5 s zkontroluje, kde WebView opravdu
je, a případně načte úvodní stránku.

**Neověřeno – fáze 0 z bodu 5 stále platí a musí ji projít člověk s účtem:**
1. přihlášení a 2FA ve WebView,
2. že se na skutečném webu najde lišta stories a feed zmizí (selektory v `rules.json` jsou odhad),
3. zprávy včetně posílání fotek a hlasovek,
4. otevření reelu ze zpráv a zákaz přechodu na další,
5. nahrání story,
6. jestli Instagram nepoužívá další adresy, které teď končí na obrazovce „zablokováno“,
7. jestli Meta přihlášení z WebView po čase neomezí.

### Verze 0.2.0 – úpravy po prvním vyzkoušení v telefonu

Zpětná vazba: přihlášení je neohrabané, aplikace se seká, na profilu je vidět spodní lišta
Instagramu, chybí možnost povolit si feed na omezený čas, vzhled by chtěl vylepšit.

| Požadavek | Co se udělalo |
|---|---|
| Přihlášení automaticky z aplikace Instagram | **Nejde.** Android aplikace izoluje (každá má svoje cookies) a Instagram přihlášení jiným aplikacím nepředává. Místo toho: uvítací obrazovka s vysvětlením, tlačítko „Přihlásit se“ vede rovnou na formulář (bez mezistránky „Open Instagram“), zapnuté automatické vyplňování hesel (Google, Bitwarden…), session se zapíše na disk hned po přihlášení, takže se přihlašuje jen jednou. |
| Rychlost | Skript na stránce už nepočítá rozložení při každé změně (max. ~6× za s), dotykový posluchač, který brzdí scroll, je připojený jen tam, kde se scroll zamyká, a časovač běží 1× za s a v pozadí stojí. Záložky přepínají pohled přes vlastní odkazy stránky místo načítání celé stránky znovu. WebView předkresluje i mimo obrazovku. Úvodní obrazovka místo bílé při startu. |
| Spodní lišta Instagramu na profilu | Skrytá ve všech režimech (hledá se lišta připevněná dole s odkazy na záložky; selektor jde doplnit v `rules.json` → `selectors.bottomNav`). Na profilu jsou skryté i záložky Reels a Označení. |
| Reel z profilu | Ponecháno: se zapnutými profily jde otevřít jeden příspěvek/reel z mřížky, bez posunu na další. |
| Limit feedu | Nastavení → „Denní čas na feed“: úplně skrytý (výchozí) / 5 / 10 / 15 / 30 / 60 min. Feed se otevře tlačítkem na stránce Stories, odpočet běží jen s otevřeným feedem, zavře se při vypršení, při odchodu z aplikace a při přepnutí na Zprávy. Nuluje se o půlnoci. Explore a Reels zůstávají zablokované i s otevřeným feedem. |
| Přidání story | „+ Story“ teď na kroužek „Váš příběh“ klepne skutečným dotykovým eventem (stránka otevře výběr souboru jen po opravdovém klepnutí). Neověřeno s účtem. |
| Design | Nové barvy (lesní zelená na teplém podkladu, jantarová pro časovač), vlastní spodní lišta s ikonami, uvítací a načítací obrazovka, nastavení v kartách, nové překrytí feedu. |

Ověření 0.2.x: unit testy `core` (35), `tools/inject-test.js` (65 kontrol včetně režimu feedu,
skryté lišty, rychlého přepínání záložek a hledání kroužku „Váš příběh“), sestavení v CI a smoke
test na emulátoru bez přihlášení (uvítací obrazovka, přímý přechod na přihlašovací formulář,
nastavení s limitem feedu, všechny blokace). Běh pro 0.2.0 prošel celý; v dalších bězích se znovu
zasekával launcher emulátoru a polykal klepnutí, test proto teď klepnutí opakuje. S přihlášeným
účtem neověřeno.

Odolnost: když systém ukončí vykreslovací proces stránky (typicky kvůli paměti), aplikace se
znovu spustí místo pádu (`onRenderProcessGone`).

### Verze 0.3.0 – dvě stránky vedle sebe, jen jeden reel

| Požadavek | Co se udělalo |
|---|---|
| Při přepnutí ze Stories na Zprávy problikne feed | Stories a Zprávy jsou dvě samostatné stránky (dva WebView nad sebou). Přepnutí jen změní, která je vidět; předchozí zůstane nahoře, dokud nová nemá hotový obraz. Zprávy se načtou na pozadí pár sekund po Stories (na telefonech s malou pamětí až při prvním otevření). Když úvodní stránku opouští sám web, překrytí drží, dokud starý obsah opravdu nezmizí. |
| Po reelu od kamaráda šlo scrollovat dál | Zámek dřív platil jen pro adresu `/reels/ID/` a neplatil v dialogu. Teď se pozná i přehrávač otevřený nad konverzací (podle velikosti videa): svislé tahy se k webu vůbec nedostanou, kolečko a šipky také ne, reel se drží na místě, i kdyby stránka posouvala sama, a tlačítka na další reel jsou skrytá. Komentáře, klepnutí a tahy do stran fungují. |
| Rychlost a plynulost | Přepnutí karet bez načítání; skryté příspěvky se nevykreslují a jejich videa se nespouští; stránka na pozadí nic nepřehrává; při otevření klávesnice se stránka přepočítá jednou místo při každém snímku; cookies se zapisují mimo hlavní vlákno; ukazatel načítání nepřekresluje celou obrazovku; vydané APK prochází optimalizací R8. |

Zavření story nebo reelu od kamaráda vrací do konverzace, ne na Stories. Zpět z první stránky
Zpráv vede na Stories.

Ověření: `tools/reel-test.js` (skutečné dotyky v Chromiu na napodobeninách přehrávačů; na skriptu
verze 0.2.2 selhalo 9 kontrol, teď projdou všechny), `tools/inject-test.js`, unit testy `core`
a smoke test na emulátoru bez přihlášení včetně přepínání obou stránek. **S přihlášeným účtem
neověřeno**, hlavně jak přesně vypadá přehrávač reelu otevřený ze zpráv.

### Vydání nové verze

Tag nejde z cloudové relace pushnout přes git. Vydání dělá workflow *Android build* spuštěný
ručně (Actions → Android build → Run workflow) s vyplněným `release_tag`, např. `v0.3.0`.

### Zapnutí vzdálených pravidel

V nastavení repozitáře: *Settings → Pages → Deploy from a branch* → větev
`claude/pensive-mccarthy-f2i4hv`, složka `/docs`. Aplikace pak při startu zkusí
`https://vitduchecek-afk.github.io/AntiScrol/rules.json` a použije ho, pokud má vyšší `version`
než přibalená pravidla. Bez toho aplikace funguje s přibalenými.
