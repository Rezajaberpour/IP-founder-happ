package com.example.network

import android.content.Context
import android.util.Base64
import com.example.data.local.AppDatabase
import com.example.data.local.ProxyNodeDao
import com.example.data.local.ProxyNodeEntity
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import java.net.URLDecoder

enum class ProxyValidationError {
    EMPTY_INPUT,
    UNSUPPORTED_FORMAT,
    INVALID_HOST,
    INVALID_PORT,
    MISSING_CREDENTIAL,
    INVALID_UUID,
    MISSING_REALITY_PUBLIC_KEY,
    INVALID_HEADERS_JSON,
    INVALID_FINALMASK_JSON
}

enum class ProxyValidationWarning {
    MISSING_SNI,
    PLAINTEXT_SECURITY,
    ALLOW_INSECURE_ENABLED
}

data class ProxyValidationResult(
    val isValid: Boolean,
    val normalizedInput: String,
    val parsedNode: ParsedProxyNode? = null,
    val errors: List<ProxyValidationError> = emptyList(),
    val warnings: List<ProxyValidationWarning> = emptyList()
)

data class ProxyImportSummary(
    val totalDetected: Int,
    val savedCount: Int,
    val skippedInvalidCount: Int,
    val skippedDuplicateCount: Int,
    val savedNodes: List<ProxyNodeEntity>,
    val rejectedEntries: List<Pair<String, List<ProxyValidationError>>> = emptyList()
)

/**
 * Coordinates parsing, structural validation, Clean-IP patching, and local Room persistence
 * for VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, SOCKS, WireGuard, and Xray JSON configs.
 */
