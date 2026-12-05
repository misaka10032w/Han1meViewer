package com.yenaly.han1meviewer.logic.network

import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.prefs.AppDataStore
import com.yenaly.han1meviewer.logic.prefs.AppSettingsStore
import okhttp3.internal.proxy.NullProxySelector
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import javax.inject.Inject

/**
 * 受 [EhViewer_CN_SXJ 中 EhProxySelector](https://github.com/xiaojieonly/Ehviewer_CN_SXJ/blob/BiLi_PC_Gamer/app/src/main/java/com/hippo/ehviewer/EhProxySelector.java)
 * 的启发，Han1meViewer 也将使用 [HProxySelector] 来实现代理功能。
 *
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2023/10/07 007 17:32
 */
// #issue-15: 添加系统代理功能
class HProxySelector @Inject constructor(private val settings: AppSettingsStore) : ProxySelector() {

    /** 供无法注入的 object（ServiceCreator 等）使用 */
    constructor() : this(AppDataStore.settings)

    companion object {
        const val TYPE_DIRECT = 0
        const val TYPE_SYSTEM = 1
        const val TYPE_HTTP = 2
        const val TYPE_SOCKS = 3

        /**
         * 平台默认的 ProxySelector。首个实例在 HanimeApplication 调用 setDefault 之前创建，
         * 那时拿到的才是平台默认；放在这里，之后创建的实例拿到的仍是它，而不是应用自己。
         */
        private val systemDefault: ProxySelector = getDefault() ?: NullProxySelector

        private val ipv4Regex =
            Regex("^(([01]?\\d\\d?|2[0-4]\\d|25[0-5])\\.){3}([01]?\\d\\d?|2[0-4]\\d|25[0-5])$")

        fun validateIp(ip: String): Boolean {
            return ipv4Regex.matches(ip)
        }

        fun validatePort(port: Int): Boolean {
            return port in 0..65535
        }

        // #issue-39: 代理沒有應用到 WebView 上，只能通過此種方式來全局代理。
        fun rebuildNetwork() {
            val properties = System.getProperties()
            when (Preferences.proxyType) {
                TYPE_HTTP, TYPE_SOCKS -> {
                    properties["proxySet"] = true.toString()
                    properties["proxyHost"] = Preferences.proxyIp
                    properties["proxyPort"] = Preferences.proxyPort.toString()
                }

                else -> {
                    properties["proxySet"] = false.toString()
                    properties["proxyHost"] = ""
                    properties["proxyPort"] = ""
                }
            }
        }
    }

    override fun select(uri: URI?): MutableList<Proxy> {
        val network = settings.snapshot.network
        return when (network.proxyType) {
            TYPE_HTTP, TYPE_SOCKS -> {
                val ip = network.proxyIp
                val port = network.proxyPort
                if (ip.isNotBlank() && port != -1) {
                    val type = if (network.proxyType == TYPE_HTTP) Proxy.Type.HTTP else Proxy.Type.SOCKS
                    mutableListOf(Proxy(type, InetSocketAddress(InetAddress.getByName(ip), port)))
                } else {
                    // 配置不完整时回落到系统代理
                    systemDefault.select(uri)
                }
            }

            TYPE_SYSTEM -> systemDefault.select(uri)

            else -> mutableListOf() // 直连：空列表表示不走代理
        }
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
        systemDefault.connectFailed(uri, sa, ioe)
    }
}