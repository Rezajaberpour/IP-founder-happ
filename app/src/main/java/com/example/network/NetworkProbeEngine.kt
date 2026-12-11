package com.example.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.IDN
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class ProbeResult(
    val ip: String,
    val port: Int,
    val sni: String,
    val provider: String,
    val success: Boolean,
    val tcpPingMs: Int,
    val tlsPingMs: Int,
    val httpStatusCode: Int,
    val colo: String,
    val downloadKbps: Int,
    val tlsProtocol: String = "",
    val errorReason: String = "",
    val jitterMs: Int = 0,
    val lossPercent: Int = 0,
    val qualityScore: Int = 0,
    val bytesUsed: Long = 0L
)

data class DeepProbeResult(
    val host: String,
    val resolvedIp: String,
    val port: Int,
    val sni: String,
    val tcpSamplesMs: List<Int>,
    val minMs: Int,
    val avgMs: Int,
    val maxMs: Int,
    val jitterMs: Int,
    val lossPercent: Int,
    val tlsPingMs: Int,
    val tlsProtocol: String,
    val tlsCipher: String,
    val httpStatusCode: Int,
    val colo: String,
    val location: String,
    val warpStatus: String,
    val downloadKbps: Int,
    val errorSummary: String? = null,
    val bytesUsed: Long = 0L
)

class NetworkProbeEngine {

    companion object {
        val CDN_TLS_PORTS = listOf(443, 2053, 2083, 2087, 2096, 8443)
        val CDN_HTTP_PORTS = listOf(80, 8080, 8880, 2052, 2082, 2086, 2095)
        val ALL_CDN_PORTS = CDN_TLS_PORTS + listOf(8080, 80, 8880, 2052, 2082, 2086, 2095)
    }

    private val sslSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory

    private data class PinnedDns(val targetAddress: InetAddress) : Dns {
        override fun lookup(hostname: String): List<InetAddress> = listOf(targetAddress)
    }

