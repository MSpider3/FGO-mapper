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

**Spike S0-1** must confirm that Waydroid host-keyboard events arrive here. If they don't, use the fallback in [decisions.md](decisions.md) ADR-002.

## 2. Gate (consume or pass through)

```kotlin
// KeyRouterCore (pure, :mapper). Android adapter fills the inputs.
fun shouldConsume(e: KeyInput, s: GateState, km: Keymap): Boolean = when {
    e.chord == s.pauseChord          -> true                  // always handled, toggles pause
    !s.fgoForeground                 -> false
    s.imeVisible                     -> false                 // name entry, chat
    s.paused                         -> false
    e.isRepeat && !km.isRepeatable(e.chord) -> km.isBoundAnywhere(e.chord) // swallow repeats of bound keys
    else                             -> km.isBoundAnywhere(e.chord)
}
```

- **Only `ACTION_DOWN` is acted on.** `ACTION_UP` of a consumed key is consumed too (we track which DOWNs were consumed) so the game never sees a lone UP.
- **Repeats** (`repeatCount > 0`): repeatable actions (`swipe`) fire at most once per 400 ms. All other repeats are swallowed.
- **IME visible:** `getWindows()` contains a window with `type == AccessibilityWindowInfo.TYPE_INPUT_METHOD`. It is re-checked on `TYPE_WINDOWS_CHANGED`.
- **FGO foreground:** the last `TYPE_WINDOW_STATE_CHANGED` package is one of the two FGO packages.
- **Modifiers:** `KeyChord(keyCode, ctrl, shift, alt, meta)`. Lock states (Caps, Num) are ignored.

## 3. Acting (worker)

1. Wait for a fresh frame (architecture section 3, "Stale frames"), then `screen = classifier.classify()`. With detection off, `screen = GLOBAL`.
2. `action = keymap.resolve(screen, chord)`. Lookup order: the `screen` map, then `global`. If it's `null`, do nothing. The key was still consumed, by design ([ADR-005](decisions.md)).
3. Execute:

| Action | Execution |
|---|---|
| `tap` / `ref` | `Transformer.toScreen(loc)` → FGA `AccessibilityGestures.click` (one 50 ms stroke) |
| `swipe` | FGA `swipe8`: 200 ms down, slow `continueStroke` segments, 400 ms hold, lift (no fling) |
| `taps` | each tap, then a 300 ms gap (FGA `clickWaitTime`); at most 4 taps |
| `back` | `performGlobalAction(GLOBAL_ACTION_BACK)` |
| `mapper` | `toggle_labels`, `toggle_record`, `pause`, `edit`, `toggle_detection`: handled in-app, no gesture |

4. After a gesture completes, mark frames stale for 250 ms.

## 4. Keymap file format

Storage: `filesDir/keymaps/en.json` and `jp.json`. Defaults: `assets/keymaps/default.json` (shared by EN and JP; copied on first run and on "Reset").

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
| screen keys | `global`, `battle`, `cards`, `servant_target`, `story`, `result`, `support`, `quest_menu`, `other`. Unknown keys are rejected. |
| chord string | `[CTRL+][SHIFT+][ALT+][META+]<NAME>`, where `<NAME>` is `KeyEvent.keyCodeToString` without `KEYCODE_`. Modifiers in that order. Parse is case-insensitive; write is uppercase. |
| action | **exactly one** of `tap`, `swipe`, `taps`, `ref`, `back`, `mapper` |
| `tap` | `[x, y]` in script space (game area 2560×1440). `x` may be negative or above 2560 only with an `anchor`. |
| `anchor` | `left` (default for `tap`), `center` (x is measured from the centre, FGA `xFromCenter`), or `right` (`xFromRight`). Keeps custom points on the right button on wide or tall screens. |
| `swipe` | `[[x1,y1],[x2,y2]]`, same space and anchor |
| `taps` | 1–4 items, each `{ "tap": … }` or `{ "ref": … }` |
| `label` | optional text on the keycap; the default is derived from the chord (see section 7) |

Validation is all-or-nothing: on import, any error rejects the whole file with `line:col: message`. The codec lives in `:mapper` and has unit tests for a round trip and for each rejection.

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
| `master.open` | `MasterLocations.masterSkillOpenClick` |
| `master.skill.{1,2,3}` | `MasterLocations` for `Skill.Master.{A,B,C}` (relative to the `battle_menu` match; see [screen-detection.md](screen-detection.md) section 5) |
| `support.list.swipe` | `SupportScreenLocations.listSwipeStart` → `listSwipeEnd` (a swipe ref) |
| `story.skip` | the `storyskip` match centre, followed by the confirm button |

> The exact member and function names differ slightly in FGA. Confirm them when implementing `RefResolver` (S2). `RefResolver` is the **only** place that touches FGA location classes.

## 6. Default keymap (EN = JP)

| Screen | Key | Action |
|---|---|---|
| **global** | `SPACE` | tap game-area centre (advance text, "tap to continue") |
| | `ESCAPE` | back |
| | `PAGE_UP` / `PAGE_DOWN` | swipe ±700 px through centre (repeatable) |
| | `DPAD_UP` / `DPAD_DOWN` | swipe ±250 px (repeatable) |
| | `F1` | toggle labels |
| | `F9` | toggle recording |
| | `SCROLL_LOCK` | pause/resume mapper |
| | `F2` | toggle detection (start asks consent) |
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
| **story** | `S` | `story.skip` |
| **result** | `SPACE` | tap centre (same as global; listed for label display) |
| **support**, **quest_menu** | — | global only until S7 provides coordinates |

## 7. Keycap labels

The default label comes from the chord: `SPACE→␣`, `ENTER→⏎`, `ESCAPE→Esc`, `TAB→Tab`, `PAGE_UP→PgUp`, `PAGE_DOWN→PgDn`, `DPAD_UP→↑`, `DPAD_DOWN→↓`, `F1→F1`. Digits and letters show as themselves. Modifiers are prefixed as `⇧`, `⌃` and `⌥`. A `label` field overrides it.

## 8. Edit mode → file

- In-game edits write `tap` actions with `anchor: "left"` in script space, using the inverse `Transformer`: screen point minus game-area offset, divided by scale.
- Dragging an existing `ref` binding turns it into a `tap` at the new point, after a confirmation snackbar: "Replace default position?".
- Saving happens on **Done**; **Cancel** discards the changes.
