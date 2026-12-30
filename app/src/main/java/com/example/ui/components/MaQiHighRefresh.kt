package com.example.ui.components

import android.app.Activity
import android.os.Build
import android.view.Display
import android.view.WindowManager

/**
 * Requests the display's highest smooth refresh rate (90Hz / 120Hz) while MaQi is active
 * in the foreground, keeping the same resolution so UI stays crisp.
 * Inspired by Mochy-Music's HighRefreshVote; safe across all Android versions.
 */
object MaQiHighRefresh {

    fun applyHighestRate(activity: Activity) {
        try {
            val window = activity.window ?: return
            val display: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                window.windowManager.defaultDisplay
            }
            val current = display?.mode ?: return
            val supported = display.supportedModes ?: return

            // Pick the highest refresh rate matching the current physical resolution.
            val bestMode = supported
                .filter {
                    it.physicalWidth == current.physicalWidth &&
                        it.physicalHeight == current.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: return

            val lp: WindowManager.LayoutParams = window.attributes
            if (bestMode.refreshRate > 60f && lp.preferredDisplayModeId != bestMode.modeId) {
                lp.preferredDisplayModeId = bestMode.modeId
                window.attributes = lp
            }
        } catch (_: Exception) {
            // Gracefully fall back to system default refresh scheduling.
        }
    }
}
