package app.glancein.kiosk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.glancein.MainActivity
import app.glancein.data.sync.SyncWorker

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Arm the CONNECTED-constraint sync first: WorkManager persists it
            // across reboots, so offline punches queued before the reboot
            // upload as soon as the device gets network (the activity launch
            // below additionally flushes on resume).
            SyncWorker.enqueueImmediateSync(context)
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(launch)
        }
    }
}
