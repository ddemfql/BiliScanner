package com.example.biliscanner.overlay

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.biliscanner.R

/**
 * 跳转B站：复制BV号到剪贴板后启动B站App，依赖B站自身的剪贴板内容检测弹窗完成最后一步跳转。
 * 未安装B站App时回退到浏览器打开网页版。
 */
object BilibiliLauncher {

    private const val BILIBILI_PACKAGE = "tv.danmaku.bili"

    fun launch(context: Context, bvid: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("bvid", bvid))

        val launchIntent = context.packageManager.getLaunchIntentForPackage(BILIBILI_PACKAGE)
        val intent = launchIntent?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.bilibili.com/video/$bvid")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(intent)
        Toast.makeText(context, context.getString(R.string.toast_bvid_copied), Toast.LENGTH_SHORT).show()
    }
}
