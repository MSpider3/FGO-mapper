package io.github.fgomapper.mapper

import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.locations.AttackScreenLocations
import io.github.fate_grand_automata.scripts.locations.BattleScreenLocations
import io.github.fate_grand_automata.scripts.locations.FPLocations
import io.github.fate_grand_automata.scripts.locations.IScriptAreaTransforms
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.locations.LotteryLocations
import io.github.fate_grand_automata.scripts.locations.MasterLocations
import io.github.fate_grand_automata.scripts.locations.ServantLevelLocations
import io.github.fate_grand_automata.scripts.locations.SupportScreenLocations
import io.github.lib_automata.AutomataApi
import io.github.lib_automata.ImageMatcher
import io.github.lib_automata.Region

/** FGA's location graph, wired by hand the way its ScriptComponent does for a script run. */
fun fgaLocations(transforms: IScriptAreaTransforms, images: IImageLoader, api: AutomataApi, messages: IScriptMessages = NoMessages) =
    Locations(
        transforms,
        FPLocations(transforms),
        LotteryLocations(transforms),
        SupportScreenLocations(transforms),
        AttackScreenLocations(transforms),
        BattleScreenLocations(transforms, MasterLocations(transforms, images, api, messages)),
        ServantLevelLocations(transforms),
    )

object NoMessages : IScriptMessages {
    override fun notify(action: ScriptNotify) = Unit
    override fun log(item: ScriptLog) = Unit
}

/**
 * Ordered template checks on one frame, first hit wins (docs/screen-detection.md §2).
 * The caller holds the frame steady (FGA `useSameSnapIn`) around [classify].
 * [titles] matches the white-text title templates against a thresholded frame.
 */
