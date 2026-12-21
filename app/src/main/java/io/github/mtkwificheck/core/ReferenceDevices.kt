package io.github.mtkwificheck.core

data class KnownDevice(
    val vendor: String,
    val model: String,
    val firmware: String,
    val status: String,
    val source: String,
)

object ReferenceData {
    val KNOWN_DEVICES: List<KnownDevice> = listOf(
        KnownDevice("GL.iNet", "Flint 2 (GL-MT6000)", "4.11.4, driver 7.6.7.1", "已确认 (confirmed)", "SAEnguine 原文"),
        KnownDevice("TP-Link", "Archer AX80", "厂商固件", "已点名 (named)", "SAEnguine 原文"),
        KnownDevice("TP-Link", "Archer AX55 Pro v2", "厂商固件", "已点名 (named)", "SAEnguine 原文"),
        KnownDevice("Xiaomi", "BE5000", "厂商固件", "已点名 (named)", "SAEnguine 原文"),
        KnownDevice("ASUS", "MediaTek 方案机型", "厂商固件", "已点名 (named)", "SAEnguine 原文"),
        KnownDevice("Cudy", "MediaTek 方案机型", "厂商固件", "已点名 (named)", "SAEnguine 原文"),
        KnownDevice("TP-Link", "TD-W9970", "厂商固件", "不受影响 (Broadcom)", "芯片方案"),
        KnownDevice("通用", "运行 OpenWrt (mt76) 的路由器", "OpenWrt", "不受影响", "开源驱动"),
    )

    val MITIGATION_ITEMS: List<String> = listOf(
        "刷入开源驱动：若路由器受 OpenWrt 支持，切换至使用 mt76 驱动的固件可移除闭源 mt_wifi 代码。",
        "安装厂商更新：关注对应型号与硬件版本的官方固件更新说明（是否提及 Wi-Fi 驱动、SAE 或 SAEnguine）。",
        "收敛局域网暴露面：为路由器后台、NAS、摄像头与打印机设置独立密码，关闭远程管理，敏感流量使用 HTTPS/SSH/VPN。",
        "隔离关键设备：将办公主机或服务器置于有线网段或与无线客户端隔离的 VLAN。",
        "不可单独依赖以下措施：关闭 WPS、隐藏 SSID、MAC 地址过滤、仅开启 WPA3（原文报告 WPA3-only 仍存在绕过路径）。",
    )
}
