package com.example.bthidremote

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.example.bthidremote.hid.HidController
import com.example.bthidremote.hid.HidDescriptor
import com.example.bthidremote.ui.AppSettings
import com.example.bthidremote.ui.RemoteControlScreen

class MainActivity : ComponentActivity() {
    private lateinit var hidController: HidController
    private var currentSettings by mutableStateOf(AppSettings())

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hidController.initialize()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hidController = HidController.getInstance(this)
        currentSettings = AppSettings.load(this)
        applyLockScreenPreference(currentSettings.showOnLockScreen)
        requestBtPermissionsIfNeeded()

        setContent {
            RemoteControlScreen(
                hidController = hidController,
                settings = currentSettings,
                onSettingsChange = { updated ->
                    currentSettings = updated
                    AppSettings.save(this, updated)
                    applyLockScreenPreference(updated.showOnLockScreen)
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        currentSettings = AppSettings.load(this)
        hidController.onAppResumed()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (currentSettings.volumeButtonsControlTv) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    hidController.sendConsumerKey(HidDescriptor.MEDIA_VOL_UP)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    hidController.sendConsumerKey(HidDescriptor.MEDIA_VOL_DOWN)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun applyLockScreenPreference(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(enabled)
        } else {
            @Suppress("DEPRECATION")
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
        }
    }

    private fun requestBtPermissionsIfNeeded() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            hidController.initialize()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }
}
