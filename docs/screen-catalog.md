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

### dialog_data_update  (EN ✔  JP ✔)
- Identify: "Data Update" title with a "confirmation" mark between the two buttons.
- Elements: Cancel (676, 812), Begin Data Update (1244, 812).
- Keys: `Enter` → Begin, `Esc` → Cancel (generic dialog: right = confirm, left = cancel).
- JP diff: same layout; データ更新, キャンセル / データ更新開始. On a fresh JP install it comes before terms and title (1.39 GB).
- Seen in: En/dialog_data_update/01.png, Jp/dialog_data_update/01.png

### loading_download  (EN ✔  JP ✔)
- Identify: "Download nn%" bar bottom-left, "CONNECTING.." + Fou silhouette bottom-right.
- Elements: left/right chevrons (160, 520) / (1760, 520) page through servant profiles while it downloads.
- Keys: `←` `→` for the chevrons; nothing else. Classifier: `other`.
- JP diff: label ダウンロード中 nn%; otherwise same.
- Seen in: En/loading_download/01.png, Jp/loading_download/01.png

### loading_done_tap / loading_tips  (EN ✔  JP ✔)
- Identify: "Please Tap the Screen" under the servant profile after download; "TIPS" banner + "LOADING..." + Fou bottom-right while scenes load.
- Elements: anywhere (tap to continue, done screen only). Tips screen has nothing tappable.
- Keys: `Space` → tap centre. Classifier: `other`.
- JP diff: 画面をタッチしてください; same layout.
- Seen in: En/loading_done_tap/01.png, En/loading_tips/01.png, Jp/loading_done_tap/01.png, Jp/loading_tips/01.png

### title  (EN ✔  JP ✔)
- Identify: Fate/Grand Order logo, "Touch Screen", `Data Transfer` / `Clear Cache` buttons bottom-left, version `Ver.2.94.2`.
- Elements: touch anywhere (1100, 600) — avoid the two buttons; Data Transfer (296, 920); Clear Cache (582, 920).
- Keys: `Space` → tap (1100, 600). Never bind Clear Cache.
- JP diff: 引き継ぎ (294, 920) / 端末保存データクリア (584, 920) — the second **clears device data**, never bind. `Ver.2.140.0`.
- Seen in: En/title/01.png, Jp/title/01.png

## Generic dialog (one pattern, many screens)

All confirm dialogs seen so far share one frame: title on top, a "confirmation · Fate/Grand Order" mark between two buttons, **left = cancel/no at (676, 812)**, **right = confirm/yes at (1240, 812)** (±10 px). One `dialog` screen with `Enter` → right, `Esc` → left covers all of them. JP uses the same frame and positions (A2); only the labels differ.

| id | Title / text | Left | Right | Notes |
|---|---|---|---|---|
| dialog_data_update | Data Update / データ更新 | Cancel / キャンセル | Begin Data Update / データ更新開始 | |
| dialog_country | Terms of Use… select country | Cancel | Confirm | EN only. scrollable 2-column list (430–700 y); a slow 220 px swipe moves ~1 row. No India / "Other" in EN. |
| dialog_terms | Terms of Use and Privacy Policy / 利用規約同意確認 | Disagree / 同意しない | Agree / 同意する | EN: extra Terms / Privacy links at (676, 664) / (1244, 664); JP: one 利用規約 link (960, 646) |
| dialog_skip | Skip this Cutscene? / このイベントをスキップしますか？ | No / いいえ (688, 810) | Yes / はい (1232, 808) | after story SKIP |
| dialog_confirm | Confirm Gender/Name; JP also 受け取り確認 (present box) | No / キャンセル | Yes / 受け取る | after name entry; Jp/dialog_confirm/01–02.png |
| dialog_connection_error | ゲームサーバーとの通信が切れました。リトライしますか？ | 終了 (→ title) | やり直す (retry) | JP (seen twice). `Enter` = retry is safe; `Esc` would quit to title. Jp/dialog_connection_error/01.png |

- S2 check (JP): on these dialogs the classifier says `other`, so `Enter` is unbound today (`Classify: screen=other`, no Key line). The generic `dialog` screen is S7 work.

## Story

### story  (EN ✔  JP ✔)
- Identify: `SKIP ▶▶` pill top-right (1764, 60); LOG / AUTO / ◇ stack on the right of the text box.
- Elements: text box / anywhere → advance; SKIP (1764, 60); LOG (1804, 808); AUTO (1804, 892); ◇ hide UI (1804, 964).
- Keys: `Space`/`Enter` → advance (tap 960, 880); `S` → SKIP then the dialog's Yes needs `Enter` (2 presses; or a `taps` [SKIP, Yes] binding); `L` → LOG; `A` → AUTO.
- Back closes LOG (tested: `KEYCODE_BACK`), so `Esc` → `back` works.
- JP diff: same layout and positions (`SKIP` text is English on JP too). Story scenes are pillarboxed (~36 px blue diamond bars left/right); battle renders full width. S2 verified on JP: `Key: S → {"ref":"story.skip"} screen=story` taps (1740, 58) then (1192, 794) → skipped in one press (4×). `Esc` closed LOG.
- Seen in: En/story/01.png, En/story_log/01.png (log overlay: scrollable history, dimmed scene), Jp/story/01.png, Jp/story_log/01.png

