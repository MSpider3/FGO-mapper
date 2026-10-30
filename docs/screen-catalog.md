# Screen catalog

Every FGO screen seen during the walkthroughs (plan.md A1–A3): how to recognise it, what can be tapped there, and which keys should work.

- **Points are in screen px of the Waydroid capture (1920×1040)** unless marked *script*. S2 converts them to script space (2560×1440) with FGA's `FgoGameAreaManager`; don't hand-convert.
- Reference images: `docs/reference-images/<En|Jp>/<screen-id>/NN.png`, saved with `tools/shot.sh <En|Jp> <screen-id>`.
- Screen ids that match a classifier screen ([screen-detection.md](screen-detection.md)) use that id. Everything else is `other` for the classifier until S7 decides it deserves its own id.

Entry template:

```markdown
### <screen-id>  (EN ✔/✗  JP ✔/✗)
- Identify: <static button or label to use as template>
- Elements: <name (x, y)>, …
- Keys: <keys that should work here>
- JP diff: <what JP does differently, or —>
- Seen in: En/<screen-id>/01.png
```

## Boot and download

### dialog_data_update  (EN ✔  JP ✗)
- Identify: "Data Update" title with a "confirmation" mark between the two buttons.
- Elements: Cancel (676, 812), Begin Data Update (1244, 812).
- Keys: `Enter` → Begin, `Esc` → Cancel (generic dialog: right = confirm, left = cancel).
- JP diff: not seen yet.
- Seen in: En/dialog_data_update/01.png

### loading_download  (EN ✔  JP ✗)
- Identify: "Download nn%" bar bottom-left, "CONNECTING.." + Fou silhouette bottom-right.
- Elements: left/right chevrons (160, 520) / (1760, 520) page through servant profiles while it downloads.
- Keys: `←` `→` for the chevrons; nothing else. Classifier: `other`.
- JP diff: not seen yet.
- Seen in: En/loading_download/01.png

### loading_done_tap / loading_tips  (EN ✔  JP ✗)
- Identify: "Please Tap the Screen" under the servant profile after download; "TIPS" banner + "LOADING..." + Fou bottom-right while scenes load.
- Elements: anywhere (tap to continue, done screen only). Tips screen has nothing tappable.
- Keys: `Space` → tap centre. Classifier: `other`.
- Seen in: En/loading_done_tap/01.png, En/loading_tips/01.png

### title  (EN ✔  JP ✗)
- Identify: Fate/Grand Order logo, "Touch Screen", `Data Transfer` / `Clear Cache` buttons bottom-left, version `Ver.2.94.2`.
- Elements: touch anywhere (1100, 600) — avoid the two buttons; Data Transfer (296, 920); Clear Cache (582, 920).
- Keys: `Space` → tap (1100, 600). Never bind Clear Cache.
- Seen in: En/title/01.png

## Generic dialog (one pattern, many screens)

All confirm dialogs seen so far share one frame: title on top, a "confirmation · Fate/Grand Order" mark between two buttons, **left = cancel/no at (676, 812)**, **right = confirm/yes at (1240, 812)** (±10 px). One `dialog` screen with `Enter` → right, `Esc` → left covers all of them.

| id | Title / text | Left | Right | Notes |
|---|---|---|---|---|
| dialog_data_update | Data Update | Cancel | Begin Data Update | |
| dialog_country | Terms of Use… select country | Cancel | Confirm | scrollable 2-column list (430–700 y); a slow 220 px swipe moves ~1 row. No India / "Other" in EN. |
| dialog_terms | Terms of Use and Privacy Policy | Disagree | Agree | extra Terms / Privacy links at (676, 664) / (1244, 664) |
| dialog_skip | Skip this Cutscene? | No | Yes (1232, 808) | after story SKIP |
| dialog_confirm | Confirm Gender/Name | No | Yes | after name entry |

## Story

