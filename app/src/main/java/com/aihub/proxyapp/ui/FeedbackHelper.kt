package com.aihub.proxyapp.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object FeedbackHelper {

    fun triggerSuccess(context: Context, enabled: Boolean) {
        if (!enabled) return
        vibrateLight(context, 25L)
        playChime(ToneGenerator.TONE_PROP_ACK, 90)
    }

    fun triggerTap(context: Context, enabled: Boolean) {
        if (!enabled) return
        vibrateLight(context, 15L)
    }

    fun triggerError(context: Context, enabled: Boolean) {
        if (!enabled) return
        vibrateLight(context, 55L)
        playChime(ToneGenerator.TONE_PROP_NACK, 120)
    }

    private fun playChime(toneType: Int, durationMs: Int) {
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 45)
            toneGen.startTone(toneType, durationMs)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                { runCatching { toneGen.release() } },
                durationMs.toLong() + 120L,
            )
        } catch (_: Throwable) {
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateLight(context: Context, durationMs: Long) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                vibrator.vibrate(durationMs)
            }
        } catch (_: Throwable) {
        }
    }
}