### name_entry  (EN ✔  JP ✔)
- Identify: "Name Entry" title, text field, OK, "Select Gender" with ◀ ▶ chevrons.
- Elements: text field (1326, 516); OK (1328, 692); gender chevrons (130, 516) / (760, 516) or swipe on the character.
- **IME finding:** with Waydroid's physical keyboard, the soft keyboard view is hidden (`mIsInputViewShown=false`) but `mInputShown=true`, and Unity shows its own white input strip at the bottom (y≈934, OK at 1868, 934) plus the Android nav bar. The mapper's IME gate (S1) must treat this as "IME visible" and pass every key through. Verify with `AccessibilityWindowInfo.TYPE_INPUT_METHOD` in S1.
- JP diff: identical layout (決定 1328, 692; 性別の選択 chevrons 130 / 760, 524); same Unity input strip.
- Seen in: En/name_entry/01.png, En/name_entry_ime/01.png, Jp/name_entry/01.png, Jp/name_entry_ime/01–02.png

## Battle

Game area during battle is 16:9 inside the 1920×1040 screen: ~1848×1040 at x≈36 (blue side bars). FGA's game-area manager handles this.

### battle  (EN ✔  JP ✔)
- Identify: big round `Attack` button bottom-right (1676, 876) — FGA `battle.png` region.
- Elements: Attack (1676, 876); **skills (y = 836): servant 1 x = 144 / 270 / 398, servant 2 x = 600 / 728 / 856, servant 3 x = 1060 / 1188 / 1316** (seen with a full 3-servant party; locked skills are just absent); enemies: tap the enemy on the field (left of three ≈ (460, 480)) or its name bar on top; enemy name bars: Skeleton B (460, 50), Skeleton A (820, 50); Command Spell (1552, 130); Battle MENU (1720, 300); Master SKILL (1736, 452); BATTLE SPEED (1676, 90) (appears after the first turn); wave / enemies / turn counter top-right.
- **Enemy slots (A2, JP):** name bars at x ≈ 100 / 448 / 794 (y 58) = FGA slots A / B / C, left → right. With 2 enemies they fill B and C (A is empty). The game's own letters run right → left (rightmost = "A"), so key labels should say left / middle / right, not the game's letters.
- Keys: as SPEC default (`1–9` skills, `Enter` Attack, `Z X C` targets, `Q W E` master, `Tab` speed?).
- Tutorial overlays ("Touch" arrows, hint text) block other taps until the pointed control is tapped. They also dim the screen, so the classifier says `other` while one is up.
- While a skill animation plays, Attack and skills are greyed out (~3 s). Taps are ignored, not queued — the stale-frame wait in architecture §3 covers this.
- Master SKILL opens a row of 3 icons left of the button: (1328, 452) (1456, 452) (1584, 452); tap the button again to close. Seen in: En/battle_master/01.png, Jp/battle_master/01.png
- Battle MENU: Withdraw (1356, 358), Confirm Skill Use toggle (1316, 548), NP Speed (1644, 548), Skip Enemy Fadeout (1316, 648), Items Dropped (778, 846), Volume (1140, 846), ✕ (1732, 160). Back also closes it (tested on JP via `Esc`; classifier says `battle` with the menu open). Seen in: En/battle_menu/01.png, Jp/battle_menu/01.png
- Command spells (JP, A2): `令呪` (1550, 100) opens a panel: 宝具解放 (960, 520), 霊基修復 (960, 740) (scrolls; each costs 1 of 3), ✕ (1632, 214). Classifier says `battle`; `Esc` → back closed it. **Never bind the rows.** Seen in: Jp/command_spell/01.png
- JP diff: labels 令呪 / バトルメニュー / マスタースキル are Japanese (FGA ships `Jp/battle_menu.png`); BATTLE / ENEMY / TURN panel stays English, enemy count reads 残り n体. Skill icons sit at y ≈ 820 on JP (the 836 tap still lands inside). Battle menu labels: 撤退する (inert in the tutorial), スキル使用確認, 宝具演出等速, エネミー消滅短縮, 戦利品一覧, 音量設定; plus a class-affinity chart. S2 verified on JP: `1–9`, `Enter`, `Z X C`, `Tab`, `W` (`taps` [open, skill 2]) all hit; logs: `Key: X → {"ref":"enemy.target.B"}` → (448, 58) moved TARGET to the left of 2 enemies, `Z` → (101, 58) to the left of 3.
- Seen in: En/battle/01–06.png, Jp/battle/01–06.png (05 = 3-servant party, 06 = 3 enemies)

### skill_confirm  (EN ✔  JP ✔)
- Identify: "Confirm Skill Use" panel, skill icon + name + Cooldown, ✕ top-right of panel.
- Elements: Cancel (648, 610); OK (1264, 610); ✕ (1640, 260).
- Keys: `Enter` → OK, `Esc` → Cancel. **On by default.** Either the skill key needs a second press, or the setup guide tells the user to turn off skill confirmation in game Settings (FGA does the same). Decide in S2.
- **Fixed after A2:** its own `skill_confirm` screen (FGA `skill_use.png`, EN + JP) is checked before `battle`; `Enter` → `skill.ok`, `Esc` → back.
- **S2 finding (JP, A2):** the classifier said `battle` here (dimmed Attack still matches), so `Enter` → `battle.attack` tapped (1697, 867) outside the panel and **cancelled the skill**. Needs its own screen (FGA has `Jp/skill_use.png`) checked before `battle`, or the guide must turn confirmation off. Probably the same on EN.
- JP diff: スキル使用 title, キャンセル / 決定, チャージタイム n; same positions.
- Seen in: En/skill_confirm/01.png, Jp/skill_confirm/01–02.png

