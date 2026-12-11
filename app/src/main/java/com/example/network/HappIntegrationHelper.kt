package com.example.network

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

enum class HappProtocol(val label: String) {
    VLESS("VLESS"),
    VMESS("VMess"),
    TROJAN("Trojan"),
    SHADOWSOCKS("ShadowSocks"),
    SOCKS("Socks"),
    HYSTERIA("Hysteria"),
    WIREGUARD("WireGuard"),
    CUSTOM("Custom")
}

data class HappManualConfig(
    val protocol: HappProtocol = HappProtocol.VLESS,
    val name: String = "IPFounder-Happ",
    val serverAddress: String = "104.16.132.229",
    val port: String = "443",
    val uuidOrPassword: String = UUID.randomUUID().toString(),
    val flow: String = "",
    val encryption: String = "none",
    val network: String = "ws",
    val headerType: String = "none",
    val host: String = "",
    val path: String = "/vr1024?ed=2560",
    val wsHeadersJson: String = """{"Host":""}""",
    val finalMaskJson: String = "",
    val tlsMode: String = "tls",
    val sni: String = "",
    val fingerprint: String = "firefox",
    val alpn: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val allowInsecure: Boolean = false,
    val fragmentSpec: String = ""
)

data class HappAppInfo(
    val packageName: String,
    val appLabel: String,
    val versionName: String
)

object HappIntegrationHelper {

    private val KNOWN_HAPP_PACKAGES = listOf(
        "com.happproxy",
        "su.happ.proxyutility"
    )

    private val KNOWN_V2RAY_PACKAGES = listOf(
        "com.v2ray.ang",
        "org.v2ray.ng"
    )

    fun findInstalledHappApp(context: Context): HappAppInfo? {
        return findInstalledClientApp(context, KNOWN_HAPP_PACKAGES, "happ://add/", "Happ")
    }

    fun findInstalledV2rayApp(context: Context): HappAppInfo? {
        return findInstalledClientApp(context, KNOWN_V2RAY_PACKAGES, "v2rayng://install-config", "v2rayNG")
    }

    private fun findInstalledClientApp(
        context: Context,
        knownPackages: List<String>,
        schemeProbeUri: String,
        fallbackLabel: String
    ): HappAppInfo? {
        val pm = context.packageManager

        for (pkg in knownPackages) {
            val info = getPackageInfoSafe(pm, pkg)
            if (info != null) {
                val label = info.applicationInfo?.loadLabel(pm)?.toString() ?: fallbackLabel
                val ver = info.versionName ?: ""
                return HappAppInfo(packageName = pkg, appLabel = label, versionName = ver)
            }
        }

        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(schemeProbeUri))
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(probeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        val pkgName = resolved?.activityInfo?.packageName
        if (!pkgName.isNullOrBlank() && pkgName != "android") {
            val label = resolved.loadLabel(pm)?.toString() ?: fallbackLabel
            return HappAppInfo(packageName = pkgName, appLabel = label, versionName = "")
        }

        return null
    }