class ProxyManager(
    private val proxyNodeDao: ProxyNodeDao
) {
    val storedConfigs: Flow<List<ProxyNodeEntity>> = proxyNodeDao.observeAll()

    fun parse(rawInput: String): List<ParsedProxyNode> =
        ProxyConfigParser.parseRawPayload(rawInput)

    fun parseSingle(configString: String): ParsedProxyNode? {
        val normalized = normalizeSingleInput(configString)
        if (normalized.isEmpty()) return null
        if (normalized.startsWith("{")) {
            return ProxyConfigParser.parseRawPayload(normalized).firstOrNull()
        }
        return ProxyConfigParser.parseSingleUri(normalized)
    }

    fun toManualConfig(configString: String): HappManualConfig {
        val normalized = normalizeSingleInput(configString)
        val uri = if (normalized.startsWith("{")) {
            ProxyConfigParser.parseRawPayload(normalized).firstOrNull()?.rawUri ?: normalized
        } else {
            normalized
        }
        return HappIntegrationHelper.parseToManualConfig(uri)
    }

    fun validate(configString: String): ProxyValidationResult {
        val normalized = normalizeSingleInput(configString)
        if (normalized.isEmpty()) {
            return ProxyValidationResult(
                isValid = false,
                normalizedInput = normalized,
                errors = listOf(ProxyValidationError.EMPTY_INPUT)
            )
        }

        if (normalized.startsWith("{")) {
            return validateJsonConfig(normalized)
        }

        val parsed = ProxyConfigParser.parseSingleUri(normalized)
            ?: return ProxyValidationResult(
                isValid = false,
                normalizedInput = normalized,
                errors = listOf(ProxyValidationError.UNSUPPORTED_FORMAT)
            )

        val errors = mutableListOf<ProxyValidationError>()
        val warnings = mutableListOf<ProxyValidationWarning>()

        if (parsed.protocol == "VMESS") {
            validateVmess(normalized, parsed, errors, warnings)
        } else if (parsed.protocol == "SS") {
            validateShadowsocks(normalized, parsed, errors)
        } else {
            validateAuthorityScheme(normalized, parsed, errors, warnings)
        }

        return ProxyValidationResult(
            isValid = errors.isEmpty(),
            normalizedInput = normalized,
            parsedNode = parsed,
            errors = errors.distinct(),
            warnings = warnings.distinct()
        )
    }

    suspend fun getAllStored(): List<ProxyNodeEntity> = proxyNodeDao.getAllOnce()

    suspend fun getById(id: Long): ProxyNodeEntity? = proxyNodeDao.getById(id)

    suspend fun saveConfig(
        configString: String,
        sourceTag: String = "Local",
        deduplicate: Boolean = true
    ): Result<ProxyNodeEntity> {
        val validation = validate(configString)
        if (!validation.isValid || validation.parsedNode == null) {
            return Result.failure(
                IllegalArgumentException("Invalid proxy configuration: ${validation.errors.joinToString()}")
            )
        }

        val parsed = validation.parsedNode
        if (deduplicate) {
            val existing = proxyNodeDao.getAllOnce().firstOrNull { it.rawUri == parsed.rawUri }
            if (existing != null) {
                return Result.success(existing)
            }
        }

        val entity = toEntity(parsed, sourceTag)
        val rowId = proxyNodeDao.insert(entity)
        val saved = proxyNodeDao.getById(rowId) ?: entity.copy(id = rowId)
        return Result.success(saved)
    }

    suspend fun importConfigs(
        rawPayload: String,
        sourceTag: String = "Import",
        replaceExisting: Boolean = false,
        deduplicate: Boolean = true
    ): ProxyImportSummary {
        if (replaceExisting) {
            proxyNodeDao.clearAll()
        }

        val candidates = extractCandidateLinesOrJson(rawPayload)
        val existingUris = if (deduplicate) {
            proxyNodeDao.getAllOnce().mapTo(mutableSetOf()) { it.rawUri }
        } else {
            mutableSetOf()
        }

        val toInsert = mutableListOf<ProxyNodeEntity>()
        val rejected = mutableListOf<Pair<String, List<ProxyValidationError>>>()
        var duplicateCount = 0

        for (candidate in candidates) {
            val validation = validate(candidate)
            val node = validation.parsedNode
            if (!validation.isValid || node == null) {
                rejected.add(candidate to validation.errors)
                continue
            }
            if (deduplicate && !existingUris.add(node.rawUri)) {
                duplicateCount++
                continue
            }
            toInsert.add(toEntity(node, sourceTag))
        }

        if (toInsert.isNotEmpty()) {
            proxyNodeDao.insertAll(toInsert)
        }

        val savedEntities = if (toInsert.isEmpty()) {
            emptyList()
        } else {
            val targetRawUris = toInsert.map { it.rawUri }.toSet()
            proxyNodeDao.getAllOnce().filter { it.rawUri in targetRawUris }
        }

        return ProxyImportSummary(
            totalDetected = candidates.size,
            savedCount = toInsert.size,
            skippedInvalidCount = rejected.size,
            skippedDuplicateCount = duplicateCount,
            savedNodes = savedEntities,
            rejectedEntries = rejected
        )
    }

    suspend fun injectCleanIp(
        nodeId: Long,
        cleanIp: String,
        colo: String = "CDN",
        latencyMs: Int = 0,
        happFragmentSpec: String? = null
    ): Result<ProxyNodeEntity> {
        val cleanTrimmed = cleanIp.trim()
        if (CidrUtils.ipToLong(cleanTrimmed) == null && !isValidHostname(cleanTrimmed)) {
            return Result.failure(IllegalArgumentException("Invalid clean IP or hostname: $cleanIp"))
        }
        val existing = proxyNodeDao.getById(nodeId)
            ?: return Result.failure(NoSuchElementException("Proxy node $nodeId not found"))

        val patchedUri = ProxyConfigParser.injectCleanIp(
            rawUri = existing.rawUri,
            cleanIp = cleanTrimmed,
            colo = colo,
            latencyMs = latencyMs,
            happFragmentSpec = happFragmentSpec
        )
        val updated = existing.copy(
            patchedUri = patchedUri,
            injectedIp = cleanTrimmed,
            latencyMs = if (latencyMs > 0) latencyMs else existing.latencyMs
        )
        proxyNodeDao.update(updated)
        return Result.success(updated)
    }

    suspend fun deleteConfig(nodeId: Long) = proxyNodeDao.deleteById(nodeId)

    suspend fun clearAll() = proxyNodeDao.clearAll()

    suspend fun exportAllAsUris(usePatched: Boolean = true): String {
        return proxyNodeDao.getAllOnce()
            .joinToString("\n") { if (usePatched) it.patchedUri else it.rawUri }
    }

    suspend fun exportAsBase64Subscription(usePatched: Boolean = true): String {
        val uris = proxyNodeDao.getAllOnce().map { if (usePatched) it.patchedUri else it.rawUri }
        return ProxyConfigParser.encodeAsBase64Subscription(uris)
    }

    suspend fun exportAsHappDocument(
        profileTitle: String = "IP Founder Clean",
        usePatched: Boolean = true
    ): String {
        val uris = proxyNodeDao.getAllOnce().map { if (usePatched) it.patchedUri else it.rawUri }
        return ProxyConfigParser.buildHappExportDocument(uris, profileTitle)
    }

    private fun validateJsonConfig(normalizedJson: String): ProxyValidationResult {
        val root = runCatching { JSONObject(normalizedJson) }.getOrNull()
            ?: return ProxyValidationResult(
                isValid = false,
                normalizedInput = normalizedJson,
                errors = listOf(ProxyValidationError.UNSUPPORTED_FORMAT)
            )
        val parsedList = ProxyConfigParser.parseRawPayload(root.toString())
        val firstNode = parsedList.firstOrNull()
            ?: return ProxyValidationResult(
                isValid = false,
                normalizedInput = normalizedJson,
                errors = listOf(ProxyValidationError.UNSUPPORTED_FORMAT)
            )
        return validate(firstNode.rawUri).copy(normalizedInput = normalizedJson)
    }

    private fun validateAuthorityScheme(
        uri: String,
        parsed: ParsedProxyNode,
        errors: MutableList<ProxyValidationError>,
        warnings: MutableList<ProxyValidationWarning>
    ) {
        val bodyAndRemark = uri.substringAfter("://")
        val mainPart = bodyAndRemark.substringBefore('#')
        val authHostPort = mainPart.substringBefore('?')
        val query = mainPart.substringAfter('?', "")

        val atIdx = authHostPort.lastIndexOf('@')
        val credential = if (atIdx >= 0) authHostPort.substring(0, atIdx).trim() else ""
        val rawHostPort = if (atIdx >= 0) authHostPort.substring(atIdx + 1).trimEnd('/') else ""

        validateRawHostAndPort(rawHostPort, parsed.port, errors)

        if (parsed.protocol == "VLESS") {
            if (credential.isBlank()) {
                errors.add(ProxyValidationError.MISSING_CREDENTIAL)
            } else if (!UUID_REGEX.matches(credential)) {
                errors.add(ProxyValidationError.INVALID_UUID)
            }
        } else if (parsed.protocol in listOf("TROJAN", "HY2", "TUIC", "WIREGUARD")) {
            if (credential.isBlank()) {
                errors.add(ProxyValidationError.MISSING_CREDENTIAL)
            }
        }

        val qMap = parseQueryMap(query)
        val security = qMap["security"]?.lowercase().orEmpty()
        val network = qMap["type"]?.lowercase().orEmpty()

        if (security == "reality" && qMap["pbk"].isNullOrBlank()) {
            errors.add(ProxyValidationError.MISSING_REALITY_PUBLIC_KEY)
        }
        if ((security == "tls" || security == "reality") &&
            qMap["sni"].isNullOrBlank() &&
            qMap["host"].isNullOrBlank() &&
            CidrUtils.ipToLong(parsed.host) != null
        ) {
            warnings.add(ProxyValidationWarning.MISSING_SNI)
        }
        if ((security.isEmpty() || security == "none") && parsed.protocol in listOf("VLESS", "TROJAN")) {
            warnings.add(ProxyValidationWarning.PLAINTEXT_SECURITY)
        }
        if (qMap["allowinsecure"] == "1" || qMap["insecure"] == "1") {
            warnings.add(ProxyValidationWarning.ALLOW_INSECURE_ENABLED)
        }

        val rawHeaders = qMap["headers"]?.trim()
        if (network == "ws" && !rawHeaders.isNullOrEmpty() && !HappIntegrationHelper.isValidFinalMaskJson(rawHeaders)) {
            errors.add(ProxyValidationError.INVALID_HEADERS_JSON)
        }

        val rawFinalMask = qMap["finalmask"]?.trim()
        if (!rawFinalMask.isNullOrEmpty() && !HappIntegrationHelper.isValidFinalMaskJson(rawFinalMask)) {
            errors.add(ProxyValidationError.INVALID_FINALMASK_JSON)
        }
    }

    private fun validateVmess(
        uri: String,
        parsed: ParsedProxyNode,
        errors: MutableList<ProxyValidationError>,
        warnings: MutableList<ProxyValidationWarning>
    ) {
        val b64 = uri.substringAfter("://").trim()
        val decoded = decodeBase64Flexible(b64)
        val obj = decoded?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (obj == null) {
            errors.add(ProxyValidationError.UNSUPPORTED_FORMAT)
            return
        }

        val add = obj.optString("add").trim()
        if (!isValidHostOrIp(add)) {
            errors.add(ProxyValidationError.INVALID_HOST)
        }

        val rawPortStr = obj.opt("port")?.toString()?.trim().orEmpty()
        val portNum = rawPortStr.toIntOrNull()
        if (portNum == null || portNum !in 1..65535) {
            errors.add(ProxyValidationError.INVALID_PORT)
        }

        val id = obj.optString("id").trim()
        if (id.isBlank()) {
            errors.add(ProxyValidationError.MISSING_CREDENTIAL)
        } else if (!UUID_REGEX.matches(id)) {
            errors.add(ProxyValidationError.INVALID_UUID)
        }

        val tls = obj.optString("tls").lowercase()
        if (tls == "tls" && obj.optString("sni").isBlank() && obj.optString("host").isBlank() && CidrUtils.ipToLong(parsed.host) != null) {
            warnings.add(ProxyValidationWarning.MISSING_SNI)
        }
        if (tls.isBlank() || tls == "none") {
            warnings.add(ProxyValidationWarning.PLAINTEXT_SECURITY)
        }
    }

    private fun validateShadowsocks(
        uri: String,
        parsed: ParsedProxyNode,
        errors: MutableList<ProxyValidationError>
    ) {
        val mainPart = uri.substringAfter("://").substringBefore('#').substringBefore('?')
        val decodedFull = if (mainPart.contains('@')) mainPart else decodeBase64Flexible(mainPart).orEmpty()
        if (!decodedFull.contains('@')) {
            errors.add(ProxyValidationError.MISSING_CREDENTIAL)
            return
        }
        val userInfo = decodedFull.substringBeforeLast('@')
        val hostPort = decodedFull.substringAfterLast('@').trimEnd('/')
        if (userInfo.isBlank()) {
            errors.add(ProxyValidationError.MISSING_CREDENTIAL)
        } else if (!userInfo.contains(':')) {
            val decodedCreds = decodeBase64Flexible(userInfo)
            if (decodedCreds.isNullOrBlank() || !decodedCreds.contains(':')) {
                errors.add(ProxyValidationError.MISSING_CREDENTIAL)
            }
        }
        validateRawHostAndPort(hostPort, parsed.port, errors)
    }

    private fun validateRawHostAndPort(
        rawHostPort: String,
        parsedPort: Int,
        errors: MutableList<ProxyValidationError>
    ) {
        if (rawHostPort.isBlank()) {
            errors.add(ProxyValidationError.INVALID_HOST)
            errors.add(ProxyValidationError.INVALID_PORT)
            return
        }

        val hostPart: String
        val rawPortPart: String?
        if (rawHostPort.startsWith("[")) {
            val endBracket = rawHostPort.indexOf(']')
            if (endBracket <= 1) {
                errors.add(ProxyValidationError.INVALID_HOST)
                return
            }
            hostPart = rawHostPort.substring(1, endBracket)
            rawPortPart = if (rawHostPort.length > endBracket + 1) {
                if (rawHostPort[endBracket + 1] == ':') rawHostPort.substring(endBracket + 2) else ""
            } else null
        } else {
            val colonIdx = rawHostPort.lastIndexOf(':')
            if (colonIdx >= 0) {
                hostPart = rawHostPort.substring(0, colonIdx)
                rawPortPart = rawHostPort.substring(colonIdx + 1)
            } else {
                hostPart = rawHostPort
                rawPortPart = null
            }
        }

        if (!isValidHostOrIp(hostPart)) {
            errors.add(ProxyValidationError.INVALID_HOST)
        }
        if (rawPortPart != null) {
            val numericPort = rawPortPart.toIntOrNull()
            if (numericPort == null || numericPort !in 1..65535) {
                errors.add(ProxyValidationError.INVALID_PORT)
            }
        } else if (parsedPort !in 1..65535) {
            errors.add(ProxyValidationError.INVALID_PORT)
        }
    }

    private fun normalizeSingleInput(raw: String): String {
        var trimmed = raw.trim()
        if (trimmed.startsWith("happ://add/", ignoreCase = true)) {
            trimmed = trimmed.substringAfter("happ://add/").trim()
        }
        return trimmed
    }

    private fun extractCandidateLinesOrJson(rawPayload: String): List<String> {
        val trimmed = rawPayload.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("{")) return listOf(trimmed)

        val maybeDecoded = decodeBase64Flexible(trimmed) ?: trimmed
        if (maybeDecoded.trim().startsWith("{")) return listOf(maybeDecoded.trim())

        return maybeDecoded.lineSequence()
            .map { normalizeSingleInput(it) }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
    }

    private fun toEntity(parsed: ParsedProxyNode, sourceTag: String): ProxyNodeEntity {
        return ProxyNodeEntity(
            rawUri = parsed.rawUri,
            patchedUri = parsed.rawUri,
            protocol = parsed.protocol,
            remark = parsed.remark,
            originalHost = parsed.host,
            port = parsed.port,
            sni = parsed.sni,
            transport = parsed.transport,
            injectedIp = null,
            latencyMs = null,
            sourceTag = sourceTag
        )
    }

    private fun isValidHostOrIp(host: String): Boolean {
        val h = host.trim()
        if (h.isEmpty() || h.contains(" ")) return false
        if (CidrUtils.ipToLong(h) != null) return true
        if (h.contains(':') && h.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' }) {
            return true
        }
        return isValidHostname(h)
    }

    private fun isValidHostname(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        return HOSTNAME_REGEX.matches(host)
    }

    private fun parseQueryMap(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = pair.substring(0, idx).lowercase()
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
                k to v
            } else null
        }.toMap()
    }

    private fun decodeBase64Flexible(input: String): String? {
        val compact = input.replace("\\s".toRegex(), "")
        if (compact.length < 4) return null
        val flagsList = listOf(
            Base64.DEFAULT,
            Base64.URL_SAFE or Base64.NO_PADDING,
            Base64.NO_PADDING
        )
        for (flags in flagsList) {
            try {
                val bytes = Base64.decode(compact, flags)
                return String(bytes, Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }
        return null
    }

    companion object {
        private val UUID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        private val HOSTNAME_REGEX =
            Regex("^(?=.{1,253}$)(?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\\.)*[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$")

        fun create(context: Context): ProxyManager {
            val dao = AppDatabase.getInstance(context).proxyNodeDao()
            return ProxyManager(dao)
        }
    }
}
