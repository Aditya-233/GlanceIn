# Locking GlanceIn as a kiosk app

GlanceIn escalates through three levels, in order. Pick the highest one your
device setup allows — the app uses whichever is available, with no build change:

| Level | What blocks Home/Recents | Setup needed | Escape |
|---|---|---|---|
| 1. Device Owner lock task (hard) | System: no Home, Overview, notifications or keyguard gestures at all (`LOCK_TASK_FEATURE_NONE`) | One-time provisioning (below) | Admin PIN → **Exit Kiosk**, or remove Device Owner |
| 2. Screen pinning (soft-hard) | System screen-pinning: Home/Recents do nothing until unpinned | Enable *App pinning* in Settings, then confirm the prompt | Hold **Back + Recents**, then device PIN if set; or Admin PIN → **Exit Kiosk** |
| 3. Bounce-back (fallback) | GlanceIn brings itself back to the front on Home/Recents (`onUserLeaveHint`) | Nothing | Admin PIN → **Exit Kiosk** |

Levels 2 and 3 work on a normally sideloaded install. Level 1 is the only
tamper-proof one — use it for a deployed device.

Admin entry is unchanged at every level: long-press the **•••** hotspot (top
right) or the status pill, enter the admin PIN (default `0000`), and use the
**Kiosk Lock** section to check the current level, **Lock Now**, or
**Exit Kiosk** for maintenance. Relaunching the app re-locks it. Back at the
kiosk root does nothing (it cannot finish the app home); Back in Admin
returns to the kiosk and re-locks.

## Level 1 — Device Owner (recommended for deployment)

Requires a fresh device state: no accounts signed in and no other Device
Owner. In practice that means factory-reset, skip account setup, then:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk   # or your release APK
adb shell dpm set-device-owner app.glancein/.kiosk.KioskAdminReceiver
adb shell am start -n app.glancein/.MainActivity
```

`set-device-owner` fails with *"Not allowed to set the device owner because
there are already some accounts on the device"* if accounts exist — factory
reset and retry. Once provisioned, GlanceIn allowlists itself
(`setLockTaskPackages` + `setLockTaskFeatures(LOCK_TASK_FEATURE_NONE)` +
`setKeyguardDisabled`), launches straight into lock task mode
(`android:lockTaskMode="if_whitelisted"`), and re-locks after reboot (the
existing `BootReceiver` relaunches it on `BOOT_COMPLETED`).

Verify it took:

```bash
adb shell dumpsys device_policy | grep -i -A2 -B2 owner
```

Undo (maintenance / decommission): Admin PIN → **Exit Kiosk** only exits lock
task for that session. To fully remove Device Owner either factory-reset the
device, or from a computer on the provisioned device:

```bash
adb shell dpm remove-active-admin app.glancein/.kiosk.KioskAdminReceiver
```

Note: with Device Owner set, the admin receiver must be activated before
provisioning succeeds — `dpm set-device-owner` does this itself.

## Level 2 — Screen pinning (no provisioning)

1. On the device: **Settings → Security → App pinning → On**, and turn on
   **Ask for PIN before unpinning**. (Menu names vary by OEM; search Settings
   for "App pinning". Set a screen lock first if you want the PIN gate.)
2. Launch GlanceIn and tap **Pin** on the system prompt — the app requests it
   automatically on launch via `startLockTask()`.
3. Confirm the Admin screen shows *"Screen pinned"*.

If the prompt was declined, open Admin (long-press **•••** → PIN) and tap
**Lock Now**, but first enable App pinning in Settings — without it Android
will not pin.

## Level 3 — Bounce-back (automatic fallback)

If neither level above is active, pressing Home or Recents instantly brings
GlanceIn back to the front, and the navigation bar is hidden (immersive
sticky). This stops casual exits but a determined user can still force-stop
or uninstall from Settings — that is exactly what Device Owner prevents.

## Optional: make GlanceIn the Home app

GlanceIn already declares `CATEGORY_HOME`. Setting **Settings → Default
apps → Home app → GlanceIn** makes the Home button return to GlanceIn even in
Level 3. This is belt-and-braces on top of Levels 1–2, not a substitute.

## Text-to-speech: Indian English voice (en-IN)

`AudioFeedback` requests `en-IN` first (Indian vowel/consonant rules read
Latin-spelled Odia/Hindi names naturally), falling back to `en-US` then
generic English if the voice data is missing, so speech never goes silent.
For the best pronunciation on a deployed device, download the voice once
while online: **Settings → Accessibility → Text-to-speech output → Google
Text-to-speech → Install voice data → English (India)**, then download the
offline data. Note `en-IN` reads Latin script; it does not transliterate
Devanagari/Odia script names — keep enrolled names in Latin spelling.

## Dev tips

- `excludeFromRecents="true"` is set, so GlanceIn will not appear in
  Recents. Do not be alarmed when testing.
- To test pinning/unpinning during development, use Admin PIN →
  **Exit Kiosk**, which releases lock task and finishes the activity —
  no need to use the Back+Recents gesture or reboot.
- Provisioning a Device Owner on your daily phone is hard to undo; use a
  spare/test device for Level 1.
