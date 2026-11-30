package io.github.iufb.reach.calls

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CallGroupingTest {

    private val noon = LocalDate.of(2026, 11, 30).atTime(12, 0).atZone(ZoneId.systemDefault()).toEpochSecond().toInt()
    private var nextId = 1L

    private fun call(user: Long, minutesAgo: Int, outgoing: Boolean = false, duration: Int = 10, video: Boolean = false) =
        CallRecord(user, nextId++, user, noon - minutesAgo * 60, outgoing, video, duration, declined = false)

    @Test fun consecutiveCallsWithOnePersonGroupAcrossDirections() {
        val groups = group(listOf(call(1, 1, outgoing = true), call(1, 2), call(1, 3, video = true)))
        assertEquals(listOf(3), groups.map { it.calls.size })
    }

    @Test fun missedGroupSeparately() {
        val groups = group(listOf(call(1, 1, duration = 0), call(1, 2, duration = 0), call(1, 3), call(1, 4, outgoing = true)))
        assertEquals(listOf(2, 2), groups.map { it.calls.size })
    }

    @Test fun missedPersonOrDaySplit() {
        val groups = group(
            listOf(
                call(1, 1, outgoing = true),
                call(1, 2, duration = 0), // пропущенный — отдельно от исходящего
                call(2, 3, duration = 0), // другой человек
                call(1, 5, duration = 0), // снова первый: не подряд
                call(1, 60 * 24 + 5, duration = 0), // тот же вид, но вчера
            ),
        )
        assertEquals(listOf(1, 1, 1, 1, 1), groups.map { it.calls.size })
    }

    @Test fun newestFirst() {
        val groups = group(listOf(call(1, 30), call(2, 5)))
        assertEquals(listOf(2L, 1L), groups.map { it.latest.userId })
    }
}
