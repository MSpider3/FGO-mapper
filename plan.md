# plan.md — how we start coding and testing (TEMPORARY)

> This is a working plan. Delete it when S8 is done; anything permanent moves into `docs/`.
> Agents: read [AGENTS.md](AGENTS.md) first. This file only adds **order, testing method and skills**.

## 0. Order of work

```
A1  EN tutorial walkthrough (new guest account)      ──► docs/screen-catalog.md + reference images (En)
S0  Fork FGA, trim, spikes (incl. key-injection test) ──► go/no-go for the accessibility design
S1  Keys → global actions
S2  Capture + classifier + per-screen keymaps          (uses the A1 catalog)
A2  JP tutorial walkthrough (new guest account)       ──► JP differences in the catalog + Jp images
S3  Overlay   S4  Scrolling   S5  Editing   S6  Recording
A3  Real-account exploration on the user's phone (look-only) ──► high-level screens in the catalog
S7  Templates + bindings for every catalogued screen, EN + JP alignment
S8  Polish, release, then delete both test accounts
```

**Progress:** A1 ✅ 2026-10-30 (EN tutorial through Fuyuki 3 + summon, party, support, enhancement, menus; 27 screens in `docs/screen-catalog.md`). S0 ✅, S1 ✅ 2026-10-31, S2 ✅ + A2 ✅ + S3 ✅ 2026-11-02 (see roadmap). S4 ✅ 2026-11-02. S5 🟨 (only import left: blocked by a Waydroid MediaProvider bug, check on the phone at A3). S6 🟨 (F9 recording with audio works; 5-minute run, stop-mid-recording and the API 34+ AVD run pending). skill_confirm screen added early (S7).

**Why A1 comes before S0:** the game's 1 GB download and the tutorial take hours of wall time. Doing them first also teaches us how each screen looks before we write the classifier. **Why EN first:** the text is readable, so screens are understood faster. **JP second:** JP is ahead of NA, with newer UI, buttons and features. A2 records every JP-only difference, so the JP keymap and templates aren't just copies of EN.

## 1. Account rules (also in AGENTS.md, rule 10)

| Account | Allowed | Not allowed |
|---|---|---|
| **Test guest accounts** (EN + JP on Waydroid) | Everything needed to test: tutorial, free summons, battles, menus. Delete both accounts after all testing (end of S8). | Real-money purchases |
| **The user's real account** (their phone over adb) | **Look only:** open menus, scroll lists, take screenshots | Summoning; spending AP, quartz or items; selling; buying; **starting any battle without the user's explicit OK for that specific battle** |

- While using the real account, stop and ask before any tap whose result isn't obviously "open a menu / go back".
- If unsure whether a button spends something, don't tap it. Screenshot it and ask.

## 2. Game walkthrough method (A1, A2, A3)

**Loop per step** (one screen at a time):
1. Run `tools/shot.sh <En|Jp> <screen-id>`, which saves a numbered PNG under `docs/reference-images/<server>/<screen-id>/`.
2. Look at the screenshot. Decide the screen id: existing (see [screen-detection.md](docs/screen-detection.md)) or new.
3. Write or extend the screen's entry in `docs/screen-catalog.md`:
   - what identifies it (a static button or label, for the template)
   - every tappable thing, with its point in **screen px**, later converted to script space
   - which keys should work there
   - EN vs JP differences
4. Act: `adb shell input tap x y` / `input swipe …` / `input text …` (name entry).

**Catalog entry template:**

```markdown
### battle  (EN ✔ JP ✔)
- Identify: Attack button, bottom-right (template `battle.png`, FGA)
- Elements: skills A1..C3 (…px), Attack (…px), master menu (…px), enemy targets (…px)
- Keys: 1–9, Enter, Z X C, Q W E, Tab
- JP diff: —
- Seen in: En/battle/01–03.png, Jp/battle/01.png
```

**Coverage goal per server:** title, terms, name entry, story/dialogue, story skip dialog, battle, cards, servant_target, NP animation (`other`), result screens, summon, my room/menu, quest list, support select, party setup, plus any dialog with OK/Cancel/Close.