### servant_target  (EN ✔  JP ✔)
- Identify: "Select Target" title over dark backdrop with servant portraits.
- Elements: 1-servant tutorial: centre (960, 640). 3-servant (JP, A2): portraits ≈ (520, 560) / (960, 560) / (1400, 560); ✕ (1620, 216). Key taps land at (542, 636) / (960, 636) — inside the portraits.
- Keys: `1 2 3`.
- JP diff: 対象を選択してください header (needs `Jp/select_target.png`, now in assets). Before it existed, JP classified this as `battle` and `1` tapped skill A1 behind the picker (picker cancelled). **S2 verified on JP with the template:** `Classify: screen=servant_target 5ms` · `Key: 1 → {"ref":"target.servant.A"}` · `Gesture: Point(x=700, y=880) → px (542, 636)` → Mash's skill applied to Mash; `2 → target.servant.B` (960, 636) → master skill applied to servant 2.
- Seen in: En/servant_target/01.png, Jp/servant_target/01–03.png (03 = 3 servants)

### cards  (EN ✔  JP ✔)
- Identify: 5 face cards along the bottom with Buster/Arts/Quick art; `◀ Back` bottom-right (1768, 984).
- Elements: cards 1–5 at x = 230, 594, 960, 1324, 1704, y = 760 (confirmed with a full 5-card hand, EFFECTIVE/RESIST tags above cards); NP cards y ≈ 320: servant 1 (660, 320), servant 3 ≈ (1300, 330) (JP, A2; servant 2 ≈ 960 by symmetry); Back (1768, 984).
- Tutorial only: "Empty" slots are tappable placeholders.
- Keys: `1–5` cards, `6 7 8` NPs, `Esc` → Back.
- JP diff: Back reads 戻る (FGA `Jp/cards_back.png`); card type words stay English. JP-only: "1st Bonus 全カードQuick効果獲得!" banner after the first pick, CRITICAL % per card, WEAK / 1st–3rd Attack badges. S2 verified: `8 → cards.np.C` tapped (1293, 289) and fired the NP; `1 2 3` faces fine (classify 2–7 ms).
- Seen in: En/cards/01–06.png, Jp/cards/01–05.png

### np_animation  (EN ✔  JP ✔)
- Identify: NP name banner across the lower third, "NP Lv. 1 Charge 100%". Nothing tappable. Classifier: `other`.
- JP diff: banner text is Japanese.
- Seen in: En/np_animation/01.png, Jp/np_animation/01.png

### result  (EN ✔  JP ✔)
- Identify: "RESULT" title top-centre; pages: Servant Bond → EXP Gained → Items Dropped.
- Elements: bond/EXP pages: tap anywhere ("Please Tap the Screen", 960, 930). Items page: Next (1636, 924); Display toggle (1628, 74); item icons tappable for details.
- Keys: `Space`/`Enter` → tap / Next.
- JP diff: サーヴァントとの絆 / 画面をタッチしてください; drops page 獲得した戦利品, 次へ (1640, 920), 表示切替 (1626, 74). A MASTER MISSION toast can cover the RESULT title — still classified `result` (12 ms). The drops page classifies `result` (FGA `mat_rewards`) since S7; `Space`/`Enter` → 次へ.
- Seen in: En/result/01–02.png, En/result_drops/01.png, Jp/result/01–03.png, Jp/result_drops/01.png

## Map and quests

### map  (EN ✔  JP ✔)
- Identify: chapter title top-right ("Flame Contaminated City: Fuyuki"), `⌂ Terminal` top-left, `MENU` bottom-right, master portrait + Lv/AP bottom-left.
- Elements: Terminal (180, 60); MENU (1656, 936); quest nodes (tutorial: 960, 540); Ltd. Time gifts (656, 940); Weekly Missions (800, 930).
- Keys: `Esc` → Terminal/back; `M` → MENU; node keys TBD (positions vary per map).
- JP diff: ターミナル / 炎上汚染都市 冬木; same positions. JP-only small icon (1462, 936) left of MENU; AP `+` (272, 996) opens dialog_ap_recovery. Nodes seen: X-C (970, 520), X-D (1040, 260).
- Seen in: En/map/01.png, Jp/map/01–03.png

