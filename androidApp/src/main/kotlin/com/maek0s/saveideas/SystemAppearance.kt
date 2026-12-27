package com.maek0s.saveideas

import android.app.UiModeManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.maek0s.saveideas.domain.Appearance

/**
 * Tells the system which appearance the user chose, so that the window it shows while the app starts has it too.
 * Before Android 12 there is no way to do it, and that window follows the system.
 */
internal fun Context.applyAppearance(appearance: Appearance) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    getSystemService(UiModeManager::class.java).setApplicationNightMode(
        when (appearance) {
            Appearance.System -> UiModeManager.MODE_NIGHT_AUTO
            Appearance.Light -> UiModeManager.MODE_NIGHT_NO
            Appearance.Dark -> UiModeManager.MODE_NIGHT_YES
        },
    )
}

/** Makes the clock and the buttons of the system readable over the app. */
internal fun ComponentActivity.styleSystemBars(dark: Boolean) {
    val clear = Color.TRANSPARENT
    // Where the system cannot darken its buttons, it needs something behind them.
    val scrim = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(clear, clear) { dark },
        navigationBarStyle = SystemBarStyle.auto(Color.argb(0xE6, 0xFF, 0xFF, 0xFF), scrim) { dark },
    )
}
