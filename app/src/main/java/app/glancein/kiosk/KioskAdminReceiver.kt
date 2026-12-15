package app.glancein.kiosk

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class KioskAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        // Covers `dpm set-device-owner`: the moment GlanceIn becomes Device
        // Owner it allowlists itself for lock task mode, so the next launch
        // (or the if_whitelisted launch) is hard-locked with no extra setup.
        KioskLockPolicies.applyDeviceOwnerPolicies(context)
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)
        KioskLockPolicies.applyDeviceOwnerPolicies(context)
    }
}