### story  (EN ✔  JP ✗)
- Identify: `SKIP ▶▶` pill top-right (1764, 60); LOG / AUTO / ◇ stack on the right of the text box.
- Elements: text box / anywhere → advance; SKIP (1764, 60); LOG (1804, 808); AUTO (1804, 892); ◇ hide UI (1804, 964).
- Keys: `Space`/`Enter` → advance (tap 960, 880); `S` → SKIP then the dialog's Yes needs `Enter` (2 presses; or a `taps` [SKIP, Yes] binding); `L` → LOG; `A` → AUTO.
- Back closes LOG (tested: `KEYCODE_BACK`), so `Esc` → `back` works.
- Seen in: En/story/01.png, En/story_log/01.png (log overlay: scrollable history, dimmed scene)

### name_entry  (EN ✔  JP ✗)
- Identify: "Name Entry" title, text field, OK, "Select Gender" with ◀ ▶ chevrons.
- Elements: text field (1326, 516); OK (1328, 692); gender chevrons (130, 516) / (760, 516) or swipe on the character.
- **IME finding:** with Waydroid's physical keyboard, the soft keyboard view is hidden (`mIsInputViewShown=false`) but `mInputShown=true`, and Unity shows its own white input strip at the bottom (y≈934, OK at 1868, 934) plus the Android nav bar. The mapper's IME gate (S1) must treat this as "IME visible" and pass every key through. Verify with `AccessibilityWindowInfo.TYPE_INPUT_METHOD` in S1.
- Seen in: En/name_entry/01.png, En/name_entry_ime/01.png

## Battle

Game area during battle is 16:9 inside the 1920×1040 screen: ~1848×1040 at x≈36 (blue side bars). FGA's game-area manager handles this.

### battle  (EN ✔  JP ✗)
- Identify: big round `Attack` button bottom-right (1676, 876) — FGA `battle.png` region.
- Elements: Attack (1676, 876); **skills (y = 836): servant 1 x = 144 / 270 / 398, servant 2 x = 600 / 728 / 856, servant 3 x = 1060 / 1188 / 1316** (seen with a full 3-servant party; locked skills are just absent); enemies: tap the enemy on the field (left of three ≈ (460, 480)) or its name bar on top; enemy name bars: Skeleton B (460, 50), Skeleton A (820, 50); Command Spell (1552, 130); Battle MENU (1720, 300); Master SKILL (1736, 452); BATTLE SPEED (1676, 90) (appears after the first turn); wave / enemies / turn counter top-right.
- Keys: as SPEC default (`1–9` skills, `Enter` Attack, `Z X C` targets, `Q W E` master, `Tab` speed?).
- Tutorial overlays ("Touch" arrows, hint text) block other taps until the pointed control is tapped.
- While a skill animation plays, Attack and skills are greyed out (~3 s). Taps are ignored, not queued — the stale-frame wait in architecture §3 covers this.
- Master SKILL opens a row of 3 icons left of the button: (1328, 452) (1456, 452) (1584, 452); tap the button again to close. Seen in: En/battle_master/01.png
- Battle MENU: Withdraw (1356, 358), Confirm Skill Use toggle (1316, 548), NP Speed (1644, 548), Skip Enemy Fadeout (1316, 648), Items Dropped (778, 846), Volume (1140, 846), ✕ (1732, 160). Back also closes it (untested; ✕ works). Seen in: En/battle_menu/01.png
- Seen in: En/battle/01–06.png

### skill_confirm  (EN ✔  JP ✗)
- Identify: "Confirm Skill Use" panel, skill icon + name + Cooldown, ✕ top-right of panel.
- Elements: Cancel (648, 610); OK (1264, 610); ✕ (1640, 260).
- Keys: `Enter` → OK, `Esc` → Cancel. **On by default.** Either the skill key needs a second press, or the setup guide tells the user to turn off skill confirmation in game Settings (FGA does the same). Decide in S2.
- Seen in: En/skill_confirm/01.png

