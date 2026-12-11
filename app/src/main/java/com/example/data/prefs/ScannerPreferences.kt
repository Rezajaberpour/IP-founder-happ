package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.access.AccessCodeCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ip_founder_settings")

data class EngineSettings(
    val sniHost: String = "speed.cloudflare.com",
    val port: Int = 443,
    val threads: Int = 10,
    val targetCleanCount: Int = 12,
    val maxLatencyMs: Int = 450,
    val socketTimeoutMs: Int = 2200,
    val verifyHttpTrace: Boolean = true,
    val tracePath: String = "/cdn-cgi/trace",
    val subscriptionUrl: String = "",
    val languageCode: String = "fa"
)

data class AccessQuotaState(
    val isActivated: Boolean = false,
    val activeCodeMask: String = "",
    val quotaLimitBytes: Long = 0L,
    val trafficStatsUsedBytes: Long = 0L,
    val engineFallbackUsedBytes: Long = 0L,
    val lastUidTotalBytes: Long = -1L,
    val usedCodeCount: Int = 0,
    val adminPinHash: String = AccessCodeCodec.DEFAULT_ADMIN_PIN_HASH,
    val deactivationReason: String = REASON_NEEDS_CODE
) {
    companion object {
        const val REASON_NEEDS_CODE = "NEEDS_CODE"
        const val REASON_QUOTA_EXHAUSTED = "QUOTA_EXHAUSTED"
        const val REASON_MANUAL_LOCK = "MANUAL_LOCK"
    }

    val effectiveUsedBytes: Long
        get() = maxOf(trafficStatsUsedBytes, engineFallbackUsedBytes).coerceAtLeast(0L)

    val remainingBytes: Long
        get() = (quotaLimitBytes - effectiveUsedBytes).coerceAtLeast(0L)

    val isExhausted: Boolean
        get() = quotaLimitBytes > 0L && effectiveUsedBytes >= quotaLimitBytes

    val progressFraction: Float
        get() = if (quotaLimitBytes <= 0L) 0f else (effectiveUsedBytes.toFloat() / quotaLimitBytes.toFloat()).coerceIn(0f, 1f)
}

class ScannerPreferences(private val context: Context) {
    private object Keys {
        val SNI_HOST = stringPreferencesKey("sni_host")
        val PORT = intPreferencesKey("port")
        val THREADS = intPreferencesKey("threads")
        val TARGET_CLEAN_COUNT = intPreferencesKey("target_clean_count")
        val MAX_LATENCY_MS = intPreferencesKey("max_latency_ms")
        val SOCKET_TIMEOUT_MS = intPreferencesKey("socket_timeout_ms")
        val VERIFY_HTTP_TRACE = booleanPreferencesKey("verify_http_trace")
        val TRACE_PATH = stringPreferencesKey("trace_path")
        val SUBSCRIPTION_URL = stringPreferencesKey("subscription_url")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")

        val ACCESS_ACTIVATED = booleanPreferencesKey("access_activated")
        val ACTIVE_CODE_MASK = stringPreferencesKey("active_code_mask")
        val QUOTA_LIMIT_BYTES = longPreferencesKey("quota_limit_bytes")
        val TRAFFIC_USED_BYTES = longPreferencesKey("traffic_used_bytes")
        val FALLBACK_USED_BYTES = longPreferencesKey("fallback_used_bytes")
        val LAST_UID_TOTAL_BYTES = longPreferencesKey("last_uid_total_bytes")
        val USED_CODE_HASHES = stringSetPreferencesKey("used_code_hashes")
        val ADMIN_PIN_HASH = stringPreferencesKey("admin_pin_hash")
        val DEACTIVATION_REASON = stringPreferencesKey("deactivation_reason")
    }

    val settingsFlow: Flow<EngineSettings> = context.dataStore.data.map { prefs ->
        EngineSettings(
            sniHost = prefs[Keys.SNI_HOST] ?: "speed.cloudflare.com",
            port = prefs[Keys.PORT] ?: 443,
            threads = prefs[Keys.THREADS] ?: 10,
            targetCleanCount = prefs[Keys.TARGET_CLEAN_COUNT] ?: 12,
            maxLatencyMs = prefs[Keys.MAX_LATENCY_MS] ?: 450,
            socketTimeoutMs = prefs[Keys.SOCKET_TIMEOUT_MS] ?: 2200,
            verifyHttpTrace = prefs[Keys.VERIFY_HTTP_TRACE] ?: true,
            tracePath = prefs[Keys.TRACE_PATH] ?: "/cdn-cgi/trace",
            subscriptionUrl = prefs[Keys.SUBSCRIPTION_URL] ?: "",
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "fa"
        )
    }