**A3 (phone, real account):**
1. The user connects the phone: `adb pair <ip:port>` then `adb connect <ip:port>`.
2. Look-only tour: menus, the full servant list (scroll), support list with many friends, event pages, shop (look, don't buy), and the party/formation screens.
3. Battles happen only when the user says "start this one". Then we capture enemy positions, many-wave layouts and high-level skill/NP screens.
4. The phone has a different resolution and aspect ratio than Waydroid. Use it to check that script-space conversion holds.

## 3. Coding method (each slice S0–S8)

```
read slice in docs/roadmap.md
  → write failing JVM test(s) in :mapper           (test-driven-development)
  → smallest code to pass                          (ponytail, karpathy-guidelines, incremental-implementation)
  → ./gradlew test && ./gradlew :app:assembleDebug
  → install on Waydroid, run the slice's manual check (section 4)
  → evidence: screenshot / log line in commit msg
  → self-review the diff                           (ponytail-review or code-review-and-quality)
  → update roadmap status + any wrong doc          (documentation-and-adrs)
  → commit "Sx: …"                                 (git-workflow-and-versioning)
```

- Keep slices thin: about 100 lines changed before the next test run.
- Before using an Android API we haven't used yet (MediaCodec, EGL, AudioPlaybackCapture, accessibility key filtering, M3E components), check the official docs (**source-driven-development**). Note the doc URL in a code comment only when the behaviour is surprising.
- When something breaks, use **systematic-debugging**: reproduce on Waydroid, read logcat, form a hypothesis, then fix the root cause. No retry-until-green.

## 4. Testing method

### 4.1 Automated

| Layer | What | Command |
|---|---|---|
| JVM (`:mapper`) | keymap codec, `resolve`, gate truth table, ref mapping, coordinate math, `MuxerSink` | `./gradlew test` |
| Instrumented (Waydroid via adb) | `ScreenClassifierTest` over `docs/reference-images/**`, recorder 10 s test | `adb shell am instrument …` ([waydroid-dev.md](docs/waydroid-dev.md) §4) |

### 4.2 Sending keys the way a user does

The mapper reads keys in `onKeyEvent`. The agent can't press the physical keyboard, so S0 tests these routes in order and records which ones reach `onKeyEvent`:

| # | Route | Command | Note |
|---|---|---|---|
| 1 | **Host uinput keyboard — use this** | `ydotoold --socket-path=/run/user/1000/fgom-ydotool.sock --socket-own=1000:1000 &` then `YDOTOOL_SOCKET=/run/user/1000/fgom-ydotool.sock ydotool key 59:1 59:0` (Linux evdev codes: F1 59, Space 57, Enter 28, Esc 1, PgDn 109, Up 103, Down 108, 1 = 2); stop with `pkill -x ydotoold` | ✅ S0-1: correct keycodes, source KEYBOARD. User is in group `input`, no sudo |
| 2 | Host virtual keyboard | `wtype -k …` | ❌ every key arrives as ESCAPE |
| 3 | adb-injected key | `adb shell input keyevent …` | ❌ doesn't reach the key filter |

**Before every host key send:** `niri msg focused-window` must show App ID `Waydroid` and `dms ipc call lock isLocked` must be `false`. Otherwise the keys go to another window or the lock screen.

- Use the first route that works for all manual checks.
- If none works, the user does a short manual key pass at the end of each slice, using the checklist the agent prints.

### 4.3 Manual check per slice (agent runs it on Waydroid)

| Step | Check |
|---|---|
| 1 | Open FGO on the right screen (from the test account's state) |
| 2 | Send the slice's keys (via route 4.2) |
| 3 | Screenshot before and after, and confirm the expected change |
| 4 | `adb logcat -s 'FgoMapper/*'` has no errors |

Plus the full manual test plan in [waydroid-dev.md](docs/waydroid-dev.md) section 7 before S8 sign-off.

### 4.4 Privacy check (every slice touching input)

The accessibility service sees **every** key on the device.
- Never log key codes when FGO isn't in the foreground or when the IME is visible.
- Add a JVM test asserting the logger isn't called in those gate states.
- Review it with **security-and-hardening** at S1 and S8.

## 5. Skills per phase (from skill_select)

| Phase | Primary skill | Supporting |
|---|---|---|
| A1–A3 walkthroughs | — (adb + screenshots) | `documentation-and-adrs` (catalog) |
| S0 fork + spikes | `spike` | `github-repo-management` (fork, upstream remote), `source-driven-development` |
| S1 keys | `test-driven-development` | `ponytail`, `security-and-hardening` (key privacy) |
| S2 capture + classifier | `incremental-implementation` | `source-driven-development` (MediaProjection/EGL), `test-driven-development`, `performance-optimization` (≤ 30 ms budget) |
| S3 overlay, S8 app UI | `frontend-ui-engineering` | `source-driven-development` (M3 Expressive), `design:accessibility-review` |
| S4–S5 | `incremental-implementation` | `test-driven-development` |
| S6 recording | `source-driven-development` | `systematic-debugging` (codec/muxer issues are fiddly) |
| Any failure | `systematic-debugging` | `debugging-and-error-recovery` |
| End of each slice | `ponytail-review` | `code-review-and-quality` (S2, S6, S8: bigger diffs) |
| Commits | `git-workflow-and-versioning` | — |
| S8 release | `shipping-and-launch` | `security-and-hardening` |

## 6. Stop-and-ask points (agent must check with the user)

1. **S0 spike fails** (keys don't reach `onKeyEvent`): present the ADR-002 fallback before building anything.
2. **Before A3:** the user connects the phone, and the agent restates the look-only rules.
3. **Any real-account battle:** ask every time.
4. **Before deleting the test accounts (end of S8):** confirm with the user.
5. **FGO forces an app update mid-project:** the user downloads it again (the same way as before), and the agent doesn't fetch APKs on its own.

## 7. Done with this plan when

- Every S0–S8 row in [roadmap.md](docs/roadmap.md) is ✅.
- `docs/screen-catalog.md` covers EN, JP and the high-level screens.
- Both test accounts are deleted, and the user has confirmed.
- This file is deleted.