### servant_target  (EN ✔  JP ✗)
- Identify: "Select Target" title over dark backdrop with servant portraits.
- Elements: 1-servant tutorial: centre (960, 640). 3-servant positions to capture later.
- Keys: `1 2 3`.
- Seen in: En/servant_target/01.png

### cards  (EN ✔  JP ✗)
- Identify: 5 face cards along the bottom with Buster/Arts/Quick art; `◀ Back` bottom-right (1768, 984).
- Elements: cards 1–5 at x = 230, 594, 960, 1324, 1704, y = 760 (confirmed with a full 5-card hand, EFFECTIVE/RESIST tags above cards); NP card for servant 1 at (660, 320) (servants 2/3 expected at ~960 / ~1260, y 320 — confirm in A3); Back (1768, 984).
- Tutorial only: "Empty" slots are tappable placeholders.
- Keys: `1–5` cards, `6 7 8` NPs, `Esc` → Back.
- Seen in: En/cards/01–06.png

### np_animation  (EN ✔  JP ✗)
- Identify: NP name banner across the lower third, "NP Lv. 1 Charge 100%". Nothing tappable. Classifier: `other`.
- Seen in: En/np_animation/01.png

### result  (EN ✔  JP ✗)
- Identify: "RESULT" title top-centre; pages: Servant Bond → EXP Gained → Items Dropped.
- Elements: bond/EXP pages: tap anywhere ("Please Tap the Screen", 960, 930). Items page: Next (1636, 924); Display toggle (1628, 74); item icons tappable for details.
- Keys: `Space`/`Enter` → tap / Next.
- Seen in: En/result/01–02.png, En/result_drops/01.png

## Map and quests

### map  (EN ✔  JP ✗)
- Identify: chapter title top-right ("Flame Contaminated City: Fuyuki"), `⌂ Terminal` top-left, `MENU` bottom-right, master portrait + Lv/AP bottom-left.
- Elements: Terminal (180, 60); MENU (1656, 936); quest nodes (tutorial: 960, 540); Ltd. Time gifts (656, 940); Weekly Missions (800, 930).
- Keys: `Esc` → Terminal/back; `M` → MENU; node keys TBD (positions vary per map).
- Seen in: En/map/01.png

### quest_list  (EN ✔  JP ✗)
- Identify: `◀ Close` top-left, quest banners down the right half with AP cost, scrollbar at x≈1760.
- Elements: Close (180, 60); first quest banner (1320, 260); list scrolls vertically.
- Keys: `Esc` → Close; `1…` → banners; `PgUp/PgDn` scroll.
- Seen in: En/quest_list/01.png

### quest_rewards  (EN ✔  JP ✗)
- Identify: "Quest Clear Rewards" title; "Please Tap the Screen".
- Keys: `Space` → tap (960, 930).
- Seen in: En/quest_rewards/01.png

### help_page  (EN ✔  JP ✗)
- Identify: light paper panel with a headline in quotes; `Next` bottom-right (1676, 976), `Previous` bottom-left (248, 976), ✕ top-right (1832, 46) on the last page.
- Keys: `Enter`/`→` → Next, `←` → Previous, `Esc` → ✕.
- Seen in: En/help_page/01.png

### dialog_follow  (EN ✔  JP ✗)
- Identify: "Would you like to Follow the user who supported you…" with the support row; three buttons.
- Elements: Close (394, 886), Send Request (958, 886), Follow (1524, 886).
- Keys: `Esc` → Close. Don't bind Send Request by default (it contacts another player).
- Seen in: En/dialog_follow/01.png

## Menus

**Android Back = the screen's `◀ Close`/`Return`** on menu screens (tested on Party Setup and Formation, even mid-tutorial). So `Esc` → `back` covers all of them.

