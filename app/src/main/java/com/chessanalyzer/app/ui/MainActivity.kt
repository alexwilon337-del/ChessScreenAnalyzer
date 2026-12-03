package com.chessanalyzer.app.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.ContextCompat
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.Spinner
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.chessanalyzer.app.R
import com.chessanalyzer.app.engine.AttackStyle
import com.chessanalyzer.app.engine.EloPreset
import com.chessanalyzer.app.service.ScreenCaptureService

class MainActivity : AppCompatActivity() {

    private lateinit var eloSpinner: Spinner
    private lateinit var styleSpinner: Spinner
    private lateinit var bottomPriorityCheck: CheckBox
    private lateinit var bothSidesCheck: CheckBox
    private lateinit var lichessOnlineCheck: CheckBox

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional notification permission */ }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, result.data)
                putExtra(ScreenCaptureService.EXTRA_ELO_INDEX, eloSpinner.selectedItemPosition)
                putExtra(ScreenCaptureService.EXTRA_STYLE_INDEX, styleSpinner.selectedItemPosition)
                putExtra(ScreenCaptureService.EXTRA_BOTTOM_PRIORITY, bottomPriorityCheck.isChecked)
                putExtra(ScreenCaptureService.EXTRA_BOTH_SIDES, bothSidesCheck.isChecked)
                putExtra(ScreenCaptureService.EXTRA_LICHESS_ONLINE, lichessOnlineCheck.isChecked)
            }
            startForegroundService(intent)
            moveTaskToBack(true)
        } else {
            Toast.makeText(this, "Cần cấp quyền chụp màn hình để quét bàn cờ", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        eloSpinner = findViewById(R.id.spinnerElo)
        styleSpinner = findViewById(R.id.spinnerStyle)
        bottomPriorityCheck = findViewById(R.id.checkBottomPriority)
        bothSidesCheck = findViewById(R.id.checkBothSides)
        lichessOnlineCheck = findViewById(R.id.checkLichessOnline)

        eloSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            EloPreset.entries.map { it.label }
        )
        eloSpinner.setSelection(3) // 2700+ default

        styleSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            AttackStyle.entries.map { it.label }
        )

        findViewById<Button>(R.id.btnStartOverlay).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (!Settings.canDrawOverlays(this)) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(permIntent)
                Toast.makeText(this, "Hãy bật quyền Hiển thị trên ứng dụng khác", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mgr.createScreenCaptureIntent())
        }

        findViewById<Button>(R.id.btnStopOverlay).setOnClickListener {
            startService(Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_STOP
            })
        }
    }
}
