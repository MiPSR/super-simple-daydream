package org.supersimpledaydream.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import org.supersimpledaydream.app.input.DaydreamInputService
import org.supersimpledaydream.app.runtime.NativeRuntime

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val runtimeVersion = runCatching { NativeRuntime.version }
            .getOrElse { "native runtime unavailable" }
        setContentView(
            TextView(this).apply {
                text = "Super Simple Daydream\n\nRuntime: $runtimeVersion\nDaydream controller service starting..."
                textSize = 20f
            },
        )
        requestInputPermissions()
        startForegroundService(Intent(this, DaydreamInputService::class.java))
    }

    private fun requestInputPermissions() {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), REQUEST_INPUT_PERMISSIONS)
        }
    }

    companion object {
        private const val REQUEST_INPUT_PERMISSIONS = 1
    }
}