### main_menu  (EN ✔  JP ✗)
- Identify: bottom bar of 7 diamond icons over the current screen, `CLOSE` above it at right.
- Elements: Terminal (232, 880), Formation (476, 880), Enhance (716, 880), Summon (960, 880), Shop (1204, 880), Friends/Following (1444, 880), My Room (1680, 880), CLOSE (1660, 680), Latest Record (1824, 790).
- Keys: `M` toggles (MENU / CLOSE); `F1`–`F7` or number keys for the 7 icons (decide in S2).
- Seen in: En/main_menu/01.png

### summon  (EN ✔  JP ✗)
- Identify: "Summon" title top-right, banner art, currency bar (quartz / tickets / FP) on top.
- Elements: Close (180, 60); summon button (956, 816) (tutorial 11x); banner switch arrows at screen edges (not in tutorial).
- **Never bind a key that summons on the user's real account** (AGENTS rule 10). Default keymap leaves summon buttons unbound; label-only.
- Confirm dialog (generic layout, buttons lower): Close (676, 854), OK (1244, 854). Seen in: En/dialog_summon_confirm/01.png
- Animation: tap (960, 520) advances; ~60 s for 11x. Result grid: 6 × 2 portraits, bottom buttons Formation / Enhancement / Summon again / Sell (Sell at 1546, 970 — never bind).
- Seen in: En/summon/01.png, En/summon_animation/01.png, En/summon_result/01.png

### formation_menu  (EN ✔  JP ✗)
- Identify: "Formation" title, vertical list: Party Setup (1410, 240), Support Setup (1410, 456), Spirit Origin List (1410, 672), Second Archive (1410, 888) — scrolls.
- Seen in: En/formation_menu/01.png

### party_setup / party_confirm  (EN ✔  JP ✗)
- Identify: "Party Setup" or "Confirm Party" title; 6 member columns: x = 226, 516, 806 (starting), 1096, 1384, 1696 (sub); `OK` / `Start Quest` bottom-right (1720, 970).
- Elements: member slot (x, 440); bottom bar Master Equip (176, 980), Line up (354, 980), Auto Setup (466, 980), Edit Party (576, 980), Class Affinity (688, 980); party arrows ◀ ▶ around "PARTY I" (~720 / ~1200, 30) — swipe also changes party.
- Keys: `Enter` → OK/Start Quest; `←`/`→` → party; `1–6` → slots.
- party_confirm appears after picking a support, before every quest. Auto-burning toggle at (1310, 976).
- Seen in: En/party_setup/01.png, En/party_confirm/01.png

### servant_select  (EN ✔  JP ✗)
- Identify: "Select Servant" title, 6-column grid of portraits, Filter / sort buttons top-right, left tool column.
- Elements: grid x = 290, 560, 830, 1100, 1370, 1640; rows y = 420, 710 (scrolls); Close (180, 60).
- Keys: arrows to move? Probably label-only + scroll; decide in S5.
- Seen in: En/servant_select/01.png

### support  (EN ✔  JP ✗)
- Identify: "Select Support" title; class filter row (y ≈ 186: all, Saber, Archer, … MIX); list of support rows with "Confirm Support Setup" buttons. FGA `support_screen.png`.
- Elements: Return (180, 60); class icons x ≈ 72, 168, 264, 360, 456, 552, 648, 744, 840, 936, 1040; Update List (1376, 186); rows: first at y ≈ 410, pitch ≈ 288 px, tap the row body (760, y).
- Scroll: a slow 288 px swipe moved the list ~320 px (small fling). Use FGA's `swipe8`/no-fling swipe for `PgUp/PgDn` (S4).
- Keys: `1 2 3` → visible rows; `PgUp/PgDn` → scroll; `Q`… class filter? (S2 decides); `Esc` → Return.
- Seen in: En/support/01–03.png

