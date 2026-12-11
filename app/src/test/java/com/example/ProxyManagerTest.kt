package com.example

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.network.ProxyManager
import com.example.network.ProxyValidationError
import com.example.network.ProxyValidationWarning
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProxyManagerTest {

    private lateinit var db: AppDatabase
    private lateinit var proxyManager: ProxyManager

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        proxyManager = ProxyManager(db.proxyNodeDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `validate accepts valid vless ws firefox ed2560 and rejects malformed configs`() {
        val validVless =
            "vless://5f21598b-f873-4ccf-a8d4-752214bbf684@jahanban24.irvarzesh123.com:443?encryption=none&security=tls&sni=jahanban24.irvarzesh123.com&fp=firefox&type=ws&path=%2Fvr1024%3Fed%3D2560&headers=%7B%0A%20%20%22Host%22%3A%20%22%22%0A%7D#VIP-Fast"

        val validResult = proxyManager.validate(validVless)
        assertTrue(validResult.isValid)
        assertEquals("VLESS", validResult.parsedNode?.protocol)
        assertEquals("jahanban24.irvarzesh123.com", validResult.parsedNode?.host)
        assertEquals(443, validResult.parsedNode?.port)
        assertTrue(validResult.errors.isEmpty())

        val emptyResult = proxyManager.validate("   ")
        assertFalse(emptyResult.isValid)
        assertTrue(emptyResult.errors.contains(ProxyValidationError.EMPTY_INPUT))

        val badUuidResult = proxyManager.validate(
            "vless://not-a-valid-uuid@cdn.example.com:443?security=tls&sni=cdn.example.com&type=ws#BadUUID"
        )
        assertFalse(badUuidResult.isValid)
        assertTrue(badUuidResult.errors.contains(ProxyValidationError.INVALID_UUID))

        val badPortResult = proxyManager.validate(
            "vless://5f21598b-f873-4ccf-a8d4-752214bbf684@cdn.example.com:70000?security=tls#BadPort"
        )
        assertFalse(badPortResult.isValid)
        assertTrue(badPortResult.errors.contains(ProxyValidationError.INVALID_PORT))

        val missingRealityPbk = proxyManager.validate(
            "vless://5f21598b-f873-4ccf-a8d4-752214bbf684@cdn.example.com:443?security=reality&sni=www.google.com#NoPbk"
        )
        assertFalse(missingRealityPbk.isValid)
        assertTrue(missingRealityPbk.errors.contains(ProxyValidationError.MISSING_REALITY_PUBLIC_KEY))

        val badHeadersResult = proxyManager.validate(
            "vless://5f21598b-f873-4ccf-a8d4-752214bbf684@cdn.example.com:443?security=tls&sni=cdn.example.com&type=ws&headers=%7Bbroken-json#BadHeaders"
        )
        assertFalse(badHeadersResult.isValid)
        assertTrue(badHeadersResult.errors.contains(ProxyValidationError.INVALID_HEADERS_JSON))

        val missingSniWarning = proxyManager.validate(
            "vless://5f21598b-f873-4ccf-a8d4-752214bbf684@104.16.132.229:443?security=tls&type=ws#IpNoSni"
        )
        assertTrue(missingSniWarning.isValid)
        assertTrue(missingSniWarning.warnings.contains(ProxyValidationWarning.MISSING_SNI))
    }

    @Test
    fun `validate handles vmess, trojan, shadowsocks, hysteria2, and xray json`() {
        val vmessJson = """{"v":"2","ps":"VMessNode","add":"edge.example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","net":"ws","tls":"tls","sni":"edge.example.com"}"""
        val vmessUri = "vmess://" + Base64.encodeToString(vmessJson.toByteArray(), Base64.NO_WRAP)
        assertTrue(proxyManager.validate(vmessUri).isValid)

        val trojanUri = "trojan://strongpass@trojan.example.com:443?security=tls&sni=trojan.example.com#Trojan"
        assertTrue(proxyManager.validate(trojanUri).isValid)

        val hy2Uri = "hysteria2://hysecret@hy.example.com:443?sni=hy.example.com#HY2"
        assertTrue(proxyManager.validate(hy2Uri).isValid)

        val ssCreds = Base64.encodeToString("aes-256-gcm:secret".toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
        val ssUri = "ss://$ssCreds@ss.example.com:8388#SS-Node"
        assertTrue(proxyManager.validate(ssUri).isValid)

        val xrayJson = """
            {
              "remarks": "Xray-Local",
              "outbounds": [
                {
                  "protocol": "vless",
                  "settings": {
                    "vnext": [
                      {
                        "address": "cdn.example.com",
                        "port": 443,
                        "users": [{"id": "5f21598b-f873-4ccf-a8d4-752214bbf684", "encryption": "none"}]
                      }
                    ]
                  },
                  "streamSettings": {
                    "network": "ws",
                    "security": "tls",
                    "tlsSettings": {"serverName": "cdn.example.com"}
                  }
                }
              ]
            }
        """.trimIndent()
        val jsonValidation = proxyManager.validate(xrayJson)
        assertTrue(jsonValidation.isValid)
        assertEquals("VLESS", jsonValidation.parsedNode?.protocol)
    }

    @Test
    fun `saveConfig, importConfigs, deduplication, clean ip injection, and export persist locally`() = runBlocking {
        val vless1 =
            "happ://add/vless://5f21598b-f873-4ccf-a8d4-752214bbf684@jahanban24.irvarzesh123.com:443?encryption=none&security=tls&sni=jahanban24.irvarzesh123.com&fp=firefox&type=ws&path=%2Fvr1024%3Fed%3D2560#NodeA"
        val vless2 =
            "vless://5f21598b-f873-4ccf-a8d4-752214bbf684@gostar24n.aliperfumeshop123.com:443?encryption=none&security=tls&sni=gostar24n.aliperfumeshop123.com&fp=firefox&type=ws&path=%2Fvr1024%3Fed%3D2560#NodeB"

        val saveResult = proxyManager.saveConfig(vless1, sourceTag = "Manual")
        assertTrue(saveResult.isSuccess)
        val savedEntity = saveResult.getOrThrow()
        assertTrue(savedEntity.id > 0)
        assertEquals("NodeA", savedEntity.remark)

        // Batch import with one duplicate (vless1 without prefix), one new valid (vless2), and one invalid line
        val batchRaw = """
            vless://5f21598b-f873-4ccf-a8d4-752214bbf684@jahanban24.irvarzesh123.com:443?encryption=none&security=tls&sni=jahanban24.irvarzesh123.com&fp=firefox&type=ws&path=%2Fvr1024%3Fed%3D2560#NodeA
            $vless2
            vless://bad-uuid@broken.example.com:99999#Invalid
        """.trimIndent()
        val summary = proxyManager.importConfigs(batchRaw, sourceTag = "Batch")
        assertEquals(3, summary.totalDetected)
        assertEquals(1, summary.savedCount)
        assertEquals(1, summary.skippedDuplicateCount)
        assertEquals(1, summary.skippedInvalidCount)

        val storedList = proxyManager.storedConfigs.first()
        assertEquals(2, storedList.size)

        // Inject Clean IP into stored node
        val patchedResult = proxyManager.injectCleanIp(
            nodeId = savedEntity.id,
            cleanIp = "104.16.132.229",
            colo = "FRA",
            latencyMs = 68
        )
        assertTrue(patchedResult.isSuccess)
        val updated = proxyManager.getById(savedEntity.id)
        assertNotNull(updated)
        assertEquals("104.16.132.229", updated?.injectedIp)
        assertTrue(updated?.patchedUri?.contains("@104.16.132.229:443?") == true)
        assertEquals(68, updated?.latencyMs)

        // Export and delete
        val exported = proxyManager.exportAllAsUris(usePatched = true)
        assertTrue(exported.contains("@104.16.132.229:443?"))
        val subB64 = proxyManager.exportAsBase64Subscription(usePatched = true)
        assertTrue(proxyManager.parse(subB64).size == 2)

        proxyManager.deleteConfig(savedEntity.id)
        assertEquals(1, proxyManager.getAllStored().size)
        proxyManager.clearAll()
        assertEquals(0, proxyManager.getAllStored().size)
    }
}
