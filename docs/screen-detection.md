# Screen Detection

Goal: say which FGO screen is showing, in under 30 ms, from the latest detection frame.

## 1. Inputs

- **Frames:** about 720p grayscale `Mat`s from `ImageReader`, fed by the GL pipeline ([capture-and-recording.md](capture-and-recording.md)). The `ImageReader` size is FGA's image space: the whole screen scaled so the game area is 720 high (FGA's `ScreenshotServiceHolder` math); `ScreenshotManager` crops the game area out of it. The GPU scales with bilinear filtering.
- **Matching:** FGA's `ImageMatcher` + `DroidCvPattern`. That's OpenCV `matchTemplate` with `TM_CCOEFF_NORMED` on a small region, threshold 0.80 by default, grayscale.
- **Templates:** FGA `assets/En/*.png` (91 files) and `assets/Jp/*.png` (30 overrides). A missing JP file falls back to EN. Names are listed in FGA's `scripts/.../Images.kt`.

## 2. Classifier

`ScreenClassifier` (`:mapper`) takes an `ImageMatcher`, the image loader, the FGA `Locations` and a second `ImageMatcher` for screen titles (`BrightTextMatcher`, see below). It runs ordered checks on **one** frame, and the first hit wins. Its Android side, `ScreenDetector` (`:app`, `io.github.fgomapper.input`), builds FGA's per-run object graph by hand (`ScreenshotManager` → `RealImageMatcher` → `Locations`, what a `ScriptComponent` would wire) once per capture session, game-area size and server, and wraps each classification in FGA `useSameSnapIn`:

