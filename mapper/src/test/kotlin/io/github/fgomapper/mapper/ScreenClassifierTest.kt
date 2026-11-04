package io.github.fgomapper.mapper

import io.github.lib_automata.Region
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScreenClassifierTest {
    private val matcher = FakeMatcher()
    private val classifier = ScreenClassifier(matcher, FakeImages, fgaLocations(FakeTransforms(), FakeImages, FakeApi(matcher)), matcher)
    private var frame = 0L

    private fun on(vararg images: Pair<String, Double>): Screen {
        matcher.onScreen = images.associate { (name, score) -> name to (score to Region(0, 0, 10, 10)) }
        return classifier.classify(++frame)
    }

    @Test
    fun `first hit wins, covering screens before the screen they cover`() {
        assertEquals(Screen.CARDS, on("cards_back.png" to 0.9, "battle.png" to 0.95))
        assertEquals(Screen.SERVANT_TARGET, on("select_target.png" to 0.9, "battle.png" to 0.95))
        assertEquals(Screen.SKILL_CONFIRM, on("skill_use.png" to 0.9, "battle.png" to 0.95))
        assertEquals(Screen.BATTLE, on("battle.png" to 0.95, "menu.png" to 0.9))
        assertEquals(Screen.SUPPORT, on("support_filter.png" to 0.9))
        assertEquals(Screen.SUPPORT, on("support_filter_rec.png" to 0.9))
        assertEquals(Screen.PARTY, on("party_header.png" to 0.9))
        assertEquals(Screen.STORY, on("storyskip.png" to 0.9))
        assertEquals(Screen.RESULT, on("bond.png" to 0.9))
        assertEquals(Screen.RESULT, on("result.png" to 0.9))
        assertEquals(Screen.RESULT, on("mat_rewards.png" to 0.9))
        assertEquals(Screen.QUEST_MENU, on("quest_ap.png" to 0.9, "quest_close.png" to 0.95))
        assertEquals(Screen.OTHER, on("quest_ap.png" to 0.9)) // needs Close too
        assertEquals(Screen.OTHER, on("quest_ap.png" to 0.9, "quest_close.png" to 0.85)) // terminal's Home scores 0.73
        assertEquals(Screen.MENU_BAR, on("menu_close.png" to 0.98, "quest_ap.png" to 0.9, "quest_close.png" to 0.95))
        assertEquals(Screen.MENU_BAR, on("menu_close.png" to 0.98, "title_formation.png" to 1.0))
        assertEquals(Screen.SUPPORT_SETUP, on("title_support_setup.png" to 0.9, "title_formation.png" to 0.9)) // JP サポート編成 holds 編成
        assertEquals(Screen.MENU_LIST, on("title_formation.png" to 0.9))
        assertEquals(Screen.MENU_LIST, on("title_enhance.png" to 0.9))
        assertEquals(Screen.GAME_OPTIONS, on("title_game_options.png" to 0.78)) // 16:9 Waydroid
        assertEquals(Screen.OTHER, on("title_game_options.png" to 0.65))
        assertEquals(Screen.OTHER, on("menu_open.png" to 1.0)) // MENU alone: the bar is closed
        assertEquals(Screen.OTHER, on())
    }

    @Test
    fun `titles use their own matcher`() {
        val plain = FakeMatcher()
        val titles = FakeMatcher(mapOf("title_formation.png" to (0.9 to Region(0, 0, 10, 10))))
        val c = ScreenClassifier(plain, FakeImages, fgaLocations(FakeTransforms(), FakeImages, FakeApi(plain)), titles)
        assertEquals(Screen.MENU_LIST, c.classify(1))
        plain.onScreen = titles.onScreen
        titles.onScreen = emptyMap()
        assertEquals(Screen.OTHER, c.classify(2))
    }

    @Test
    fun `per-template similarity`() {
        assertEquals(Screen.OTHER, on("support_filter.png" to 0.79)) // default 0.8 for support
        assertEquals(Screen.STORY, on("storyskip.png" to 0.72)) // FGA's 0.7 for story skip
        assertEquals(Screen.OTHER, on("battle.png" to 0.79)) // default 0.8
    }

    @Test
    fun `a miss stays within the match budget and reports its split`() {
        assertEquals(Screen.OTHER, on())
        // One match per screen, two for support and menu_list, three for result (docs/screen-detection.md §3).
        assertEquals(17, matcher.calls)
        assertEquals(
            listOf(
                "cards", "servant_target", "skill_confirm", "battle", "support", "party", "story", "result",
                "menu_bar", "quest_menu", "support_setup", "menu_list", "game_options",
            ),
            classifier.lastSplit.split(" ").map { it.substringBefore("=") })
        assertTrue(classifier.lastSplit.startsWith("cards=") && "ms/1 " in classifier.lastSplit)
    }

    @Test
    fun `unchanged frame answers from cache without matching`() {
        matcher.onScreen = mapOf("battle.png" to (0.95 to Region(0, 0, 10, 10)))
        assertEquals(Screen.BATTLE, classifier.classify(7))
        val calls = matcher.calls
        matcher.onScreen = emptyMap()
        assertEquals(Screen.BATTLE, classifier.classify(7))
        assertEquals(calls, matcher.calls)
        assertEquals(Screen.OTHER, classifier.classify(8))
    }
}
