package io.github.mtkwificheck.core

import org.json.JSONArray
import org.json.JSONObject

object ReportFormatter {
    fun toJson(report: ScanReport): String {
        val array = JSONArray()
        for (net in report.networks) {
            val obj = JSONObject()
                .put("bssid", net.bssid)
                .put("ssid", net.ssid)
                .put("channel", net.channel ?: JSONObject.NULL)
                .put("frequency_mhz", net.frequencyMhz ?: JSONObject.NULL)
                .put("rssi_dbm", net.rssiDbm ?: JSONObject.NULL)
                .put("akms", JSONArray(net.akms))
                .put("pmf", net.pmf?.label ?: "")
                .put("privacy", net.privacy)
                .put("wps", net.wps)
                .put("mtk", net.driverVendor?.label ?: "")
                .put("security", net.securityLabel)
                .put("result", net.resultLabel)
            array.put(obj)
        }
        return array.toString(2)
    }

    fun toTextTable(report: ScanReport): String {
        val header = listOf("SSID", "BSSID", "CH", "SECURITY", "PMF", "WPS", "DRIVER MARK", "RESULT")
        val rows = mutableListOf(header)
        for (net in report.networks) {
            rows.add(
                listOf(
                    net.displaySsid,
                    net.bssid,
                    net.channel?.toString() ?: "?",
                    net.securityLabel,
                    net.pmf?.label ?: "-",
                    if (net.wps) "yes" else "-",
                    net.driverVendor?.label ?: "-",
                    net.resultLabel,
                ),
            )
        }

        val widths = header.indices.map { col -> rows.maxOf { it[col].length } }
        val builder = StringBuilder()
        for (row in rows) {
            val line = row.mapIndexed { col, cell -> cell.padEnd(widths[col]) }
                .joinToString("  ")
                .trimEnd()
            builder.appendLine(line)
        }
        builder.appendLine()
        builder.appendLine(
            "共 ${report.totalCount} 个网络，其中 ${report.candidateCount} 个包含 MediaTek/Ralink 驱动标记。",
        )
        builder.appendLine("存在标记仅表示检测到该厂商驱动特征，需结合型号与固件核对。")
        return builder.toString()
    }
}
