package maruf61.appsearch.access

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Re-posts the launcher notification after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> LauncherNotification.sync(context)
        }
    }
}
