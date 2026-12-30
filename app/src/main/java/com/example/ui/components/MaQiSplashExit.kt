package com.example.ui.components

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.splashscreen.SplashScreen

private const val SPLASH_EXIT_MS = 220L
private val SplashExitEasing = PathInterpolator(0.4f, 0f, 0.2f, 1f)

/**
 * Smooth fade + subtle zoom exit for the Android 12+ system splash screen,
 * avoiding a harsh cut into the first Compose frame.
 * Adapted from Mochy-Music's SplashScreenExit.
 */
fun SplashScreen.applyMaQiSmoothExit() {
    setOnExitAnimationListener { provider ->
        try {
            val root = provider.view
            val animator = ObjectAnimator.ofPropertyValuesHolder(
                root,
                PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0f),
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.035f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.035f)
            ).apply {
                duration = SPLASH_EXIT_MS
                interpolator = SplashExitEasing
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        provider.remove()
                    }
                })
            }
            animator.start()
        } catch (_: Exception) {
            provider.remove()
        }
    }
}
