package io.github.fgomapper.mapper

import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.locations.MasterLocations
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.EnemyTarget
import io.github.fate_grand_automata.scripts.models.ServantTarget
import io.github.fate_grand_automata.scripts.models.Skill
import io.github.lib_automata.AutomataApi
import io.github.lib_automata.Location
import io.github.lib_automata.Region

/** Where a ref points, in FGA script space. */
sealed interface RefTarget {
    /** One or more taps, run in order (ADR-007 caps a key at 4). */
    data class Taps(val at: List<Location>) : RefTarget
    data class Swipe(val from: Location, val to: Location) : RefTarget
}

/**
 * Ref name → FGA location (docs/input-and-keymap.md §5). The only place that reads FGA location
 * classes for keymaps, so aspect-ratio handling and upstream coordinate fixes come for free.
 */
class RefResolver(
    private val locations: Locations,
    private val images: IImageLoader,
    private val api: AutomataApi,
) {
    private val battle = locations.battle
    private val attack = locations.attack
    private val questFirst = with(locations) { Location(-900, 440).xFromRight() }

    private val abc = listOf("A", "B", "C")

    // The menu bar's labels along the bottom, and MENU / CLOSE in the bottom-right corner.
    private val menuLabelRegion = Region(0, 1120, locations.scriptArea.width, 320)
    private val menuCornerRegion = with(locations) { Region(-700, 760, 700, 680).xFromRight() }

    // Refs that tap a template found on the current frame; no match, no tap. The menu bar has a
    // seventh or eighth icon during events, so its icons are found by label, not by position.
    private val found: Map<String, () -> RefTarget?> = buildMap {
        MENU_ICONS.forEach { (n, image) -> put("menu.$n") { find(menuLabelRegion, image)?.let { tap(it + LABEL_TO_ICON) } } }
        // CLOSE when the bar is open, else MENU: one key opens and closes it wherever MENU shows.
        put(MENU_TOGGLE) { (find(menuCornerRegion, Images.MenuClose) ?: find(menuCornerRegion, Images.MenuOpen))?.let(::tap) }
    }

    private val fixed: Map<String, () -> RefTarget> = buildMap {
        put("battle.attack") { tap(battle.attackClick) }
        // FGA names A1..C3 for skills and A..E / A..C for targets and cards; refs reuse them.
        val skills = listOf("A1", "A2", "A3", "B1", "B2", "B3", "C1", "C2", "C3")
        skills.zip(Skill.Servant.list).forEach { (n, s) -> put("battle.skill.$n") { tap(battle.locate(s)) } }
        abc.zip(EnemyTarget.list).forEach { (n, e) -> put("enemy.target.$n") { tap(battle.locate(e)) } }
        abc.zip(listOf(ServantTarget.A, ServantTarget.B, ServantTarget.C)).forEach { (n, t) ->
            put("target.servant.$n") { tap(battle.locate(t)!!) }
        }
        "ABCDE".map { it.toString() }.zip(CommandCard.Face.list).forEach { (n, c) -> put("cards.face.$n") { tap(attack.clickLocation(c)) } }
        abc.zip(CommandCard.NP.list).forEach { (n, c) -> put("cards.np.$n") { tap(attack.clickLocation(c)) } }
        put("cards.back") { tap(attack.backClick) }
        put("skill.ok") { tap(battle.skillOkClick) }
        // OK on party setup, Start Quest on party confirm: the same button.
        put("party.start") { tap(locations.menuStartQuestClick) }
        // The drops page's Next button; the other result pages advance on a tap anywhere, this spot included.
        put("result.next") { tap(locations.resultMatRewardsRegion.center) }
        // The top two quest banners of a map node's quest list: rows are 375 apart on 16:9 and wide.
        // Mid-banner, not FGA's menuSelectQuestClick: that lands on a Free Quest's ⓘ (quest info)
        // button. No third: it would sit just above the MENU button.
        put("quest.first") { tap(questFirst) }
        put("quest.second") { tap(questFirst + QUEST_ROW) }
        // FGA's swipe scrolls the list down; the reverse scrolls back up. FGA's end point sits on the
        // class-filter bar and left of the list cards, and a drag that starts there doesn't move the
        // list (seen on Waydroid), so the reverse runs the same path shifted onto the cards.
        put(SUPPORT_SWIPE) { RefTarget.Swipe(locations.support.listSwipeStart, locations.support.listSwipeEnd) }
        put(SUPPORT_SWIPE_REVERSE) {
            RefTarget.Swipe(locations.support.listSwipeEnd + SUPPORT_REVERSE_SHIFT, locations.support.listSwipeStart + SUPPORT_REVERSE_SHIFT)
        }
        // FGA's skipStory: the SKIP pill, then Yes on the confirm dialog.
        put("story.skip") { RefTarget.Taps(listOf(locations.menuStorySkipClick, locations.menuStorySkipYesClick)) }
    }

    /** Null for an unknown ref, or a `master.*` ref while `battle_menu` isn't on screen. */
    fun resolve(name: String): RefTarget? {
        fixed[name]?.let { return it() }
        found[name]?.let { return it() }
        val skill = when (name) {
            "master.open" -> null
            "master.skill.1" -> Skill.Master.A
            "master.skill.2" -> Skill.Master.B
            "master.skill.3" -> Skill.Master.C
            else -> return null
        }
        val master = masterLocations() ?: return null
        return tap(skill?.let(master::locate) ?: master.masterSkillOpenClick)
    }

    /**
     * Master skills sit relative to the matched `battle_menu` button (screen-detection.md §5).
     * A fresh MasterLocations matches it on the current frame; FGA falls back to a default offset
     * when there's no match, which we refuse: no match means do nothing.
     */
    private fun masterLocations(): MasterLocations? {
        var noMatch = false
        val messages = object : IScriptMessages {
            override fun notify(action: ScriptNotify) = Unit
            override fun log(item: ScriptLog) {
                if (item is ScriptLog.DefaultMasterOffset) noMatch = true
            }
        }
        val master = MasterLocations(locations, images, api, messages)
        master.masterSkillOpenClick // forces the lazy battle_menu match
        return master.takeIf { !noMatch }
    }

    private fun tap(at: Location) = RefTarget.Taps(listOf(at))

    private fun find(region: Region, image: Images) = with(api) { region.find(images[image]) }?.region?.center

    companion object {
        private const val SUPPORT_SWIPE = "support.list.swipe"
        private const val SUPPORT_SWIPE_REVERSE = "support.list.swipe.reverse"
        private val SUPPORT_REVERSE_SHIFT = Location(150, 150)
        private val QUEST_ROW = Location(0, 375)
        private const val MENU_TOGGLE = "menu.toggle"
        private val MENU_ICONS = listOf(
            "terminal" to Images.MenuTerminal, "formation" to Images.MenuFormation, "enhance" to Images.MenuEnhance,
            "summon" to Images.MenuSummon, "shop" to Images.MenuShop, "friends" to Images.MenuFriends, "my_room" to Images.MenuMyRoom,
        )

        // The icon sits above its label; the label itself sits on the bar's lower edge.
        private val LABEL_TO_ICON = Location(0, -80)

        /** Refs that resolve to a swipe; known without a frame, so the key gate can treat them as repeatable. */
        val swipeRefs = setOf(SUPPORT_SWIPE, SUPPORT_SWIPE_REVERSE)

        /** Every ref [resolve] knows, for the app's ref picker. RefResolverTest checks each resolves. */
        val names: List<String> = buildList {
            add("battle.attack")
            for (s in "ABC") for (n in 1..3) add("battle.skill.$s$n")
            for (s in "ABC") add("enemy.target.$s")
            for (s in "ABC") add("target.servant.$s")
            for (s in "ABCDE") add("cards.face.$s")
            for (s in "ABC") add("cards.np.$s")
            add("cards.back")
            add("skill.ok")
            add("party.start")
            add("result.next")
            add("quest.first")
            add("quest.second")
            add("master.open")
            for (n in 1..3) add("master.skill.$n")
            add(SUPPORT_SWIPE)
            add(SUPPORT_SWIPE_REVERSE)
            add("story.skip")
            MENU_ICONS.forEach { add("menu.${it.first}") }
            add(MENU_TOGGLE)
        }
    }
}
