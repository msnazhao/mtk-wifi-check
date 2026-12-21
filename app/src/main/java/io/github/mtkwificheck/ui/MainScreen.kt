package io.github.mtkwificheck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mtkwificheck.core.PmfState
import io.github.mtkwificheck.core.ReferenceData
import io.github.mtkwificheck.core.ScanReport
import io.github.mtkwificheck.core.WifiChannelMap
import io.github.mtkwificheck.core.WifiNetwork
import io.github.mtkwificheck.scanner.ScanEnvironmentStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: ScanUiState,
    onPrimaryScanClick: () -> Unit,
    onImportPcapClick: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onShareJsonClick: () -> Unit,
    onShareTableClick: () -> Unit,
    onFilterChange: (NetworkFilter) -> Unit,
    onSelectNetwork: (WifiNetwork?) -> Unit,
    onToggleReferenceSheet: (Boolean) -> Unit,
    onDismissError: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("mtk-wifi-check") },
                actions = {
                    IconButton(onClick = { onToggleReferenceSheet(true) }) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "设备与处置参考",
                        )
                    }
                    if (state.report != null) {
                        IconButton(onClick = onShareJsonClick) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "分享 JSON 报告",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ControlPanelCard(
                    environment = state.environment,
                    isScanning = state.isScanning,
                    onPrimaryScanClick = onPrimaryScanClick,
                    onImportPcapClick = onImportPcapClick,
                    onOpenLocationSettings = onOpenLocationSettings,
                    onOpenWifiSettings = onOpenWifiSettings,
                )
            }

            if (state.errorMessage != null) {
                item {
                    ErrorBanner(
                        message = state.errorMessage,
                        onDismiss = onDismissError,
                    )
                }
            }

            val report = state.report
            if (report != null) {
                item {
                    SummaryCard(
                        report = report,
                        onShareTableClick = onShareTableClick,
                    )
                }

                item {
                    FilterRow(
                        activeFilter = state.filter,
                        report = report,
                        onFilterChange = onFilterChange,
                    )
                }

                val visible = state.visibleNetworks
                if (visible.isEmpty()) {
                    item {
                        EmptyResultCard(message = "当前筛选条件下无匹配网络")
                    }
                } else {
                    items(items = visible, key = { it.bssid }) { network ->
                        NetworkCard(
                            network = network,
                            onClick = { onSelectNetwork(network) },
                        )
                    }
                }
            } else if (!state.isScanning) {
                item {
                    EmptyResultCard(
                        message = "点击“一键扫描家庭网络”通过 Android 11+ (API 30+) InformationElement 读取周边 AP 标记；如需原始监听帧，可导入 classic .pcap 文件。",
                    )
                }
            }
        }
    }

    val selected = state.selectedNetwork
    if (selected != null) {
        NetworkDetailDialog(
            network = selected,
            onDismiss = { onSelectNetwork(null) },
        )
    }

    if (state.showReferenceSheet) {
        ReferenceBottomSheet(
            onDismiss = { onToggleReferenceSheet(false) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlPanelCard(
    environment: ScanEnvironmentStatus,
    isScanning: Boolean,
    onPrimaryScanClick: () -> Unit,
    onImportPcapClick: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "家庭网络被动检测（SAEnguine / mt_wifi）",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusChip(label = "定位权限", ok = environment.hasFineLocationPermission)
                if (environment.requiresNearbyWifiPermission) {
                    StatusChip(label = "附近 Wi-Fi 权限", ok = environment.hasNearbyWifiPermission)
                }
                StatusChip(
                    label = "系统定位",
                    ok = environment.isLocationEnabled,
                    onClick = if (!environment.isLocationEnabled) onOpenLocationSettings else null,
                )
                StatusChip(
                    label = "Wi-Fi",
                    ok = environment.isWifiEnabled,
                    onClick = if (!environment.isWifiEnabled) onOpenWifiSettings else null,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onPrimaryScanClick,
                    enabled = !isScanning,
                    modifier = Modifier.weight(1f),
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("扫描中...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(primaryActionLabel(environment))
                    }
                }

                OutlinedButton(
                    onClick = onImportPcapClick,
                    enabled = !isScanning,
                ) {
                    Text("导入 PCAP")
                }
            }
        }
    }
}

private fun primaryActionLabel(environment: ScanEnvironmentStatus): String = when {
    !environment.hasRequiredPermissions -> "授权并扫描"
    !environment.isWifiEnabled -> "开启 Wi-Fi"
    !environment.isLocationEnabled -> "开启定位"
    else -> "一键扫描家庭网络"
}

