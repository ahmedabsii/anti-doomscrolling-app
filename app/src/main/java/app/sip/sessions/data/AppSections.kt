package app.sip.sessions.data

/** The apps to pick from, with the ones people most often come for ahead of the rest. */
data class AppSections(val social: List<InstalledApp>, val others: List<InstalledApp>) {
    val isEmpty: Boolean get() = social.isEmpty() && others.isEmpty()

    companion object {
        /** The apps whose names match [query]: social ones in the list's own order, and the rest alphabetically. */
        fun of(apps: List<InstalledApp>, query: String): AppSections {
            val (social, others) = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
                .partition { it.packageName in SOCIAL_APPS }
            return AppSections(
                social = social.sortedBy { SOCIAL_APPS.indexOf(it.packageName) },
                others = others.sortedBy { it.label.lowercase() },
            )
        }
    }
}

// Roughly the most used first.
private val SOCIAL_APPS = listOf(
    "com.instagram.android",
    "com.instagram.lite",
    "com.zhiliaoapp.musically", // TikTok
    "com.ss.android.ugc.trill", // TikTok in parts of Asia
    "com.zhiliaoapp.musically.go", // TikTok Lite
    "com.google.android.youtube",
    "com.twitter.android",
    "com.twitter.android.lite",
    "com.facebook.katana",
    "com.facebook.lite",
    "com.snapchat.android",
    "com.reddit.frontpage",
    "com.pinterest",
    "com.instagram.barcelona", // Threads
    "com.tumblr",
    "tv.twitch.android.app",
    "com.linkedin.android",
    "com.discord",
    "xyz.blueskyweb.app",
)
