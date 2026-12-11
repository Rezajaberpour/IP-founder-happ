package com.example.ui.viewmodel

import android.app.Application
import android.net.TrafficStats
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.access.AccessCodeCodec
import com.example.data.local.AppDatabase
import com.example.data.local.CidrPresetEntity
import com.example.data.local.CleanIpEntity
import com.example.data.local.ProxyNodeEntity
import com.example.data.local.ScanSessionEntity
import com.example.data.prefs.AccessQuotaState
import com.example.data.prefs.EngineSettings
import com.example.data.prefs.ScannerPreferences
import com.example.data.repository.IpFounderRepository
import com.example.network.CidrUtils
import com.example.network.DeepProbeResult
import com.example.network.NetworkProbeEngine
import com.example.network.ProbeResult
import com.example.network.ProxyConfigParser
import com.example.network.SubscriptionMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

enum class ScanMode {
    ADAPTIVE_SMART,
    CDN_SWEEP,
    MULTI_PORT_RELAY
}

data class ScannerUiState(
    val isScanning: Boolean = false,
    val scanMode: ScanMode = ScanMode.ADAPTIVE_SMART,
    val probedCount: Int = 0,
    val cleanFoundCount: Int = 0,
    val activeThreads: Int = 0,
    val currentProbeIp: String = "",
    val bestLatencyMs: Int? = null,
    val recentLatencies: List<Int> = emptyList(),
    val liveResults: List<ProbeResult> = emptyList(),
    val scanCompleted: Boolean = false
)

data class PanelUiState(
    val subscriptionUrl: String = "",
    val rawInput: String = "",
    val isFetching: Boolean = false,
    val isTestingNodes: Boolean = false,
    val protocolFilter: String = "ALL",
    val onlyPatched: Boolean = false,
    val selectedCleanIp: String? = null,
    val enableHappFragment: Boolean = false,
    val applyCleanPort: Boolean = true,
    val fragmentSpec: String = "10-20,10-20,tlshello",
    val subscriptionMetadata: SubscriptionMetadata? = null
)

data class InspectorUiState(
    val targetHost: String = "104.16.132.229",
    val targetPort: String = "443",
    val targetSni: String = "speed.cloudflare.com",
    val isProbing: Boolean = false,
    val result: DeepProbeResult? = null
)

sealed interface UiEvent {
    data class ShowMessage(val message: String) : UiEvent
    data class ShowMessageRes(val resId: Int, val arg: String? = null) : UiEvent
}

class IpFounderViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: IpFounderRepository

    init {
        val db = AppDatabase.getInstance(application)
        val prefs = ScannerPreferences(application)
        val engine = NetworkProbeEngine()
        repository = IpFounderRepository(db, prefs, engine)
        viewModelScope.launch {
            repository.ensureDefaultCidrsSeeded()
        }
    }

    val settings: StateFlow<EngineSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, EngineSettings())

    val accessQuota: StateFlow<AccessQuotaState> = repository.preferences.accessQuotaFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AccessQuotaState())

    val cleanIps: StateFlow<List<CleanIpEntity>> = repository.cleanIpsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cidrs: StateFlow<List<CidrPresetEntity>> = repository.cidrsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sessions: StateFlow<List<ScanSessionEntity>> = repository.sessionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val proxyNodes: StateFlow<List<ProxyNodeEntity>> = repository.proxyNodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _scannerState = MutableStateFlow(ScannerUiState())
    val scannerState: StateFlow<ScannerUiState> = _scannerState.asStateFlow()

    private val _panelState = MutableStateFlow(PanelUiState())
    val panelState: StateFlow<PanelUiState> = _panelState.asStateFlow()

    private val _inspectorState = MutableStateFlow(InspectorUiState())
    val inspectorState: StateFlow<InspectorUiState> = _inspectorState.asStateFlow()

    private val _isReverifyingVault = MutableStateFlow(false)
    val isReverifyingVault: StateFlow<Boolean> = _isReverifyingVault.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            settings.collect { current ->
                if (_panelState.value.subscriptionUrl.isBlank() && current.subscriptionUrl.isNotBlank()) {
                    _panelState.update { it.copy(subscriptionUrl = current.subscriptionUrl) }
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(2000)
                if (accessQuota.value.isActivated) {
                    syncQuotaUsage(0L)
                }
            }
        }
    }

    private fun readCurrentUidTotalBytes(): Long {
        return try {
            val uid = Process.myUid()
            val rx = TrafficStats.getUidRxBytes(uid)
            val tx = TrafficStats.getUidTxBytes(uid)
            if (rx >= 0L && tx >= 0L) rx + tx else -1L
        } catch (_: Exception) {
            -1L
        }
    }

    private suspend fun syncQuotaUsage(engineBytesDelta: Long): AccessQuotaState {
        val updated = repository.preferences.recordNetworkUsage(
            currentUidTotalBytes = readCurrentUidTotalBytes(),
            engineBytesDelta = engineBytesDelta
        )
        if (!updated.isActivated && updated.deactivationReason == AccessQuotaState.REASON_QUOTA_EXHAUSTED) {
            if (_scannerState.value.isScanning) {
                stopScan()
            }
            _events.tryEmit(UiEvent.ShowMessageRes(R.string.access_exhausted_toast))
        }
        return updated
    }

    // --- Access Code & Quota Actions ---

    suspend fun redeemOneTimeCode(
        rawCode: String,
        invalidMsg: String,
        alreadyUsedMsg: String,
        activatedMsg: (String) -> String
    ): String? {
        val validated = AccessCodeCodec.parseAndValidate(rawCode) ?: return invalidMsg
        val redeemed = repository.preferences.redeemOneTimeCode(
            validated = validated,
            currentUidTotalBytes = readCurrentUidTotalBytes()
        )
        if (!redeemed) return alreadyUsedMsg
        val quotaFormatted = AccessCodeCodec.formatBytes(validated.quotaBytes)
        _events.emit(UiEvent.ShowMessage(activatedMsg(quotaFormatted)))
        return null
    }

    fun issueOneTimeCodeAsAdmin(
        adminPin: String,
        quotaMb: Int,
        autoActivate: Boolean,
        wrongPinMsg: String,
        activatedMsg: (String) -> String,
        onGenerated: (String) -> Unit
    ) {
        val currentHash = accessQuota.value.adminPinHash
        if (AccessCodeCodec.hashSecret(adminPin) != currentHash) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessage(wrongPinMsg)) }
            return
        }
        val code = AccessCodeCodec.generateCode(quotaMb)
        if (autoActivate) {
            viewModelScope.launch {
                val validated = AccessCodeCodec.parseAndValidate(code)
                if (validated != null) {
                    repository.preferences.redeemOneTimeCode(validated, readCurrentUidTotalBytes())
                    _events.emit(UiEvent.ShowMessage(activatedMsg(AccessCodeCodec.formatBytes(validated.quotaBytes))))
                }
            }
        }
        onGenerated(code)
    }

    fun adjustQuotaMbAsAdmin(
        adminPin: String,
        newQuotaMb: Int,
        wrongPinMsg: String,
        updatedMsg: String
    ): Boolean {
        val currentHash = accessQuota.value.adminPinHash
        if (AccessCodeCodec.hashSecret(adminPin) != currentHash) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessage(wrongPinMsg)) }
            return false
        }
        viewModelScope.launch {
            val updated = repository.preferences.updateCurrentQuotaMb(newQuotaMb)
            if (!updated.isActivated && updated.isExhausted) {
                stopScan()
                _events.emit(UiEvent.ShowMessageRes(R.string.access_exhausted_toast))
            } else {
                _events.emit(UiEvent.ShowMessage(updatedMsg))
            }
        }
        return true
    }

    fun updateAdminPin(
        currentPin: String,
        newPin: String,
        wrongPinMsg: String,
        updatedMsg: String
    ): Boolean {
        if (AccessCodeCodec.hashSecret(currentPin) != accessQuota.value.adminPinHash) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessage(wrongPinMsg)) }
            return false
        }
        if (newPin.trim().length < 4) return false
        viewModelScope.launch {
            repository.preferences.updateAdminPin(newPin)
            _events.emit(UiEvent.ShowMessage(updatedMsg))
        }
        return true
    }

    fun lockAppManually() {
        stopScan()
        viewModelScope.launch {
            repository.preferences.deactivateManually()
        }
    }

    // --- Scanner Actions ---

    fun setScanMode(mode: ScanMode) {
        if (!_scannerState.value.isScanning) {
            _scannerState.update { it.copy(scanMode = mode) }
        }
    }

    fun startOrStopScan(noCidrMessage: String) {
        if (_scannerState.value.isScanning) {
            stopScan()
            return
        }
        if (!accessQuota.value.isActivated) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessageRes(R.string.access_exhausted_toast)) }
            return
        }

        scanJob = viewModelScope.launch {
            val enabledCidrs = repository.getEnabledCidrs()
            if (enabledCidrs.isEmpty()) {
                _events.emit(UiEvent.ShowMessage(noCidrMessage))
                return@launch
            }

            val cfg = settings.value
            val mode = _scannerState.value.scanMode
            val startedAt = System.currentTimeMillis()
            val relayPorts = NetworkProbeEngine.ALL_CDN_PORTS
            val adaptivePorts = listOf(cfg.port, 443, 2053, 2083, 2087, 2096, 8443, 8080, 80).distinct()

            _scannerState.update {
                it.copy(
                    isScanning = true,
                    probedCount = 0,
                    cleanFoundCount = 0,
                    activeThreads = 0,
                    currentProbeIp = "",
                    bestLatencyMs = null,
                    recentLatencies = emptyList(),
                    liveResults = emptyList(),
                    scanCompleted = false
                )
            }

            val totalCandidatePoolSize = (cfg.targetCleanCount * 14).coerceIn(60, 320)
            val candidates = CidrUtils.sampleCandidateIps(enabledCidrs, totalCandidatePoolSize)
            val taskChannel = Channel<Pair<Int, Pair<String, String>>>(Channel.UNLIMITED)
            candidates.forEachIndexed { idx, pair -> taskChannel.trySend(idx to pair) }
            taskChannel.close()

            val stateMutex = Mutex()
            val cleanCounter = AtomicInteger(0)
            val probedCounter = AtomicInteger(0)
            val activeCounter = AtomicInteger(0)

            try {
                coroutineScope {
                    val workerCount = cfg.threads.coerceIn(1, 24)
                    val workers = List(workerCount) {
                        launch(Dispatchers.IO) {
                            for ((idx, pair) in taskChannel) {
                                if (cleanCounter.get() >= cfg.targetCleanCount || !accessQuota.value.isActivated) break
                                val (ip, provider) = pair
                                val activeNow = activeCounter.incrementAndGet()
                                val probePort = when (mode) {
                                    ScanMode.CDN_SWEEP -> cfg.port
                                    ScanMode.MULTI_PORT_RELAY -> relayPorts[idx % relayPorts.size]
                                    ScanMode.ADAPTIVE_SMART -> {
                                        if (idx % 4 == 3) adaptivePorts[idx % adaptivePorts.size] else cfg.port
                                    }
                                }

                                _scannerState.update {
                                    it.copy(activeThreads = activeNow, currentProbeIp = "$ip:$probePort")
                                }

                                val res = try {
                                    repository.probeEngine.probeEndpoint(
                                        ip = ip,
                                        port = probePort,
                                        sni = cfg.sniHost,
                                        provider = provider,
                                        timeoutMs = cfg.socketTimeoutMs,
                                        maxLatencyMs = cfg.maxLatencyMs,
                                        verifyHttpTrace = cfg.verifyHttpTrace,
                                        tracePath = cfg.tracePath
                                    )
                                } finally {
                                    activeCounter.decrementAndGet()
                                }

                                val quotaAfterProbe = syncQuotaUsage(res.bytesUsed)
                                if (!quotaAfterProbe.isActivated) {
                                    break
                                }

                                val probed = probedCounter.incrementAndGet()

                                stateMutex.withLock {
                                    val currentSpark = _scannerState.value.recentLatencies.toMutableList()
                                    val sparkValue = if (res.success) res.tlsPingMs.coerceAtLeast(1) else cfg.maxLatencyMs
                                    currentSpark.add(sparkValue)
                                    if (currentSpark.size > 32) currentSpark.removeAt(0)

                                    if (res.success) {
                                        cleanCounter.incrementAndGet()
                                        repository.saveProbeAsCleanIp(res)
                                        val updatedList = (_scannerState.value.liveResults + res)
                                            .distinctBy { "${it.ip}:${it.port}" }
                                            .sortedWith(
                                                compareBy<ProbeResult> { it.lossPercent }
                                                    .thenBy { it.tlsPingMs + it.jitterMs }
                                                    .thenByDescending { it.downloadKbps }
                                            )
                                        val bestMs = updatedList.firstOrNull()?.tlsPingMs
                                        _scannerState.update {
                                            it.copy(
                                                probedCount = probed,
                                                cleanFoundCount = updatedList.size,
                                                bestLatencyMs = bestMs,
                                                recentLatencies = currentSpark,
                                                liveResults = updatedList
                                            )
                                        }
                                        if (_panelState.value.selectedCleanIp == null) {
                                            _panelState.update { it.copy(selectedCleanIp = res.ip) }
                                        }
                                    } else {
                                        _scannerState.update {
                                            it.copy(
                                                probedCount = probed,
                                                recentLatencies = currentSpark
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    workers.forEach { it.join() }
                }
            } catch (_: CancellationException) {
                // User stopped scan cleanly
            } finally {
                val finalState = _scannerState.value
                _scannerState.update {
                    it.copy(
                        isScanning = false,
                        activeThreads = 0,
                        currentProbeIp = "",
                        scanCompleted = true
                    )
                }
                val best = finalState.liveResults.firstOrNull()
                if (finalState.probedCount > 0) {
                    withContext(NonCancellable) {
                        repository.recordSession(
                            ScanSessionEntity(
                                startedAt = startedAt,
                                mode = mode.name,
                                probedCount = finalState.probedCount,
                                cleanFoundCount = finalState.cleanFoundCount,
                                bestLatencyMs = best?.tlsPingMs ?: 0,
                                bestIp = best?.ip ?: "-",
                                bestColo = best?.colo ?: "-",
                                port = cfg.port,
                                sni = cfg.sniHost
                            )
                        )
                    }
                }
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _scannerState.update {
            it.copy(isScanning = false, activeThreads = 0, currentProbeIp = "")
        }
    }

    fun toggleStarIp(ip: String, currentlyStarred: Boolean) {
        viewModelScope.launch {
            repository.toggleIpStar(ip, !currentlyStarred)
        }
    }

    fun starCleanProbe(probe: ProbeResult, toastMsg: String) {
        viewModelScope.launch {
            repository.saveProbeAsCleanIp(probe, starred = true)
            repository.toggleIpStar(probe.ip, true)
            _events.emit(UiEvent.ShowMessage(toastMsg))
        }
    }

    fun injectCleanProbeIntoPanel(probe: ProbeResult, toastMsg: String) {
        viewModelScope.launch {
            repository.saveProbeAsCleanIp(probe, starred = false)
            _panelState.update { it.copy(selectedCleanIp = probe.ip) }
            val frag = if (_panelState.value.enableHappFragment) _panelState.value.fragmentSpec else null
            val cleanPort = if (_panelState.value.applyCleanPort) probe.port else null
            repository.injectIpIntoAllNodes(probe.ip, probe.colo, probe.tlsPingMs, happFragmentSpec = frag, cleanPort = cleanPort)
            _events.emit(UiEvent.ShowMessage(toastMsg))
        }
    }

    // --- Settings Updates ---

    fun updateSniHost(value: String) = viewModelScope.launch { repository.preferences.updateSniHost(value) }
    fun updatePort(value: Int) = viewModelScope.launch { repository.preferences.updatePort(value) }
    fun updateThreads(value: Int) = viewModelScope.launch { repository.preferences.updateThreads(value) }
    fun updateTargetCount(value: Int) = viewModelScope.launch { repository.preferences.updateTargetCount(value) }
    fun updateMaxLatency(value: Int) = viewModelScope.launch { repository.preferences.updateMaxLatency(value) }
    fun updateSocketTimeout(value: Int) = viewModelScope.launch { repository.preferences.updateSocketTimeout(value) }
    fun updateVerifyHttpTrace(value: Boolean) = viewModelScope.launch { repository.preferences.updateVerifyHttpTrace(value) }
    fun updateTracePath(value: String) = viewModelScope.launch { repository.preferences.updateTracePath(value) }
    fun toggleLanguage() = viewModelScope.launch {
        val next = if (settings.value.languageCode == "fa") "en" else "fa"
        repository.preferences.updateLanguageCode(next)
    }
    fun setLanguage(code: String) = viewModelScope.launch { repository.preferences.updateLanguageCode(code) }

    // --- Panel & Happ Actions ---

    fun updateSubscriptionUrlInput(url: String) {
        _panelState.update { it.copy(subscriptionUrl = url) }
    }

    fun updateRawConfigInput(raw: String) {
        _panelState.update { it.copy(rawInput = raw) }
    }

    fun setProtocolFilter(protocol: String) {
        _panelState.update { it.copy(protocolFilter = protocol) }
    }

    fun toggleOnlyPatched() {
        _panelState.update { it.copy(onlyPatched = !it.onlyPatched) }
    }

    fun selectCleanIpForPanel(ip: String) {
        _panelState.update { it.copy(selectedCleanIp = ip) }
    }

    fun toggleHappFragment(enabled: Boolean) {
        _panelState.update { it.copy(enableHappFragment = enabled) }
    }

    fun fetchSubscription(
        errorPrefix: (String) -> String,
        successMsg: (Int) -> String,
        ipAppliedMsg: (String) -> String = { "Clean IP: $it" },
        invalidInputMsg: String = "Invalid link or URI"
    ) {
        val raw = _panelState.value.subscriptionUrl.trim()
        if (raw.isBlank()) return
        if (!accessQuota.value.isActivated) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessageRes(R.string.access_exhausted_toast)) }
            return
        }
        viewModelScope.launch {
            // If user entered a bare IPv4 address (e.g. 172.67.109.83), apply it as active Clean IP instead of failing HTTP fetch
            if (CidrUtils.ipToLong(raw) != null) {
                _panelState.update { it.copy(selectedCleanIp = raw) }
                val frag = if (_panelState.value.enableHappFragment) _panelState.value.fragmentSpec else null
                if (repository.getAllProxyNodesOnce().isNotEmpty()) {
                    repository.injectIpIntoAllNodes(raw, "CDN", 0, happFragmentSpec = frag)
                }
                _events.emit(UiEvent.ShowMessage(ipAppliedMsg(raw)))
                return@launch
            }

            _panelState.update { it.copy(isFetching = true) }
            repository.preferences.updateSubscriptionUrl(raw)
            val result = ProxyConfigParser.fetchSubscription(raw)
            result.fold(
                onSuccess = { fetched ->
                    syncQuotaUsage(fetched.bytesTransferred)
                    repository.importParsedNodes(fetched.nodes, sourceTag = "Sub", replaceExisting = false)
                    _panelState.update {
                        it.copy(
                            isFetching = false,
                            subscriptionMetadata = fetched.metadata ?: it.subscriptionMetadata
                        )
                    }
                    _events.emit(UiEvent.ShowMessage(successMsg(fetched.nodes.size)))
                },
                onFailure = { err ->
                    if (err !is IllegalArgumentException) {
                        syncQuotaUsage(512L)
                    }
                    _panelState.update { it.copy(isFetching = false) }
                    val detail = if (err is IllegalArgumentException) invalidInputMsg else (err.message ?: invalidInputMsg)
                    _events.emit(UiEvent.ShowMessage(errorPrefix(detail)))
                }
            )
        }
    }

    fun parseRawConfigs(successMsg: (Int) -> String, errorMsg: String) {
        val raw = _panelState.value.rawInput.trim()
        if (raw.isBlank()) return
        viewModelScope.launch {
            val parsed = ProxyConfigParser.parseRawPayload(raw)
            val meta = ProxyConfigParser.parseBodyMetadata(raw)
            if (parsed.isEmpty()) {
                _events.emit(UiEvent.ShowMessage(errorMsg))
            } else {
                repository.importParsedNodes(parsed, sourceTag = "Paste", replaceExisting = false)
                _panelState.update {
                    it.copy(
                        rawInput = "",
                        subscriptionMetadata = meta ?: it.subscriptionMetadata
                    )
                }
                _events.emit(UiEvent.ShowMessage(successMsg(parsed.size)))
            }
        }
    }

    fun injectSelectedCleanIpIntoAll(noCleanIpMsg: String, injectedMsg: String) {
        viewModelScope.launch {
            val allClean = repository.getAllCleanIpsOnce()
            val selectedIp = _panelState.value.selectedCleanIp
            val chosen = allClean.find { it.ip == selectedIp } ?: allClean.firstOrNull()
            if (chosen == null) {
                _events.emit(UiEvent.ShowMessage(noCleanIpMsg))
                return@launch
            }
            _panelState.update { it.copy(selectedCleanIp = chosen.ip) }
            val frag = if (_panelState.value.enableHappFragment) _panelState.value.fragmentSpec else null
            val cleanPort = if (_panelState.value.applyCleanPort) chosen.port else null
            repository.injectIpIntoAllNodes(chosen.ip, chosen.colo, chosen.tlsPingMs, happFragmentSpec = frag, cleanPort = cleanPort)
            _events.emit(UiEvent.ShowMessage(injectedMsg))
        }
    }

    fun cloneAcrossTopCleanIps(noCleanIpMsg: String, doneMsg: String) {
        viewModelScope.launch {
            val topClean = repository.getAllCleanIpsOnce()
            if (topClean.isEmpty()) {
                _events.emit(UiEvent.ShowMessage(noCleanIpMsg))
                return@launch
            }
            val frag = if (_panelState.value.enableHappFragment) _panelState.value.fragmentSpec else null
            repository.cloneFirstNodeAcrossCleanIps(topClean, happFragmentSpec = frag)
            _events.emit(UiEvent.ShowMessage(doneMsg))
        }
    }

    fun pingAllNodes() {
        if (!accessQuota.value.isActivated) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessageRes(R.string.access_exhausted_toast)) }
            return
        }
        viewModelScope.launch {
            val nodes = repository.getAllProxyNodesOnce()
            if (nodes.isEmpty()) return@launch
            _panelState.update { it.copy(isTestingNodes = true) }
            val sem = Semaphore(8)
            coroutineScope {
                nodes.map { node ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            if (!accessQuota.value.isActivated) return@withPermit
                            val targetHost = node.injectedIp ?: node.originalHost
                            val manual = com.example.network.HappIntegrationHelper.parseToManualConfig(node.patchedUri)
                            val ms = repository.probeEngine.verifyNodeRoute(
                                host = targetHost,
                                port = node.port,
                                sni = node.sni,
                                transport = node.transport,
                                wsHost = manual.host,
                                wsPath = manual.path,
                                timeoutMs = 3000
                            )
                            syncQuotaUsage(2048L)
                            repository.updateProxyNode(node.copy(latencyMs = ms ?: -1))
                        }
                    }
                }.awaitAll()
            }
            _panelState.update { it.copy(isTestingNodes = false) }
        }
    }

    fun deleteProxyNode(id: Long) = viewModelScope.launch { repository.deleteProxyNode(id) }
    fun clearProxyNodes() = viewModelScope.launch { repository.clearProxyNodes() }

    fun saveManualHappConfig(
        config: com.example.network.HappManualConfig,
        savedMsg: String
    ) {
        viewModelScope.launch {
            val uri = com.example.network.HappIntegrationHelper.buildUriFromManualConfig(config)
            val portInt = config.port.trim().toIntOrNull()?.coerceIn(1, 65535) ?: 443
            val transportLabel = buildString {
                append(config.network.uppercase())
                if (config.tlsMode != "none" && config.tlsMode.isNotBlank()) {
                    append("+${config.tlsMode.uppercase()}")
                }
                if (config.fragmentSpec.isNotBlank()) append("+FRAG")
            }
            val cleanIpMatch = cleanIps.value.any { it.ip == config.serverAddress.trim() }
            repository.saveManualNode(
                uri = uri,
                protocol = config.protocol.name,
                remark = config.name,
                host = config.serverAddress.trim().ifBlank { "104.16.132.229" },
                port = portInt,
                sni = config.sni.ifBlank { config.host },
                transport = transportLabel,
                cleanIp = if (cleanIpMatch) config.serverAddress.trim() else null
            )
            _events.emit(UiEvent.ShowMessage(savedMsg))
        }
    }

    // --- Inspector & CIDR Actions ---

    fun updateInspectorHost(host: String) = _inspectorState.update { it.copy(targetHost = host) }
    fun updateInspectorPort(port: String) = _inspectorState.update { it.copy(targetPort = port.filter { c -> c.isDigit() }) }
    fun updateInspectorSni(sni: String) = _inspectorState.update { it.copy(targetSni = sni) }

    fun inspectIpDirectly(ip: String, port: Int, sni: String) {
        _inspectorState.update {
            it.copy(targetHost = ip, targetPort = port.toString(), targetSni = sni)
        }
        runDeepProbe()
    }

    fun runDeepProbe() {
        if (!accessQuota.value.isActivated) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessageRes(R.string.access_exhausted_toast)) }
            return
        }
        val st = _inspectorState.value
        val host = st.targetHost.trim()
        if (host.isEmpty()) return
        val port = st.targetPort.toIntOrNull()?.coerceIn(1, 65535) ?: 443
        val cfg = settings.value
        val sni = st.targetSni.trim().ifEmpty { cfg.sniHost }

        viewModelScope.launch {
            _inspectorState.update { it.copy(isProbing = true) }
            val result = repository.deepProbe(
                hostOrIp = host,
                port = port,
                sni = sni,
                timeoutMs = cfg.socketTimeoutMs,
                tracePath = cfg.tracePath
            )
            syncQuotaUsage(result.bytesUsed)
            _inspectorState.update { it.copy(isProbing = false, result = result) }
        }
    }

    fun toggleCidr(cidr: String, enabled: Boolean) = viewModelScope.launch {
        repository.toggleCidr(cidr, enabled)
    }

    fun addCustomCidr(cidr: String, provider: String, invalidMsg: String): Boolean {
        if (!CidrUtils.isValidCidr(cidr)) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessage(invalidMsg)) }
            return false
        }
        viewModelScope.launch {
            repository.addCustomCidr(cidr, provider)
        }
        return true
    }

    fun importCidrsFromText(content: String, addedToast: (Int) -> String) {
        viewModelScope.launch {
            val validCidrs = content.lineSequence()
                .map { it.trim().substringBefore(" ").substringBefore(",") }
                .filter { CidrUtils.isValidCidr(it) }
                .distinct()
                .toList()
            validCidrs.forEach { cidr ->
                repository.addCustomCidr(cidr, "Imported")
            }
            if (validCidrs.isNotEmpty()) {
                _events.emit(UiEvent.ShowMessage(addedToast(validCidrs.size)))
            }
        }
    }

    fun deleteCidr(cidr: String) = viewModelScope.launch { repository.deleteCidr(cidr) }
    fun restoreDefaultCidrs() = viewModelScope.launch { repository.restoreDefaultCidrs() }

    // --- Vault Actions ---

    fun reverifyAllSavedIps() {
        if (!accessQuota.value.isActivated) {
            viewModelScope.launch { _events.emit(UiEvent.ShowMessageRes(R.string.access_exhausted_toast)) }
            return
        }
        viewModelScope.launch {
            val allIps = repository.getAllCleanIpsOnce()
            if (allIps.isEmpty()) return@launch
            _isReverifyingVault.value = true
            val cfg = settings.value
            val sem = Semaphore(6)
            coroutineScope {
                allIps.map { entity ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            if (!accessQuota.value.isActivated) return@withPermit
                            val res = repository.probeEngine.probeEndpoint(
                                ip = entity.ip,
                                port = entity.port,
                                sni = entity.sni.ifEmpty { cfg.sniHost },
                                provider = entity.provider,
                                timeoutMs = cfg.socketTimeoutMs,
                                maxLatencyMs = cfg.maxLatencyMs * 2,
                                verifyHttpTrace = cfg.verifyHttpTrace,
                                tracePath = cfg.tracePath
                            )
                            syncQuotaUsage(res.bytesUsed)
                            if (res.success) {
                                repository.saveProbeAsCleanIp(res, starred = entity.isStarred)
                            } else {
                                repository.saveProbeAsCleanIp(
                                    res.copy(tlsPingMs = 9999, tcpPingMs = 9999, colo = "FAIL"),
                                    starred = entity.isStarred
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
            _isReverifyingVault.value = false
        }
    }

    fun deleteSavedIp(ip: String) = viewModelScope.launch { repository.deleteCleanIp(ip) }
    fun clearScanSessions() = viewModelScope.launch { repository.clearSessions() }
}
