package com.example.util

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Log
import android.util.Rational
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages Picture-in-Picture (PiP) state, system params, and auto-enter support
 * for Android 8.0+ (API 26+) and Android 12+ (API 31+).
 */
object PipManager {
    private const val TAG = "PipManager"

    private val _isInPipMode = MutableStateFlow(false)
    val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    private val _isVideoPlaying = MutableStateFlow(false)
    val isVideoPlaying: StateFlow<Boolean> = _isVideoPlaying.asStateFlow()

    fun updatePipMode(inPip: Boolean) {
        _isInPipMode.value = inPip
        Log.d(TAG, "PiP mode changed: $inPip")
    }

    /**
     * Updates whether an active video player is currently playing media.
     * Enables automatic PiP entry on Home swipe/button press.
     */
    fun setVideoPlaying(activity: Activity?, playing: Boolean) {
        _isVideoPlaying.value = playing
        setAutoEnterEnabled(activity, playing)
    }

    /**
     * Programmatically enter Android Picture-in-Picture mode with 16:9 aspect ratio.
     */
    fun enterPip(activity: Activity?) {
        if (activity == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val paramsBuilder = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    paramsBuilder.setAutoEnterEnabled(_isVideoPlaying.value)
                    paramsBuilder.setSeamlessResizeEnabled(true)
                }
                activity.enterPictureInPictureMode(paramsBuilder.build())
                Log.d(TAG, "Entered Picture-in-Picture mode successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Error entering PiP mode: ${e.message}")
            }
        }
    }

    /**
     * Configures Android 12+ auto-enter PiP so swiping Home smoothly enters PiP
     * while video is playing.
     */
    fun setAutoEnterEnabled(activity: Activity?, enabled: Boolean) {
        if (activity == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .setAutoEnterEnabled(enabled)
                    .setSeamlessResizeEnabled(true)
                    .build()
                activity.setPictureInPictureParams(params)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to set auto-enter PiP: ${e.message}")
            }
        }
    }
}