### quest_list  (EN ✔  JP ✔)
- Identify: `◀ Close` top-left, quest banners down the right half with AP cost, scrollbar at x≈1760.
- Elements: Close (180, 60); first quest banner (1320, 260); list scrolls vertically.
- Keys: `Esc` → Close; `1`/`Enter` → first banner, `2` → second (`quest.first`/`quest.second`, classified `quest_menu` by Close + the banner's `AP` label). Rows are 375 script px apart. Free Quest banners have an ⓘ (quest info) button at the right end (px 1690, row y + 276); tap mid-banner. Scrolling not bound.
- JP diff: 閉じる; first row (1340, 260); JP campaign strip under the row ("消費AP 75%DOWN 開催期間 11日"). Fuyuki 3 is one row with 3 parts (progress chevrons).
- Seen in: En/quest_list/01.png, Jp/quest_list/01–03.png (03 = story quest + Free Quest 大橋)

### quest_rewards  (EN ✔  JP ✔)
- Identify: "Quest Clear Rewards" title; "Please Tap the Screen".
- Keys: `Space` → tap (960, 930).
- JP diff: QUEST CLEAR 報酬入手; `Space` worked.
- Seen in: En/quest_rewards/01.png, Jp/quest_rewards/01–02.png

### help_page  (EN ✔  JP ✔)
- Identify: light paper panel with a headline in quotes; `Next` bottom-right (1676, 976), `Previous` bottom-left (248, 976), ✕ top-right (1832, 46) on the last page.
- Keys: `Enter`/`→` → Next, `←` → Previous, `Esc` → ✕.
- JP diff: 次へ / 前へ / ✕, same positions. **On a middle page Android Back = 前へ (previous), not close**; on the last page it closes. So `Esc` → `back` can't skip a multi-page help. Some JP help pages are ✕-only overlays listing a menu's rows (first visit to My Room, Shop).
- Seen in: En/help_page/01.png, Jp/help_page/01–04.png (04 = paid Start Dash summon ad, ✕ only)

### dialog_follow  (EN ✔  JP ✔)
- Identify: "Would you like to Follow the user who supported you…" with the support row; three buttons.
- Elements: Close (394, 886), Send Request (958, 886), Follow (1524, 886).
- Keys: `Esc` → Close. Don't bind Send Request by default (it contacts another player).
- JP diff: 終了する / フレンド申請する / フォローする, same x; adds フレンド数 / フォロー数 counters. The tutorial forces フォローする.
- Seen in: En/dialog_follow/01.png, Jp/dialog_follow/01.png

### dialog_ap_recovery  (EN ✗  JP ✔)
- Identify: "AP回復" title, scroll list of items (聖晶石, 黄金の果実, 白銀の果実, …) with counts.
- Elements: rows (960, 250) / (960, 460) / … — **each spends on tap**; 閉じる (960, 890); JP-only 青銅の苗木交換 (1320, 890).
- Keys: `Esc` → 閉じる. Never bind a row.
- Seen in: Jp/dialog_ap_recovery/01.png

## Menus

**Android Back = the screen's `◀ Close`/`Return`** on menu screens (tested on Party Setup and Formation, even mid-tutorial). So `Esc` → `back` covers all of them. Confirmed on JP via the mapper (`Key: ESCAPE → {"back":true} screen=other`) on party setup, formation, my room, game options, present box, friend list and shop; it didn't act while a tutorial hint was up on enhance.

### main_menu  (EN ✔  JP ✔)
- Identify: bottom bar of 7 diamond icons over the current screen, `CLOSE` above it at right.
- Elements: Terminal (232, 880), Formation (476, 880), Enhance (716, 880), Summon (960, 880), Shop (1204, 880), Friends/Following (1444, 880), My Room (1680, 880), CLOSE (1660, 680), Latest Record (1824, 790).
- Keys: `M` toggles (MENU / CLOSE); `F1`–`F7` or number keys for the 7 icons (decide in S2).
- JP diff: ターミナル 220, 編成 480, 強化 720, 召喚 960, ショップ 1200, フレンド&フォロー 1440, マイルーム 1680 (y ≈ 860); 最新の記録へ (1840, 780). A Start Dash badge sits above 召喚.
- Seen in: En/main_menu/01.png, Jp/main_menu/01–02.png

### summon  (EN ✔  JP ✔)
- Identify: "Summon" title top-right, banner art, currency bar (quartz / tickets / FP) on top.
- Elements: Close (180, 60); summon button (956, 816) (tutorial 11x); banner switch arrows at screen edges (not in tutorial).
- **Never bind a key that summons on the user's real account** (AGENTS rule 10). Default keymap leaves summon buttons unbound; label-only.
- Confirm dialog (generic layout, buttons lower): Close (676, 854), OK (1244, 854). Seen in: En/dialog_summon_confirm/01.png, Jp/dialog_summon_confirm/01.png
- Animation: tap (960, 520) advances; ~60 s for 11x. Result grid: 6 × 2 portraits, bottom buttons Formation / Enhancement / Summon again / Sell (Sell at 1546, 970 — never bind).
- JP diff: 聖晶石召喚 チュートリアル; 11回召喚 (952, 824); confirm dialog 閉じる (636, 852) / 決定 (1244, 852) and shows the 有償 / 無償 (paid / free) quartz split. `Space` (global) advanced the animation (~35 presses). Result: 編成 (370, 972) / 強化 (700, 972) / 売り切れ (1140, 972) / 売却 (1546, 972).
- Seen in: En/summon/01.png, En/summon_animation/01.png, En/summon_result/01.png, Jp/summon/01.png, Jp/summon_animation/01.png, Jp/summon_result/01.png

### formation_menu  (EN ✔  JP ✔)
- Identify: "Formation" title, vertical list: Party Setup (1410, 240), Support Setup (1410, 456), Spirit Origin List (1410, 672), Second Archive (1410, 888) — scrolls.
- JP diff: パーティ編成 / サポート編成 / 霊基一覧 / 霊基保管室, same rows; JP-only ヘルプ pill (160, 990).
- Seen in: En/formation_menu/01.png, Jp/formation_menu/01.png

### party_setup / party_confirm  (EN ✔  JP ✔)
- Identify: "Party Setup" or "Confirm Party" title; 6 member columns: x = 226, 516, 806 (starting), 1096, 1384, 1696 (sub); `OK` / `Start Quest` bottom-right (1720, 970).
- Elements: member slot (x, 440); bottom bar Master Equip (176, 980), Line up (354, 980), Auto Setup (466, 980), Edit Party (576, 980), Class Affinity (688, 980); party arrows ◀ ▶ around "PARTY I" (~720 / ~1200, 30) — swipe also changes party.
- Keys: `Enter` → OK/Start Quest; `←`/`→` → party; `1–6` → slots.
- party_confirm appears after picking a support, before every quest. Auto-burning toggle at (1310, 976).
- JP diff: パーティ編成 / パーティ確認, 決定 / クエスト開始, same positions. Extra JP bar buttons: ヘルプ (830, 980) on setup; 自動編成設定 (796, 980), イベントボーナス詳細確認 (896, 980) during events, ? (1096, 976) on confirm. After an edit the bar shows キャンセル (236, 980). The bond-teapot toggle is 自動使用 / 星見のティーポット (1310, 976). The first real party_confirm visit shows 2 help pages. Classifier: `party` (S7, `party_header.png`, both screens); `Enter` → `party.start`.
- Seen in: En/party_setup/01.png, En/party_confirm/01.png, Jp/party_setup/01–02.png, Jp/party_confirm/01–02.png

### servant_select  (EN ✔  JP ✔)
- Identify: "Select Servant" title, 6-column grid of portraits, Filter / sort buttons top-right, left tool column.
- Elements: grid x = 290, 560, 830, 1100, 1370, 1640; rows y = 420, 710 (scrolls); Close (180, 60).
- Keys: arrows to move? Probably label-only + scroll; decide in S5.
- JP diff: サーヴァント選択; same grid. フィルター (1450, 190), Lv.順 (1660, 190), 降順 (1836, 190); left column 対象選択 / まとめてロック / まとめてセレクト / プッシュ! (x 80). The enhance picker is a 5-column grid (x 260 … 1340) plus a right panel.
- Seen in: En/servant_select/01.png, Jp/servant_select/01–02.png

### support  (EN ✔  JP ✔)
- Identify: "Select Support" title; class filter row (y ≈ 186: all, Saber, Archer, … MIX); list of support rows with "Confirm Support Setup" buttons. FGA `support_screen.png`.
- Elements: Return (180, 60); class icons x ≈ 72, 168, 264, 360, 456, 552, 648, 744, 840, 936, 1040; Update List (1376, 186); rows: first at y ≈ 410, pitch ≈ 288 px, tap the row body (760, y).
- Scroll: a slow 288 px swipe moved the list ~320 px (small fling). Use FGA's `swipe8`/no-fling swipe for `PgUp/PgDn` (S4).
- Keys: `1 2 3` → visible rows; `PgUp/PgDn` → scroll; `Q`… class filter? (S2 decides); `Esc` → Return.
- JP diff: サポート選択, 戻る, リスト更新; same positions. JP adds 推奨Lv / エネミーのクラス傾向 next to 戻る, クラス相性 (1154, 186), スキル表示切替 (1258, 186). EN `support_screen.png` matches JP at 0.97 (offline, 720p). S2 check on JP: `Classify: screen=support 8–13 ms` outside the tutorial (it said `other` while the tutorial hint dimmed the screen). `PAGE_DOWN` → swipe (960, 773) → (960, 267) scrolled ~406 px. `1` is unbound on support in `default.json` so far.
- Seen in: En/support/01–03.png, Jp/support/03–04.png, Jp/support/support-grand-bond-ce-*.png

### enhance_menu / enhance_servant / material_select  (EN ✔  JP ✔)
- enhance_menu: same right-hand list layout as Formation (Servant 1410, 230 · Skill · Craft Essence · Ascension …). Seen in: En/enhance_menu/01.png, Jp/enhance_menu/01.png
- enhance_servant: servant portrait left (select 320, 560), material grid 10 × 2 (x 660…1800, y 340 / 470), Auto Select (1600, 242), Clear (1792, 242), Enhance (1680, 970). Seen in: En/enhance_servant/01.png, Jp/enhance_servant/01–03.png
- material_select: 5-column grid x = 260, 530, 800, 1070, 1340; rows y = 420, 710, 990; Cancel All (1706, 314); OK (1706, 958). Hold-and-drag multi-select. Seen in: En/material_select/01.png, Jp/material_select/01.png
- Confirm dialog uses the generic layout with buttons at y = 850. Result: "Success" splash, tap to continue (En/enhance_success/01.png, Jp/enhance_success/01.png).
- Keys: label-only + `Enter` → Enhance/OK, `Esc` → back. Grid keys: decide in S5.
- JP diff: 強化 / サーヴァント強化 / 選択全解除 / 決定 / 強化する, same positions. After picking a servant the top-left shows 強化メニューに戻る (180, 60) + サーヴァント再選択 (392, 60). JP campaign strip under the first menu row. `Space` (global) advanced the 成功 splash.

### terminal  (EN ✔  JP ✔)
- Identify: "Chaldeas" vertical text at right edge, Mash on the left, banner list on the right; `◀ News` top-left (180, 60); `Event Shop` top-right.
- Elements: banner list x ≈ 1290 (scrolls; a slow 460 px swipe scrolled exactly 460 px — no fling); Chaldea Gate, story chapters (e.g. Fuyuki ≈ (1290, 790) after one scroll), Main Interlude; Ltd. Time gifts (656, 940); missions (800, 930); MENU (1656, 936).
- Keys: `PgUp/PgDn` scroll; `1…` visible banners (label-only until S7); `M` MENU.
- JP diff: お知らせ (180, 60) / アイテム交換 (1740, 60); same list. Top banner is a paid Start Dash summon carousel (1290, 270) — don't bind. Fuyuki at (1290, 580) after one 460 px swipe. The first visit auto-opens the news web view, then help pages.
- Seen in: En/terminal/01–02.png, Jp/terminal/01–02.png

### my_room / game_options  (EN ✔  JP ✔)
- my_room: right-hand list (same layout as Formation). Items in order: Material (Story/Servant/Gallery), Item List, Soundtrack, Master Profile, …, Game Options, Issue Transfer Number, Account Linking, Return to Title. A 560 px swipe ×3 reaches the bottom.
- game_options: long single scroll page; sliders catch swipes that start on them, so `PgDn` should swipe at x ≈ 200 (left margin) — check in S4.
- **Never bind Issue Transfer Number / Account Linking / Return to Title.**
- JP diff: マイルーム rows in the same order (… ゲームオプション, 引き継ぎナンバー発行, アカウント連携, タイトル画面へ); JP-only left buttons 💬 (130, 640), 再臨段階 (195, 755), 表示切替 (195, 840), ヘルプ (195, 925). The first visit shows a ✕ help overlay. ゲームオプション starts with 解像度設定 and a battle-speed rendering setting (different section order from EN). A 700 px swipe at x = 200 scrolled ~500 px.
- Seen in: En/my_room/01–02.png, En/game_options/01.png, Jp/my_room/01–02.png, Jp/game_options/01.png

### present_box  (EN ✗  JP ✔)
- Identify: "プレゼントボックス" title; list of gift rows with checkboxes; three green/blue/yellow buttons on the right.
- Elements: 閉じる (180, 60); 受け取り履歴 (460, 60); ヘルプ (690, 60); フィルター (1700, 186); sort (1836, 186); まとめて受け取る (1630, 316); カード以外受け取る (1630, 428); 対象を選んで受け取る (1630, 538); rows x ≈ 760, y ≈ 350 / 530 / 710 / 890 (pitch ~180); count bar bottom-right.
- Opened from the 期間限定 gift icon (656, 940) on Terminal / map. The first visit shows 3 help pages. Receive-all opens a generic 受け取り確認 dialog (キャンセル / 受け取る at y 812).
- Keys: `Esc` → 閉じる; receiving is free but label-only by default.
- Seen in: Jp/present_box/01.png

### friend_list  (EN ✗  JP ✔)
- Identify: "フレンド&フォロー" title; tabs メンバーリスト / フレンド依頼 / ユーザー検索 top-left; class filter row.
- Elements: 閉じる (180, 60); tabs (118 / 300 / 472, 186); class icons y 186 (x 600 … 1480); sort (1660, 186), (1836, 186); row: portrait (270, 410), サポート編成確認 (1720, 326), 解除 (1706, 410), フレンド申請 (1706, 490); 詳細確認 (80, 330), まとめてロック (80, 490).
- Keys: `Esc` → 閉じる; `PgUp/PgDn`. Never bind 解除 / フレンド申請 (they unfollow or contact players).
- Seen in: Jp/friend_list/01.png

### shop  (EN ✗  JP ✔)
- Identify: "ダ・ヴィンチ工房" title, Da Vinci on the left, right-hand list (Formation layout, pitch ~215).
- Elements: 閉じる (180, 60); rows x 1410: イベントアイテムを交換, 霊基変還(売却), マナプリズムを交換, ピュアプリズムを交換, レアプリズムを交換, 巡霊の葉を交換, …, 概念再想, サーヴァント保管枠を増やす, 概念礼装保管枠を増やす, 聖晶片を交換, …, 特殊霊基再臨素材を売却, 特殊召喚. Currency bar on top changes as the list scrolls.
- Looked only (A2): no row tapped. No yen prices on this screen. The first visit shows a ✕ help overlay.
- Keys: `Esc` → 閉じる; `PgUp/PgDn`. **Every row spends or sells: label-only, never bind.**
- Seen in: Jp/shop/01–03.png

## Popups (first login of the day)

After the tutorial's first section the game queues ~10 popups: Total + Consecutive Login Bonus (single `Close` at (960, 812)), event/news banners (`Close` at (960, 812)), help pages (✕ at (1832, 46)), a full-screen **news web view** (✕ at (1832, 46)), and an ad for the paid Start Dash summon (✕ only). They also return to Terminal afterwards.
- **Android Back closes ✕-style help pages, but on the last popup it opened the news web view** — so `Esc` can open things. Prefer tapping the visible close button: `Enter`/`Space` → `Close` (960, 812) on single-button dialogs, `Esc` → ✕ (1832, 46) on paper help pages.
- JP diff: they appear after the enhance tutorial, on the map: 通算 + 連続ログインボーナス, 3 campaign dialogs (閉じる 960, 812), ✕-only help pages, the paid Start Dash summon ad (✕ only), a master-level dialog, a mission page. Some JP dialogs have extra "ここをタッチ" links (e.g. ~(1440, 712), ~(1420, 830)) — don't bind a tap there. `Esc` on the last ✕ page closed it and stayed on the map (no web view). The news web view (お知らせ) opened on the first Terminal visit instead.
- Seen in: En/dialog_login_bonus/01.png, En/dialog_news/01.png, En/news_webview/01.png, En/help_page/01.png, Jp/dialog_login_bonus/01.png, Jp/dialog_news/01.png, Jp/news_webview/01.png

## A1 summary (EN tutorial, 2026-10-30)

- Played: data download, title, country/terms, prologue mock battle, name entry, Fuyuki sections 1–3, tutorial 11x summon, party setup, support select, servant enhancement, first-login popups, Terminal, My Room, Game Options. Account name `MapperTest`, country set to United States (EN has no India / Other).
- **Everything ran with the host screen locked** (DMS lock, keep-awake on): adb taps, swipes, `input text`, `keyevent BACK`, screencap all work; the game animates at normal speed (frames differ every second during summon).
- `waydroid app launch` hung with "Failed to get service waydroidplatform" while locked; `adb shell am start -n com.aniplex.fategrandorder.en/jp.delightworks.Fgo.player.AndroidPlugin` works.
- Not seen yet (later or A3): 3 enemies + enemy NP gauges, NP cards of servants 2/3, command spells, withdraw/continue/game-over, AP recovery, shop, present box, friend list, CE/command-code screens, Interludes, events.

## A2 summary (JP tutorial, 2026-11-02)

- Played: data download, terms, title, prologue mock battle (模擬戦闘), name entry, Fuyuki sections 1–3, tutorial 11x summon, party setup, support select, servant enhancement, first-login popups, Terminal, My Room, Game Options. Also seen: 3 enemies, NP card of servant 3, command spell panel, AP recovery, present box (received all), friend list, shop (look only). Account `Tester` (guest), master Lv 2, parked on the Fuyuki map (next node X-D).
- **Layout is the same as EN everywhere.** Every shared screen has the same tap points (±10 px). Differences are labels, a few extra JP buttons (ヘルプ pills, event / campaign strips, 自動編成設定, 青銅の苗木交換) and screen order (data update before title; popups after the enhance tutorial, not on Terminal).
- **JP text the classifier or keys depend on:** servant_target 対象を選択してください (needs `Jp/select_target.png`), cards 戻る (`Jp/cards_back.png`), battle バトルメニュー / マスタースキル (`Jp/battle_menu.png`), skill_confirm スキル使用 (`Jp/skill_use.png`). These are English-only on EN and have no art fallback. Attack, support (back arrow + all-class icon), RESULT, SKIP and the card type words are the same art on both servers.
- S2 on JP (debug key hook): story `S`, battle `1–9` / `Enter` / `Z X C` / `Tab` / `W`, cards `1–5` / `8`, target picker `1` / `2`, result `Space`, support `PgDn`, `Esc` → back all worked. **Target picker verified:** `screen=servant_target` → `target.servant.A` (542, 636) buffed servant A.
- **Misclassification:** skill_confirm → `battle`; `Enter` tapped Attack outside the panel and cancelled the skill (fixed after A2: own screen). Also expected gaps: generic dialogs, result_drops, party_confirm → `other` (unbound).
- Not seen yet: withdraw / continue / game-over, enemy NP gauges, NP card of servant 2, CE / command-code screens, Interludes, event quests, the JP SQ purchase page (deliberately not opened).

## JP phone pass (2026-11-05, real account, look only)

Phone 2400×1080, after a game update. Points here are phone px. Classes are what the live classifier said; screens not in the classifier are `other`, where only the global keys work.

| Screen | Class | Options on screen | Keys checked |
|---|---|---|---|
| Title / news web view | other | 引き継ぎ, 端末保存データクリア (bottom left); news ✕, banner ‹ ›, 5 tabs | `Space` enters; `Esc` closes the news |
| Login / campaign dialogs (×6) | other | only 閉じる; one has a ここをタッチ link | `Esc` closed every one |
| Terminal | other | お知らせ, 達成したミッション, イベント報酬, banner list (summon pickup first), 期間限定 gifts, デイリーミッション, ロードマップ, MENU | `PgDn` ≈ 1 banner per press |
| MENU bar | other | **8 icons during this event** (アズライールの廟 between ショップ and フレンド), 最新の記録へ, CLOSE | — (per-icon keys must not assume 7 fixed slots) |
| 編成 | other | パーティ編成, サポート編成, 霊基一覧, 霊基保管室, オススメサポート編成, 冠位編成, ヘルプ | `PgDn` reaches the last rows |
| パーティ編成 | party 18 ms | 6 slots, マスター装備, 配置変更, 自動編成, パーティ編集, クラス情報, ヘルプ, 決定 | `→`/`←` party VIII→IX→VIII |
| サポート編成 | other | SUPPORT SET ◀ ▶, 通常, class slots, 概念礼装配置変更, サポート編集, SET I–VI, 決定 | gap: `←`/`→` are the global pan here, not the set arrows |
| 霊基一覧 | other | 3 tabs, class ◀ALL▶, フィルター, 絆Lv.順, 降順, まとめてロック/セレクト, プッシュ! | `PgDn` ≈ 2 rows |
| 強化 | other | 13 rows (サーヴァント強化 … クラススコア) | `PgDn` ≈ 1 row per press |
| 霊基召喚 | other | banner ‹ ›, ヘルプ, 召喚詳細, 召喚履歴, 所持状況, 1回召喚 (有償) / 1回召喚 (呼符) / 11回召喚, 召喚一覧 | nothing pressed; the pan ran along the top of the summon buttons → moved to `y` 560 |
| ダ・ヴィンチ工房 | other | 19 rows incl. 聖晶石を購入, 売却 rows, 特殊召喚; 天使のバザールへ | `PgDn` (8 presses to the end); every row spends, stays unbound |
| アズライールの廟 (event) | other | 地獄の試練, 天使のバザール | — |
| フレンド&フォロー | other | opens on フレンド依頼 when requests wait: 承認 / 拒否 per row (x ≈ 1980) | no keycap on 承認/拒否; not pressed; no screenshots kept (player names) |
| マイルーム | other | 12 rows down to タイトル画面へ戻る | `PgDn` (at the bottom the swipe starts on タイトル画面へ戻る; a drag, no tap) |
| ゲームオプション | other | 解像度, battle rendering 標準/高品質, 音量 sliders… | `↓`, `PgDn` once; stopped before the sliders (scroll would start on one) |
| プレゼントボックス | other | まとめて受け取る / カード以外 / 対象を選んで, rows with checkboxes | `PgDn` ≈ 2 rows, 0/99 selected (no tick) |
| マスターミッション | other | デイリー/ウィークリー/エクストラ/限定, 聖晶片交換, 地獄の試練へ | — |
| カルデアゲート | other | campaign, 曜日クエスト, 幕間の物語, 強化クエスト, アドバンスドクエスト | `PgDn` |
| 曜日クエスト | quest_menu 49 ms | quest rows (AP, 推奨Lv, ⓘ) | keycaps 1/2 on the first rows |
| サポート選択 | support 21 ms | class filter, クラス情報, スキル表示切替, リスト更新, ATK順 | `PgDn`; no support picked (the next screen's `Enter` starts the quest) |
| パスト・カルデア map | other | 『過去』, 第二特異点 nodes, side arrows | `→`/`←` pan (a drag through a node doesn't open it) |
| 『過去』 quest list | quest_menu 43 ms | one free quest (AP 22) | not opened |

Not seen: battle screens (no battle approved on this account).

Follow-up (same day): the 8-icon bar, Support Setup's arrows and the Game Options sliders are fixed by the `menu_bar`, `support_setup` and `game_options` screens and the found-by-label `menu.*` refs; Formation and Enhancement rows got `menu_list` keys `1–4` ([input-and-keymap.md](input-and-keymap.md) §6).

## EN phone pass (2026-11-05, real account, look only)

Same phone and method as the JP pass. Classes are from before the follow-up above; where it changed one, the new class is in brackets.

| Screen | Class | Options on screen | Keys checked |
|---|---|---|---|
| Received Friend Points popup | other | Close, Support Setup, Recommended Support Setup, Friend Point Summon | nothing pressed; Friend Point Summon spends FP and stays unbound |
| Terminal | other | News, Completed Missions, Event Shop, banner list, Ltd. Time gifts, Daily Mission, MENU | `PgDn` |
| MENU bar | other [menu_bar] | **7 icons** (Terminal, Formation, Enhance, Summon, Shop, Friends & Following, My Room; pitch 255 px vs JP's 225), Latest Record, CLOSE. EN's Terminal and Shop icon art differs from JP | `1–7` find their icon by label |
| Formation | other [menu_list] | Party Setup, Support Setup, Spirit Origin List, Second Archive, Recommended Support (no 冠位編成 row on EN) | `PgDn` |
| Support Setup | other [support_setup] | SUPPORT SET ◀ ▶ (285 / 2115, y 510), class slots, Change CE Placement, Edit Support, SET I–VI, OK | `←`/`→` now tap the arrows |
| Enhancement | other [menu_list] | the same 13 rows as JP | `PgDn` |
| Summon | other | banner ‹ ›, Summon Menu, Summon List, 1x (paid), 1x (3 SQ), 11x (30 SQ) | nothing pressed; the `y` 560 pan clears the buttons |
| Da Vinci Workshop (Shop) | other | 19 rows incl. Buy Saint Quartz, Burning (Sell), Special Summon | `PgDn`; every row spends, stays unbound |
| Friends & Following | other | opens on Friend Request (20 waiting): Confirm Support Setup / Accept / Decline per row | not pressed; no screenshot kept (player names) |
| My Room | other | Material ×3, Item List, Soundtrack, Master Profile, Change Favorite, Help, Game Options, Issue Transfer Number, Account Linking, Return to Title | `PgDn`; no row keys here, ever (transfer and title rows) |
| Game Options | other [game_options] | resolution, battle rendering, Mute, BGM / SE / VOICE sliders, text speed sliders, delays, spoiler and ascension toggles | the global column (x ≈ 1462) crosses the sliders; a swipe at x ≈ 1910–2045, left of the scrollbar, scrolls to the bottom without touching a control |
| Present Box | other | Receive All / Receive Non-Cards / Receive Selected, filter, sort | `PgDn`, 0/99 selected |
| Chaldea Gate | other | campaign, Daily Quests, Interlude, … | `PgDn` |
| Daily Quests | quest_menu 60 ms | quest rows | keycaps 1/2 on the first rows |
| Support select | support 16 ms | class filter, Class Details, Skill Display, Update List, ATK, Descend | `PgDn`; no support picked |
| Story map (Nahui Mictlan) | other | nodes, stratum list, gift, missions, MENU | `→`/`↓` at the map's bounds; a drag through a node didn't open it |

Not seen: battle screens (no battle approved on this account).
