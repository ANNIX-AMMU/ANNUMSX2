package com.armsx2.enumsx2

import android.app.Activity
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager

/**
 * Foreground-only performance hints for ANNUMSX2.
 *
 * These hints are deliberately scoped to a visible Activity. They do not create a
 * foreground service, force CPU/GPU clocks, disable thermal throttling, or keep the
 * emulator running after the user backgrounds it.
 */
object Enumsx2ForegroundPerformance {
    fun onForeground(activity: Activity) {
        // Avoid display sleep during active gameplay/menu use. The flag disappears with
        // the Activity and does not keep the process alive in the background.
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Android's game-mode integration is declared in the manifest. Do not attempt to
        // override OEM thermal/governor policy here; sustained performance must remain
        // inside the platform's thermal envelope.
        if (Build.VERSION.SDK_INT >= 29) {
            val power = activity.getSystemService(PowerManager::class.java)
            // Reading thermal status is intentionally side-effect free. Keeping this call
            // here provides a stable hook for future adaptive quality policy.
            power?.currentThermalStatus
        }
    }

    fun onBackground(activity: Activity) {
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
