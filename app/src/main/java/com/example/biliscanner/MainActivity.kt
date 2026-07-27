package com.example.biliscanner

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.biliscanner.calibration.CalibrationActivity
import com.example.biliscanner.calibration.CalibrationStore
import com.example.biliscanner.overlay.OverlaySettingsStore
import com.example.biliscanner.overlay.ScreenCaptureService
import com.example.biliscanner.platform.Platform
import com.example.biliscanner.ui.theme.BiliScannerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BiliScannerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    OverlaySetupScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
fun OverlaySetupScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current

    var hasOverlayPermission by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }
    var isRunning by remember { mutableStateOf(false) }
    val calibrationStore = remember { CalibrationStore(context) }
    var qqCalibrated by remember { mutableStateOf(calibrationStore.getQqHeight() != null) }
    var wechatCalibrated by remember { mutableStateOf(calibrationStore.getWechatHeight() != null) }
    val overlaySettingsStore = remember { OverlaySettingsStore(context) }
    var ballSizeDp by remember { mutableStateOf(overlaySettingsStore.getBallSizeDp().toFloat()) }

    val calibrationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        qqCalibrated = calibrationStore.getQqHeight() != null
        wechatCalibrated = calibrationStore.getWechatHeight() != null
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        hasOverlayPermission = Settings.canDrawOverlays(context)
    }

    val projectionManager = remember {
        context.getSystemService(MediaProjectionManager::class.java)
    }

    val captureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val data = activityResult.data
        if (activityResult.resultCode == android.app.Activity.RESULT_OK && data != null) {
            val serviceIntent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, activityResult.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(context, serviceIntent)
            isRunning = true
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp)
    ) {
        Text(
            when {
                !hasOverlayPermission -> stringResource(R.string.status_overlay_missing)
                isRunning -> stringResource(R.string.status_running)
                else -> stringResource(R.string.status_ready)
            },
            style = MaterialTheme.typography.bodyLarge
        )

        Button(
            onClick = {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                overlayPermissionLauncher.launch(intent)
            },
            enabled = !hasOverlayPermission,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text(stringResource(R.string.btn_grant_overlay))
        }

        Button(
            onClick = {
                if (isRunning) {
                    val stopIntent = Intent(context, ScreenCaptureService::class.java).apply {
                        action = ScreenCaptureService.ACTION_STOP
                    }
                    context.startService(stopIntent)
                    isRunning = false
                } else {
                    captureLauncher.launch(projectionManager.createScreenCaptureIntent())
                }
            },
            enabled = hasOverlayPermission,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text(
                if (isRunning) {
                    stringResource(R.string.btn_stop_capture)
                } else {
                    stringResource(R.string.btn_start_capture)
                }
            )
        }

        Text(
            if (qqCalibrated) {
                stringResource(R.string.calibration_status_done)
            } else {
                stringResource(R.string.calibration_status_missing)
            },
            modifier = Modifier.padding(top = 24.dp)
        )
        Button(
            onClick = {
                calibrationLauncher.launch(
                    Intent(context, CalibrationActivity::class.java).apply {
                        putExtra(CalibrationActivity.EXTRA_PLATFORM, Platform.QQ.name)
                    }
                )
            },
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Text(stringResource(R.string.btn_calibrate_qq))
        }

        Text(
            if (wechatCalibrated) {
                stringResource(R.string.calibration_status_done)
            } else {
                stringResource(R.string.calibration_status_missing)
            },
            modifier = Modifier.padding(top = 16.dp)
        )
        Button(
            onClick = {
                calibrationLauncher.launch(
                    Intent(context, CalibrationActivity::class.java).apply {
                        putExtra(CalibrationActivity.EXTRA_PLATFORM, Platform.WECHAT.name)
                    }
                )
            },
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Text(stringResource(R.string.btn_calibrate_wechat))
        }

        Text(
            "${stringResource(R.string.label_ball_size)}: ${ballSizeDp.toInt()}dp",
            modifier = Modifier.padding(top = 24.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Slider(
                value = ballSizeDp,
                onValueChange = {
                    ballSizeDp = it
                    overlaySettingsStore.saveBallSizeDp(it.toInt())
                },
                valueRange = OverlaySettingsStore.MIN_BALL_SIZE_DP.toFloat()..OverlaySettingsStore.MAX_BALL_SIZE_DP.toFloat(),
                steps = (OverlaySettingsStore.MAX_BALL_SIZE_DP - OverlaySettingsStore.MIN_BALL_SIZE_DP) / 8 - 1,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