| # | Screen | Check | Notes |
|---|---|---|---|
| 1 | `cards` | `cards_back` (the `◀ Back` / `◀ 戻る` button, mapper-only template) in a 300×120 region around `AttackScreenLocations.backClick` | present whatever the cards show: picked cards cover their type icon with a "1st Attack" badge and tutorial slots can be empty, so the type icons are not used. One match instead of 15. Checked first because the battle UI is partly behind it |
| 2 | `servant_target` | `select_target` (the "Select Target" title, mapper-only template) in `Region(-400, 340, 800, 90).xFromCenter()` | skill target picker. FGA's `target_servant.png` is the enemy "SERVANT" label, not this |
| 3 | `skill_confirm` | FGA's `skill_use` (EN "Confirm Skill Use" / JP スキル使用 title) in `BattleScreenLocations.skillUseRegion` | the skill confirmation dialog; the dimmed battle UI behind it still matches `battle`, so it goes first |
| 4 | `battle` | `battle` in `BattleScreenLocations.screenCheckRegion` | FGA's `Battle.isIdle()`; Attack button visible |
| 5 | `support` | `support_filter` or `support_filter_rec` (the blue ▷ filter tab left of the class row, mapper-only templates) in `SupportScreenLocations.screenCheckRegion` | FGA's `support_screen.png` includes the old Return button and scores 0.75 on the current UI. The tab is the same on EN and JP, 16:9 and wide, but a selected オススメ (recommended) tab next to it lights it differently (`support_filter` 0.77), hence the second template |
| 6 | `party` | `party_header` (the English "Starting Member" header, mapper-only template, on EN and JP) in `Region(0, 160, 1000, 180)` | party setup and party confirm; their bottom-right OK / Start Quest button is the same |
| 7 | `story` | `storyskip` in its region | |
| 8 | `result` | `result`, `bond`, or FGA's `mat_rewards` (the drops page's Next / 次へ button) in their regions | FGA `AutoBattle.isInResult` subset plus its drops check. `mat_rewards` scores ≥ 0.978 on the EN and JP drops pages, ≤ 0.43 elsewhere |
| 9 | `menu_bar` | `menu_close` (the open bar's `CLOSE`) in `Region(-700, 760, 700, 400).xFromRight()` | the bottom MENU bar, open over the terminal, a quest list, Formation, …; checked before those. MENU and CLOSE look the same on EN and JP |
| 10 | `quest_menu` | `quest_close` (similarity 0.86) in the top-left 800×240, then `quest_ap` in a 400×1150 strip 1300 from the right edge | the quest list over the map: its `◀ Close` / `◀ 閉じる` button plus a banner's `AP` cost label. Close alone is on most menus (shop, My Room, summon), and FGA's `menu.png` is outdated (0.51) and shows on those too. The terminal's Home button scores 0.73 against Close, while `[DEL]` sits at `[235, 134]` along the bottom rim of the Close button so neither EN `Close` nor JP `閉じる` is covered. The map without the list is `other` |
| 11 | `support_setup` | `title_support_setup` (similarity 0.7, thresholded) in the top-right `Region(-1120, 0, 1120, 220).xFromRight()` | before `menu_list`: JP サポート編成 contains Formation's 編成 (0.90) |
| 12 | `menu_list` | `title_formation` or `title_enhance`, same way | the Formation and Enhancement row menus |
| 13 | `game_options` | `title_game_options`, same way | My Room → Game Options, whose volume and text-speed sliders the global scroll column crosses |
| — | `other` | no hit | only `global` keys apply |

**Titles.** The top-right screen titles are white text over the event backdrop, and a plain grayscale match of one title dropped from 1.0 on the phone to 0.63 on Waydroid's backdrop. `BrightTextMatcher` (`:app`) thresholds the frame crop at 220/255 before matching, and the `title_*.png` templates are stored already thresholded (black and white). The phone's EN titles carry a static sparkle and a light streak (Enhancement) that pass the threshold; they were erased from the templates (`title_enhance` keeps only the lower part of "ancement"). Titles score ≥ 0.92 on their phone screens, 0.80 (EN) and 0.88 (JP) on 16:9 Waydroid Game Options, which draws them thinner, and ≤ 0.41 on every other screen. The 16:9 Formation and Enhancement references are tutorial shots dimmed to 0.0, so 16:9 menu titles are checked only on JP 20:9 and EN 20:9 so far.

**Shortcut:** the stop-at-first-hit order works for these screens. When adding a screen that can co-occur with another (for example a dialog over battle), put it **above** the screen it covers. Dimmed screens still match: `TM_CCOEFF_NORMED` ignores brightness, so the Attack button behind the target picker scores 0.96.

Mapper-only templates, appended as `Images` entries in FGA's `Images.kt` so FGA's `ImageLoader` (JP file first, EN fallback) loads them. All are cropped from the game area scaled to 1280×720:

| Template | EN source | JP source |
|---|---|---|
| `select_target.png` | `En/battle/battle-skill-target.png`, 205×32 | `Jp/servant_target/01.png` (対象を選択してください), 318×32 |
| `cards_back.png` | `En/cards/01.png`, 119×42 | `Jp/cards/02.png`, 119×42 |
| `support_filter.png` | `En/support/02.png`, 55×73 | none (same tab; EN is used) |
| `support_filter_rec.png` | `Jp/support/05.png` (オススメ tab selected), 55×73 | none (EN is used) |
| `party_header.png` | cropped from `Jp/party_confirm/01.png` (the header is English on JP; the EN shots are dimmed by a tutorial overlay): "arting Member" without the text's top and bottom 2 rows, 116×16. The first slot's class-advantage arrows (quests with an enemy class tendency) cover the "St", and the full 156×22 crop scored 0.66 on a 20:9 phone | none (EN is used) |
| `quest_close.png` | `En/quest_list/01.png` (`◀ Close`), 123×28 | `Jp/quest_list/01.png` (`◀ 閉じる`), 123×28 |
| `quest_ap.png` | cropped from `Jp/quest_list/01.png` (the `AP` in the first banner's cost pill), 34×26 | none (EN is used) |
| `menu_open.png` / `menu_close.png` | `MENU` text on the 20:9 phone terminal, 100×30 / `CLOSE` text on the open bar, 112×32 | none (same art; EN is used) |
| `menu_{terminal,formation,enhance,summon,shop,friends,my_room}.png` | the bar's icon labels on the 20:9 phone, 34 high | the JP labels (ターミナル, 編成, 強化, 召喚, ショップ, フレンド&フォロー, マイルーム), 36 high |
| `title_{formation,enhance,support_setup,game_options}.png` | the 20:9 phone titles, thresholded at 220, sparkle erased | the JP titles (編成, 強化, サポート編成, ゲームオプション), thresholded |

On all reference images `select_target` and `cards_back` score ≥ 0.92 on their screen and ≤ 0.45 elsewhere. `support_filter` scores 0.95–1.00 on all 8 support images (EN 01–03 and the wide `support-screen`, JP 03, 04 and the 16:9 and wide grand-bond shots) and ≤ 0.57 on the other 150 (EN + JP, every folder). `party_header` scores ≥ 0.97 on the 6 Waydroid party shots (EN + JP setup and confirm), 0.91 on the 20:9 phone shot `En/party_confirm/02-wide.png` (arrows over the header), and ≤ 0.43 on every other image. `support_filter_rec` scores ≤ 0.57 off support. `quest_close` scores ≥ 0.99 on most menus (it is only the first half of the check); `quest_ap` scores ≥ 0.998 on the 3 quest lists, 0.92 on FGA's older wide `quest-list.png`, and ≤ 0.56 on every other image where Close matches. `menu_close` scores ≥ 0.98 on the open bar (EN + JP, 16:9 and 20:9) and ≤ 0.64 elsewhere; `menu_open` ≥ 0.98 wherever MENU shows and ≤ 0.66 with the bar open. The menu labels score 1.00 on the phone, 0.90–0.95 on 16:9 Waydroid, and ≤ 0.45 elsewhere. The HUD's `AP` label was tried first and dropped: wide screens draw the HUD about 15% bigger (0.50).

### Caching

- `acquireLatestImage()` returns `null` when the screen hasn't changed. `CaptureFrames` then keeps the previous frame and its `frameId`; `classify(frameId)` returns the previous result without matching. While you stare at a static screen, classification costs nothing.
- Each frame carries its capture time (`Image.timestamp` = the SurfaceTexture time, `System.nanoTime` base). The worker's stale-frame rule (architecture section 3, `FreshFrameGate`) uses it.

### When it runs

- On every consumed key press (worker thread).
- Every 330 ms **only while labels are visible**, so the overlay follows the screen.
- Never otherwise, so it uses no battery while you play with labels hidden.

## 3. Performance budget

| Step | Budget |
|---|---|
| frame copy + gray (about 1280×720) | ≤ 8 ms |
| each `matchTemplate` on a region (≤ 200×200 px) | ≤ 2 ms |
| worst case, 13 checks (17 matches) | ≤ 30 ms total |

Each classification logs `FgoMapper/Classify: screen=battle 12ms`, and at debug level the split: `split snap=1.2ms cards=0.7ms/1 servant_target=1.1ms/1 battle=0.8ms/1` (snapshot = gray conversion + crop, then each check run with its time and match count; `cached` for an unchanged frame). The frame copy happens earlier, in the worker's `refresh()`; `CaptureFrames.takeScreenshot` never pulls a second frame.

Cost is roughly the number of `matchTemplate` calls times the search area, so keep regions tight and checks to one match. A miss (`other`) runs 17 matches; the four title matches share one small top-right region. The first S2 cut checked 3 card types × 5 faces for `cards`, which made a miss 22 matches and 53–58 ms on Waydroid; on desktop OpenCV the same set dropped from 47 ms to about 10 ms after the change. If the budget is blown, reorder checks by frequency or shrink regions. Don't add threads.

## 4. Adding a screen (recipe)

1. **Capture** reference screenshots on both servers: `adb exec-out screencap -p > docs/reference-images/<En|Jp>/<screen>/01.png`. Take at least 2 per server, from different moments.
2. **Crop a template.** Scale the screenshot so the game area is 1280×720, then crop a small, **static** part: a button or label, not character art. Save it as `app/src/main/assets/En/<name>.png`, plus a `Jp/` copy if the text differs.
3. **Add** an `Images` entry. This is an FGA file, so keep the diff minimal with a `// fgomapper:` comment. If it's mapper-only, use a `MapperImages` enum in `:mapper` instead.
4. **Add** a region in script space and a row in the classifier table above, in the right order.
5. **Add** the `Screen` enum value and the JSON screen key (in [input-and-keymap.md](input-and-keymap.md) section 4 and the codec).
6. **Test:** the instrumented test `ScreenClassifierTest` runs the production `ScreenDetector` over reference PNGs and asserts each returns its expected screen, using the templates of the image's server. `docs/reference-images` is too big to package whole, so `app/build.gradle.kts` (`classifierImages`) lists the files per server and expected screen id; add yours there. Run it with `adb shell am instrument` as in [waydroid-dev.md](waydroid-dev.md) section 4 (the Gradle connected task misreports on Waydroid); per-image results log as `FgoMapper/ClassifyTest`.

## 5. Master skills need a match

FGA computes master-skill positions **relative to the matched `battle_menu` image**: the menu button moved between UI versions. The `RefResolver` for `master.*`:
1. builds a fresh FGA `MasterLocations` on the same frame the screen was classified on, which runs FGA's own `battle_menu` search (one small match, only when a master key is pressed),
2. takes the location from it,
3. if there's no match (FGA would log `DefaultMasterOffset` and fall back to a default offset), does nothing and logs it.

## 6. Known hazards

| Hazard | Mitigation |
|---|---|
| Transition animations (Attack → cards takes about 1 s) | stale-frame wait after each gesture; animation frames usually classify as `other`, so a press during a transition does nothing |
| Battle speed ×2/×3 makes screens flash by | not an issue: we act only on key presses |
| Game UI updates change a button | templates are plain PNGs; re-capture with the recipe above, or merge FGA upstream ([decisions.md](decisions.md) ADR-006) |
| JP-only text differences | JP override folder, EN fallback (FGA behaviour) |
| Single-app capture on 14+ changes the frame size | `onCapturedContentResize` resizes the display and the ImageReader; `FgoGameAreaManager` recomputes |

**Known gaps after S2** (reference images in `docs/reference-images/En`; measured with an OpenCV prototype of the same checks):

| Screen / image | Result | Why, and when to fix |
|---|---|---|
| `result/02`, `battle-result/*-exp` | `other` | the master-EXP page; `Space` there is the global centre tap, which advances it too. (The drops pages are `result` since S7: the Next button needs its own tap) |
| `battle_menu/01` (the Battle MENU dialog) | `battle` | a dialog over the dimmed battle UI; skill keys there tap behind it. (`skill_confirm` got its own screen after A2: `Enter` there tapped Attack and cancelled the skill) |
| `dialog_skip/01` | `story` | the dimmed SKIP pill still matches; `S` there taps SKIP then Yes |
| JP | in the instrumented test | battle, battle_master, battle_menu, cards, servant_target, support (16:9 and wide), story, dialog_skip, result/01 and 10 `other` screens run with the JP templates (`select_target`, `cards_back` overrides). JP `result/02` shares the EN gap above. Most `docs/reference-images/Jp` folders are not committed yet; until they are, a fresh checkout packages only the two grand-bond support shots |