    // Shared OkHttpClient prevents spawning hundreds of ThreadPools and ConnectionPools during scans
    private val sharedHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(6, 15, TimeUnit.SECONDS))
        .followRedirects(false)
        .build()

    suspend fun probeEndpoint(
        ip: String,
        port: Int,
        sni: String,
        provider: String,
        timeoutMs: Int,
        maxLatencyMs: Int,
        verifyHttpTrace: Boolean,
        tracePath: String
    ): ProbeResult = withContext(Dispatchers.IO) {
        // Sample 1: fast TCP gate so dead/firewalled IPs drop immediately
        var totalBytes = 512L
        val firstTcp = measureTcpConnectNs(ip, port, timeoutMs)
        if (firstTcp == null) {
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = false,
                tcpPingMs = -1,
                tlsPingMs = -1,
                httpStatusCode = 0,
                colo = "-",
                downloadKbps = 0,
                lossPercent = 100,
                errorReason = "TCP_TIMEOUT",
                bytesUsed = totalBytes
            )
        }

        if (firstTcp > maxLatencyMs) {
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = false,
                tcpPingMs = firstTcp,
                tlsPingMs = -1,
                httpStatusCode = 0,
                colo = "-",
                downloadKbps = 0,
                errorReason = "TCP>${maxLatencyMs}ms",
                bytesUsed = totalBytes
            )
        }

        val isPlainHttpPort = port in CDN_HTTP_PORTS

        // Multi-sample TCP verification (3 samples total) for packet loss & jitter accuracy
        val tcpSamples = mutableListOf(firstTcp)
        var tcpFailures = 0
        repeat(2) {
            totalBytes += 512L
            val sample = measureTcpConnectNs(ip, port, timeoutMs)
            if (sample != null) {
                tcpSamples.add(sample)
            } else {
                tcpFailures++
            }
        }
        val tcpLossPercent = (tcpFailures * 100) / 3
        val medianTcp = medianOf(tcpSamples)
        val tcpJitter = jitterOf(tcpSamples)

        if (tcpLossPercent > 0) {
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = false,
                tcpPingMs = medianTcp,
                tlsPingMs = -1,
                httpStatusCode = 0,
                colo = "-",
                downloadKbps = 0,
                jitterMs = tcpJitter,
                lossPercent = tcpLossPercent,
                errorReason = "LOSS_${tcpLossPercent}%",
                bytesUsed = totalBytes
            )
        }

        if (isPlainHttpPort) {
            val httpRes = if (verifyHttpTrace) {
                probeHttpOverIp(ip, port, sni, tracePath, timeoutMs, useTls = false, measureDownload = false)
            } else {
                HttpTraceResult(statusCode = 200, colo = "HTTP", location = "", warp = "", downloadKbps = 0, error = null)
            }
            totalBytes += httpRes.bytesTransferred
            val ok = !verifyHttpTrace || isValidEdgeHttpResponse(httpRes, tracePath)
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = ok,
                tcpPingMs = medianTcp,
                tlsPingMs = medianTcp,
                httpStatusCode = httpRes.statusCode,
                colo = httpRes.colo.ifEmpty { if (ok) "HTTP" else "-" },
                downloadKbps = httpRes.downloadKbps,
                tlsProtocol = "HTTP/$port",
                errorReason = httpRes.error ?: if (!ok) "EDGE_VERIFY_FAIL" else "",
                jitterMs = tcpJitter,
                lossPercent = 0,
                qualityScore = if (ok) computeQualityScore(medianTcp, tcpJitter, 0, httpRes.downloadKbps) else 0,
                bytesUsed = totalBytes
            )
        }

        // Multi-sample TLS handshake verification (3 handshakes) to detect SNI throttling / jitter spikes
        val tlsSamples = mutableListOf<Int>()
        var tlsProtocol = ""
        var tlsFailures = 0
        var lastTlsErr: String? = null

        repeat(3) { attempt ->
            totalBytes += 3500L
            val res = performTlsHandshake(ip, port, sni, timeoutMs)
            if (res.success) {
                tlsSamples.add(res.tlsMs)
                if (tlsProtocol.isEmpty()) tlsProtocol = res.protocol
            } else {
                tlsFailures++
                lastTlsErr = res.error
                // Bail immediately on first handshake failure to keep scan snappy
                if (attempt == 0) {
                    return@withContext ProbeResult(
                        ip = ip,
                        port = port,
                        sni = sni,
                        provider = provider,
                        success = false,
                        tcpPingMs = medianTcp,
                        tlsPingMs = -1,
                        httpStatusCode = 0,
                        colo = "-",
                        downloadKbps = 0,
                        jitterMs = tcpJitter,
                        lossPercent = 100,
                        errorReason = lastTlsErr ?: "TLS_FAIL",
                        bytesUsed = totalBytes
                    )
                }
            }
        }

        val totalLoss = ((tcpFailures + tlsFailures) * 100) / 6
        if (tlsFailures > 0 || tlsSamples.isEmpty()) {
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = false,
                tcpPingMs = medianTcp,
                tlsPingMs = tlsSamples.minOrNull() ?: -1,
                httpStatusCode = 0,
                colo = "-",
                downloadKbps = 0,
                jitterMs = tcpJitter,
                lossPercent = max(totalLoss, 33),
                errorReason = lastTlsErr ?: "TLS_UNSTABLE",
                bytesUsed = totalBytes
            )
        }

        val medianTls = medianOf(tlsSamples)
        val combinedJitter = max(tcpJitter, jitterOf(tlsSamples))
        val maxAllowedJitter = max(90, maxLatencyMs / 2)

        if (medianTls > maxLatencyMs) {
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = false,
                tcpPingMs = medianTcp,
                tlsPingMs = medianTls,
                httpStatusCode = 0,
                colo = "-",
                downloadKbps = 0,
                jitterMs = combinedJitter,
                lossPercent = 0,
                errorReason = "TLS>${maxLatencyMs}ms",
                bytesUsed = totalBytes
            )
        }

        if (combinedJitter > maxAllowedJitter) {
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = false,
                tcpPingMs = medianTcp,
                tlsPingMs = medianTls,
                httpStatusCode = 0,
                colo = "-",
                downloadKbps = 0,
                jitterMs = combinedJitter,
                lossPercent = 0,
                errorReason = "HIGH_JITTER_${combinedJitter}ms",
                bytesUsed = totalBytes
            )
        }

        if (!verifyHttpTrace) {
            return@withContext ProbeResult(
                ip = ip,
                port = port,
                sni = sni,
                provider = provider,
                success = true,
                tcpPingMs = medianTcp,
                tlsPingMs = medianTls,
                httpStatusCode = 0,
                colo = "TLS",
                downloadKbps = 0,
                tlsProtocol = tlsProtocol,
                jitterMs = combinedJitter,
                lossPercent = 0,
                qualityScore = computeQualityScore(medianTls, combinedJitter, 0, 0),
                bytesUsed = totalBytes
            )
        }

        val isEdgeTlsPort = port in CDN_TLS_PORTS
        val httpRes = probeHttpOverIp(
            ip = ip,
            port = port,
            sni = sni,
            tracePath = tracePath,
            timeoutMs = timeoutMs,
            useTls = true,
            measureDownload = isEdgeTlsPort
        )
        totalBytes += httpRes.bytesTransferred

        val passed = isValidEdgeHttpResponse(httpRes, tracePath)
        val effectivePing = if (httpRes.ttfbMs > 0) {
            ((medianTls + httpRes.ttfbMs) / 2)
        } else medianTls

        ProbeResult(
            ip = ip,
            port = port,
            sni = sni,
            provider = provider,
            success = passed,
            tcpPingMs = medianTcp,
            tlsPingMs = effectivePing,
            httpStatusCode = httpRes.statusCode,
            colo = httpRes.colo.ifEmpty { if (passed) "EDGE" else "-" },
            downloadKbps = httpRes.downloadKbps,
            tlsProtocol = tlsProtocol,
            errorReason = httpRes.error ?: if (!passed) "EDGE_VERIFY_FAIL(${httpRes.statusCode})" else "",
            jitterMs = combinedJitter,
            lossPercent = 0,
            qualityScore = if (passed) computeQualityScore(effectivePing, combinedJitter, 0, httpRes.downloadKbps) else 0,
            bytesUsed = totalBytes
        )
    }

    suspend fun probeTcpQuick(host: String, port: Int, timeoutMs: Int = 2000): Int? =
        withContext(Dispatchers.IO) {
            measureTcpConnectNs(host, port, timeoutMs)
        }

    /**
     * Verifies whether a proxy node can actually open a route:
     * TCP connect -> TLS Handshake (if TLS/Reality/HY2) -> WebSocket Upgrade (if WS).
     */
    suspend fun verifyNodeRoute(
        host: String,
        port: Int,
        sni: String,
        transport: String,
        wsHost: String = "",
        wsPath: String = "/",
        timeoutMs: Int = 3000
    ): Int? = withContext(Dispatchers.IO) {
        val targetHost = host.trim()
        if (targetHost.isEmpty() || port !in 1..65535) return@withContext null

        val tcpMs = measureTcpConnectNs(targetHost, port, timeoutMs) ?: return@withContext null
        val upperTransport = transport.uppercase()
        val usesTls = upperTransport.contains("TLS") || upperTransport.contains("REALITY") || upperTransport.contains("QUIC")
        val usesWs = upperTransport.contains("WS")

        if (!usesTls && !usesWs) {
            return@withContext tcpMs
        }

        if (usesTls && !usesWs) {
            val tlsRes = performTlsHandshake(targetHost, port, sni.ifBlank { targetHost }, timeoutMs)
            return@withContext if (tlsRes.success) tlsRes.tlsMs else null
        }

        if (usesWs) {
            return@withContext probeWebSocketUpgrade(
                ipOrHost = targetHost,
                port = port,
                sni = sni.ifBlank { targetHost },
                wsHost = wsHost.ifBlank { sni }.ifBlank { targetHost },
                wsPath = wsPath.ifBlank { "/" },
                useTls = usesTls,
                timeoutMs = timeoutMs
            )
        }

        tcpMs
    }

    private fun probeWebSocketUpgrade(
        ipOrHost: String,
        port: Int,
        sni: String,
        wsHost: String,
        wsPath: String,
        useTls: Boolean,
        timeoutMs: Int
    ): Int? {
        var rawSocket: Socket? = null
        var activeSocket: Socket? = null
        return try {
            val startNs = System.nanoTime()
            val raw = Socket()
            rawSocket = raw
            raw.tcpNoDelay = true
            raw.soTimeout = timeoutMs
            raw.connect(InetSocketAddress(ipOrHost, port), timeoutMs)

            activeSocket = if (useTls) {
                val safeSni = runCatching { IDN.toASCII(sni.trim()) }.getOrDefault(sni.trim())
                val ssl = sslSocketFactory.createSocket(raw, safeSni.ifEmpty { ipOrHost }, port, true) as SSLSocket
                ssl.soTimeout = timeoutMs
                if (safeSni.isNotBlank() && CidrUtils.ipToLong(safeSni) == null) {
                    runCatching {
                        val params = ssl.sslParameters
                        params.serverNames = listOf(SNIHostName(safeSni))
                        ssl.sslParameters = params
                    }
                }
                ssl.startHandshake()
                ssl
            } else {
                raw
            }

            val cleanPath = if (wsPath.startsWith("/")) wsPath else "/$wsPath"
            val req = buildString {
                append("GET ").append(cleanPath).append(" HTTP/1.1\r\n")
                append("Host: ").append(wsHost).append("\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n")
                append("Sec-WebSocket-Version: 13\r\n")
                append("User-Agent: Mozilla/5.0\r\n")
                append("\r\n")
            }
            val out = activeSocket.getOutputStream()
            out.write(req.toByteArray(Charsets.US_ASCII))
            out.flush()

            val reader = BufferedReader(InputStreamReader(activeSocket.getInputStream()))
            val statusLine = reader.readLine().orEmpty()
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
            // 101 Switching Protocols is ideal; 400/426/404 from edge proves route reached the upstream server
            if (statusLine.startsWith("HTTP/1.", ignoreCase = true) &&
                (statusLine.contains("101") || statusLine.contains("200") || statusLine.contains("400") || statusLine.contains("426"))
            ) {
                elapsedMs
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            try { activeSocket?.close() } catch (_: Exception) {}
            try { rawSocket?.close() } catch (_: Exception) {}
        }
    }

    suspend fun deepProbeEndpoint(
        hostOrIp: String,
        port: Int,
        sni: String,
        timeoutMs: Int,
        tracePath: String
    ): DeepProbeResult = withContext(Dispatchers.IO) {
        val resolvedIp = try {
            InetAddress.getByName(hostOrIp.trim()).hostAddress ?: hostOrIp.trim()
        } catch (e: Exception) {
            return@withContext DeepProbeResult(
                host = hostOrIp.trim(),
                resolvedIp = "-",
                port = port,
                sni = sni,
                tcpSamplesMs = emptyList(),
                minMs = 0,
                avgMs = 0,
                maxMs = 0,
                jitterMs = 0,
                lossPercent = 100,
                tlsPingMs = -1,
                tlsProtocol = "-",
                tlsCipher = "-",
                httpStatusCode = 0,
                colo = "-",
                location = "-",
                warpStatus = "-",
                downloadKbps = 0,
                errorSummary = "DNS resolution failed: ${e.message}"
            )
        }

        // 8 samples for high-resolution packet loss and jitter analysis
        val samples = mutableListOf<Int>()
        var failures = 0
        repeat(8) {
            val latency = measureTcpConnectNs(resolvedIp, port, timeoutMs)
            if (latency != null) {
                samples.add(latency)
            } else {
                failures++
            }
        }

        val minMs = samples.minOrNull() ?: 0
        val maxMs = samples.maxOrNull() ?: 0
        val avgMs = if (samples.isNotEmpty()) samples.average().roundToInt() else 0
        val jitterMs = jitterOf(samples)
        val lossPercent = (failures * 100) / 8

        val tlsRes = performTlsHandshake(resolvedIp, port, sni, timeoutMs)
        val httpRes = if (tlsRes.success) {
            probeHttpOverIp(
                ip = resolvedIp,
                port = port,
                sni = sni,
                tracePath = tracePath,
                timeoutMs = timeoutMs,
                useTls = true,
                measureDownload = true
            )
        } else {
            HttpTraceResult(0, "-", "-", "-", 0, 0, false, tlsRes.error, 0L)
        }
        val totalDeepBytes = (8 * 512L) + 3500L + httpRes.bytesTransferred

        DeepProbeResult(
            host = hostOrIp.trim(),
            resolvedIp = resolvedIp,
            port = port,
            sni = sni,
            tcpSamplesMs = samples,
            minMs = minMs,
            avgMs = avgMs,
            maxMs = maxMs,
            jitterMs = jitterMs,
            lossPercent = lossPercent,
            tlsPingMs = if (tlsRes.success) tlsRes.tlsMs else -1,
            tlsProtocol = tlsRes.protocol.ifEmpty { "-" },
            tlsCipher = tlsRes.cipher.ifEmpty { "-" },
            httpStatusCode = httpRes.statusCode,
            colo = httpRes.colo.ifEmpty { "-" },
            location = httpRes.location.ifEmpty { "-" },
            warpStatus = httpRes.warp.ifEmpty { "-" },
            downloadKbps = httpRes.downloadKbps,
            errorSummary = if (samples.isEmpty()) "All TCP probes timed out" else httpRes.error,
            bytesUsed = totalDeepBytes
        )
    }

    private fun measureTcpConnectNs(ip: String, port: Int, timeoutMs: Int): Int? {
        return try {
            val startNs = System.nanoTime()
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
            }
            ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
        } catch (_: Exception) {
            null
        }
    }

    private fun medianOf(values: List<Int>): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2 else sorted[mid]
    }

    private fun jitterOf(values: List<Int>): Int {
        if (values.size <= 1) return 0
        val avg = values.average()
        return values.map { abs(it - avg) }.average().roundToInt()
    }

    private fun computeQualityScore(latencyMs: Int, jitterMs: Int, lossPercent: Int, downloadKbps: Int): Int {
        val latencyPenalty = (latencyMs / 8).coerceIn(0, 50)
        val jitterPenalty = (jitterMs / 3).coerceIn(0, 20)
        val lossPenalty = (lossPercent * 2).coerceIn(0, 30)
        val speedBonus = (downloadKbps / 250).coerceIn(0, 15)
        return (100 - latencyPenalty - jitterPenalty - lossPenalty + speedBonus).coerceIn(0, 100)
    }

    private fun isValidEdgeHttpResponse(httpRes: HttpTraceResult, tracePath: String): Boolean {
        if (httpRes.statusCode <= 0) return false
        val expectsCfTrace = tracePath.contains("cdn-cgi/trace", ignoreCase = true)
        if (expectsCfTrace) {
            if (httpRes.statusCode in 200..299 && (httpRes.colo.isNotBlank() || httpRes.hasEdgeHeader)) {
                return true
            }
            return httpRes.hasEdgeHeader && httpRes.statusCode in 200..399
        }
        return httpRes.statusCode in 200..399
    }

    private data class TlsHandshakeResult(
        val success: Boolean,
        val tlsMs: Int,
        val protocol: String = "",
        val cipher: String = "",
        val error: String? = null
    )

    private fun performTlsHandshake(ip: String, port: Int, sni: String, timeoutMs: Int): TlsHandshakeResult {
        var rawSocket: Socket? = null
        var sslSocket: SSLSocket? = null
        return try {
            val raw = Socket()
            rawSocket = raw
            raw.tcpNoDelay = true
            raw.soTimeout = timeoutMs
            raw.connect(InetSocketAddress(ip, port), timeoutMs)

            val startNs = System.nanoTime()
            val safeSni = runCatching { IDN.toASCII(sni.trim()) }.getOrDefault(sni.trim())
            val ssl = sslSocketFactory.createSocket(raw, safeSni.ifEmpty { ip }, port, true) as SSLSocket
            sslSocket = ssl
            ssl.soTimeout = timeoutMs
            if (safeSni.isNotBlank() && CidrUtils.ipToLong(safeSni) == null) {
                runCatching {
                    val params = ssl.sslParameters
                    params.serverNames = listOf(SNIHostName(safeSni))
                    ssl.sslParameters = params
                }
            }
            ssl.startHandshake()
            val elapsed = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
            val session = ssl.session
            TlsHandshakeResult(
                success = true,
                tlsMs = elapsed,
                protocol = session?.protocol ?: "TLS",
                cipher = session?.cipherSuite ?: ""
            )
        } catch (e: Exception) {
            TlsHandshakeResult(
                success = false,
                tlsMs = -1,
                error = e.javaClass.simpleName
            )
        } finally {
            try { sslSocket?.close() } catch (_: Exception) {}
            try { rawSocket?.close() } catch (_: Exception) {}
        }
    }

    private data class HttpTraceResult(
        val statusCode: Int,
        val colo: String,
        val location: String,
        val warp: String,
        val downloadKbps: Int,
        val ttfbMs: Int = 0,
        val hasEdgeHeader: Boolean = false,
        val error: String? = null,
        val bytesTransferred: Long = 0L
    )

    private fun probeHttpOverIp(
        ip: String,
        port: Int,
        sni: String,
        tracePath: String,
        timeoutMs: Int,
        useTls: Boolean,
        measureDownload: Boolean
    ): HttpTraceResult {
        return try {
            val targetAddress = InetAddress.getByName(ip)
            val client = sharedHttpClient.newBuilder()
                .dns(PinnedDns(targetAddress))
                .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .writeTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                .build()

            val safeHost = sni.trim().ifEmpty { ip }
            val scheme = if (useTls) "https" else "http"
            val cleanPath = if (tracePath.startsWith("/")) tracePath else "/$tracePath"
            val url = "$scheme://$safeHost:$port$cleanPath"
            val request = Request.Builder()
                .url(url)
                .header("Host", safeHost)
                .header("User-Agent", "IPFounder/2.0")
                .build()

            var statusCode = 0
            var colo = ""
            var loc = ""
            var warp = ""
            var hasEdgeHeader = false
            val ttfbStartNs = System.nanoTime()
            var ttfbMs = 0
            var traceBytes = 480L

            client.newCall(request).execute().use { resp ->
                ttfbMs = ((System.nanoTime() - ttfbStartNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
                statusCode = resp.code
                val cfRay = resp.header("cf-ray")
                val serverHeader = resp.header("server").orEmpty()
                hasEdgeHeader = !cfRay.isNullOrBlank() ||
                    serverHeader.contains("cloudflare", ignoreCase = true) ||
                    !resp.header("x-served-by").isNullOrBlank()

                val body = resp.body?.string().orEmpty()
                traceBytes += body.toByteArray(Charsets.UTF_8).size.toLong()
                body.lineSequence().forEach { line ->
                    when {
                        line.startsWith("colo=") -> colo = line.removePrefix("colo=").trim()
                        line.startsWith("loc=") -> loc = line.removePrefix("loc=").trim()
                        line.startsWith("warp=") -> warp = line.removePrefix("warp=").trim()
                    }
                }
                if (colo.isEmpty() && !cfRay.isNullOrBlank() && cfRay.contains("-")) {
                    colo = cfRay.substringAfterLast("-").trim()
                }
            }

            var downloadKbps = 0
            var speedBytes = 0L
            if (measureDownload && statusCode in 200..299) {
                val speedMeasure = measureSpeedOverClient(client, port, safeHost)
                downloadKbps = speedMeasure.first
                speedBytes = speedMeasure.second
            }

            HttpTraceResult(
                statusCode = statusCode,
                colo = colo,
                location = loc,
                warp = warp,
                downloadKbps = downloadKbps,
                ttfbMs = ttfbMs,
                hasEdgeHeader = hasEdgeHeader || colo.isNotBlank(),
                bytesTransferred = traceBytes + speedBytes
            )
        } catch (e: Exception) {
            HttpTraceResult(
                statusCode = 0,
                colo = "",
                location = "",
                warp = "",
                downloadKbps = 0,
                error = e.javaClass.simpleName,
                bytesTransferred = 512L
            )
        }
    }

    private fun measureSpeedOverClient(client: OkHttpClient, port: Int, sniHost: String): Pair<Int, Long> {
        return try {
            val cleanHost = sniHost.trim()
            val speedUrl = if (port == 443 && (cleanHost.isEmpty() || cleanHost.equals("speed.cloudflare.com", ignoreCase = true))) {
                "https://speed.cloudflare.com/__down?bytes=131072"
            } else {
                "https://$cleanHost:$port/cdn-cgi/trace"
            }
            val speedReq = Request.Builder()
                .url(speedUrl)
                .header("User-Agent", "IPFounder/2.0")
                .build()
            val startNs = System.nanoTime()
            var bytesRead = 0L
            client.newCall(speedReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val stream = resp.body?.byteStream()
                    val buf = ByteArray(16384)
                    if (stream != null) {
                        while (true) {
                            val r = stream.read(buf)
                            if (r <= 0) break
                            bytesRead += r
                        }
                    }
                }
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).coerceAtLeast(1.0)
            val kbps = if (bytesRead > 0) {
                ((bytesRead / 1024.0) / (elapsedMs / 1000.0)).roundToInt()
            } else 0
            kbps to (bytesRead + 512L)
        } catch (_: Exception) {
            0 to 512L
        }
    }
}
