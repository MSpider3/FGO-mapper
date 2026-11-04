# Input & Keymap

## 1. Receiving keys

`TapperService` (FGA's AccessibilityService) gains key filtering.

`app/src/main/res/xml/tapper_service.xml`:
```xml
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityEventTypes="typeWindowStateChanged|typeWindowsChanged"
    android:accessibilityFlags="flagDefault|flagRequestFilterKeyEvents|flagRetrieveInteractiveWindows"
    android:canPerformGestures="true"
    android:canRequestFilterKeyEvents="true"
    android:canRetrieveWindowContent="true"
    android:description="@string/tapper_service_description" />
```

`onKeyEvent(event): Boolean` runs on the main thread. It must return in well under 1 ms. Returning `true` consumes the key; `false` passes it on.

Spike S0-1 confirmed Waydroid host-keyboard events arrive here (roadmap S0 notes).

FGA's `onServiceConnected` restricted `serviceInfo.packageNames` to the FGO packages. The mapper removes that filter: with it, the service never sees another app come forward, so it would keep consuming keys there. Only package names are read from other apps' events.

## 2. Gate (consume or pass through)

```kotlin
// KeyRouterCore (pure, :mapper). Android adapter fills the inputs.
fun shouldConsume(e: KeyInput, s: GateState, km: Keymap): Boolean = when {
    e.chord == s.pauseChord          -> true                  // always handled, toggles pause
    !s.fgoForeground                 -> false
    s.imeVisible                     -> false                 // name entry, chat
    s.paused                         -> false
    s.cursorOn && isCursorKey(e.chord) -> true             // arrows, Shift+arrows, Enter (ADR-012)
    e.isRepeat && !km.isRepeatable(e.chord) -> km.isBoundAnywhere(e.chord) // swallow repeats of bound keys
    else                             -> km.isBoundAnywhere(e.chord)
}
```

The gate above decides a **first** DOWN. `KeyRouterCore.onKey` (`:mapper`) adds:

- **Only `ACTION_DOWN` is acted on.** `ACTION_UP` of a consumed key is consumed too (we track which DOWNs were consumed, by key name, since modifiers are often released first) so the game never sees a lone UP.
- **Repeats** (`repeatCount > 0`) follow their first DOWN: if it passed, they pass; if it was consumed, they're consumed. Of those, repeatable chords (bound on any screen to a `swipe`, or to a swipe ref: `RefResolver.swipeRefs`, the `support.list.swipe*` pair) act at most once per 400 ms. The worker drops a repeat whose resolved action isn't a swipe, and any repeat that arrives while a press is still queued or running: one `swipe8` takes about 1 s, so without that a held key would queue swipes that keep scrolling after release. All other repeats are swallowed.
- **IME visible:** `getWindows()` contains a window with `type == AccessibilityWindowInfo.TYPE_INPUT_METHOD`, **or** the input-focused node (`findFocus(FOCUS_INPUT)`) is editable. The second check covers Waydroid with a physical keyboard, where the soft keyboard view stays hidden while FGO's Unity input strip (an EditText) has focus ([screen-catalog.md](screen-catalog.md), name entry). Re-checked on every `TYPE_WINDOWS_CHANGED` / `TYPE_WINDOW_STATE_CHANGED` while FGO is foreground; changes log `FgoMapper/Ime: visible=… imeWindow=… editableFocus=…`.
- **FGO foreground:** the top `TYPE_APPLICATION` window (highest `layer` in `getWindows()`) belongs to one of the two FGO packages; only its root node's package name is read. Re-checked on every `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOWS_CHANGED`. Overlays, the IME and the shade aren't application windows, and our own `MainActivity` is one, so the app's screens (the binding sheet's key field, text fields) get every key. The last event's package was the rule until A3: on a Xiaomi phone the game toolbar (`com.miui.securitycenter`) and floating Notes send window-state events while FGO stays in front, which turned the mapper off a moment after FGO opened. Without a window list the event package is the fallback, ignoring `com.android.systemui`, the enabled IMEs and our own package (except `MainActivity`, told apart by the event's class name).
- **Cursor ([ADR-012](decisions.md)):** the chord bound to `{ "mapper": "toggle_cursor" }` in `global` shows or hides the pointer. While it is on, arrows (plain or `Shift`) move it on the main thread with no gesture; held arrows keep moving it on every key repeat (no 400 ms limit: a move sends nothing to the game). Plain `Enter` sends the worker one tap at the pointer, ignoring the screen's bindings. Other keys behave as usual.
- **Pause:** the chord bound to `{ "mapper": "pause" }` in `global` toggles on its DOWN, in any app.
- **Privacy:** key names are logged only while FGO is foreground and no IME is visible (`KeyRouterCore.mayLog`).
- **Modifiers:** `KeyChord(keyCode, ctrl, shift, alt, meta)`. Lock states (Caps, Num) are ignored.

