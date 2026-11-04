package io.github.fgomapper.mapper

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RefResolverTest {
    private val matcher = FakeMatcher()

    private fun resolver(width: Int = 2560): RefResolver {
        val api = FakeApi(matcher)
        return RefResolver(fgaLocations(FakeTransforms(width), FakeImages, api), FakeImages, api)
    }

    // Every template a ref looks for, found.
    private val allOnScreen = listOf(
        "battle_menu", "menu_open", "menu_close", "menu_terminal", "menu_formation", "menu_enhance",
        "menu_summon", "menu_shop", "menu_friends", "menu_my_room",
    ).associate { "$it.png" to (0.95 to Region(2300, 380, 40, 40)) }

    private fun RefResolver.tap(name: String) = (resolve(name) as RefTarget.Taps).at.single()

    @Test
    fun `refs follow FGA locations on 16 by 9`() {
        val r = resolver()
        assertEquals(Location(148, 1158), r.tap("battle.skill.A1"))
        assertEquals(Location(1770, 1158), r.tap("battle.skill.C3"))
        assertEquals(Location(2300, 1200), r.tap("battle.attack")) // (-260, -240) from bottom-right
        assertEquals(Location(1050, 80), r.tap("enemy.target.C"))
        assertEquals(Location(700, 880), r.tap("target.servant.A")) // -580 from centre
        assertEquals(Location(300, 1000), r.tap("cards.face.A"))
        assertEquals(Location(2350, 1000), r.tap("cards.face.E"))
        assertEquals(Location(1740, 400), r.tap("cards.np.C"))
        assertEquals(Location(2400, 1370), r.tap("cards.back"))
        assertEquals(Location(1680, 850), r.tap("skill.ok")) // +400 from centre
        assertEquals(Location(2400, 1350), r.tap("party.start")) // (-160, -90) from bottom-right
        assertEquals(Location(2220, 1285), r.tap("result.next")) // drops-page Next, (940, 1285) from centre
        assertEquals(Location(1660, 440), r.tap("quest.first")) // -900 from the right, off the ⓘ button
        assertEquals(Location(1660, 815), r.tap("quest.second"))
    }

    @Test
    fun `wide screens shift like FGA`() {
        val r = resolver(width = 3168) // 22:10, e.g. 1584x720
        assertEquals(Location(148 + 108, 1117), r.tap("battle.skill.A1"))
        assertEquals(Location(3168 - 460, 1440 - 230), r.tap("battle.attack"))
    }

    @Test
    fun `story skip is the SKIP pill then Yes`() {
        val skip = resolver().resolve("story.skip") as RefTarget.Taps
        assertEquals(listOf(Location(2360, 80), Location(1600, 1100)), skip.at)
    }

    @Test
    fun `support list swipe is a swipe`() {
        val down = assertIs<RefTarget.Swipe>(resolver().resolve("support.list.swipe"))
        val up = assertIs<RefTarget.Swipe>(resolver().resolve("support.list.swipe.reverse"))
        // Reverse path, shifted so it starts on the list cards instead of the filter bar / left margin.
        val shift = Location(150, 150)
        assertEquals(RefTarget.Swipe(down.to + shift, down.from + shift), up)
        assertTrue(down.from.y > down.to.y, "finger moves up: the list scrolls down")
        assertEquals(RefResolver.swipeRefs, setOf("support.list.swipe", "support.list.swipe.reverse"))
    }

    @Test
    fun `master refs need the battle_menu match`() {
        val r = resolver()
        assertNull(r.resolve("master.open"))
        // battle_menu found with its centre at x = 2320 → FGA offsets everything by that x.
        matcher.onScreen = mapOf("battle_menu.png" to (0.95 to Region(2300, 380, 40, 40)))
        assertEquals(Location(2320, 640), r.tap("master.open"))
        assertEquals(Location(2320 - 740 + 178, 620), r.tap("master.skill.1"))
        assertEquals(Location(2320 - 400 + 178, 620), r.tap("master.skill.3"))
    }

    @Test
    fun `menu refs tap what is found on screen`() {
        val r = resolver()
        assertNull(r.resolve("menu.toggle"))
        assertNull(r.resolve("menu.formation"))
        matcher.onScreen = mapOf("menu_open.png" to (0.99 to Region(2300, 1240, 200, 60)))
        assertEquals(Location(2400, 1270), r.tap("menu.toggle"))
        // Bar open: CLOSE wins, and an icon is tapped above its label.
        matcher.onScreen = mapOf(
            "menu_open.png" to (0.99 to Region(2300, 1240, 200, 60)),
            "menu_close.png" to (0.99 to Region(2300, 900, 200, 60)),
            "menu_formation.png" to (0.99 to Region(700, 1250, 140, 60)),
        )
        assertEquals(Location(2400, 930), r.tap("menu.toggle"))
        assertEquals(Location(770, 1200), r.tap("menu.formation"))
        assertNull(r.resolve("menu.shop"))
    }

    @Test
    fun `unknown refs resolve to nothing`() {
        assertNull(resolver().resolve("battle.skill.D1"))
        assertNull(resolver().resolve("master.skill.4"))
    }

    @Test
    fun `every ref in the default keymap resolves`() {
        matcher.onScreen = allOnScreen
        val r = resolver()
        val keymap = KeymapCodec.decode(java.io.File("../app/src/main/assets/keymaps/default.json").readText())
        val refs = keymap.screens.values.flatMap { it.values }.flatMap { a ->
            when (a) {
                is Action.Ref -> listOf(a.name)
                is Action.Taps -> a.steps.filterIsInstance<Action.Ref>().map { it.name }
                else -> emptyList()
            }
        }
        assertEquals(true, refs.size > 30)
        refs.forEach { assertIs<RefTarget>(r.resolve(it), it) }
    }

    @Test
    fun `every listed ref resolves`() {
        matcher.onScreen = allOnScreen
        val r = resolver()
        RefResolver.names.forEach { assertIs<RefTarget>(r.resolve(it), it) }
        assertEquals(RefResolver.names.size, RefResolver.names.toSet().size)
    }
}
