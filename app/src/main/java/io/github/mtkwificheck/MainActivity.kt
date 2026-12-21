package io.github.mtkwificheck

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mtkwificheck.scanner.ScanEnvironment
import io.github.mtkwificheck.ui.MainScreen
import io.github.mtkwificheck.ui.MtkWifiCheckTheme
import io.github.mtkwificheck.ui.ScanViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MtkWifiCheckTheme {
                val vm: ScanViewModel = viewModel()
                val uiState by vm.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            vm.refreshEnvironment()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                ) {
                    vm.refreshEnvironment()
                    val status = ScanEnvironment.inspect(context)
                    if (status.isReadyToScan) {
                        vm.startWifiScan()
                    }
                }

                val pcapPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        vm.importPcap(uri)
                    }
                }

                MainScreen(
                    state = uiState,
                    onPrimaryScanClick = {
                        val status = ScanEnvironment.inspect(context)
                        when {
                            !status.hasRequiredPermissions -> {
                                permissionLauncher.launch(status.missingPermissions.toTypedArray())
                            }
                            !status.isWifiEnabled -> openSettings(Settings.ACTION_WIFI_SETTINGS)
                            !status.isLocationEnabled -> openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                            else -> vm.startWifiScan()
                        }
                    },
                    onImportPcapClick = { pcapPickerLauncher.launch(arrayOf("*/*")) },
                    onOpenLocationSettings = { openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
                    onOpenWifiSettings = { openSettings(Settings.ACTION_WIFI_SETTINGS) },
                    onShareJsonClick = {
                        vm.buildExportJson()?.let { shareText(it, "application/json", "导出 JSON 报告") }
                    },
                    onShareTableClick = {
                        vm.buildExportText()?.let { shareText(it, "text/plain", "导出检测报告") }
                    },
                    onFilterChange = vm::setFilter,
                    onSelectNetwork = vm::selectNetwork,
                    onToggleReferenceSheet = vm::setShowReferenceSheet,
                    onDismissError = vm::clearError,
                )
            }
        }
    }

    private fun openSettings(action: String) {
        startActivity(Intent(action))
    }

    private fun shareText(content: String, mimeType: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_TEXT, content)
        }
        startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
