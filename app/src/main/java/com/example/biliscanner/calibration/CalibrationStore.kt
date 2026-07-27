package com.example.biliscanner.calibration

import android.content.Context

/**
 * 持久化用户手动校准出的QQ/微信卡片高度（像素，logo到卡片另一边界的距离）。
 * 未校准时对应get方法返回null，调用方据此退回启发式切分逻辑。
 */
class CalibrationStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getQqHeight(): Float? = getFloatOrNull(KEY_QQ_HEIGHT)

    fun getWechatHeight(): Float? = getFloatOrNull(KEY_WECHAT_HEIGHT)

    fun saveQqHeight(px: Float) {
        prefs.edit().putFloat(KEY_QQ_HEIGHT, px).apply()
    }

    fun saveWechatHeight(px: Float) {
        prefs.edit().putFloat(KEY_WECHAT_HEIGHT, px).apply()
    }

    private fun getFloatOrNull(key: String): Float? {
        return if (prefs.contains(key)) prefs.getFloat(key, 0f) else null
    }

    companion object {
        private const val PREFS_NAME = "card_calibration"
        private const val KEY_QQ_HEIGHT = "qq_height_px"
        private const val KEY_WECHAT_HEIGHT = "wechat_height_px"
    }
}
