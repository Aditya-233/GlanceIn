package app.glancein.kiosk

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController

enum class KioskLockState(val label: String) {
    DEVICE_OWNER_LOCKED(
        "Hard lock: Device Owner lock task. Home / Recents / notifications are blocked by the system.",
    ),
    SCREEN_PINNED(
        "Screen pinned. Home / Recents are blocked; unpinning needs Back + Recents (and the device PIN if set).",
    ),
    NOT_LOCKED(
        "Not locked. Home still bounces back to GlanceIn, but for a tamper-proof lock " +
            "provision Device Owner or enable App pinning (see docs/kiosk-setup.md).",
    ),
}

/**
 * Device Owner policies for lock task mode. Only takes effect after provisioning
 * (`adb shell dpm set-device-owner app.glancein/.kiosk.KioskAdminReceiver`);
 * every call is a no-op on a normally installed app.
 */
object KioskLockPolicies {
    fun adminComponent(context: Context): ComponentName =
        ComponentName(context, KioskAdminReceiver::class.java)

    fun isDeviceOwner(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java)
            ?.isDeviceOwnerApp(context.packageName) == true

    /**
     * Allowlists GlanceIn for lock task mode and strips every optional system
     * feature (Home, Overview/Recents, notifications, keyguard, system info), so
     * there is no system gesture left that exits the kiosk. Returns true when the
     * package is permitted to enter lock task mode.
     */
    fun applyDeviceOwnerPolicies(context: Context): Boolean {
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        if (!dpm.isDeviceOwnerApp(context.packageName)) return false
        val admin = adminComponent(context)
        runCatching {
            dpm.setLockTaskPackages(admin, arrayOf(context.packageName))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            }
            dpm.setKeyguardDisabled(admin, true)
        }.fold(
            onSuccess = {},
            onFailure = { /* Best effort: isLockTaskPermitted below reports the outcome */ },
        )
        return dpm.isLockTaskPermitted(context.packageName)
    }
}

/**
 * Single entry point for entering/exiting lock task mode, covering both the
 * hard Device Owner path and the no-provisioning screen-pinning path (the same
 * [Activity.startLockTask] call; without allowlisting the system simply asks
 * the user to pin the app).
 */
class KioskLockController {
    private var promptAttempted = false

    fun state(activity: Activity): KioskLockState =
        when (activity.getSystemService(ActivityManager::class.java)?.lockTaskModeState) {
            ActivityManager.LOCK_TASK_MODE_LOCKED -> KioskLockState.DEVICE_OWNER_LOCKED
            ActivityManager.LOCK_TASK_MODE_PINNED -> KioskLockState.SCREEN_PINNED
            else -> KioskLockState.NOT_LOCKED
        }

    fun isLocked(activity: Activity): Boolean = state(activity) != KioskLockState.NOT_LOCKED

    /**
     * Attempts to enter lock task mode and returns the resulting state.
     *
     * Device Owner: applies policies and locks immediately, no prompt, safe to
     * retry on every resume. Non-Device-Owner: shows the system screen-pinning
     * prompt at most once per process unless [forcePrompt] is set (explicit
     * admin action), because re-showing it on every resume would spam the user.
     */
    fun tryEnter(activity: Activity, forcePrompt: Boolean = false): KioskLockState {
        if (isLocked(activity)) return state(activity)
        if (KioskLockPolicies.isDeviceOwner(activity)) {
            KioskLockPolicies.applyDeviceOwnerPolicies(activity)
            runCatching { activity.startLockTask() }.fold(
                onSuccess = {},
                onFailure = { /* Lock task unavailable; state() reports NOT_LOCKED */ },
            )
            return state(activity)
        }
        if (promptAttempted && !forcePrompt) return KioskLockState.NOT_LOCKED
        promptAttempted = true
        runCatching { activity.startLockTask() }.fold(
            onSuccess = {},
            onFailure = { /* Pinning unavailable; state() reports NOT_LOCKED */ },
        )
        return state(activity)
    }

    /** Releases lock task mode. Callers gate this behind the admin PIN. */
    fun exit(activity: Activity) {
        runCatching { activity.stopLockTask() }.fold(
            onSuccess = {},
            onFailure = { /* Not locked; nothing to release */ },
        )
    }

    /**
     * Immersive sticky bars: hides navigation/status bars even before lock task
     * engages, so there is no visible Home button to press in the soft path.
     */
    @Suppress("DEPRECATION")
    fun hideSystemBars(activity: Activity) {
        // Defensive: on API 30 window.insetsController itself can throw NPE
        // while the DecorView is unresolved (early lifecycle / some OEM
        // builds). Callers invoke this from onResume/onWindowFocusChanged
        // where the decor exists; swallow and let the next call retry.
        runCatching {
            val window = activity.window
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val controller = window.insetsController
                if (controller != null) {
                    controller.hide(WindowInsets.Type.systemBars())
                    controller.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                val flags = listOf(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY,
                    View.SYSTEM_UI_FLAG_FULLSCREEN,
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION,
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE,
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN,
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION,
                ).fold(0) { acc, flag -> acc or flag }
                window.decorView.systemUiVisibility = flags
            }
        }.fold(
            onSuccess = {},
            onFailure = { /* DecorView not ready yet; a later call retries */ },
        )
    }
}
