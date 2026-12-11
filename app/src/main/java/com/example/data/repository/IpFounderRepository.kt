package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.CidrPresetEntity
import com.example.data.local.CleanIpEntity
import com.example.data.local.ProxyNodeEntity
import com.example.data.local.ScanSessionEntity
import com.example.data.prefs.EngineSettings
import com.example.data.prefs.ScannerPreferences
import com.example.network.DeepProbeResult
import com.example.network.NetworkProbeEngine
import com.example.network.ParsedProxyNode
import com.example.network.ProbeResult
import com.example.network.ProxyConfigParser
import com.example.network.ProxyManager
import kotlinx.coroutines.flow.Flow

class IpFounderRepository(
    private val db: AppDatabase,
    val preferences: ScannerPreferences,
    val probeEngine: NetworkProbeEngine
) {
    private val cleanIpDao = db.cleanIpDao()
    private val cidrDao = db.cidrPresetDao()
    private val sessionDao = db.scanSessionDao()
    private val proxyNodeDao = db.proxyNodeDao()
    val proxyManager: ProxyManager = ProxyManager(proxyNodeDao)

    val cleanIpsFlow: Flow<List<CleanIpEntity>> = cleanIpDao.observeAll()
    val starredIpsFlow: Flow<List<CleanIpEntity>> = cleanIpDao.observeStarred()
    val cidrsFlow: Flow<List<CidrPresetEntity>> = cidrDao.observeAll()
    val sessionsFlow: Flow<List<ScanSessionEntity>> = sessionDao.observeRecent()
    val proxyNodesFlow: Flow<List<ProxyNodeEntity>> = proxyNodeDao.observeAll()
    val settingsFlow: Flow<EngineSettings> = preferences.settingsFlow

    suspend fun ensureDefaultCidrsSeeded() {
        if (cidrDao.count() == 0) {
            cidrDao.upsertAll(AppDatabase.DEFAULT_CIDR_PRESETS)
        }
    }

    suspend fun restoreDefaultCidrs() {
        cidrDao.clearBuiltIn()
        cidrDao.upsertAll(AppDatabase.DEFAULT_CIDR_PRESETS)
    }

    suspend fun getEnabledCidrs(): List<CidrPresetEntity> {
        ensureDefaultCidrsSeeded()
        return cidrDao.getEnabledOnce()
    }

    suspend fun toggleCidr(cidr: String, enabled: Boolean) = cidrDao.setEnabled(cidr, enabled)

    suspend fun addCustomCidr(cidr: String, provider: String) {
        cidrDao.upsert(
            CidrPresetEntity(
                cidr = cidr.trim(),
                provider = provider.trim().ifEmpty { "Custom" },
                enabled = true,
                isCustom = true,
                priority = 100
            )
        )
    }

    suspend fun deleteCidr(cidr: String) = cidrDao.delete(cidr)

    suspend fun saveProbeAsCleanIp(probe: ProbeResult, starred: Boolean = false) {
        val existing = cleanIpDao.getAllOnce().find { it.ip == probe.ip }
        cleanIpDao.upsert(
            CleanIpEntity(
                ip = probe.ip,
                port = probe.port,
                sni = probe.sni,
                tcpPingMs = probe.tcpPingMs,
                tlsPingMs = probe.tlsPingMs,
                httpStatusCode = probe.httpStatusCode,
                colo = probe.colo,
                downloadKbps = probe.downloadKbps,
                jitterMs = probe.jitterMs,
                lossPercent = probe.lossPercent,
                provider = probe.provider,
                isStarred = existing?.isStarred ?: starred,
                lastCheckedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleIpStar(ip: String, starred: Boolean) = cleanIpDao.setStarred(ip, starred)

    suspend fun deleteCleanIp(ip: String) = cleanIpDao.deleteByIp(ip)

    suspend fun getAllCleanIpsOnce(): List<CleanIpEntity> = cleanIpDao.getAllOnce()

    suspend fun recordSession(session: ScanSessionEntity) = sessionDao.insert(session)

    suspend fun clearSessions() = sessionDao.clearAll()

    suspend fun deepProbe(
        hostOrIp: String,
        port: Int,
        sni: String,
        timeoutMs: Int,
        tracePath: String
    ): DeepProbeResult = probeEngine.deepProbeEndpoint(hostOrIp, port, sni, timeoutMs, tracePath)

    suspend fun importParsedNodes(nodes: List<ParsedProxyNode>, sourceTag: String, replaceExisting: Boolean = false) {
        if (replaceExisting) {
            proxyNodeDao.clearAll()
        }
        val entities = nodes.map { node ->
            ProxyNodeEntity(
                rawUri = node.rawUri,
                patchedUri = node.rawUri,
                protocol = node.protocol,
                remark = node.remark,
                originalHost = node.host,
                port = node.port,
                sni = node.sni,
                transport = node.transport,
                injectedIp = null,
                latencyMs = null,
                sourceTag = sourceTag
            )
        }
        proxyNodeDao.insertAll(entities)
    }

    suspend fun updateProxyNode(node: ProxyNodeEntity) = proxyNodeDao.update(node)

    suspend fun saveManualNode(
        uri: String,
        protocol: String,
        remark: String,
        host: String,
        port: Int,
        sni: String,
        transport: String,
        cleanIp: String?
    ) {
        proxyNodeDao.insertAll(
            listOf(
                ProxyNodeEntity(
                    rawUri = uri,
                    patchedUri = uri,
                    protocol = protocol,
                    remark = remark.ifBlank { "$protocol-$host" },
                    originalHost = host,
                    port = port,
                    sni = sni.ifBlank { host },
                    transport = transport,
                    injectedIp = cleanIp,
                    latencyMs = null,
                    sourceTag = "Manual"
                )
            )
        )
    }

    suspend fun deleteProxyNode(id: Long) = proxyNodeDao.deleteById(id)

    suspend fun clearProxyNodes() = proxyNodeDao.clearAll()

    suspend fun getAllProxyNodesOnce(): List<ProxyNodeEntity> = proxyNodeDao.getAllOnce()

    suspend fun injectIpIntoAllNodes(
        cleanIp: String,
        colo: String,
        latencyMs: Int,
        happFragmentSpec: String? = null,
        cleanPort: Int? = null
    ) {
        val current = proxyNodeDao.getAllOnce()
        val updated = current.map { node ->
            val overridePort = cleanPort?.takeIf { port ->
                val nodeIsTls = node.transport.contains("TLS", ignoreCase = true) ||
                    node.transport.contains("REALITY", ignoreCase = true) ||
                    node.transport.contains("QUIC", ignoreCase = true)
                if (nodeIsTls) {
                    port in NetworkProbeEngine.CDN_TLS_PORTS
                } else {
                    port in NetworkProbeEngine.CDN_HTTP_PORTS
                }
            }
            val patched = ProxyConfigParser.injectCleanIp(
                rawUri = node.rawUri,
                cleanIp = cleanIp,
                colo = colo,
                latencyMs = latencyMs,
                overridePort = overridePort,
                happFragmentSpec = happFragmentSpec
            )
            node.copy(
                port = overridePort ?: node.port,
                patchedUri = patched,
                injectedIp = cleanIp
            )
        }
        proxyNodeDao.insertAll(updated)
    }

    suspend fun cloneFirstNodeAcrossCleanIps(
        cleanIps: List<CleanIpEntity>,
        happFragmentSpec: String? = null
    ) {
        val current = proxyNodeDao.getAllOnce()
        val base = current.firstOrNull() ?: return
        val cloned = cleanIps.take(5).map { clean ->
            val patched = ProxyConfigParser.injectCleanIp(
                rawUri = base.rawUri,
                cleanIp = clean.ip,
                colo = clean.colo,
                latencyMs = clean.tlsPingMs,
                happFragmentSpec = happFragmentSpec
            )
            ProxyNodeEntity(
                rawUri = base.rawUri,
                patchedUri = patched,
                protocol = base.protocol,
                remark = "${base.remark} [${clean.colo}-${clean.tlsPingMs}ms]",
                originalHost = base.originalHost,
                port = base.port,
                sni = base.sni,
                transport = base.transport,
                injectedIp = clean.ip,
                latencyMs = clean.tlsPingMs,
                sourceTag = "Cloned"
            )
        }
        proxyNodeDao.insertAll(cloned)
    }
}
