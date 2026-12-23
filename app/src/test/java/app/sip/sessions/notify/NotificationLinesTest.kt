package app.sip.sessions.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NotificationLinesTest {

    @Test
    fun `a group of one app is called by the app's name`() {
        assertEquals("Instagram", NotificationLines.nameFor("Social", listOf("Instagram")))
        assertEquals("Social", NotificationLines.nameFor("Social", listOf("Instagram", "YouTube")))
        assertEquals("Social", NotificationLines.nameFor("Social", emptyList()))
    }

    @Test
    fun `the warning names the app and the time left`() {
        val text = NotificationLines.warning("Instagram", previousLine = null, Random(1))

        assertEquals("2 minutes left on Instagram", text.title)
        assertEquals(text.line, text.text)
    }

    @Test
    fun `the same line never comes twice in a row`() {
        var previous: String? = null
        repeat(200) { seed ->
            val text = NotificationLines.warning("Instagram", previous, Random(seed))
            assertNotEquals(previous, text.line)
            previous = text.line
        }
    }

    @Test
    fun `the ready line fills in the rest and the fresh session`() {
        val all = (0 until 200).map {
            NotificationLines.ready("Instagram", cooldownMs = 30 * 60_000, sessionMs = 10 * 60_000, previousLine = null, Random(it))
        }

        assertTrue(all.all { it.title == "Instagram is ready when you are" })
        assertTrue(all.none { '{' in it.text })
        assertTrue(all.any { it.text == "You gave it 30 minutes. A fresh 10 minutes is waiting." })
        assertTrue(all.any { it.text == "30 minutes of quiet. 10 minutes is there if you need it." })
        assertFalse(all.any { it.text.startsWith("you") })
    }

    @Test
    fun `lengths read the way a person says them`() {
        assertEquals("1 minute", NotificationLines.duration(60_000))
        assertEquals("1 minute", NotificationLines.duration(10_000))
        assertEquals("30 minutes", NotificationLines.duration(30 * 60_000))
        assertEquals("1 hour", NotificationLines.duration(60 * 60_000))
        assertEquals("2 hours", NotificationLines.duration(120 * 60_000))
        assertEquals("1 h 20 min", NotificationLines.duration(80 * 60_000))
    }
}
