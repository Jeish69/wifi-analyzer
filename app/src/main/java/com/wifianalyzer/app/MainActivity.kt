package com.wifianalyzer.app

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifianalyzer.app.data.WifiPermissions
import com.wifianalyzer.app.ui.DashboardScreen
import com.wifianalyzer.app.ui.WifiViewModel
import com.wifianalyzer.app.ui.theme.WifiAnalyzerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WifiAnalyzerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val vm: WifiViewModel = viewModel()
                    val state by vm.uiState.collectAsState()

                    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions()
                    ) { result ->
                        // Scanning works once location/nearby access is granted.
                        val granted = result.values.any { it } || hasPermission()
                        vm.onPermissionResult(granted)
                    }

                    // Reflect any already-granted permission on first composition.
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        if (hasPermission()) {
                            vm.onPermissionResult(true)
                        }
                    }

                    DashboardScreen(
                        state = state,
                        onScan = vm::scan,
                        onRequestPermission = { launcher.launch(WifiPermissions.required) },
                        onOpenLocationSettings = { openLocationSettings() },
                        onConnect = vm::connect,
                        onConnectSaved = vm::connectSaved,
                        onSaveNetwork = vm::saveNetwork,
                        onUnsaveNetwork = vm::unsaveNetwork,
                        onDismissResult = vm::dismissConnectionResult
                    )
                }
            }
        }
    }

    private fun hasPermission(): Boolean =
        WifiPermissions.required.any { perm ->
            ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        }

    private fun openLocationSettings() {
        runCatching {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
    }
}
