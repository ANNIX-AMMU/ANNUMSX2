package com.armsx2

import com.armsx2.enumsx2.Enumsx2ForegroundPerformance
import com.armsx2.runtime.MainActivityRuntime

class Main : MainActivityRuntime() {
    override fun onResume() {
        super.onResume()
        Enumsx2ForegroundPerformance.onForeground(this)
    }

    override fun onPause() {
        Enumsx2ForegroundPerformance.onBackground(this)
        super.onPause()
    }
}
