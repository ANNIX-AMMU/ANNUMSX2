package com.armsx2.enumsx2

import android.app.Activity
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

    }

    fun onBackground(activity: Activity) {
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
