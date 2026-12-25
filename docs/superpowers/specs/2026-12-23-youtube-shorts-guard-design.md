# AntiScrol Shorts – návrh

> **Změna ve verzi 0.2.0:** zakrývání záložky a náhledů, popsané níže, je na přání uživatele pryč (problikávalo).
> Zůstalo jen vracení zpět a přibyl oficiální Instagram. Platný popis chování je v `youtube/README.md`.

**Záměr:** Oficiální aplikace YouTube zůstane, jak je (účet, notifikace, stahování, Premium), jen bez
nekonečného scrollování Shorts. Schváleno uživatelem 23. 12. 2026.

## Co má umět
- Samostatná aplikace (`cz.antiscrol.shorts`, název „AntiScrol Shorts“) ve stylu AntiScrol. Instagramová aplikace se nemění.
- Úvodní obrazovka provede zapnutím Usnadnění přístupu; potom je vidět, jestli ochrana běží, a jde vypnout.
- Záložka Shorts ve spodní liště je překrytá a nejde na ni klepnout.
- Náhledy Shorts (domů, hledání, pod videem) jsou překryté. Při rychlém scrollování smí probliknout.
- Short otevřený uvnitř YouTube se hned zavře.
- Short otevřený odkazem z jiné aplikace se přehraje; po přejetí na další se zavře a ukáže se vysvětlení.

## Co nemá dělat
- Nic neposílat (aplikace nemá oprávnění k internetu), nečíst obsah jiných aplikací (z těch bere jen název balíčku).
- Neupravovat aplikaci YouTube, neomezovat běžná videa, miniaturní přehrávač ani obraz v obraze.
- Nejhorší chyba: vyhazovat uživatele z běžného videa. Při nejistotě radši nechat být.

## Přístupy
- **A) Služba Usnadnění přístupu nad oficiální aplikací – vybráno.** Zůstane nativní YouTube; závisí na vnitřních názvech prvků.
- **B) Web YouTube ve vlastní aplikaci.** Shorts zmizí úplně, ale přihlášení Googlem bývá blokované a chybí nativní funkce.

## Rozhodnutí při stavbě
- Přehrávač se pozná podle ID `reel_recycler`, `reel_player_page_container`, `reel_watch_fragment_root`, `reel_watch_player`,
  musí být viditelný a zabírat ≥ 70 % výšky okna. `reel_time_bar` se nepoužívá (bývá i mimo Shorts).
- Náhledy a záložka ID nemají; poznají se podle popisku (`… - play Short`, `Shorts`) ve všech jazycích, protože „Short“ se nepřekládá.
- Překrytí náhledů propouští dotyky, aby přes něj šlo scrollovat; klepnutí skončí zavřením Shortu.
- Odkaz = přehrávač se objevil do 10 s po příchodu z jiné aplikace než z plochy a bez klepnutí v YouTube.
- Další Short = součet posunů přehrávače přesáhl polovinu jeho výšky (nedotažené přejetí, které se vrátí, nevadí).