    val accessQuotaFlow: Flow<AccessQuotaState> = context.dataStore.data.map { prefs ->
        mapAccessQuota(prefs)
    }

    private fun mapAccessQuota(prefs: Preferences): AccessQuotaState {
        val quotaLimit = prefs[Keys.QUOTA_LIMIT_BYTES] ?: 0L
        val trafficUsed = prefs[Keys.TRAFFIC_USED_BYTES] ?: 0L
        val fallbackUsed = prefs[Keys.FALLBACK_USED_BYTES] ?: 0L
        val effectiveUsed = maxOf(trafficUsed, fallbackUsed).coerceAtLeast(0L)
        val rawActivated = prefs[Keys.ACCESS_ACTIVATED] ?: false
        val exhausted = quotaLimit > 0L && effectiveUsed >= quotaLimit
        val reason = when {
            exhausted -> AccessQuotaState.REASON_QUOTA_EXHAUSTED
            !rawActivated -> prefs[Keys.DEACTIVATION_REASON] ?: AccessQuotaState.REASON_NEEDS_CODE
            else -> ""
        }
        return AccessQuotaState(
            isActivated = rawActivated && !exhausted,
            activeCodeMask = prefs[Keys.ACTIVE_CODE_MASK] ?: "",
            quotaLimitBytes = quotaLimit,
            trafficStatsUsedBytes = trafficUsed,
            engineFallbackUsedBytes = fallbackUsed,
            lastUidTotalBytes = prefs[Keys.LAST_UID_TOTAL_BYTES] ?: -1L,
            usedCodeCount = prefs[Keys.USED_CODE_HASHES]?.size ?: 0,
            adminPinHash = prefs[Keys.ADMIN_PIN_HASH] ?: AccessCodeCodec.DEFAULT_ADMIN_PIN_HASH,
            deactivationReason = reason
        )
    }

    suspend fun redeemOneTimeCode(
        validated: AccessCodeCodec.ValidatedCode,
        currentUidTotalBytes: Long
    ): Boolean {
        var activated = false
        context.dataStore.edit { prefs ->
            val used = prefs[Keys.USED_CODE_HASHES] ?: emptySet()
            if (used.contains(validated.codeHash)) {
                activated = false
                return@edit
            }
            prefs[Keys.USED_CODE_HASHES] = used + validated.codeHash
            prefs[Keys.ACCESS_ACTIVATED] = true
            prefs[Keys.ACTIVE_CODE_MASK] = validated.maskedCode
            prefs[Keys.QUOTA_LIMIT_BYTES] = validated.quotaBytes
            prefs[Keys.TRAFFIC_USED_BYTES] = 0L
            prefs[Keys.FALLBACK_USED_BYTES] = 0L
            prefs[Keys.LAST_UID_TOTAL_BYTES] = currentUidTotalBytes
            prefs[Keys.DEACTIVATION_REASON] = ""
            activated = true
        }
        return activated
    }