    private fun getPackageInfoSafe(pm: PackageManager, packageName: String) = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
    } catch (_: Exception) {
        null
    }

    fun saveToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun copyAndOpenHapp(
        context: Context,
        clipboardText: String,
        deepLinkUri: String? = null
    ): Boolean {
        return copyAndOpenClient(
            context = context,
            clipboardText = clipboardText,
            deepLinkUri = deepLinkUri,
            installed = findInstalledHappApp(context),
            clipLabel = "Happ Config"
        )
    }

    fun copyAndOpenV2ray(
        context: Context,
        clipboardText: String,
        deepLinkUri: String? = null
    ): Boolean {
        return copyAndOpenClient(
            context = context,
            clipboardText = clipboardText,
            deepLinkUri = deepLinkUri,
            installed = findInstalledV2rayApp(context),
            clipLabel = "v2rayNG Config"
        )
    }

    private fun copyAndOpenClient(
        context: Context,
        clipboardText: String,
        deepLinkUri: String?,
        installed: HappAppInfo?,
        clipLabel: String
    ): Boolean {
        saveToClipboard(context, clipLabel, clipboardText)

        if (!deepLinkUri.isNullOrBlank()) {
            try {
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLinkUri)).apply {
                    if (installed != null) setPackage(installed.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (viewIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(viewIntent)
                    return true
                }
            } catch (_: Exception) {
            }
        }

        if (installed != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(installed.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(launchIntent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }
        return false
    }

    /**
     * Generates an official Happ routing JSON profile compatible with happ://routing/onadd/{base64}.
     * Safe mode (useExternalIranGeo = false) avoids geosite:ir / geoip:ir so Xray never fails
     * with "geosite.dat missing IR" when Happ uses its built-in minimal geosite.dat.
     */
    fun buildHappRoutingJson(
        profileName: String = "IPFounder Clean Route",
        bypassIran: Boolean = true,
        blockAds: Boolean = true,
        fakeDns: Boolean = false,
        remoteDohUrl: String = "https://1.1.1.1/dns-query",
        useExternalIranGeo: Boolean = false
    ): String {
        val root = JSONObject()
        root.put("Name", profileName)
        root.put("GlobalProxy", if (bypassIran) "false" else "true")
        root.put("RemoteDNSType", "DoH")
        root.put("RemoteDNSDomain", remoteDohUrl)
        root.put("RemoteDNSIP", "1.1.1.1")
        root.put("DomesticDNSType", "DoH")
        root.put("DomesticDNSDomain", "https://77.88.8.8/dns-query")
        root.put("DomesticDNSIP", "77.88.8.8")
        root.put(
            "Geoipurl",
            if (useExternalIranGeo) "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geoip.dat" else ""
        )
        root.put(
            "Geositeurl",
            if (useExternalIranGeo) "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geosite.dat" else ""
        )
        root.put("LastUpdated", (System.currentTimeMillis() / 1000L).toString())
        root.put("DnsHosts", JSONObject())
        root.put("RouteOrder", "block-proxy-direct")

        val directSites = JSONArray()
        val directIp = JSONArray().apply { put("geoip:private") }
        if (bypassIran) {
            if (useExternalIranGeo) {
                directSites.put("geosite:ir")
                directIp.put("geoip:ir")
            }
            directSites.put("domain:ir")
            directSites.put("regexp:^.+\\.ir$")
        }
        root.put("DirectSites", directSites)
        root.put("DirectIp", directIp)

        val proxySites = JSONArray().apply {
            if (useExternalIranGeo) {
                put("geosite:google")
                put("geosite:youtube")
                put("geosite:telegram")
            } else {
                put("domain:google.com")
                put("domain:youtube.com")
                put("domain:telegram.org")
            }
            put("domain:github.com")
        }
        root.put("ProxySites", proxySites)
        root.put("ProxyIp", JSONArray())

        val blockSites = JSONArray()
        if (blockAds) {
            if (useExternalIranGeo) {
                blockSites.put("geosite:category-ads-all")
            } else {
                blockSites.put("domain:doubleclick.net")
                blockSites.put("domain:googlesyndication.com")
            }
        }
        root.put("BlockSites", blockSites)
        root.put("BlockIp", JSONArray())
        root.put("DomainStrategy", "IPIfNonMatch")
        root.put("FakeDNS", if (fakeDns) "true" else "false")

        return root.toString(2)
    }

    fun buildHappRoutingOnAddLink(routingJson: String): String {
        val minified = try {
            JSONObject(routingJson).toString()
        } catch (_: Exception) {
            routingJson
        }
        val b64 = Base64.encodeToString(minified.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "happ://routing/onadd/$b64"
    }

    /**
     * Converts a VLESS/Trojan/VMess URI (patched with Clean IP & Fragment) into an Xray/Happ core JSON config.
     */
    fun buildXrayHappJson(
        uri: String,
        fragmentSpec: String = "10-50,10-30,tlshello"
    ): String {
        val parsed = ProxyConfigParser.parseSingleUri(uri)
        val root = JSONObject()

        val log = JSONObject().put("loglevel", "warning")
        root.put("log", log)

        // Local SOCKS + HTTP inbounds with traffic sniffing (required by v2rayNG / Happ / Xray-core routing)
        val sniffingObj = JSONObject()
            .put("enabled", true)
            .put("destOverride", JSONArray().put("http").put("tls").put("quic").put("fakedns"))
            .put("routeOnly", true)
        val inbounds = JSONArray().apply {
            put(
                JSONObject()
                    .put("tag", "socks")
                    .put("port", 10808)
                    .put("listen", "127.0.0.1")
                    .put("protocol", "socks")
                    .put("settings", JSONObject().put("auth", "noauth").put("udp", true))
                    .put("sniffing", sniffingObj)
            )
            put(
                JSONObject()
                    .put("tag", "http")
                    .put("port", 10809)
                    .put("listen", "127.0.0.1")
                    .put("protocol", "http")
                    .put("sniffing", JSONObject(sniffingObj.toString()))
            )
        }
        root.put("inbounds", inbounds)

        val outbounds = JSONArray()
        val proxyOutbound = buildProxyOutboundJson(uri, parsed, hasFragment = fragmentSpec.isNotBlank())
        outbounds.put(proxyOutbound)

        if (fragmentSpec.isNotBlank()) {
            val parts = fragmentSpec.split(",")
            val length = parts.getOrNull(0)?.trim().orEmpty().ifEmpty { "10-20" }
            val interval = parts.getOrNull(1)?.trim().orEmpty().ifEmpty { "10-20" }
            val packets = parts.getOrNull(2)?.trim().orEmpty().ifEmpty { "tlshello" }
            outbounds.put(
                JSONObject()
                    .put("tag", "fragment")
                    .put("protocol", "freedom")
                    .put(
                        "settings",
                        JSONObject()
                            .put("domainStrategy", "AsIs")
                            .put(
                                "fragment",
                                JSONObject()
                                    .put("packets", packets)
                                    .put("length", length)
                                    .put("interval", interval)
                            )
                    )
            )
        }

        outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        outbounds.put(JSONObject().put("tag", "block").put("protocol", "blackhole"))
        root.put("outbounds", outbounds)

        return root.toString(2)
    }

    private fun buildProxyOutboundJson(
        uri: String,
        parsed: ParsedProxyNode?,
        hasFragment: Boolean
    ): JSONObject {
        val outbound = JSONObject()
        outbound.put("tag", "proxy")

        if (parsed == null) {
            return outbound.put("protocol", "freedom")
        }

        val scheme = uri.substringBefore("://").lowercase()
        val query = uri.substringAfter("?", "").substringBefore("#")
        val qMap = query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = pair.substring(0, idx).lowercase()
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                k to v
            } else null
        }.toMap()

        when (scheme) {
            "vless" -> {
                val uuid = uri.substringAfter("://").substringBefore("@").trim()
                    .ifBlank { "00000000-0000-4000-8000-000000000000" }
                outbound.put("protocol", "vless")
                val user = JSONObject()
                    .put("id", uuid)
                    .put("encryption", qMap["encryption"] ?: "none")
                qMap["flow"]?.takeIf { it.isNotBlank() }?.let { user.put("flow", it) }

                val vnext = JSONObject()
                    .put("address", parsed.host)
                    .put("port", parsed.port)
                    .put("users", JSONArray().put(user))
                outbound.put("settings", JSONObject().put("vnext", JSONArray().put(vnext)))
            }
            "trojan" -> {
                val password = uri.substringAfter("://").substringBefore("@")
                outbound.put("protocol", "trojan")
                val server = JSONObject()
                    .put("address", parsed.host)
                    .put("port", parsed.port)
                    .put("password", password)
                outbound.put("settings", JSONObject().put("servers", JSONArray().put(server)))
            }
            "vmess" -> {
                val b64 = uri.substringAfter("://").trim()
                val decoded = runCatching {
                    String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                }.getOrNull()
                val obj = runCatching { JSONObject(decoded ?: "{}") }.getOrDefault(JSONObject())
                outbound.put("protocol", "vmess")
                val user = JSONObject()
                    .put("id", obj.optString("id").ifBlank { "00000000-0000-4000-8000-000000000000" })
                    .put("alterId", obj.optInt("aid", 0))
                    .put("security", obj.optString("scy", "auto"))
                val vnext = JSONObject()
                    .put("address", parsed.host)
                    .put("port", parsed.port)
                    .put("users", JSONArray().put(user))
                outbound.put("settings", JSONObject().put("vnext", JSONArray().put(vnext)))
            }
            "ss" -> {
                outbound.put("protocol", "shadowsocks")
                val authPart = uri.substringAfter("://").substringBefore("#").substringBefore("?").substringBeforeLast("@", "")
                val decodedAuth = runCatching {
                    if (authPart.contains(":")) authPart else String(Base64.decode(authPart, Base64.URL_SAFE or Base64.NO_PADDING), Charsets.UTF_8)
                }.getOrDefault(authPart)
                val method = decodedAuth.substringBefore(":", "aes-256-gcm").ifBlank { "aes-256-gcm" }
                val password = decodedAuth.substringAfter(":", "")
                val server = JSONObject()
                    .put("address", parsed.host)
                    .put("port", parsed.port)
                    .put("method", method)
                    .put("password", password)
                outbound.put("settings", JSONObject().put("servers", JSONArray().put(server)))
            }
            "socks" -> {
                outbound.put("protocol", "socks")
                val server = JSONObject()
                    .put("address", parsed.host)
                    .put("port", parsed.port)
                outbound.put("settings", JSONObject().put("servers", JSONArray().put(server)))
            }
            else -> {
                outbound.put("protocol", parsed.protocol.lowercase())
                outbound.put(
                    "settings",
                    JSONObject().put("address", parsed.host).put("port", parsed.port)
                )
            }
        }

        // Stream Settings (TLS / Reality / WS / XHTTP / HTTPUpgrade / gRPC + Sockopt Fragment)
        val networkType = qMap["type"]?.lowercase() ?: "tcp"
        val security = qMap["security"]?.lowercase() ?: if (parsed.transport.contains("TLS", ignoreCase = true)) "tls" else "none"
        val stream = JSONObject()
            .put("network", networkType)
            .put("security", security)

        val resolvedSni = qMap["sni"]?.takeIf { it.isNotBlank() }
            ?: qMap["host"]?.takeIf { it.isNotBlank() }
            ?: parsed.sni.takeIf { it.isNotBlank() && CidrUtils.ipToLong(it) == null }
            ?: ""

        if (security == "tls") {
            val tlsSettings = JSONObject()
                .put("allowInsecure", qMap["allowinsecure"] == "1" || qMap["insecure"] == "1")
                .put("fingerprint", qMap["fp"]?.ifBlank { "firefox" } ?: "firefox")
            if (resolvedSni.isNotBlank()) {
                tlsSettings.put("serverName", resolvedSni)
            }
            qMap["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
                tlsSettings.put("alpn", JSONArray(alpn.split(",")))
            }
            stream.put("tlsSettings", tlsSettings)
        } else if (security == "reality") {
            val realitySettings = JSONObject()
                .put("serverName", resolvedSni.ifBlank { parsed.sni })
                .put("fingerprint", qMap["fp"]?.ifBlank { "firefox" } ?: "firefox")
                .put("publicKey", qMap["pbk"] ?: "")
                .put("shortId", qMap["sid"] ?: "")
                .put("spiderX", qMap["spx"] ?: "/")
            stream.put("realitySettings", realitySettings)
        }

        when (networkType) {
            "ws" -> {
                val explicitHost = qMap["host"]?.trim().orEmpty()
                val wsHeaders = qMap["headers"]?.let { rawHeaders ->
                    runCatching { JSONObject(rawHeaders) }.getOrNull()
                } ?: JSONObject().put("Host", explicitHost.ifBlank { resolvedSni })
                if (explicitHost.isNotBlank() && wsHeaders.optString("Host").isBlank()) {
                    wsHeaders.put("Host", explicitHost)
                }
                val wsSettings = JSONObject()
                    .put("path", qMap["path"] ?: "/")
                    .put("headers", wsHeaders)
                stream.put("wsSettings", wsSettings)
            }
            "grpc" -> {
                val svcName = qMap["servicename"] ?: qMap["path"]?.trimStart('/') ?: ""
                val grpcObj = JSONObject().put("serviceName", svcName)
                if (qMap["mode"]?.equals("multi", ignoreCase = true) == true) {
                    grpcObj.put("multiMode", true)
                }
                stream.put("grpcSettings", grpcObj)
            }
            "xhttp" -> {
                stream.put(
                    "xhttpSettings",
                    JSONObject()
                        .put("path", qMap["path"]?.ifBlank { "/" } ?: "/")
                        .put("host", qMap["host"]?.ifBlank { resolvedSni } ?: resolvedSni)
                        .put("mode", qMap["mode"]?.ifBlank { "auto" } ?: "auto")
                )
            }
            "httpupgrade" -> {
                stream.put(
                    "httpupgradeSettings",
                    JSONObject()
                        .put("path", qMap["path"]?.ifBlank { "/" } ?: "/")
                        .put("host", qMap["host"]?.ifBlank { resolvedSni } ?: resolvedSni)
                )
            }
        }

        if (hasFragment && scheme in listOf("vless", "trojan", "vmess")) {
            stream.put(
                "sockopt",
                JSONObject()
                    .put("dialerProxy", "fragment")
                    .put("tcpNoDelay", true)
                    .put("domainStrategy", "UseIP")
            )
        }

        outbound.put("streamSettings", stream)
        return outbound
    }

    fun isValidFinalMaskJson(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        return try {
            JSONObject(trimmed)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun parseToManualConfig(uri: String): HappManualConfig {
        val trimmed = uri.trim()
        val parsed = ProxyConfigParser.parseSingleUri(trimmed) ?: return HappManualConfig()
        val scheme = trimmed.substringBefore("://").lowercase()
        val protocol = when (scheme) {
            "vless" -> HappProtocol.VLESS
            "vmess" -> HappProtocol.VMESS
            "trojan" -> HappProtocol.TROJAN
            "ss" -> HappProtocol.SHADOWSOCKS
            "socks" -> HappProtocol.SOCKS
            "hysteria2", "hy2" -> HappProtocol.HYSTERIA
            "wireguard", "wg" -> HappProtocol.WIREGUARD
            else -> HappProtocol.VLESS
        }

        if (protocol == HappProtocol.VMESS) {
            val b64 = trimmed.substringAfter("://").trim()
            val obj = runCatching {
                val json = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
                JSONObject(json)
            }.getOrDefault(JSONObject())
            return HappManualConfig(
                protocol = HappProtocol.VMESS,
                name = obj.optString("ps", parsed.remark),
                serverAddress = obj.optString("add", parsed.host),
                port = obj.optString("port", parsed.port.toString()),
                uuidOrPassword = obj.optString("id", UUID.randomUUID().toString()),
                encryption = obj.optString("scy", "auto"),
                network = obj.optString("net", "tcp").lowercase(),
                headerType = obj.optString("type", "none").lowercase().ifBlank { "none" },
                host = obj.optString("host", ""),
                path = obj.optString("path", "/"),
                tlsMode = obj.optString("tls", "none").lowercase().ifBlank { "none" },
                sni = obj.optString("sni", parsed.sni),
                fingerprint = obj.optString("fp", "chrome"),
                alpn = obj.optString("alpn", "h2,http/1.1")
            )
        }

        val rest = trimmed.substringAfter("://")
        val mainPart = rest.substringBefore('#')
        val query = mainPart.substringAfter("?", "")
        val qMap = query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = pair.substring(0, idx).lowercase()
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                k to v
            } else null
        }.toMap()
        val auth = mainPart.substringBefore("?").substringBeforeLast("@", "")

        val rawHeadersJson = qMap["headers"]?.trim().orEmpty()
        val headerHost = runCatching {
            if (rawHeadersJson.isNotBlank()) JSONObject(rawHeadersJson).optString("Host", "") else ""
        }.getOrDefault("")

        return HappManualConfig(
            protocol = protocol,
            name = parsed.remark,
            serverAddress = parsed.host,
            port = parsed.port.toString(),
            uuidOrPassword = auth.ifBlank { UUID.randomUUID().toString() },
            flow = qMap["flow"].orEmpty(),
            encryption = qMap["encryption"] ?: if (protocol == HappProtocol.VLESS) "none" else "",
            network = qMap["type"]?.lowercase()?.ifBlank { "ws" } ?: "tcp",
            headerType = qMap["headertype"]?.lowercase()?.ifBlank { "none" } ?: "none",
            host = qMap["host"]?.takeIf { it.isNotBlank() } ?: headerHost,
            path = qMap["path"] ?: qMap["servicename"] ?: "/",
            wsHeadersJson = rawHeadersJson,
            finalMaskJson = qMap["finalmask"].orEmpty(),
            tlsMode = qMap["security"]?.lowercase()?.ifBlank { "none" }
                ?: if (protocol == HappProtocol.HYSTERIA) "tls" else "none",
            sni = qMap["sni"] ?: parsed.sni,
            fingerprint = qMap["fp"]?.ifBlank { "firefox" } ?: "firefox",
            alpn = qMap["alpn"].orEmpty(),
            publicKey = qMap["pbk"].orEmpty(),
            shortId = qMap["sid"].orEmpty(),
            allowInsecure = qMap["insecure"] == "1" || qMap["allowinsecure"] == "1",
            fragmentSpec = qMap["fragment"].orEmpty()
        )
    }

    fun buildUriFromManualConfig(config: HappManualConfig): String {
        val host = config.serverAddress.trim().ifBlank { "104.16.132.229" }
        val port = config.port.trim().toIntOrNull()?.coerceIn(1, 65535) ?: 443
        val remarkEncoded = URLEncoder.encode(config.name.trim().ifBlank { "IPFounder-Happ" }, "UTF-8")
            .replace("+", "%20")

        if (config.protocol == HappProtocol.CUSTOM) {
            return buildXrayJsonFromManualConfig(config)
        }

        if (config.protocol == HappProtocol.VMESS) {
            val vmessObj = JSONObject().apply {
                put("v", "2")
                put("ps", config.name.trim().ifBlank { "IPFounder-VMess" })
                put("add", host)
                put("port", port.toString())
                put("id", config.uuidOrPassword.trim())
                put("aid", "0")
                put("scy", config.encryption.ifBlank { "auto" })
                put("net", config.network.ifBlank { "tcp" })
                put("type", config.headerType.ifBlank { "none" })
                if (config.host.isNotBlank()) put("host", config.host.trim())
                if (config.path.isNotBlank()) put("path", config.path.trim())
                put("tls", if (config.tlsMode == "tls") "tls" else "")
                if (config.sni.isNotBlank()) put("sni", config.sni.trim())
                if (config.fingerprint.isNotBlank()) put("fp", config.fingerprint.trim())
                if (config.alpn.isNotBlank()) put("alpn", config.alpn.trim())
            }
            val b64 = Base64.encodeToString(vmessObj.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            return "vmess://$b64"
        }

        val scheme = when (config.protocol) {
            HappProtocol.VLESS -> "vless"
            HappProtocol.TROJAN -> "trojan"
            HappProtocol.SHADOWSOCKS -> "ss"
            HappProtocol.SOCKS -> "socks"
            HappProtocol.HYSTERIA -> "hysteria2"
            HappProtocol.WIREGUARD -> "wireguard"
            else -> "vless"
        }

        val userPart = if (config.protocol == HappProtocol.SHADOWSOCKS) {
            val method = config.encryption.ifBlank { "aes-256-gcm" }
            val creds = "$method:${config.uuidOrPassword.trim()}"
            Base64.encodeToString(creds.toByteArray(Charsets.UTF_8), Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
        } else {
            config.uuidOrPassword.trim().ifBlank { UUID.randomUUID().toString() }
        }

        val params = mutableListOf<String>()
        fun addParam(key: String, value: String) {
            if (value.isNotBlank()) {
                val enc = URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")
                params.add("$key=$enc")
            }
        }

        if (config.protocol == HappProtocol.VLESS) {
            addParam("encryption", config.encryption.ifBlank { "none" })
            if (config.flow.isNotBlank()) addParam("flow", config.flow)
        }

        if (config.protocol == HappProtocol.VLESS || config.protocol == HappProtocol.TROJAN) {
            addParam("security", config.tlsMode.ifBlank { "none" })
            if (config.tlsMode == "tls" || config.tlsMode == "reality") {
                addParam("sni", config.sni.ifBlank { config.host })
                addParam("fp", config.fingerprint.ifBlank { "firefox" })
            }
            addParam("type", config.network.ifBlank { "ws" })
            if (config.headerType.isNotBlank() && config.headerType != "none") {
                addParam("headerType", config.headerType)
            }
            if (config.host.isNotBlank()) addParam("host", config.host)
            if (config.network == "grpc") {
                addParam("serviceName", config.path.trimStart('/'))
            } else if (config.network in listOf("ws", "xhttp", "httpupgrade") || config.headerType == "http") {
                addParam("path", config.path.ifBlank { "/vr1024?ed=2560" })
            }
            if (config.network == "ws" && config.wsHeadersJson.isNotBlank() && isValidFinalMaskJson(config.wsHeadersJson)) {
                val formattedHeaders = JSONObject(config.wsHeadersJson.trim()).toString(2)
                addParam("headers", formattedHeaders)
            }
            if (config.tlsMode == "tls") {
                if (config.alpn.isNotBlank()) addParam("alpn", config.alpn)
                if (config.allowInsecure) params.add("allowInsecure=1")
            } else if (config.tlsMode == "reality") {
                addParam("pbk", config.publicKey)
                addParam("sid", config.shortId)
            }
            if (config.fragmentSpec.isNotBlank()) {
                params.add("fragment=${config.fragmentSpec.trim()}")
            }
            if (config.finalMaskJson.isNotBlank() && isValidFinalMaskJson(config.finalMaskJson)) {
                val minified = JSONObject(config.finalMaskJson.trim()).toString()
                addParam("finalmask", minified)
            }
        } else if (config.protocol == HappProtocol.HYSTERIA) {
            addParam("sni", config.sni.ifBlank { host })
            if (config.allowInsecure) params.add("insecure=1")
            if (config.alpn.isNotBlank()) addParam("alpn", config.alpn)
        }

        val queryStr = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        return "$scheme://$userPart@$host:$port$queryStr#$remarkEncoded"
    }

    fun buildXrayJsonFromManualConfig(
        config: HappManualConfig,
        enableMux: Boolean = false,
        muxConcurrency: Int = 8,
        bypassIran: Boolean = true,
        useExternalIranGeo: Boolean = false
    ): String {
        val dummyUri = if (config.protocol == HappProtocol.CUSTOM) {
            buildUriFromManualConfig(config.copy(protocol = HappProtocol.VLESS))
        } else {
            buildUriFromManualConfig(config)
        }
        val baseJsonStr = buildXrayHappJson(dummyUri, config.fragmentSpec)
        return try {
            val root = JSONObject(baseJsonStr)
            val outbounds = root.getJSONArray("outbounds")
            val proxy = outbounds.getJSONObject(0)
            val stream = proxy.optJSONObject("streamSettings") ?: JSONObject()

            if (config.headerType.isNotBlank() && config.headerType != "none" && config.network == "tcp") {
                val header = JSONObject().put("type", config.headerType)
                if (config.headerType == "http" && config.host.isNotBlank()) {
                    header.put(
                        "request",
                        JSONObject().put(
                            "headers",
                            JSONObject().put("Host", JSONArray().put(config.host))
                        )
                    )
                }
                stream.put("tcpSettings", JSONObject().put("header", header))
            }

            if (config.network == "xhttp") {
                stream.put(
                    "xhttpSettings",
                    JSONObject()
                        .put("path", config.path.ifBlank { "/" })
                        .put("host", config.host.ifBlank { config.sni })
                        .put("mode", "auto")
                )
            } else if (config.network == "httpupgrade") {
                stream.put(
                    "httpupgradeSettings",
                    JSONObject()
                        .put("path", config.path.ifBlank { "/" })
                        .put("host", config.host.ifBlank { config.sni })
                )
            }

            if (config.finalMaskJson.isNotBlank() && isValidFinalMaskJson(config.finalMaskJson)) {
                stream.put("finalmask", JSONObject(config.finalMaskJson.trim()))
            }

            if (config.allowInsecure && stream.has("tlsSettings")) {
                stream.getJSONObject("tlsSettings").put("allowInsecure", true)
            }

            if (enableMux && config.protocol != HappProtocol.HYSTERIA && config.protocol != HappProtocol.WIREGUARD) {
                proxy.put(
                    "mux",
                    JSONObject()
                        .put("enabled", true)
                        .put("concurrency", muxConcurrency.coerceIn(1, 32))
                )
            }

            proxy.put("streamSettings", stream)

            // Safe Xray DNS & routing compatible with both v2rayNG and Happ without missing geosite.dat IR errors
            root.put(
                "dns",
                JSONObject().put(
                    "servers",
                    JSONArray()
                        .put("https://1.1.1.1/dns-query")
                        .put("8.8.8.8")
                        .put("localhost")
                )
            )
            val rules = JSONArray().apply {
                put(
                    JSONObject()
                        .put("type", "field")
                        .put("ip", JSONArray().put("geoip:private"))
                        .put("outboundTag", "direct")
                )
                if (bypassIran) {
                    val irDomains = JSONArray().put("domain:ir").put("regexp:^.+\\.ir$")
                    if (useExternalIranGeo) irDomains.put("geosite:ir")
                    put(
                        JSONObject()
                            .put("type", "field")
                            .put("domain", irDomains)
                            .put("outboundTag", "direct")
                    )
                    if (useExternalIranGeo) {
                        put(
                            JSONObject()
                                .put("type", "field")
                                .put("ip", JSONArray().put("geoip:ir"))
                                .put("outboundTag", "direct")
                        )
                    }
                }
                put(
                    JSONObject()
                        .put("type", "field")
                        .put("network", "tcp,udp")
                        .put("outboundTag", "proxy")
                )
            }
            val routingStrategy = if (config.fragmentSpec.isNotBlank()) "AsIs" else "IPIfNonMatch"
            root.put(
                "routing",
                JSONObject()
                    .put("domainStrategy", routingStrategy)
                    .put("rules", rules)
            )

            root.toString(2)
        } catch (_: Exception) {
            baseJsonStr
        }
    }

    /**
     * Builds a F0rc3Run-panel compatible JSON configuration file including panel metadata,
     * clean edge IP pin, TLS fragment spec, Mux, and full Xray outbounds/routing.
     */
    fun buildF0rc3RunJson(
        config: HappManualConfig,
        enableMux: Boolean = false,
        muxConcurrency: Int = 8,
        bypassIran: Boolean = true,
        useExternalIranGeo: Boolean = false
    ): String {
        val xrayRoot = JSONObject(
            buildXrayJsonFromManualConfig(
                config = config,
                enableMux = enableMux,
                muxConcurrency = muxConcurrency,
                bypassIran = bypassIran,
                useExternalIranGeo = useExternalIranGeo
            )
        )
        val f0rc3RunMeta = JSONObject()
            .put("remarks", config.name.ifBlank { "F0rc3Run-Clean" })
            .put("protocol", config.protocol.label.lowercase())
            .put("cleanIp", config.serverAddress.trim())
            .put("port", config.port.toIntOrNull() ?: 443)
            .put("sni", config.sni.ifBlank { config.host })
            .put("network", config.network)
            .put("security", config.tlsMode)
            .put("fragment", config.fragmentSpec)
            .put("uri", buildUriFromManualConfig(config))
        xrayRoot.put("remarks", config.name.ifBlank { "F0rc3Run-Clean" })
        xrayRoot.put("f0rc3run", f0rc3RunMeta)
        return xrayRoot.toString(2)
    }

    data class TunnelValidationResult(
        val isReady: Boolean,
        val warningKeys: List<String>
    )

    fun validateTunnelReadiness(config: HappManualConfig, isPlaceholderUuid: Boolean): TunnelValidationResult {
        val warnings = mutableListOf<String>()
        if (isPlaceholderUuid || config.uuidOrPassword.isBlank()) {
            warnings.add("UUID")
        }
        if ((config.tlsMode == "tls" || config.tlsMode == "reality") &&
            config.sni.isBlank() && config.host.isBlank()
        ) {
            warnings.add("SNI")
        }
        if (config.tlsMode == "reality" && config.publicKey.isBlank()) {
            warnings.add("PBK")
        }
        if (config.finalMaskJson.isNotBlank() && !isValidFinalMaskJson(config.finalMaskJson)) {
            warnings.add("FINALMASK")
        }
        val portNum = config.port.trim().toIntOrNull()
        if (portNum != null) {
            if (portNum in NetworkProbeEngine.CDN_HTTP_PORTS && (config.tlsMode == "tls" || config.tlsMode == "reality")) {
                warnings.add("PORT_NEEDS_NONTLS")
            } else if (portNum in NetworkProbeEngine.CDN_TLS_PORTS && config.tlsMode == "none" && config.protocol in listOf(HappProtocol.VLESS, HappProtocol.VMESS, HappProtocol.TROJAN)) {
                warnings.add("PORT_NEEDS_TLS")
            }
        }
        return TunnelValidationResult(
            isReady = warnings.isEmpty(),
            warningKeys = warnings
        )
    }

    fun buildManualGuideText(config: HappManualConfig, isPersian: Boolean): String {
        val noneText = if (isPersian) "انتخاب نشده" else "None"
        return if (isPersian) {
            buildString {
                appendLine("=== راهنمای تنظیمات دستی Happ ===")
                appendLine("پروتکل: ${config.protocol.label}")
                appendLine("نام: ${config.name}")
                appendLine("آدرس سرور: ${config.serverAddress}")
                appendLine("پورت: ${config.port}")
                appendLine("UUID / رمز: ${config.uuidOrPassword}")
                if (config.protocol == HappProtocol.VLESS) {
                    appendLine("جریان (Flow): ${config.flow.ifBlank { noneText }}")
                    appendLine("امنیت (Encryption): ${config.encryption.ifBlank { "none" }}")
                }
                appendLine("شبکه (Network): ${config.network}")
                appendLine("نوع سرآیند: ${config.headerType}")
                if (config.host.isNotBlank()) appendLine("Host: ${config.host}")
                if (config.path.isNotBlank()) appendLine("Path: ${config.path}")
                if (config.finalMaskJson.isNotBlank()) appendLine("FinalMask JSON: ${config.finalMaskJson}")
                appendLine("تنظیمات TLS: ${config.tlsMode}")
                if (config.sni.isNotBlank()) appendLine("SNI: ${config.sni}")
                if (config.fingerprint.isNotBlank()) appendLine("Fingerprint: ${config.fingerprint}")
                if (config.alpn.isNotBlank()) appendLine("ALPN: ${config.alpn}")
                if (config.fragmentSpec.isNotBlank()) appendLine("Fragment: ${config.fragmentSpec}")
            }.trim()
        } else {
            buildString {
                appendLine("=== Happ Manual Config Fields ===")
                appendLine("Protocol: ${config.protocol.label}")
                appendLine("Name: ${config.name}")
                appendLine("Server Address: ${config.serverAddress}")
                appendLine("Port: ${config.port}")
                appendLine("UUID / Password: ${config.uuidOrPassword}")
                if (config.protocol == HappProtocol.VLESS) {
                    appendLine("Flow: ${config.flow.ifBlank { noneText }}")
                    appendLine("Encryption: ${config.encryption.ifBlank { "none" }}")
                }
                appendLine("Network: ${config.network}")
                appendLine("Header Type: ${config.headerType}")
                if (config.host.isNotBlank()) appendLine("Host: ${config.host}")
                if (config.path.isNotBlank()) appendLine("Path: ${config.path}")
                if (config.finalMaskJson.isNotBlank()) appendLine("FinalMask JSON: ${config.finalMaskJson}")
                appendLine("TLS: ${config.tlsMode}")
                if (config.sni.isNotBlank()) appendLine("SNI: ${config.sni}")
                if (config.fingerprint.isNotBlank()) appendLine("Fingerprint: ${config.fingerprint}")
                if (config.alpn.isNotBlank()) appendLine("ALPN: ${config.alpn}")
                if (config.fragmentSpec.isNotBlank()) appendLine("Fragment: ${config.fragmentSpec}")
            }.trim()
        }
    }
}
