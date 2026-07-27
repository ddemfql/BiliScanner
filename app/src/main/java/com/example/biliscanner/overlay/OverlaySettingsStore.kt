package com.example.biliscanner.overlay

import android.content.Context

/**
 * 持久化用户设置的悬浮球尺寸（dp）。
 */
class OverlaySettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getBallSizeDp(): Int = prefs.getInt(KEY_BALL_SIZE_DP, DEFAULT_BALL_SIZE_DP)

    fun saveBallSizeDp(dp: Int) {
        prefs.edit().putInt(KEY_BALL_SIZE_DP, dp).apply()
    }

    companion object {
        private const val PREFS_NAME = "overlay_settings"
        private const val KEY_BALL_SIZE_DP = "ball_size_dp"

        // 原固定尺寸56dp的两倍，作为新默认值。
        const val DEFAULT_BALL_SIZE_DP = 112
        const val MIN_BALL_SIZE_DP = 56
        const val MAX_BALL_SIZE_DP = 168
    }
}
