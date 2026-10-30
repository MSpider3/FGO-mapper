# Screen Detection

Goal: say which FGO screen is showing, in under 30 ms, from the latest detection frame.

## 1. Inputs

- **Frames:** about 720p grayscale `Mat`s from `ImageReader`, fed by the GL pipeline ([capture-and-recording.md](capture-and-recording.md)). The `ImageReader` size is FGA's image space: the game area scaled so its height is 720.
- **Matching:** FGA's `ImageMatcher` + `DroidCvPattern`. That's OpenCV `matchTemplate` with `TM_CCOEFF_NORMED` on a small region, threshold 0.80 by default, grayscale.
- **Templates:** FGA `assets/En/*.png` (91 files) and `assets/Jp/*.png` (30 overrides). A missing JP file falls back to EN. Names are listed in FGA's `scripts/.../Images.kt`.

## 2. Classifier

`ScreenClassifier` (`:mapper`) takes an `ImageMatcher` and the FGA locations. It runs ordered checks on **one** frame (FGA `useSameSnapIn`), and the first hit wins:

| # | Screen | Check | Notes |
|---|---|---|---|
| 1 | `cards` | any of `buster`/`art`/`quick` in any face-card region (`AttackScreenLocations`) | card art is distinctive; checked first because the battle UI is partly behind it |
| 2 | `servant_target` | `target_servant` in its region | skill target picker |
| 3 | `battle` | `battle` in `BattleScreenLocations.screenCheckRegion` | FGA's `Battle.isIdle()`; Attack button visible |
| 4 | `support` | `support_screen` in `SupportScreenLocations.screenCheckRegion`, similarity 0.85 | FGA's own threshold |
| 5 | `story` | `storyskip` in its region | |
| 6 | `result` | `result` or `bond` in their regions | FGA `AutoBattle.isInResult` subset |
| 7 | `quest_menu` | `menu` in `menuScreenRegion` | |
| — | `other` | no hit | only `global` keys apply |

**Shortcut:** the stop-at-first-hit order works for these screens. When adding a screen that can co-occur with another (for example a dialog over battle), put it **above** the screen it covers.

### Caching

- `acquireLatestImage()` returns `null` when the screen hasn't changed. In that case, return the previous result without matching. While you stare at a static screen, classification costs nothing.
- A result carries the frame timestamp. The worker's stale-frame rule (architecture section 3) uses it.

### When it runs

- On every consumed key press (worker thread).
- Every 330 ms **only while labels are visible**, so the overlay follows the screen.
- Never otherwise, so it uses no battery while you play with labels hidden.

## 3. Performance budget

| Step | Budget |
|---|---|
| frame copy + gray (about 1280×720) | ≤ 8 ms |
| each `matchTemplate` on a region (≤ 200×200 px) | ≤ 2 ms |
| worst case, 7 checks | ≤ 30 ms total |

S2 measures this on Waydroid and logs `FgoMapper/Classify: screen=battle 12ms`. If the budget is blown, reorder checks by frequency or shrink regions. Don't add threads.

## 4. Adding a screen (recipe)

1. **Capture** reference screenshots on both servers: `adb exec-out screencap -p > docs/reference-images/<En|Jp>/<screen>/01.png`. Take at least 2 per server, from different moments.
2. **Crop a template.** Scale the screenshot so the game area is 1280×720, then crop a small, **static** part: a button or label, not character art. Save it as `app/src/main/assets/En/<name>.png`, plus a `Jp/` copy if the text differs.
3. **Add** an `Images` entry. This is an FGA file, so keep the diff minimal with a `// fgomapper:` comment. If it's mapper-only, use a `MapperImages` enum in `:mapper` instead.
4. **Add** a region in script space and a row in the classifier table above, in the right order.
5. **Add** the `Screen` enum value and the JSON screen key (in [input-and-keymap.md](input-and-keymap.md) section 4 and the codec).
6. **Test:** the instrumented test `ScreenClassifierTest` loads every PNG under `docs/reference-images/**/<screen>/` (packaged as androidTest assets) and asserts the classifier returns `<screen>`. Add your PNGs, and they're covered.

## 5. Master skills need a match

FGA computes master-skill positions **relative to the matched `battle_menu` image**: the menu button moved between UI versions. The `RefResolver` for `master.*` must:
1. find `battle_menu` in the current frame (already in hand during `battle` classification, so cache the match),
2. compute the location from that match,
3. if there's no match, do nothing and log it.

## 6. Known hazards

| Hazard | Mitigation |
|---|---|
| Transition animations (Attack → cards takes about 1 s) | stale-frame wait after each gesture; animation frames usually classify as `other`, so a press during a transition does nothing |
| Battle speed ×2/×3 makes screens flash by | not an issue: we act only on key presses |
| Game UI updates change a button | templates are plain PNGs; re-capture with the recipe above, or merge FGA upstream ([decisions.md](decisions.md) ADR-006) |
| JP-only text differences | JP override folder, EN fallback (FGA behaviour) |
| Single-app capture on 14+ changes the frame size | `onCapturedContentResize` resizes the display and the ImageReader; `FgoGameAreaManager` recomputes |
