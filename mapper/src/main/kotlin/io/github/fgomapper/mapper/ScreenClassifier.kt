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
import io.github.fate_grand_automata.scripts.models.CommandCard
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
 */
class ScreenClassifier(
    private val matcher: ImageMatcher,
    private val images: IImageLoader,
    private val locations: Locations,
) {
    private var lastFrame: Long? = null
    private var last = Screen.OTHER

    // Script space, centred: the title sits at y≈384 on 16:9 and wide screens alike.
    private val selectTargetRegion = with(locations) { Region(-400, 300, 800, 200).xFromCenter() }
    private val cardTypes = listOf(Images.Buster, Images.Arts, Images.Quick)

    // Dimmed screens still match (TM_CCOEFF_NORMED ignores brightness), so a screen drawn over
    // another one must come first: cards and the target picker sit over the battle UI.
    private val checks: List<Pair<Screen, () -> Boolean>> = listOf(
        Screen.CARDS to {
            CommandCard.Face.list.any { face -> cardTypes.any { has(locations.attack.typeRegion(face), it) } }
        },
        Screen.SERVANT_TARGET to { has(selectTargetRegion, Images.SelectTarget) },
        Screen.BATTLE to { has(locations.battle.screenCheckRegion, Images.BattleScreen) },
        // Similarities below are FGA's own for these templates.
        Screen.SUPPORT to { has(locations.support.screenCheckRegion, Images.SupportScreen, 0.85) },
        Screen.STORY to { has(locations.menuStorySkipRegion, Images.StorySkip, 0.7) },
        Screen.RESULT to { has(locations.resultScreenRegion, Images.Result) || has(locations.resultBondRegion, Images.Bond) },
        Screen.QUEST_MENU to { has(locations.menuScreenRegion, Images.Menu) },
    )

    /** [frameId] identifies the frame; an unchanged frame returns the previous answer without matching. */
    fun classify(frameId: Long): Screen {
        if (frameId == lastFrame) return last
        last = checks.firstOrNull { (_, check) -> check() }?.first ?: Screen.OTHER
        lastFrame = frameId
        return last
    }

    private fun has(region: Region, image: Images, similarity: Double? = null) =
        matcher.exists(region, images[image], similarity = similarity)
}
