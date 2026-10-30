package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertEquals

// Proves :mapper's JUnit wiring runs under `./gradlew test` until S1 adds real logic here.
class ToolchainSmokeTest {
    @Test
    fun runs() {
        assertEquals(4, 2 + 2)
    }
}