## 3. Acting (worker)

1. Wait for a fresh frame (architecture section 3, "Stale frames"), then `screen = classifier.classify()`. With detection off (no capture, or no frame yet), `screen = GLOBAL`. If classification throws, `screen = OTHER`.
2. `action = keymap.resolve(screen, chord)`. Lookup order: the `screen` map, then `global`. If it's `null`, do nothing. The key was still consumed, by design ([ADR-005](decisions.md)).
3. Execute:

| Action | Execution |
|---|---|
| `tap` / `ref` | `Transformer.toScreen(loc)` → FGA `AccessibilityGestures.click` (one 50 ms stroke) |
| `swipe` | FGA `swipe8`: 200 ms down, slow `continueStroke` segments over the `swipeDuration` pref (300 ms), 400 ms hold, lift (no fling); Android 7 gets FGA's single-stroke `swipe7` |
| `taps` | each tap, then a 300 ms gap (FGA `clickWaitTime`); at most 4 taps |
| `back` | `performGlobalAction(GLOBAL_ACTION_BACK)` |
| `mapper` | `toggle_labels`, `toggle_record`, `pause`, `edit`, `toggle_detection`, `toggle_cursor`: handled in-app, no gesture |

Outside a script run there is no `ScriptComponent`, so `GestureExecutor` builds the same chain per gesture: `CutoutManager.getCutoutAppliedRegion()` → `FgoGameAreaManager` → `RealScale` → `RealTransformer.toScreen`. Anchors add `scriptArea.center.x` / `scriptArea.right`, the same math as FGA's `ScriptAreaTransforms`.

4. After a gesture (or `back`) completes, start the stale-frame window (`FreshFrameGate`).

`F2` (`toggle_detection`) stops `CaptureService`, or opens `CaptureConsentActivity` for a new consent (an accessibility service may start activities from the background).

## 4. Keymap file format

Storage: `filesDir/keymaps/en.json` and `jp.json`, owned by `KeymapRepository` (`:app`, one per process, so the accessibility service and the app UI share it; file handling is `KeymapStore` in `:mapper`).
- **Default:** `assets/keymaps/default.json`, shared by EN and JP. It is not copied: a missing user file means the default, and **Reset** deletes the user file.
- **App updates:** loading a user file adds the default's screens it lacks, so new screens reach users who edited their keymap. A screen the user emptied stays, as an empty section. (An imported file missing a screen gets it on the next load.)
- **Corrupt user file:** logged with the codec's JSON-path error (`FgoMapper/Keymap`), the default applies, and the file stays until the next save replaces it.
- **Save:** write `<name>.json.tmp`, fsync, rename over `<name>.json`, so a crash leaves the old file or the new one. The in-memory keymap (a `StateFlow`) changes only after the write succeeds.
- **Which file:** the toolbar's server pick, else the FGO package last in front, else EN. The key gate and the worker read the live keymap on every press, so a save applies from the next key without restarting the service.

```json
{
  "version": 1,
  "screens": {
    "global": {
      "SPACE":      { "tap": [1280, 720] },
      "ESCAPE":     { "back": true },
      "PAGE_DOWN":  { "swipe": [[1280, 1100], [1280, 400]] },
      "F1":         { "mapper": "toggle_labels" }
    },
    "battle": {
      "1":          { "ref": "battle.skill.A1" },
      "ENTER":      { "ref": "battle.attack" },
      "Q":          { "taps": [{ "ref": "master.open" }, { "ref": "master.skill.1" }] },
      "SHIFT+1":    { "tap": [300, 900], "anchor": "left", "label": "Custom" }
    }
  }
}
```

