package io.github.mtkwificheck.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import io.github.mtkwificheck.core.FrameParser
import io.github.mtkwificheck.core.IeAccumulator
import io.github.mtkwificheck.core.RawInformationElement
import io.github.mtkwificheck.core.ScanReport
import io.github.mtkwificheck.core.ScanSource
import io.github.mtkwificheck.core.WifiNetwork
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private enum class ScanTriggerOutcome {
    FRESH,
    THROTTLED,
    TIMEOUT,
}

class AndroidWifiScanner(
    context: Context,
    private val scanTimeoutMillis: Long,
) {
    private val appContext = context.applicationContext
    private val wifiManager: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    @SuppressLint("MissingPermission")
    suspend fun scanOnce(): ScanReport {
        val manager = wifiManager ?: throw IllegalStateException("当前设备不支持 Wi-Fi 服务")
        val status = ScanEnvironment.inspect(appContext)
        check(status.hasRequiredPermissions) {
            "缺少扫描权限: ${status.missingPermissions.joinToString()}"
        }
        check(status.isLocationEnabled) { "请先开启系统定位开关" }
        check(status.isWifiEnabled) { "请先开启 Wi-Fi" }

        val outcome = awaitScanOrThrottle(manager)
        val networks = aggregateScanResults(manager.scanResults)
        val source = when (outcome) {
            ScanTriggerOutcome.FRESH -> ScanSource.ANDROID_LIVE
            ScanTriggerOutcome.THROTTLED, ScanTriggerOutcome.TIMEOUT -> ScanSource.ANDROID_CACHED_THROTTLED
        }
        val sourceLabel = when (outcome) {
            ScanTriggerOutcome.FRESH -> "Android 实时扫描（API ${Build.VERSION.SDK_INT}）"
            ScanTriggerOutcome.THROTTLED -> "Android 缓存结果（系统限流：前台 2 分钟最多 4 次）"
            ScanTriggerOutcome.TIMEOUT -> "Android 缓存结果（等待扫描回调超时）"
        }

        return ScanReport(
            source = source,
            sourceLabel = sourceLabel,
            networks = networks,
            timestampMillis = System.currentTimeMillis(),
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitScanOrThrottle(manager: WifiManager): ScanTriggerOutcome {
        val completed = AtomicBoolean(false)
        val callbackRef = AtomicReference<WifiManager.ScanResultsCallback?>(null)

        val unregister = {
            val cb = callbackRef.getAndSet(null)
            if (cb != null) {
                manager.unregisterScanResultsCallback(cb)
            }
        }

        val outcome = withTimeoutOrNull(scanTimeoutMillis) {
            suspendCancellableCoroutine<ScanTriggerOutcome> { continuation ->
                val callback = object : WifiManager.ScanResultsCallback() {
                    override fun onScanResultsAvailable() {
                        if (completed.compareAndSet(false, true)) {
                            unregister()
                            continuation.resume(ScanTriggerOutcome.FRESH)
                        }
                    }
                }
                callbackRef.set(callback)
                continuation.invokeOnCancellation {
                    completed.set(true)
                    unregister()
                }
                manager.registerScanResultsCallback(appContext.mainExecutor, callback)

                @Suppress("DEPRECATION")
                val started = manager.startScan()
                if (!started && completed.compareAndSet(false, true)) {
                    unregister()
                    continuation.resume(ScanTriggerOutcome.THROTTLED)
                }
            }
        }

        if (outcome == null) {
            completed.set(true)
            unregister()
            return ScanTriggerOutcome.TIMEOUT
        }
        return outcome
    }

    companion object {
        private val PRIVACY_TOKENS = listOf("WEP", "WPA", "RSN", "SAE", "PSK", "EAP", "OWE", "TKIP", "CCMP", "GCMP")

        fun aggregateScanResults(results: List<ScanResult>): List<WifiNetwork> {
            val byBssid = linkedMapOf<String, WifiNetwork>()
            for (result in results) {
                val parsed = convertScanResult(result) ?: continue
                val previous = byBssid[parsed.bssid]
                byBssid[parsed.bssid] = if (previous == null) {
                    parsed
                } else {
                    FrameParser.mergeNetwork(previous, parsed)
                }
            }
            return FrameParser.sortNetworks(byBssid.values)
        }

        fun convertScanResult(result: ScanResult): WifiNetwork? {
            val bssid = result.BSSID?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            val accumulator = IeAccumulator.empty()

            for (ie in result.informationElements) {
                val buffer = ie.bytes.duplicate()
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                FrameParser.applyInformationElement(
                    element = RawInformationElement(id = ie.id, bytes = bytes),
                    accumulator = accumulator,
                )
            }

            if (accumulator.ssid.isEmpty()) {
                accumulator.ssid = extractFallbackSsid(result)
            }

            val caps = result.capabilities.orEmpty().uppercase(Locale.ROOT)
            val privacy = accumulator.akms.isNotEmpty() || PRIVACY_TOKENS.any { caps.contains(it) }
            val frequencyMhz = result.frequency.takeIf { it > 0 }

            return accumulator.toNetwork(
                bssid = bssid,
                frequencyMhz = frequencyMhz,
                rssiDbm = result.level,
                privacy = privacy,
            )
        }

        private fun extractFallbackSsid(result: ScanResult): String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.wifiSsid?.bytes?.let(FrameParser::decodeUtf8Lossy).orEmpty()
            } else {
                @Suppress("DEPRECATION")
                result.SSID.orEmpty()
            }
    }
}