### enhance_menu / enhance_servant / material_select  (EN ✔  JP ✗)
- enhance_menu: same right-hand list layout as Formation (Servant 1410, 230 · Skill · Craft Essence · Ascension …). Seen in: En/enhance_menu/01.png
- enhance_servant: servant portrait left (select 320, 560), material grid 10 × 2 (x 660…1800, y 340 / 470), Auto Select (1600, 242), Clear (1792, 242), Enhance (1680, 970). Seen in: En/enhance_servant/01.png
- material_select: 5-column grid x = 260, 530, 800, 1070, 1340; rows y = 420, 710, 990; Cancel All (1706, 314); OK (1706, 958). Hold-and-drag multi-select. Seen in: En/material_select/01.png
- Confirm dialog uses the generic layout with buttons at y = 850. Result: "Success" splash, tap to continue (En/enhance_success/01.png).
- Keys: label-only + `Enter` → Enhance/OK, `Esc` → back. Grid keys: decide in S5.

### terminal  (EN ✔  JP ✗)
- Identify: "Chaldeas" vertical text at right edge, Mash on the left, banner list on the right; `◀ News` top-left (180, 60); `Event Shop` top-right.
- Elements: banner list x ≈ 1290 (scrolls; a slow 460 px swipe scrolled exactly 460 px — no fling); Chaldea Gate, story chapters (e.g. Fuyuki ≈ (1290, 790) after one scroll), Main Interlude; Ltd. Time gifts (656, 940); missions (800, 930); MENU (1656, 936).
- Keys: `PgUp/PgDn` scroll; `1…` visible banners (label-only until S7); `M` MENU.
- Seen in: En/terminal/01–02.png

### my_room / game_options  (EN ✔  JP ✗)
- my_room: right-hand list (same layout as Formation). Items in order: Material (Story/Servant/Gallery), Item List, Soundtrack, Master Profile, …, Game Options, Issue Transfer Number, Account Linking, Return to Title. A 560 px swipe ×3 reaches the bottom.
- game_options: long single scroll page; sliders catch swipes that start on them, so `PgDn` should swipe at x ≈ 200 (left margin) — check in S4.
- **Never bind Issue Transfer Number / Account Linking / Return to Title.**
- Seen in: En/my_room/01–02.png, En/game_options/01.png

## Popups (first login of the day)

After the tutorial's first section the game queues ~10 popups: Total + Consecutive Login Bonus (single `Close` at (960, 812)), event/news banners (`Close` at (960, 812)), help pages (✕ at (1832, 46)), a full-screen **news web view** (✕ at (1832, 46)), and an ad for the paid Start Dash summon (✕ only). They also return to Terminal afterwards.
- **Android Back closes ✕-style help pages, but on the last popup it opened the news web view** — so `Esc` can open things. Prefer tapping the visible close button: `Enter`/`Space` → `Close` (960, 812) on single-button dialogs, `Esc` → ✕ (1832, 46) on paper help pages.
- Seen in: En/dialog_login_bonus/01.png, En/dialog_news/01.png, En/news_webview/01.png, En/help_page/01.png

## A1 summary (EN tutorial, 2026-10-30)

- Played: data download, title, country/terms, prologue mock battle, name entry, Fuyuki sections 1–3, tutorial 11x summon, party setup, support select, servant enhancement, first-login popups, Terminal, My Room, Game Options. Account name `MapperTest`, country set to United States (EN has no India / Other).
- **Everything ran with the host screen locked** (DMS lock, keep-awake on): adb taps, swipes, `input text`, `keyevent BACK`, screencap all work; the game animates at normal speed (frames differ every second during summon).
- `waydroid app launch` hung with "Failed to get service waydroidplatform" while locked; `adb shell am start -n com.aniplex.fategrandorder.en/jp.delightworks.Fgo.player.AndroidPlugin` works.
- Not seen yet (later or A3): 3 enemies + enemy NP gauges, NP cards of servants 2/3, command spells, withdraw/continue/game-over, AP recovery, shop, present box, friend list, CE/command-code screens, Interludes, events.