| Field | Rule |
|---|---|
| `version` | integer, currently `1`. Unknown higher versions are rejected. |
| screen keys | `global`, `battle`, `cards`, `servant_target`, `skill_confirm`, `story`, `result`, `support`, `party`, `quest_menu`, `menu_bar`, `menu_list`, `support_setup`, `game_options`, `other`. Unknown keys are rejected. |
| chord string | `[CTRL+][SHIFT+][ALT+][META+]<NAME>`, where `<NAME>` is `KeyEvent.keyCodeToString` without `KEYCODE_`. Modifiers in that order. Parse is case-insensitive; write is uppercase. |
| action | **exactly one** of `tap`, `swipe`, `taps`, `ref`, `back`, `mapper` |
| `tap` | `[x, y]` in script space (game area 2560×1440). `x` may be negative or above 2560 only with an `anchor`. |
| `anchor` | `left` (default for `tap`), `center` (x is measured from the centre, FGA `xFromCenter`), or `right` (`xFromRight`). Keeps custom points on the right button on wide or tall screens. |
| `swipe` | `[[x1,y1],[x2,y2]]`, same space and anchor |
| `taps` | 1–4 items, each `{ "tap": … }` or `{ "ref": … }` |
| `label` | optional text on the keycap; the default is derived from the chord (see section 7) |

Validation is all-or-nothing: on import, any error rejects the whole file. The message names the JSON path, e.g. `screens.battle.SHIFT+1: exactly one of tap, swipe, taps, ref, back, mapper required` (the tree parser keeps no positions). JSON syntax errors carry the parser's character offset instead. Duplicate chords in one screen (e.g. `space` and `SPACE`) are rejected; unknown fields are rejected; `anchor` is only allowed on `tap`/`swipe`, and `taps` items take no `label`. The codec lives in `:mapper` and has unit tests for a round trip and for each rejection.

Import (Keymaps → Export ▾ → Import, a SAF `ACTION_OPEN_DOCUMENT`) decodes the whole file first and replaces the server's keymap only if it is valid; a bad file shows `Failed: <path>: <problem>` and changes nothing. Export (`ACTION_CREATE_DOCUMENT`) writes the same JSON the user file holds. The app's binding sheet runs each binding through the same codec before saving.

## 5. Refs (named FGA locations)

Refs resolve through FGA's location code, so defaults stay correct on every aspect ratio and on any future FGA coordinate fix.

| Ref | FGA source (`scripts/.../locations/`) |
|---|---|
| `battle.attack` | `BattleScreenLocations.attackClick` |
| `battle.skill.{A1,A2,A3,B1,…,C3}` | `BattleScreenLocations` servant-skill location for `Skill.Servant.*` |
| `enemy.target.{A,B,C}` | `BattleScreenLocations` for `EnemyTarget.*` |
| `target.servant.{A,B,C}` | `BattleScreenLocations` for `ServantTarget.*` |
| `cards.face.{A..E}` | `AttackScreenLocations` for `CommandCard.Face.*` |
| `cards.np.{A,B,C}` | `AttackScreenLocations` for `CommandCard.NP.*` |
| `cards.back` | `AttackScreenLocations.backClick` |
| `skill.ok` | `BattleScreenLocations.skillOkClick` (OK on the skill confirmation dialog) |
| `party.start` | `Locations.menuStartQuestClick` (OK on party setup, Start Quest on party confirm) |
| `result.next` | centre of `Locations.resultMatRewardsRegion` (Next / 次へ on the drops page) |
| `quest.first` | (-900 from the right, 440): mid-banner of the top quest in a map node's quest list. Not FGA's `menuSelectQuestClick`, which lands on a Free Quest's ⓘ (quest info) button |
| `quest.second` | `quest.first` + (0, 375): the second banner (rows are 375 apart on 16:9 and wide). No third: it would sit just above MENU |
| `master.open` | `MasterLocations.masterSkillOpenClick` |
| `master.skill.{1,2,3}` | `MasterLocations` for `Skill.Master.{A,B,C}` (relative to the `battle_menu` match; see [screen-detection.md](screen-detection.md) section 5) |
| `support.list.swipe` | `SupportScreenLocations.listSwipeStart` → `listSwipeEnd` (a swipe ref; the list scrolls down) |
| `support.list.swipe.reverse` | the same swipe end → start (the list scrolls back up) |
| `story.skip` | `Locations.menuStorySkipClick` (the SKIP pill), then `menuStorySkipYesClick` (Yes on the confirm dialog): FGA's `skipStory`, a 2-tap ref |
| `menu.{terminal,formation,enhance,summon,shop,friends,my_room}` | the menu bar icon above the matched label (`menu_*.png` in the bottom 320 rows, then 80 px up). Found, not fixed: during events the bar has an eighth icon and the others move. No match, no tap |
| `menu.toggle` | `CLOSE` if the bar is open, else `MENU`, in the bottom-right corner; no match, no tap |

