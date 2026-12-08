package io.github.iufb.reach.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Счётчик и стрелки поиска по чату (#589): результаты — сначала новые. */
class ChatSearchStateTest {

    @Test fun newestIsFirst() {
        val s = ChatSearchState(active = true, query = "how", total = 5, index = 0)
        assertEquals(1, s.position)
        assertTrue(s.canOlder)
        assertFalse(s.canNewer)
    }

    @Test fun oldestHasNoOlder() {
        val s = ChatSearchState(active = true, query = "how", total = 5, index = 4)
        assertEquals(5, s.position)
        assertFalse(s.canOlder)
        assertTrue(s.canNewer)
    }

    @Test fun olderAllowedBeyondLoadedPage() {
        // Загружено меньше, чем нашёл сервер: «вверх» догрузит следующую страницу
        val s = ChatSearchState(active = true, query = "a", total = 120, index = 49)
        assertTrue(s.canOlder)
    }

    @Test fun nothingSelected() {
        val s = ChatSearchState(active = true, query = "zzz")
        assertEquals(0, s.position)
        assertFalse(s.canOlder)
        assertFalse(s.canNewer)
    }

    @Test fun highlightOnlyWhileActiveWithQuery() {
        assertEquals("how", ChatSearchState(active = true, query = " how ").highlight)
        assertNull(ChatSearchState(active = true, query = "  ").highlight)
        assertNull(ChatSearchState(active = false, query = "how").highlight)
    }
}