@Composable
private fun StatusChip(
    label: String,
    ok: Boolean,
    onClick: (() -> Unit)? = null,
) {
    AssistChip(
        onClick = { onClick?.invoke() },
        enabled = onClick != null || ok,
        label = { Text(label) },
        leadingIcon = {
            val icon = when {
                ok -> Icons.Default.CheckCircle
                onClick != null -> Icons.Default.Settings
                else -> Icons.Default.Warning
            }
            val tint = if (ok) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        },
    )
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "关闭错误提示",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun SummaryCard(
    report: ScanReport,
    onShareTableClick: () -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = report.sourceLabel,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onShareTableClick) {
                    Text("导出文本表")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricItem(label = "网络总数", value = report.totalCount.toString(), highlight = false)
                MetricItem(
                    label = "驱动标记",
                    value = report.candidateCount.toString(),
                    highlight = report.candidateCount > 0,
                )
                MetricItem(label = "开启 WPS", value = report.wpsCount.toString(), highlight = false)
                MetricItem(label = "PMF 关闭", value = report.pmfOffCount.toString(), highlight = false)
            }

            Text(
                text = "标记表示 AP 广播了 MediaTek/Ralink 厂商 IE，需结合设备型号与固件核对。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MetricItem(
    label: String,
    value: String,
    highlight: Boolean,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (highlight) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterRow(
    activeFilter: NetworkFilter,
    report: ScanReport,
    onFilterChange: (NetworkFilter) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (filter in NetworkFilter.entries) {
            val count = when (filter) {
                NetworkFilter.ALL -> report.totalCount
                NetworkFilter.CANDIDATE_ONLY -> report.candidateCount
                NetworkFilter.WPS_ENABLED -> report.wpsCount
            }
            FilterChip(
                selected = activeFilter == filter,
                onClick = { onFilterChange(filter) },
                label = { Text("${filter.label} ($count)") },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkCard(
    network: WifiNetwork,
    onClick: () -> Unit,
) {
    val containerColor = if (network.isCandidate) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.outlinedCardColors(containerColor = containerColor),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = network.displaySsid,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                ResultBadge(network = network)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = network.bssid,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val channelText = buildString {
                    append("CH ")
                    append(network.channel?.toString() ?: "?")
                    if (network.frequencyMhz != null) {
                        append(" · ")
                        append(WifiChannelMap.bandLabel(network.frequencyMhz))
                    }
                    if (network.rssiDbm != null) {
                        append(" · ")
                        append("${network.rssiDbm} dBm")
                    }
                }
                Text(
                    text = channelText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                InfoTag(text = "安全: ${network.securityLabel}")
                InfoTag(text = "PMF: ${network.pmf?.label ?: "-"}")
                if (network.wps) {
                    InfoTag(text = "WPS: yes")
                }
                if (network.driverVendor != null) {
                    InfoTag(text = "厂商 IE: ${network.driverVendor.label}")
                }
            }
        }
    }
}

@Composable
private fun ResultBadge(network: WifiNetwork) {
    val bg = if (network.isCandidate) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = if (network.isCandidate) {
        MaterialTheme.colorScheme.onError
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = bg,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            text = if (network.isCandidate) {
                "${network.driverVendor?.label} · candidate"
            } else {
                "no mark"
            },
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun InfoTag(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun EmptyResultCard(message: String) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun NetworkDetailDialog(
    network: WifiNetwork,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(network.displaySsid) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DetailRow("BSSID", network.bssid)
                DetailRow("信道", network.channel?.toString() ?: "未知")
                DetailRow("频点", network.frequencyMhz?.let { "$it MHz" } ?: "-")
                DetailRow("信号强度", network.rssiDbm?.let { "$it dBm" } ?: "-")
                DetailRow("安全模式", network.securityLabel)
                DetailRow("AKM 套件", network.akms.ifEmpty { listOf("-") }.joinToString(", "))
                DetailRow("PMF 状态", pmfDescription(network.pmf))
                DetailRow("WPS 广播", if (network.wps) "是" else "否")
                DetailRow("驱动标记", network.driverVendor?.label ?: "无")
                DetailRow("判定结果", network.resultLabel)
                DetailRow(
                    "已解析 IE ID",
                    network.observedElementIds.ifEmpty { emptyList() }
                        .joinToString(", ")
                        .ifEmpty { "-" },
                )
                if (network.isCandidate) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "检测到 ${network.driverVendor?.label} 厂商信息元素。请点击右上角信息图标核对已知设备清单与缓解措施。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        },
    )
}

private fun pmfDescription(pmf: PmfState?): String = when (pmf) {
    PmfState.REQUIRED -> "required（强制）"
    PmfState.OPTIONAL -> "optional（可选）"
    PmfState.OFF -> "off（关闭）"
    null -> "-"
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReferenceBottomSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "已知设备清单",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            for (device in ReferenceData.KNOWN_DEVICES) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${device.vendor} ${device.model}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "${device.firmware} · ${device.status} · ${device.source}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "缓解措施",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            for (item in ReferenceData.MITIGATION_ITEMS) {
                Text(
                    text = "• $item",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