`RefResolver` (`:mapper`) is the **only** place that reads FGA location classes for keymaps. A ref resolves to taps (one, or two for `story.skip`) or a swipe, in script space. Inside a `taps` action every step is resolved on the same frame first; if any step fails (unknown ref, or no `battle_menu` match for `master.*`), nothing runs. Refs resolve only while detection is on: with detection off the screen is `global`, which has no refs.

## 6. Default keymap (EN = JP)

| Screen | Key | Action |
|---|---|---|
| **global** | `SPACE` | tap game-area centre (advance text, "tap to continue"): `[0, 720]` with `anchor: center`, so it stays centred on wide screens |
| | `ESCAPE` | back |
| | `DEL` (Backspace) | tap the top-left Close / Back / Return button: `[235, 89]`, `anchor: left`. FGO's back isn't always that button (on Servant Enhancement it flips between the picker and the enhance screen), and it is the most common cursor trip (keys-only run, 2026-11-05). On the home screen it opens News |
| | `PAGE_UP` / `PAGE_DOWN` | swipe ±700 px between `y` 240 and 940 at `x` −1250 from the right (`anchor: right`, repeatable). `y` 940, not 1070: the Summon page's 1x / 10x buttons start at `y` ≈ 992 in that column, and a press should never begin on a spend button (a drag that ends 700 px away isn't a tap, but nobody needs that tested on a real account). Not through the centre: most FGO menus (Chaldea Gate, Formation, Enhancement, Shop, the home banners, quest lists) list on the right with art in the centre, and a centre swipe didn't move them (A3, 20:9 phone). Not −900 either: on 20:9 that is the Present Box's Receive All / Receive Non-Cards column; −1250 is on the present list on 16:9 and 20:9. Full-width lists (servant grid, friends) reach it too. With the main menu bar open `PgDn` starts on an icon's edge (the old centre swipe did too); a 700 px drag that ends elsewhere isn't a tap |
| | `DPAD_UP` / `DPAD_DOWN` | swipe ±250 px, same column (repeatable) |
| | `DPAD_LEFT` / `DPAD_RIGHT` | swipe ∓400 px sideways through the centre at `y` 560 (above the `Space` keycap; repeatable): pans event and story maps. Not `y` 1000: on the Summon page that ran along the top of the 1回召喚 buttons (JP phone, 2026-11-05). Diagonal is `↑` then `←` (one press, one action). `party` overrides them with its arrows |
| | `F1` | toggle labels |
| | `F9` | toggle recording |
| | `SCROLL_LOCK` | pause/resume mapper |
| | `F2` | toggle detection (start asks consent) |
| | `F3` | keyboard cursor on/off: arrows move it (`Shift` ×5), `Enter` taps under it ([ADR-012](decisions.md)) |
| **battle** | `1 2 3` | `battle.skill.A1..A3` |
| | `4 5 6` | `battle.skill.B1..B3` |
| | `7 8 9` | `battle.skill.C1..C3` |
| | `ENTER` | `battle.attack` |
| | `Z X C` | `enemy.target.A..C` |
| | `Q W E` | `taps: master.open → master.skill.1..3` |
| | `TAB` | `master.open` (just open the menu) |
| **cards** | `1 2 3 4 5` | `cards.face.A..E` |
| | `6 7 8` | `cards.np.A..C` |
| | `ESCAPE` | `cards.back` (overrides global back) |
| **servant_target** | `1 2 3` | `target.servant.A..C` |
| **skill_confirm** | `ENTER` | `skill.ok` (`ESCAPE` = global back cancels) |
| **story** | `S` | `story.skip` |
| **result** | `SPACE` `ENTER` | `result.next`: the drops page's Next button; the bond and EXP pages advance on a tap anywhere, this spot too |
| **support** | `PAGE_DOWN` `DPAD_DOWN` | `support.list.swipe` (repeatable) |
| | `PAGE_UP` `DPAD_UP` | `support.list.swipe.reverse` (repeatable) |
| | `1` `2` | tap centre x at y 560 / 960: the first and second row band. Rows don't stay aligned after a scroll, so a key picks whichever row covers its band; the keycaps show it |
| **party** | `ENTER` | `party.start` (Start Quest spends AP like a tap would; the shop and AP-recovery dialogs stay unbound) |
| | `DPAD_LEFT` / `DPAD_RIGHT` | previous / next party: the side arrows, ±1230 from the centre (`anchor: center`; on 16:9 and 20:9 alike) |
| **quest_menu** | `1` `ENTER` / `2` | `quest.first` / `quest.second` |
| **global** | `M` | `menu.toggle`: opens or closes the MENU bar wherever it shows (a text field gets the letter: IME rule) |
| **menu_bar** | `1`–`7` | `menu.terminal`, `menu.formation`, `menu.enhance`, `menu.summon`, `menu.shop`, `menu.friends`, `menu.my_room`. Opening Summon or Shop spends nothing; their pages stay unbound |
| **menu_list** | `1`–`4` | tap rows 1–4 at x −840 from the right, y 315 / 615 / 915 / 1220 (Formation and Enhancement; rows sit within 25 px of these on both). Row 4 is left of MENU. Rows don't stay aligned after a scroll |
| | `PAGE_UP` / `PAGE_DOWN`, `DPAD_UP` / `DPAD_DOWN` | the global scroll swipes moved to x −840 (the row column): on 1920×1040 Waydroid the global x −1250 starts just left of the list and drags the art |
| **support_setup** | `DPAD_LEFT` / `DPAD_RIGHT` | previous / next support set: the side arrows, ±1230 from the centre like `party` |
| **game_options** | `PAGE_UP` `PAGE_DOWN` `DPAD_UP` `DPAD_DOWN` | the global scroll swipes moved to x +950 from the centre: right of every slider and button (they end at about +730), left of the scrollbar (+1170 on 16:9, +1210 on 20:9). Checked on all ten EN phone pages and on 16:9 Waydroid (sliders unchanged) |
| | `SPACE` | a tap in that strip, i.e. nothing: the global centre tap can land on a slider or Return to Default |
| | `DPAD_LEFT` / `DPAD_RIGHT` | a 100 px sideways drag in that empty strip, i.e. nothing: the global pan runs through the centre at `y` 560, which is a slider track on some pages, and a press on a track moves the slider |

