package io.github.iufb.reach.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Храповик движения (#610, ADR-0016): число «сырых» `tween(` и `spring(` вне `ui/theme/Motion.kt`
 * может только падать. Новая анимация берёт `ReachMotion`; перевели старое место — уменьшите предел.
 */
class MotionTokensTest {

    private val sources = File("src/main/java").walkTopDown()
        .filter { it.isFile && it.extension == "kt" && !it.path.endsWith("ui/theme/Motion.kt") }
        .toList()

    private fun count(call: String): Int {
        val regex = Regex("""\b$call\(""")
        return sources.sumOf { regex.findAll(it.readText()).count() }
    }

    @Test fun sourcesFound() {
        assertTrue("нет исходников: тест запущен не из модуля app", sources.size > 100)
    }

    @Test fun rawTweensDoNotGrow() {
        val n = count("tween")
        assertTrue("«сырых» tween( стало $n > $MAX_TWEENS: возьмите ReachMotion", n <= MAX_TWEENS)
    }

    @Test fun rawSpringsDoNotGrow() {
        val n = count("spring")
        assertTrue("«сырых» spring( стало $n > $MAX_SPRINGS: возьмите ReachMotion", n <= MAX_SPRINGS)
    }

    private companion object {
        const val MAX_TWEENS = 76
        const val MAX_SPRINGS = 2
    }
}