    suspend fun recordNetworkUsage(
        currentUidTotalBytes: Long,
        engineBytesDelta: Long
    ): AccessQuotaState {
        var latestState = AccessQuotaState()
        context.dataStore.edit { prefs ->
            val currentlyActive = prefs[Keys.ACCESS_ACTIVATED] ?: false
            if (!currentlyActive) {
                latestState = mapAccessQuota(prefs)
                return@edit
            }

            var trafficUsed = prefs[Keys.TRAFFIC_USED_BYTES] ?: 0L
            val prevUid = prefs[Keys.LAST_UID_TOTAL_BYTES] ?: -1L

            if (currentUidTotalBytes >= 0L) {
                if (prevUid < 0L) {
                    prefs[Keys.LAST_UID_TOTAL_BYTES] = currentUidTotalBytes
                } else {
                    val delta = if (currentUidTotalBytes >= prevUid) {
                        currentUidTotalBytes - prevUid
                    } else {
                        // Device rebooted and UID counter restarted from 0
                        currentUidTotalBytes
                    }
                    trafficUsed += delta
                    prefs[Keys.TRAFFIC_USED_BYTES] = trafficUsed
                    prefs[Keys.LAST_UID_TOTAL_BYTES] = currentUidTotalBytes
                }
            }

            val fallbackUsed = (prefs[Keys.FALLBACK_USED_BYTES] ?: 0L) + engineBytesDelta.coerceAtLeast(0L)
            prefs[Keys.FALLBACK_USED_BYTES] = fallbackUsed

            val quotaLimit = prefs[Keys.QUOTA_LIMIT_BYTES] ?: 0L
            val effectiveUsed = maxOf(trafficUsed, fallbackUsed)
            if (quotaLimit > 0L && effectiveUsed >= quotaLimit) {
                prefs[Keys.ACCESS_ACTIVATED] = false
                prefs[Keys.DEACTIVATION_REASON] = AccessQuotaState.REASON_QUOTA_EXHAUSTED
            }
            latestState = mapAccessQuota(prefs)
        }
        return latestState
    }

    suspend fun updateCurrentQuotaMb(newQuotaMb: Int): AccessQuotaState {
        var latestState = AccessQuotaState()
        context.dataStore.edit { prefs ->
            val newLimit = newQuotaMb.coerceIn(1, 999_000).toLong() * 1024L * 1024L
            prefs[Keys.QUOTA_LIMIT_BYTES] = newLimit
            val effectiveUsed = maxOf(
                prefs[Keys.TRAFFIC_USED_BYTES] ?: 0L,
                prefs[Keys.FALLBACK_USED_BYTES] ?: 0L
            )
            if (effectiveUsed >= newLimit) {
                prefs[Keys.ACCESS_ACTIVATED] = false
                prefs[Keys.DEACTIVATION_REASON] = AccessQuotaState.REASON_QUOTA_EXHAUSTED
            }
            latestState = mapAccessQuota(prefs)
        }
        return latestState
    }

    suspend fun deactivateManually() {
        context.dataStore.edit { prefs ->
            prefs[Keys.ACCESS_ACTIVATED] = false
            prefs[Keys.DEACTIVATION_REASON] = AccessQuotaState.REASON_MANUAL_LOCK
        }
    }

    suspend fun updateAdminPin(newPin: String) {
        val clean = newPin.trim()
        if (clean.length < 4) return
        context.dataStore.edit { prefs ->
            prefs[Keys.ADMIN_PIN_HASH] = AccessCodeCodec.hashSecret(clean)
        }
    }

    suspend fun updateSniHost(value: String) = context.dataStore.edit {
        it[Keys.SNI_HOST] = value.trim().ifEmpty { "speed.cloudflare.com" }
    }

    suspend fun updatePort(value: Int) = context.dataStore.edit {
        it[Keys.PORT] = value.coerceIn(1, 65535)
    }

    suspend fun updateThreads(value: Int) = context.dataStore.edit {
        it[Keys.THREADS] = value.coerceIn(1, 24)
    }

    suspend fun updateTargetCount(value: Int) = context.dataStore.edit {
        it[Keys.TARGET_CLEAN_COUNT] = value.coerceIn(1, 100)
    }

    suspend fun updateMaxLatency(value: Int) = context.dataStore.edit {
        it[Keys.MAX_LATENCY_MS] = value.coerceIn(50, 5000)
    }

    suspend fun updateSocketTimeout(value: Int) = context.dataStore.edit {
        it[Keys.SOCKET_TIMEOUT_MS] = value.coerceIn(500, 10000)
    }

    suspend fun updateVerifyHttpTrace(value: Boolean) = context.dataStore.edit {
        it[Keys.VERIFY_HTTP_TRACE] = value
    }

    suspend fun updateTracePath(value: String) = context.dataStore.edit {
        val clean = value.trim().ifEmpty { "/cdn-cgi/trace" }
        it[Keys.TRACE_PATH] = if (clean.startsWith("/")) clean else "/$clean"
    }

    suspend fun updateSubscriptionUrl(value: String) = context.dataStore.edit {
        it[Keys.SUBSCRIPTION_URL] = value.trim()
    }

    suspend fun updateLanguageCode(value: String) = context.dataStore.edit {
        it[Keys.LANGUAGE_CODE] = if (value == "fa") "fa" else "en"
    }
}