class ScreenClassifier(
    private val matcher: ImageMatcher,
    private val images: IImageLoader,
    private val locations: Locations,
    private val titles: ImageMatcher,
) {
    private var lastFrame: Long? = null
    private var last = Screen.OTHER

    /** Per-check time and match count of the last matching [classify], e.g. `cards=0.6ms/1 servant_target=0.9ms/1`. */
    var lastSplit = ""
        private set
    private var matches = 0

    // Script space, centred: the title sits at y≈384 on 16:9 and wide screens alike. The height is
    // just the title plus slack; matchTemplate cost grows with the search area.
    private val selectTargetRegion = with(locations) { Region(-400, 340, 800, 90).xFromCenter() }

    // The Back button, not the card-type icons: picked cards hide their type under a "1st Attack"
    // badge and tutorial slots can be empty, while Back is always there (one match instead of 15).
    private val cardsBackRegion = locations.attack.backClick.let { Region(it.x - 150, it.y - 60, 300, 120) }

    // The header sits at x≈80–390, y≈230–270 on 16:9; the width leaves room for wide screens' inset.
    private val partyHeaderRegion = Region(0, 160, 1000, 180)

    // On 16:9 Close sits at x≈50–300, y≈60–120; the width leaves room for wide screens' inset.
    private val questCloseRegion = Region(0, 0, 800, 240)

    // The banners' "AP" cost labels, 1116 (16:9) to 1166 (wide) from the right edge; full list
    // height so a scrolled list still matches. Not the HUD's AP label: wide screens draw the HUD
    // bigger and it stops matching.
    private val questApRegion = with(locations) { Region(-1300, 150, 400, 1150).xFromRight() }

    // The open menu bar's CLOSE: x≈-470 from the right, y≈900 on the phone; slack for 16:9.
    private val menuCloseRegion = with(locations) { Region(-700, 760, 700, 400).xFromRight() }

    // Screen titles, right-aligned at the top; wide screens inset them a little.
    private val titleRegion = with(locations) { Region(-1120, 0, 1120, 220).xFromRight() }

    // Dimmed screens still match (TM_CCOEFF_NORMED ignores brightness), so a screen drawn over
    // another one must come first: cards and the target picker sit over the battle UI.
    private val checks: List<Pair<Screen, () -> Boolean>> = listOf(
        Screen.CARDS to { has(cardsBackRegion, Images.CardsBack) },
        Screen.SERVANT_TARGET to { has(selectTargetRegion, Images.SelectTarget) },
        // FGA's "use skill?" title; the dimmed battle UI behind it still matches battle.
        Screen.SKILL_CONFIRM to { has(locations.battle.skillUseRegion, Images.SkillUse) },
        Screen.BATTLE to { has(locations.battle.screenCheckRegion, Images.BattleScreen) },
        // The ▷ filter tab, in FGA's support check region: the same on EN and JP, 16:9 and wide. Lists
        // with a selected オススメ (recommended) tab next to it light the tab differently (0.77).
        Screen.SUPPORT to {
            has(locations.support.screenCheckRegion, Images.SupportFilter) ||
                has(locations.support.screenCheckRegion, Images.SupportFilterRec)
        },
        // Party setup and party confirm (before every quest) share the header and the OK / Start Quest button.
        Screen.PARTY to { has(partyHeaderRegion, Images.PartyHeader) },
        // FGA's own similarity for this template.
        Screen.STORY to { has(locations.menuStorySkipRegion, Images.StorySkip, 0.7) },
        // FGA's result, bond and drops-page (Next button) checks.
        Screen.RESULT to {
            has(locations.resultScreenRegion, Images.Result) || has(locations.resultBondRegion, Images.Bond) ||
                has(locations.resultMatRewardsRegion, Images.MatRewards)
        },
        // Close plus a banner's AP cost: Close alone is on most menus (shop included), and FGA's MENU
        // template is outdated and shows on shop and summon too. Close goes first, its region is
        // small. 0.85 because the terminal's Home button scores 0.73 against Close, while the
        // global DEL keycap sitting over Close drops it from 0.99 to ~0.88 when labels are shown.
        // Before the screens it opens over (quest lists, Formation, Enhancement).
        Screen.MENU_BAR to { has(menuCloseRegion, Images.MenuClose) },
        Screen.QUEST_MENU to { has(questCloseRegion, Images.QuestClose, QUEST_CLOSE_SIMILARITY) && has(questApRegion, Images.QuestAp) },
        // Titles: 0.75–0.8 on 16:9 Waydroid, which draws them thinner; other screens ≤0.41. Support
        // Setup goes first: JP サポート編成 contains Formation's 編成 (0.9).
        Screen.SUPPORT_SETUP to { has(titleRegion, Images.TitleSupportSetup, TITLE_SIMILARITY, titles) },
        Screen.MENU_LIST to {
            has(titleRegion, Images.TitleFormation, TITLE_SIMILARITY, titles) ||
                has(titleRegion, Images.TitleEnhance, TITLE_SIMILARITY, titles)
        },
        Screen.GAME_OPTIONS to { has(titleRegion, Images.TitleGameOptions, TITLE_SIMILARITY, titles) },
    )

    /** [frameId] identifies the frame; an unchanged frame returns the previous answer without matching. */
    fun classify(frameId: Long): Screen {
        if (frameId == lastFrame) {
            lastSplit = "cached"
            return last
        }
        val split = StringBuilder()
        last = checks.firstOrNull { (screen, check) ->
            matches = 0
            val start = System.nanoTime()
            check().also {
                split.append("%s=%.1fms/%d ".format(screen.key, (System.nanoTime() - start) / 1e6, matches))
            }
        }?.first ?: Screen.OTHER
        lastSplit = split.trimEnd().toString()
        lastFrame = frameId
        return last
    }

    private fun has(region: Region, image: Images, similarity: Double? = null, with: ImageMatcher = matcher): Boolean {
        matches++
        return with.exists(region, images[image], similarity = similarity)
    }

    private companion object {
        const val QUEST_CLOSE_SIMILARITY = 0.86
        const val TITLE_SIMILARITY = 0.7
    }
}
