# AntiScrol Shorts

Omezí Shorts v **oficiální aplikaci YouTube**. Zbytek YouTube (účet, notifikace, stahování, Premium) zůstává.

| V YouTube | Co se stane |
|---|---|
| Záložka Shorts | překrytá, nejde na ni klepnout |
| Náhledy Shorts domů, v hledání a pod videem | překryté; scrollovat přes ně jde, při rychlém švihu mohou probliknout |
| Klepnutí na Short uvnitř YouTube | hned se zavře |
| Short z odkazu v jiné aplikaci | přehraje se; přejetí na další ho zavře |
| Běžná videa, miniaturní přehrávač, obraz v obraze | beze změny |

## Zapnutí
1. Nainstaluj `AntiScrolShorts.apk` a otevři ji.
2. **Otevřít Usnadnění přístupu** → **AntiScrol Shorts** → zapnout a potvrdit.
3. Hlásí-li Android 13+ „Omezené nastavení“: Informace o aplikaci → ⋮ → **Povolit omezená nastavení** a bod 2 zopakovat.

## Soukromí
Aplikace nemá oprávnění k internetu (kontroluje se při každém sestavení) a nic neukládá. Čte jen obrazovku YouTube;
u ostatních aplikací zjišťuje název balíčku, aby poznala, že Short otevřel odkaz.

## Když to po aktualizaci YouTube přestane fungovat
Přehrávač se pozná podle vnitřních názvů a náhledy podle popisků pro čtečky obrazovky. Obojí je na jednom místě:
`youtube-core/src/main/kotlin/cz/antiscrol/shorts/core/ScreenReader.kt`.

## Moduly
- `youtube-core` – rozhodování bez závislosti na Androidu, pokryté testy.
- `youtube` – služba Usnadnění přístupu a obrazovka aplikace.
- `youtube-fake` – náhrada YouTube jen pro test na emulátoru (`tools/youtube-smoke-test.sh`), nikdy se nevydává.

## Vydání
Zvyš číslo ve `youtube/version.txt` a nahraj změnu. Když projdou testy, GitHub Actions vytvoří vydání `shorts-v…`. Nesmí být označené jako „latest“: na to vede odkaz ke stažení AntiScrol pro Instagram.
