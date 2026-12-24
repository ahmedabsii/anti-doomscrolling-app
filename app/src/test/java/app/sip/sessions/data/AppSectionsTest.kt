package app.sip.sessions.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSectionsTest {

    private val phone = listOf(
        app("com.google.android.youtube", "YouTube"),
        app("com.maps", "Maps"),
        app("com.podcasts", "podcasts"),
        app("com.zhiliaoapp.musically", "TikTok"),
        app("com.bank", "Bank"),
        app("com.instagram.android", "Instagram"),
        app("com.weather", "Weather"),
    )

    @Test
    fun `social apps come first, the most common ones ahead`() {
        assertEquals(listOf("Instagram", "TikTok", "YouTube"), names(AppSections.of(phone, "").social))
    }

    @Test
    fun `the rest follow alphabetically, whatever their capitals`() {
        assertEquals(listOf("Bank", "Maps", "podcasts", "Weather"), names(AppSections.of(phone, "").others))
    }

    @Test
    fun `a search looks through both, ignoring capitals and stray spaces`() {
        val found = AppSections.of(phone, " T")
        assertEquals(listOf("Instagram", "TikTok", "YouTube"), names(found.social))
        assertEquals(listOf("podcasts", "Weather"), names(found.others))
    }

    @Test
    fun `a search that only matches one kind leaves the other empty`() {
        val found = AppSections.of(phone, "insta")
        assertEquals(listOf("Instagram"), names(found.social))
        assertEquals(emptyList<String>(), names(found.others))
        assertFalse(found.isEmpty)
    }

    @Test
    fun `a search with no match finds nothing`() {
        assertTrue(AppSections.of(phone, "chess").isEmpty)
    }

    private fun app(packageName: String, label: String) = InstalledApp(packageName, label, isProtected = false)

    private fun names(apps: List<InstalledApp>) = apps.map { it.label }
}