## 7. Keycap labels

The default label comes from the chord: `SPACE→␣`, `ENTER→⏎`, `ESCAPE→Esc`, `TAB→Tab`, `PAGE_UP→PgUp`, `PAGE_DOWN→PgDn`, `DPAD_UP→↑`, `DPAD_DOWN→↓`, `DPAD_LEFT→←`, `DPAD_RIGHT→→`, `F1→F1`. Digits and letters show as themselves. Modifiers are prefixed in chord order as `⌃`, `⇧`, `⌥` and `⌘` (Meta). A `label` field overrides it. `Keycaps.label` (`:mapper`) implements this.

## 8. Edit mode → file

- Edit mode works on the screen classified when it opens (`MapperWorker.snapshotForEdit`), in the keymap of the current server. Only that screen's section changes; `global` keys show dimmed there and can't be moved or deleted (a section can't unbind a global key). With detection off the screen is `global` itself, so global keys are editable.
- **Keys:** while edit mode is open every key is consumed (`KeyRouter`), none reaches the game or the worker; a press assigns the pending "Press a key…" keycap, other presses do nothing. Modifier keys alone are ignored, so `Shift+1` assigns `SHIFT+1`. The UP of a key pressed in edit mode is consumed even after edit mode closes.
- **Points:** a dragged or new keycap goes back to script space with the inverse transform (`GestureExecutor.toScript`: screen px minus the game-area offset, divided by the scale), then `EditPoints` picks the anchor by the third the point is in: left third → `left`, right third → `right` (x from the right edge), otherwise `center`. A swipe uses one anchor for both ends, `left` or `right` only when both ends are in that third. Points are clamped to the script area, so a saved edit always passes the codec (a `left` x never exceeds 2560 on a wide screen).
- **Refs:** a ref keeps its ref unless its keycap is dragged; dragging turns a one-tap ref into a `tap` and a swipe ref into a `swipe` at the new point. There is no confirmation: Undo puts it back. Sequences (`taps`) and multi-tap refs (`story.skip`) can't be dragged, only deleted.
- **Done** saves the section through `KeymapRepository` (nothing is written if nothing changed); a failed save keeps edit mode open. **Cancel** drops the changes, and so does FGO leaving the foreground.
