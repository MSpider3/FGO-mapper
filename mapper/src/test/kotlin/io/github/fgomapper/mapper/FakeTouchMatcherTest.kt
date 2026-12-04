package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FakeTouchMatcherTest {
    @Test
    fun `matches comma separated simple glob patterns`() {
        assertFalse(FakeTouchMatcher.matches("", "com.aniplex.fategrandorder.en"))
        assertFalse(FakeTouchMatcher.matches("   ", "com.aniplex.fategrandorder.en"))
        assertTrue(FakeTouchMatcher.matches("com.aniplex.fategrandorder*", "com.aniplex.fategrandorder.en"))
        assertTrue(FakeTouchMatcher.matches("com.aniplex.fategrandorder*", "com.aniplex.fategrandorder"))
        assertTrue(FakeTouchMatcher.matches("com.example.foo, com.aniplex.fategrandorder.en", "com.aniplex.fategrandorder.en"))
        assertFalse(FakeTouchMatcher.matches("com.aniplex.fategrandorder.en", "com.aniplex.fategrandorder"))
        assertTrue(FakeTouchMatcher.matches("*", "com.aniplex.fategrandorder.en"))
    }

    @Test
    fun `coversFgo checks both EN and JP packages`() {
        assertTrue(FakeTouchMatcher.coversFgo("com.aniplex.fategrandorder*"))
        assertTrue(FakeTouchMatcher.coversFgo("com.aniplex.fategrandorder,com.aniplex.fategrandorder.en"))
        assertFalse(FakeTouchMatcher.coversFgo("com.aniplex.fategrandorder.en"))
        assertFalse(FakeTouchMatcher.coversFgo(null))
    }
}
