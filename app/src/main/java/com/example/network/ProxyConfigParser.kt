package com.example.network

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ParsedProxyNode(
    val rawUri: String,
    val protocol: String,
    val remark: String,
    val host: String,
    val port: Int,
    val sni: String,
    val transport: String
)

data class SubscriptionMetadata(
    val profileTitle: String = "",
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireEpochSec: Long = 0L,
    val updateIntervalHours: Int? = null,
    val supportUrl: String = "",
    val announce: String = ""
) {
    val usedBytes: Long get() = (uploadBytes + downloadBytes).coerceAtLeast(0L)
}

data class SubscriptionFetchResult(
    val nodes: List<ParsedProxyNode>,
    val metadata: SubscriptionMetadata?,
    val bytesTransferred: Long = 0L
)

object ProxyConfigParser {

    private val SUPPORTED_PREFIXES = listOf(
        "vless://",
        "vmess://",
        "trojan://",
        "ss://",
        "socks://",
        "hysteria2://",
        "hy2://",
        "tuic://",
        "wireguard://",
        "wg://"
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchSubscription(url: String): Result<SubscriptionFetchResult> =
        withContext(Dispatchers.IO) {
            try {
                var trimmed = url.trim()
                if (trimmed.startsWith("happ://add/", ignoreCase = true)) {
                    trimmed = trimmed.substringAfter("happ://add/").trim()
                }

                // 1. Direct proxy URIs, Base64 subscriptions, or Xray/F0rc3Run JSON
                val direct = parseRawPayload(trimmed)
                if (direct.isNotEmpty()) {
                    val meta = parseBodyMetadata(trimmed)
                    return@withContext Result.success(SubscriptionFetchResult(direct, meta))
                }

                // 2. Reject bare IPs or invalid strings cleanly without bogus network errors
                if (CidrUtils.ipToLong(trimmed) != null) {
                    return@withContext Result.failure(IllegalArgumentException("BARE_IP"))
                }

                // 3. Auto-add scheme if user entered domain/host:port/path without https://
                val candidateUrls = when {
                    trimmed.startsWith("http://", ignoreCase = true) ||
                        trimmed.startsWith("https://", ignoreCase = true) -> listOf(trimmed)
                    trimmed.contains(".") && !trimmed.contains(" ") -> listOf("https://$trimmed", "http://$trimmed")
                    else -> emptyList()
                }

                if (candidateUrls.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("INVALID_INPUT"))
                }

                var lastError: Exception? = null
                for (candidate in candidateUrls) {
                    try {
                        val request = Request.Builder()
                            .url(candidate)
                            .header("User-Agent", "Happ/2.4.0 (Android; F0rc3Run)")
                            .header("Accept", "*/*")
                            .build()

                        httpClient.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) {
                                lastError = IllegalStateException("HTTP ${response.code}")
                                return@use
                            }
                            val body = response.body?.string().orEmpty()
                            val transferredBytes = body.toByteArray(Charsets.UTF_8).size.toLong() + 1024L
                            val nodes = parseRawPayload(body)
                            val headerMeta = parseHeaderMetadata(
                                profileTitleRaw = response.header("profile-title"),
                                userInfoRaw = response.header("subscription-userinfo"),
                                intervalRaw = response.header("profile-update-interval"),
                                supportRaw = response.header("support-url"),
                                announceRaw = response.header("announce")
                            )
                            val bodyMeta = parseBodyMetadata(decodeIfBase64(body))
                            val mergedMeta = mergeMetadata(headerMeta, bodyMeta)
                            if (nodes.isNotEmpty()) {
                                return@withContext Result.success(
                                    SubscriptionFetchResult(nodes, mergedMeta, transferredBytes)
                                )
                            } else {
                                lastError = IllegalStateException("No VLESS/VMess/Trojan/SS/Hysteria2 configs found")
                            }
                        }
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
                Result.failure(lastError ?: IllegalStateException("Fetch failed"))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun parseRawPayload(payload: String): List<ParsedProxyNode> {
        val cleaned = payload.trim()
        if (cleaned.isEmpty()) return emptyList()

        // Support raw Xray / F0rc3Run JSON configs pasted directly
        if (cleaned.startsWith("{")) {
            val fromJson = parseFromXrayOrF0rc3RunJson(cleaned)
            if (fromJson.isNotEmpty()) return fromJson
        }

        val decoded = decodeIfBase64(cleaned)
        if (decoded.trim().startsWith("{")) {
            val fromJson = parseFromXrayOrF0rc3RunJson(decoded)
            if (fromJson.isNotEmpty()) return fromJson
        }

        return decoded
            .lineSequence()
            .map { line ->
                val t = line.trim()
                if (t.startsWith("happ://add/", ignoreCase = true)) t.substringAfter("happ://add/").trim() else t
            }
            .filter { line -> SUPPORTED_PREFIXES.any { line.startsWith(it, ignoreCase = true) } }
            .mapNotNull { parseSingleUri(it) }
            .toList()
    }

    private fun parseFromXrayOrF0rc3RunJson(jsonText: String): List<ParsedProxyNode> {
        return try {
            val root = JSONObject(jsonText.trim())
            // Check f0rc3run metadata URI first if present
            root.optJSONObject("f0rc3run")?.optString("uri")?.takeIf { it.isNotBlank() }?.let { embeddedUri ->
                parseSingleUri(embeddedUri)?.let { return listOf(it) }
            }
            val outbounds = root.optJSONArray("outbounds") ?: return emptyList()
            val remark = root.optString("remarks", "JSON-Node")
            val result = mutableListOf<ParsedProxyNode>()
            for (i in 0 until outbounds.length()) {
                val ob = outbounds.optJSONObject(i) ?: continue
                val proto = ob.optString("protocol").lowercase()
                if (proto == "vless" || proto == "trojan" || proto == "vmess") {
                    val stream = ob.optJSONObject("streamSettings")
                    val net = stream?.optString("network", "tcp") ?: "tcp"
                    val sec = stream?.optString("security", "none") ?: "none"
                    val sni = stream?.optJSONObject("tlsSettings")?.optString("serverName")
                        ?: stream?.optJSONObject("realitySettings")?.optString("serverName")
                        ?: ""
                    val settings = ob.optJSONObject("settings") ?: continue
                    if (proto == "vless") {
                        val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: continue
                        val addr = vnext.optString("address")
                        val port = vnext.optInt("port", 443)
                        val user = vnext.optJSONArray("users")?.optJSONObject(0) ?: continue
                        val uuid = user.optString("id")
                        if (addr.isNotBlank() && uuid.isNotBlank()) {
                            val enc = user.optString("encryption", "none")
                            val flow = user.optString("flow", "")
                            val uri = HappIntegrationHelper.buildUriFromManualConfig(
                                HappManualConfig(
                                    protocol = HappProtocol.VLESS,
                                    name = remark,
                                    serverAddress = addr,
                                    port = port.toString(),
                                    uuidOrPassword = uuid,
                                    flow = flow,
                                    encryption = enc,
                                    network = net,
                                    tlsMode = sec,
                                    sni = sni.ifBlank { addr }
                                )
                            )
                            parseSingleUri(uri)?.let { result.add(it) }
                        }
                    } else if (proto == "trojan") {
                        val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: continue
                        val addr = srv.optString("address")
                        val port = srv.optInt("port", 443)
                        val pass = srv.optString("password")
                        if (addr.isNotBlank() && pass.isNotBlank()) {
                            val uri = HappIntegrationHelper.buildUriFromManualConfig(
                                HappManualConfig(
                                    protocol = HappProtocol.TROJAN,
                                    name = remark,
                                    serverAddress = addr,
                                    port = port.toString(),
                                    uuidOrPassword = pass,
                                    network = net,
                                    tlsMode = sec,
                                    sni = sni.ifBlank { addr }
                                )
                            )
                            parseSingleUri(uri)?.let { result.add(it) }
                        }
                    }
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseBodyMetadata(payload: String): SubscriptionMetadata? {
        var title = ""
        var userInfo = ""
        var interval = ""
        var support = ""
        var announce = ""

        payload.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (!line.startsWith("#")) return@forEach
            val lower = line.lowercase()
            when {
                lower.startsWith("#profile-title:") -> title = line.substringAfter(":").trim()
                lower.startsWith("#subscription-userinfo:") -> userInfo = line.substringAfter(":").trim()
                lower.startsWith("#profile-update-interval:") -> interval = line.substringAfter(":").trim()
                lower.startsWith("#support-url:") -> support = line.substringAfter(":").trim()
                lower.startsWith("#announce:") -> announce = line.substringAfter(":").trim()
            }
        }

        return parseHeaderMetadata(
            profileTitleRaw = title.ifBlank { null },
            userInfoRaw = userInfo.ifBlank { null },
            intervalRaw = interval.ifBlank { null },
            supportRaw = support.ifBlank { null },
            announceRaw = announce.ifBlank { null }
        )
    }

    fun parseHeaderMetadata(
        profileTitleRaw: String?,
        userInfoRaw: String?,
        intervalRaw: String?,
        supportRaw: String?,
        announceRaw: String?
    ): SubscriptionMetadata? {
        if (profileTitleRaw.isNullOrBlank() &&
            userInfoRaw.isNullOrBlank() &&
            intervalRaw.isNullOrBlank() &&
            supportRaw.isNullOrBlank() &&
            announceRaw.isNullOrBlank()
        ) {
            return null
        }

        val title = decodeHappHeaderText(profileTitleRaw.orEmpty()).take(32)
        val announce = decodeHappHeaderText(announceRaw.orEmpty())
        val interval = intervalRaw?.trim()?.toIntOrNull()
        val support = supportRaw?.trim().orEmpty()

        var upload = 0L
        var download = 0L
        var total = 0L
        var expire = 0L
        userInfoRaw?.split(";")?.forEach { part ->
            val kv = part.trim().split("=")
            if (kv.size == 2) {
                val value = kv[1].trim().toLongOrNull() ?: 0L
                when (kv[0].trim().lowercase()) {
                    "upload" -> upload = value
                    "download" -> download = value
                    "total" -> total = value
                    "expire" -> expire = value
                }
            }
        }

        return SubscriptionMetadata(
            profileTitle = title,
            uploadBytes = upload,
            downloadBytes = download,
            totalBytes = total,
            expireEpochSec = expire,
            updateIntervalHours = interval,
            supportUrl = support,
            announce = announce
        )
    }

    private fun mergeMetadata(primary: SubscriptionMetadata?, fallback: SubscriptionMetadata?): SubscriptionMetadata? {
        if (primary == null) return fallback
        if (fallback == null) return primary
        return SubscriptionMetadata(
            profileTitle = primary.profileTitle.ifBlank { fallback.profileTitle },
            uploadBytes = if (primary.uploadBytes > 0) primary.uploadBytes else fallback.uploadBytes,
            downloadBytes = if (primary.downloadBytes > 0) primary.downloadBytes else fallback.downloadBytes,
            totalBytes = if (primary.totalBytes > 0) primary.totalBytes else fallback.totalBytes,
            expireEpochSec = if (primary.expireEpochSec > 0) primary.expireEpochSec else fallback.expireEpochSec,
            updateIntervalHours = primary.updateIntervalHours ?: fallback.updateIntervalHours,
            supportUrl = primary.supportUrl.ifBlank { fallback.supportUrl },
            announce = primary.announce.ifBlank { fallback.announce }
        )
    }

    private fun decodeHappHeaderText(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("base64:", ignoreCase = true)) {
            val b64 = trimmed.substringAfter(":").trim()
            return decodeBase64Utf8(b64) ?: trimmed
        }
        return trimmed
    }

    fun parseSingleUri(uri: String): ParsedProxyNode? {
        val trimmed = uri.trim()
        return when {
            trimmed.startsWith("vless://", ignoreCase = true) -> parseAuthorityUri(trimmed, "VLESS", 443)
            trimmed.startsWith("trojan://", ignoreCase = true) -> parseAuthorityUri(trimmed, "TROJAN", 443)
            trimmed.startsWith("hysteria2://", ignoreCase = true) ||
                trimmed.startsWith("hy2://", ignoreCase = true) -> parseAuthorityUri(trimmed, "HY2", 443, defaultTransport = "QUIC+TLS")
            trimmed.startsWith("tuic://", ignoreCase = true) -> parseAuthorityUri(trimmed, "TUIC", 443, defaultTransport = "QUIC+TLS")
            trimmed.startsWith("vmess://", ignoreCase = true) -> parseVmess(trimmed)
            trimmed.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(trimmed)
            trimmed.startsWith("socks://", ignoreCase = true) -> parseAuthorityUri(trimmed, "SOCKS", 1080, defaultTransport = "SOCKS5")
            trimmed.startsWith("wireguard://", ignoreCase = true) ||
                trimmed.startsWith("wg://", ignoreCase = true) -> parseAuthorityUri(trimmed, "WIREGUARD", 51820, defaultTransport = "UDP")
            else -> null
        }
    }

    private fun parseAuthorityUri(
        uri: String,
        protocol: String,
        defaultPort: Int,
        defaultTransport: String = "TCP"
    ): ParsedProxyNode? {
        return try {
            val schemeIdx = uri.indexOf("://")
            val bodyAndRemark = uri.substring(schemeIdx + 3)
            val hashIdx = bodyAndRemark.indexOf('#')
            val mainPart = if (hashIdx >= 0) bodyAndRemark.substring(0, hashIdx) else bodyAndRemark
            // Happ allows #Title?fragment=... or #Title?serverDescription=...
            val rawRemarkSection = if (hashIdx >= 0) bodyAndRemark.substring(hashIdx + 1) else protocol
            val remarkTitleOnly = rawRemarkSection.substringBefore('?')
            val remark = decodeUrlComponent(remarkTitleOnly)

            val queryIdx = mainPart.indexOf('?')
            val authHostPort = if (queryIdx >= 0) mainPart.substring(0, queryIdx) else mainPart
            val query = if (queryIdx >= 0) mainPart.substring(queryIdx + 1) else ""

            val atIdx = authHostPort.lastIndexOf('@')
            if (atIdx < 0) return null
            val hostPort = authHostPort.substring(atIdx + 1).trimEnd('/')
            val (host, port) = splitHostPort(hostPort, defaultPort)

            val queryMap = parseQueryMap(query)
            val sni = queryMap["sni"]?.takeIf { it.isNotBlank() }
                ?: queryMap["host"]?.takeIf { it.isNotBlank() }
                ?: host
            val transport = queryMap["type"]?.uppercase() ?: defaultTransport
            val sec = queryMap["security"]?.uppercase() ?: ""
            val hasFrag = queryMap.containsKey("fragment") || rawRemarkSection.contains("fragment=", ignoreCase = true)
            val transportLabel = buildString {
                append(transport)
                if (sec.isNotEmpty() && sec != "NONE" && !transport.contains(sec)) {
                    append("+$sec")
                }
                if (hasFrag) append("+FRAG")
            }

            ParsedProxyNode(
                rawUri = uri,
                protocol = protocol,
                remark = remark.ifBlank { "$protocol-$host" },
                host = host,
                port = port,
                sni = sni,
                transport = transportLabel
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseVmess(uri: String): ParsedProxyNode? {
        return try {
            val b64 = uri.substringAfter("://").trim()
            val jsonStr = decodeBase64Flexible(b64) ?: return null
            val obj = JSONObject(jsonStr)
            val host = obj.optString("add")
            if (host.isBlank()) return null
            val port = obj.optString("port", "443").toIntOrNull() ?: obj.optInt("port", 443)
            val sni = obj.optString("sni").ifBlank { obj.optString("host").ifBlank { host } }
            val net = obj.optString("net", "tcp").uppercase()
            val tls = obj.optString("tls", "").uppercase()
            val ps = obj.optString("ps", "VMess-$host")
            val transport = if (tls.isNotBlank()) "$net+$tls" else net

            ParsedProxyNode(
                rawUri = uri,
                protocol = "VMESS",
                remark = ps,
                host = host,
                port = port,
                sni = sni,
                transport = transport
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseShadowsocks(uri: String): ParsedProxyNode? {
        return try {
            val bodyAndRemark = uri.substringAfter("://")
            val hashIdx = bodyAndRemark.indexOf('#')
            val mainPart = if (hashIdx >= 0) bodyAndRemark.substring(0, hashIdx) else bodyAndRemark
            val remark = if (hashIdx >= 0) decodeUrlComponent(bodyAndRemark.substring(hashIdx + 1)) else "SS"

            val cleanMain = mainPart.substringBefore('?')
            val hostPort = if (cleanMain.contains('@')) {
                cleanMain.substringAfterLast('@')
            } else {
                val decoded = decodeBase64Flexible(cleanMain) ?: return null
                decoded.substringAfterLast('@')
            }
            val (host, port) = splitHostPort(hostPort, 443)
            ParsedProxyNode(
                rawUri = uri,
                protocol = "SS",
                remark = remark.ifBlank { "SS-$host" },
                host = host,
                port = port,
                sni = host,
                transport = "AEAD"
            )
        } catch (_: Exception) {
            null
        }
    }

    fun injectCleanIp(
        rawUri: String,
        cleanIp: String,
        colo: String,
        latencyMs: Int,
        overridePort: Int? = null,
        happFragmentSpec: String? = null
    ): String {
        val tagSuffix = buildString {
            append("[IPF")
            if (colo.isNotBlank() && colo != "-") append("-$colo")
            if (latencyMs > 0) append("-${latencyMs}ms")
            if (!happFragmentSpec.isNullOrBlank()) append("-FRAG")
            append("]")
        }

        return when {
            rawUri.startsWith("vless://", ignoreCase = true) ||
                rawUri.startsWith("trojan://", ignoreCase = true) ||
                rawUri.startsWith("hysteria2://", ignoreCase = true) ||
                rawUri.startsWith("hy2://", ignoreCase = true) ||
                rawUri.startsWith("tuic://", ignoreCase = true) ||
                rawUri.startsWith("socks://", ignoreCase = true) ||
                rawUri.startsWith("wireguard://", ignoreCase = true) ||
                rawUri.startsWith("wg://", ignoreCase = true) -> {
                patchAuthorityUri(rawUri, cleanIp, overridePort, tagSuffix, happFragmentSpec)
            }
            rawUri.startsWith("vmess://", ignoreCase = true) -> {
                patchVmessUri(rawUri, cleanIp, overridePort, tagSuffix)
            }
            rawUri.startsWith("ss://", ignoreCase = true) -> {
                patchShadowsocksUri(rawUri, cleanIp, overridePort, tagSuffix)
            }
            else -> rawUri
        }
    }

    private fun patchAuthorityUri(
        uri: String,
        cleanIp: String,
        overridePort: Int?,
        tagSuffix: String,
        happFragmentSpec: String?
    ): String {
        val scheme = uri.substringBefore("://")
        val rest = uri.substringAfter("://")
        val hashIdx = rest.indexOf('#')
        val mainPart = if (hashIdx >= 0) rest.substring(0, hashIdx) else rest
        val rawRemarkSection = if (hashIdx >= 0) rest.substring(hashIdx + 1) else scheme.uppercase()
        val oldRemark = decodeUrlComponent(rawRemarkSection.substringBefore('?'))

        val queryIdx = mainPart.indexOf('?')
        val authHostPort = if (queryIdx >= 0) mainPart.substring(0, queryIdx) else mainPart
        val query = if (queryIdx >= 0) mainPart.substring(queryIdx + 1) else ""

        val atIdx = authHostPort.lastIndexOf('@')
        if (atIdx < 0) return uri
        val userInfo = authHostPort.substring(0, atIdx)
        val oldHostPort = authHostPort.substring(atIdx + 1).trimEnd('/')
        val (oldHost, oldPort) = splitHostPort(oldHostPort, 443)
        val newPort = overridePort ?: oldPort

        val queryPairs = if (query.isBlank()) mutableListOf() else query.split("&").filter { it.isNotBlank() }.toMutableList()
        val hasSni = queryPairs.any { it.startsWith("sni=", ignoreCase = true) }
        val isIpHost = CidrUtils.ipToLong(oldHost) != null
        if (!hasSni && !isIpHost) {
            queryPairs.add("sni=$oldHost")
        }

        // Apply official Happ TLS fragmentation parameter (fragment=length,interval,packets) for VLESS/Trojan
        val supportsFragment = scheme.equals("vless", ignoreCase = true) || scheme.equals("trojan", ignoreCase = true)
        if (supportsFragment && !happFragmentSpec.isNullOrBlank()) {
            queryPairs.removeAll { it.startsWith("fragment=", ignoreCase = true) }
            queryPairs.add("fragment=$happFragmentSpec")
        }

        val patchedQuery = if (queryPairs.isEmpty()) "" else "?" + queryPairs.joinToString("&")
        val cleanRemark = oldRemark.replace(Regex("""\s*\[IPF[^\]]*]"""), "").trim()
        val newRemark = URLEncoder.encode("$cleanRemark $tagSuffix", "UTF-8").replace("+", "%20")

        return "$scheme://$userInfo@$cleanIp:$newPort$patchedQuery#$newRemark"
    }

    private fun patchVmessUri(
        uri: String,
        cleanIp: String,
        overridePort: Int?,
        tagSuffix: String
    ): String {
        return try {
            val b64 = uri.substringAfter("://").trim()
            val jsonStr = decodeBase64Flexible(b64) ?: return uri
            val obj = JSONObject(jsonStr)
            val oldAdd = obj.optString("add")
            if (obj.optString("sni").isBlank() && oldAdd.isNotBlank() && CidrUtils.ipToLong(oldAdd) == null) {
                obj.put("sni", oldAdd)
            }
            if (obj.optString("host").isBlank() && oldAdd.isNotBlank() && CidrUtils.ipToLong(oldAdd) == null) {
                obj.put("host", oldAdd)
            }
            obj.put("add", cleanIp)
            if (overridePort != null) {
                obj.put("port", overridePort)
            }
            val cleanPs = obj.optString("ps", "VMess").replace(Regex("""\s*\[IPF[^\]]*]"""), "").trim()
            obj.put("ps", "$cleanPs $tagSuffix")
            val encoded = Base64.encodeToString(obj.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            "vmess://$encoded"
        } catch (_: Exception) {
            uri
        }
    }

    private fun patchShadowsocksUri(
        uri: String,
        cleanIp: String,
        overridePort: Int?,
        tagSuffix: String
    ): String {
        return try {
            val rest = uri.substringAfter("://")
            val hashIdx = rest.indexOf('#')
            val mainPart = if (hashIdx >= 0) rest.substring(0, hashIdx) else rest
            val oldRemark = if (hashIdx >= 0) decodeUrlComponent(rest.substring(hashIdx + 1)) else "SS"
            val query = if (mainPart.contains('?')) "?" + mainPart.substringAfter('?') else ""
            val cleanMain = mainPart.substringBefore('?')

            val userPart: String
            val oldPort: Int
            if (cleanMain.contains('@')) {
                userPart = cleanMain.substringBeforeLast('@')
                oldPort = splitHostPort(cleanMain.substringAfterLast('@'), 443).second
            } else {
                val decoded = decodeBase64Flexible(cleanMain) ?: return uri
                val creds = decoded.substringBeforeLast('@')
                userPart = Base64.encodeToString(
                    creds.toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
                )
                oldPort = splitHostPort(decoded.substringAfterLast('@'), 443).second
            }
            val newPort = overridePort ?: oldPort
            val cleanRemark = oldRemark.replace(Regex("""\s*\[IPF[^\]]*]"""), "").trim()
            val newRemark = URLEncoder.encode("$cleanRemark $tagSuffix", "UTF-8").replace("+", "%20")
            "ss://$userPart@$cleanIp:$newPort$query#$newRemark"
        } catch (_: Exception) {
            uri
        }
    }

    fun encodeAsBase64Subscription(uris: List<String>): String {
        val joined = uris.joinToString("\n")
        return Base64.encodeToString(joined.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun buildHappExportDocument(uris: List<String>, profileTitle: String = "IP Founder Clean"): String {
        val titleB64 = Base64.encodeToString(profileTitle.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return buildString {
            appendLine("#profile-title: base64:$titleB64")
            appendLine("#profile-update-interval: 6")
            uris.forEach { appendLine(it) }
        }.trimEnd()
    }

    fun buildHappAddDeepLink(targetUrlOrUri: String): String {
        return "happ://add/${targetUrlOrUri.trim()}"
    }

    private fun decodeIfBase64(input: String): String {
        val trimmed = input.trim()
        return if (SUPPORTED_PREFIXES.any { trimmed.contains(it, ignoreCase = true) }) {
            trimmed
        } else {
            decodeBase64Flexible(trimmed) ?: trimmed
        }
    }

    private fun decodeBase64Utf8(trimmed: String): String? {
        val flagsList = listOf(
            Base64.DEFAULT,
            Base64.URL_SAFE or Base64.NO_PADDING,
            Base64.NO_PADDING
        )
        for (flags in flagsList) {
            try {
                val bytes = Base64.decode(trimmed, flags)
                return String(bytes, Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun decodeBase64Flexible(input: String): String? {
        val trimmed = input.replace("\\s".toRegex(), "")
        if (trimmed.length < 8) return null
        val flagsList = listOf(
            Base64.DEFAULT,
            Base64.URL_SAFE or Base64.NO_PADDING,
            Base64.NO_PADDING
        )
        for (flags in flagsList) {
            try {
                val bytes = Base64.decode(trimmed, flags)
                val str = String(bytes, Charsets.UTF_8)
                if (SUPPORTED_PREFIXES.any { str.contains(it, ignoreCase = true) } || str.trim().startsWith("{")) {
                    return str
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun splitHostPort(hostPort: String, defaultPort: Int): Pair<String, Int> {
        return if (hostPort.startsWith("[")) {
            val endBracket = hostPort.indexOf(']')
            val host = if (endBracket > 0) hostPort.substring(1, endBracket) else hostPort
            val portStr = if (endBracket > 0 && hostPort.length > endBracket + 2) {
                hostPort.substring(endBracket + 2)
            } else ""
            host to (portStr.toIntOrNull() ?: defaultPort)
        } else {
            val lastColon = hostPort.lastIndexOf(':')
            if (lastColon > 0) {
                val host = hostPort.substring(0, lastColon)
                val port = hostPort.substring(lastColon + 1).toIntOrNull() ?: defaultPort
                host to port
            } else {
                hostPort to defaultPort
            }
        }
    }

    private fun parseQueryMap(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = pair.substring(0, idx).lowercase()
                val v = decodeUrlComponent(pair.substring(idx + 1))
                k to v
            } else null
        }.toMap()
    }

    private fun decodeUrlComponent(value: String): String {
        return try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: Exception) {
            value
        }
    }
}
