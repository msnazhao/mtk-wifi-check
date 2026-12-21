package io.github.mtkwificheck.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.mtkwificheck.core.PcapReader
import io.github.mtkwificheck.core.ReportFormatter
import io.github.mtkwificheck.core.ScanReport
import io.github.mtkwificheck.core.ScanSource
import io.github.mtkwificheck.core.WifiNetwork
import io.github.mtkwificheck.scanner.AndroidWifiScanner
import io.github.mtkwificheck.scanner.ScanEnvironment
import io.github.mtkwificheck.scanner.ScanEnvironmentStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class NetworkFilter(val label: String) {
    ALL("全部"),
    CANDIDATE_ONLY("仅标记"),
    WPS_ENABLED("含 WPS"),
}

data class ScanUiState(
    val environment: ScanEnvironmentStatus,
    val isScanning: Boolean,
    val report: ScanReport?,
    val filter: NetworkFilter,
    val selectedNetwork: WifiNetwork?,
    val showReferenceSheet: Boolean,
    val errorMessage: String?,
) {
    val visibleNetworks: List<WifiNetwork>
        get() {
            val all = report?.networks ?: return emptyList()
            return when (filter) {
                NetworkFilter.ALL -> all
                NetworkFilter.CANDIDATE_ONLY -> all.filter { it.isCandidate }
                NetworkFilter.WPS_ENABLED -> all.filter { it.wps }
            }
        }
}

class ScanViewModel(application: Application) : AndroidViewModel(application) {
    private val scanner = AndroidWifiScanner(
        context = application,
        scanTimeoutMillis = SCAN_TIMEOUT_MILLIS,
    )

    private val _uiState = MutableStateFlow(
        ScanUiState(
            environment = ScanEnvironment.inspect(application),
            isScanning = false,
            report = null,
            filter = NetworkFilter.ALL,
            selectedNetwork = null,
            showReferenceSheet = false,
            errorMessage = null,
        ),
    )
    val uiState: StateFlow<ScanUiState> = _uiState.asStateFlow()

    fun refreshEnvironment() {
        val status = ScanEnvironment.inspect(getApplication())
        _uiState.update { it.copy(environment = status) }
    }

    fun startWifiScan() {
        if (_uiState.value.isScanning) return
        _uiState.update {
            it.copy(
                environment = ScanEnvironment.inspect(getApplication()),
                isScanning = true,
                errorMessage = null,
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { scanner.scanOnce() }
            }
            _uiState.update { state ->
                result.fold(
                    onSuccess = { report ->
                        state.copy(
                            isScanning = false,
                            report = report,
                            errorMessage = null,
                        )
                    },
                    onFailure = { error ->
                        state.copy(
                            isScanning = false,
                            errorMessage = error.message ?: "扫描失败",
                        )
                    },
                )
            }
        }
    }

    fun importPcap(uri: Uri) {
        if (_uiState.value.isScanning) return
        _uiState.update { it.copy(isScanning = true, errorMessage = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<Application>().contentResolver
                    val displayName = queryDisplayName(uri) ?: "capture.pcap"
                    val networks = resolver.openInputStream(uri)?.use { stream ->
                        PcapReader.readNetworks(stream)
                    } ?: throw IllegalStateException("无法打开所选文件")
                    ScanReport(
                        source = ScanSource.PCAP_FILE,
                        sourceLabel = "PCAP 文件：$displayName",
                        networks = networks,
                        timestampMillis = System.currentTimeMillis(),
                    )
                }
            }
            _uiState.update { state ->
                result.fold(
                    onSuccess = { report ->
                        state.copy(
                            isScanning = false,
                            report = report,
                            errorMessage = null,
                        )
                    },
                    onFailure = { error ->
                        state.copy(
                            isScanning = false,
                            errorMessage = error.message ?: "解析 PCAP 失败",
                        )
                    },
                )
            }
        }
    }

    fun setFilter(filter: NetworkFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun selectNetwork(network: WifiNetwork?) {
        _uiState.update { it.copy(selectedNetwork = network) }
    }

    fun setShowReferenceSheet(visible: Boolean) {
        _uiState.update { it.copy(showReferenceSheet = visible) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun buildExportJson(): String? = _uiState.value.report?.let(ReportFormatter::toJson)

    fun buildExportText(): String? = _uiState.value.report?.let(ReportFormatter::toTextTable)

    private fun queryDisplayName(uri: Uri): String? {
        val resolver = getApplication<Application>().contentResolver
        return resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val columnIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (columnIndex >= 0 && cursor.moveToFirst()) cursor.getString(columnIndex) else null
            }
    }

    companion object {
        private const val SCAN_TIMEOUT_MILLIS = 15_000L
    }
}
