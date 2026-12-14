package maruf61.appsearch.data

import android.content.ComponentName
import maruf61.appsearch.search.Matcher

/**
 * One launcher entry. An app with several launcher activities, or installed in a work
 * profile as well, produces several entries; each one launches its own activity.
 */
data class AppEntry(
    val packageName: String,
    val className: String,
    /** Serial number of the profile that owns the activity. */
    val userSerial: Long,
    /** False for work-profile and other managed-profile entries. */
    val mainProfile: Boolean,
    val label: String,
    /** Changes when the app is updated, so cached icons are re-rendered. */
    val stamp: Int,
) {
    /** Stable id used for pins, history, aliases and the icon cache. */
    val key: String =
        if (mainProfile) "$packageName/$className" else "$packageName/$className#$userSerial"

    /** Key without the profile suffix, as the home-screen layout stores it. */
    val componentKey: String get() = "$packageName/$className"

    val component: ComponentName get() = ComponentName(packageName, className)

    val doc: Matcher.Doc by lazy(LazyThreadSafetyMode.PUBLICATION) { Matcher.Doc(label, packageName) }
}
