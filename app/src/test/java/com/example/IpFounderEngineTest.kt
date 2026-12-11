package com.example

import com.example.data.local.CidrPresetEntity
import com.example.network.CidrUtils
import com.example.network.ProxyConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IpFounderEngineTest {

    @Test
    fun `cidr validation and sampling stay within subnet`() {
        assertTrue(CidrUtils.isValidCidr("104.16.0.0/16"))
        assertTrue(CidrUtils.isValidCidr("188.114.96.0/20"))
        assertFalse(CidrUtils.isValidCidr("999.16.0.0/16"))
        assertFalse(CidrUtils.isValidCidr("104.16.0.0/33"))

        val presets = listOf(CidrPresetEntity("104.16.0.0/16", "Cloudflare Core", enabled = true))
        val samples = CidrUtils.sampleCandidateIps(presets, 20)
        assertEquals(20, samples.size)
        samples.forEach { (ip, provider) ->
            assertEquals("Cloudflare Core", provider)
            assertTrue("Expected 104.16.x.x but got $ip", ip.startsWith("104.16."))
        }
    }

    @Test
    fun `vless clean ip and happ fragment injection preserves uuid and sni`() {
        val rawVless = "vless://11111111-2222-3333-4444-555555555555@cdn.example.com:443?encryption=none&security=tls&sni=cdn.example.com&type=ws#F0rc3Run-Node"
        val parsed = ProxyConfigParser.parseSingleUri(rawVless)
        assertNotNull(parsed)
        assertEquals("VLESS", parsed?.protocol)
        assertEquals("cdn.example.com", parsed?.host)
        assertEquals("cdn.example.com", parsed?.sni)

        val patched = ProxyConfigParser.injectCleanIp(
            rawUri = rawVless,
            cleanIp = "104.16.132.229",
            colo = "FRA",
            latencyMs = 85,
            happFragmentSpec = "10-50,10-30,tlshello"
        )
        assertTrue(patched.contains("@104.16.132.229:443?"))
        assertTrue(patched.contains("sni=cdn.example.com"))
        assertTrue(patched.contains("fragment=10-50,10-30,tlshello"))
        assertTrue(patched.contains("IPF-FRA-85ms-FRAG"))
    }

    @Test
    fun `hysteria2 and happ subscription metadata headers parse accurately`() {
        val hy2 = "hysteria2://secret@edge.example.com:443/?sni=edge.example.com#Happ-HY2"
        val parsedHy2 = ProxyConfigParser.parseSingleUri(hy2)
        assertNotNull(parsedHy2)
        assertEquals("HY2", parsedHy2?.protocol)

        val meta = ProxyConfigParser.parseHeaderMetadata(
            profileTitleRaw = "base64:RjByYzNSdW4gQ2xlYW4=",
            userInfoRaw = "upload=1048576; download=2147483648; total=10737418240; expire=1790951622",
            intervalRaw = "6",
            supportRaw = "https://t.me/ForceRunVPN",
            announceRaw = "Fast route"
        )
        assertNotNull(meta)
        assertEquals("F0rc3Run Clean", meta?.profileTitle)
        assertEquals(10737418240L, meta?.totalBytes)
        assertEquals(1790951622L, meta?.expireEpochSec)
        assertEquals(6, meta?.updateIntervalHours)
    }

    @Test
    fun `happ routing json avoids missing geosite ir crash in safe mode and supports external geo`() {
        val safeRoutingJson = com.example.network.HappIntegrationHelper.buildHappRoutingJson(
            profileName = "Iran Safe Bypass",
            bypassIran = true,
            blockAds = true,
            fakeDns = true,
            useExternalIranGeo = false
        )
        val safeObj = org.json.JSONObject(safeRoutingJson)
        assertEquals("Iran Safe Bypass", safeObj.getString("Name"))
        assertEquals("false", safeObj.getString("GlobalProxy"))
        assertEquals("true", safeObj.getString("FakeDNS"))
        assertFalse(safeObj.getJSONArray("DirectSites").toString().contains("geosite:ir"))
        assertFalse(safeObj.getJSONArray("DirectIp").toString().contains("geoip:ir"))
        assertTrue(safeObj.getJSONArray("DirectSites").toString().contains("domain:ir"))

        val extRoutingJson = com.example.network.HappIntegrationHelper.buildHappRoutingJson(
            profileName = "Iran GeoFiles",
            bypassIran = true,
            useExternalIranGeo = true
        )
        val extObj = org.json.JSONObject(extRoutingJson)
        assertTrue(extObj.getString("Geoipurl").contains("Iran-v2ray-rules"))
        assertTrue(extObj.getJSONArray("DirectIp").toString().contains("geoip:ir"))

        val onAddLink = com.example.network.HappIntegrationHelper.buildHappRoutingOnAddLink(safeRoutingJson)
        assertTrue(onAddLink.startsWith("happ://routing/onadd/"))

        val vless = "vless://11111111-2222-3333-4444-555555555555@104.16.132.229:443?security=tls&sni=cdn.example.com&type=ws&path=/ws#Test"
        val xrayJson = com.example.network.HappIntegrationHelper.buildXrayHappJson(vless, "10-50,10-30,tlshello")
        val xrayObj = org.json.JSONObject(xrayJson)
        val outbounds = xrayObj.getJSONArray("outbounds")
        assertEquals("vless", outbounds.getJSONObject(0).getString("protocol"))
        assertEquals("fragment", outbounds.getJSONObject(0).getJSONObject("streamSettings").getJSONObject("sockopt").getString("dialerProxy"))
        assertEquals("fragment", outbounds.getJSONObject(1).getString("tag"))
    }

    @Test
    fun `happ manual config builds vless uri, f0rc3run json, and validates tunnel readiness`() {
        val manual = com.example.network.HappManualConfig(
            protocol = com.example.network.HappProtocol.VLESS,
            name = "Tehran-Clean",
            serverAddress = "104.16.132.229",
            port = "443",
            uuidOrPassword = "11111111-2222-3333-4444-555555555555",
            flow = "xtls-rprx-vision",
            encryption = "none",
            network = "ws",
            headerType = "none",
            host = "cdn.example.com",
            path = "/ws",
            finalMaskJson = """{"tcp":[{"type":"fragment","settings":{"packets":"tlshello"}}]}""",
            tlsMode = "tls",
            sni = "cdn.example.com",
            fingerprint = "chrome",
            alpn = "h2,http/1.1"
        )
        assertTrue(com.example.network.HappIntegrationHelper.isValidFinalMaskJson(manual.finalMaskJson))
        assertFalse(com.example.network.HappIntegrationHelper.isValidFinalMaskJson("{not-json"))

        val readinessOk = com.example.network.HappIntegrationHelper.validateTunnelReadiness(manual, isPlaceholderUuid = false)
        assertTrue(readinessOk.isReady)

        val readinessMissingUuid = com.example.network.HappIntegrationHelper.validateTunnelReadiness(manual, isPlaceholderUuid = true)
        assertFalse(readinessMissingUuid.isReady)
        assertTrue(readinessMissingUuid.warningKeys.contains("UUID"))

        val uri = com.example.network.HappIntegrationHelper.buildUriFromManualConfig(manual)
        assertTrue(uri.startsWith("vless://11111111-2222-3333-4444-555555555555@104.16.132.229:443?"))
        assertTrue(uri.contains("flow=xtls-rprx-vision"))
        assertTrue(uri.contains("finalmask="))

        val roundTrip = com.example.network.HappIntegrationHelper.parseToManualConfig(uri)
        assertEquals(com.example.network.HappProtocol.VLESS, roundTrip.protocol)
        assertEquals("104.16.132.229", roundTrip.serverAddress)
        assertEquals("xtls-rprx-vision", roundTrip.flow)
        assertEquals("ws", roundTrip.network)

        val f0rc3RunJson = com.example.network.HappIntegrationHelper.buildF0rc3RunJson(
            config = manual,
            enableMux = true,
            muxConcurrency = 8,
            bypassIran = true,
            useExternalIranGeo = false
        )
        val f0rc3Obj = org.json.JSONObject(f0rc3RunJson)
        assertEquals("104.16.132.229", f0rc3Obj.getJSONObject("f0rc3run").getString("cleanIp"))
        assertTrue(f0rc3Obj.has("routing"))
        assertFalse(f0rc3Obj.getJSONObject("routing").toString().contains("geosite:ir"))
        val proxyOutbound = f0rc3Obj.getJSONArray("outbounds").getJSONObject(0)
        assertTrue(proxyOutbound.getJSONObject("mux").getBoolean("enabled"))
        val stream = proxyOutbound.getJSONObject("streamSettings")
        assertTrue(stream.has("finalmask"))
        assertEquals("cdn.example.com", stream.getJSONObject("tlsSettings").getString("serverName"))
    }

    @Test
    fun `proxy config parser handles happ deep links, xray json, and bare ips`() = kotlinx.coroutines.runBlocking {
        val vlessUri = "vless://11111111-2222-3333-4444-555555555555@172.67.109.83:443?security=tls&sni=cdn.example.com&type=ws#Node1"
        val fromDeepLink = ProxyConfigParser.parseRawPayload("happ://add/$vlessUri")
        assertEquals(1, fromDeepLink.size)
        assertEquals("172.67.109.83", fromDeepLink.first().host)

        val xrayJson = """
            {
              "remarks": "Xray-JSON-Test",
              "outbounds": [
                {
                  "protocol": "vless",
                  "settings": {
                    "vnext": [
                      {
                        "address": "104.16.132.229",
                        "port": 443,
                        "users": [{"id": "11111111-2222-3333-4444-555555555555", "encryption": "none"}]
                      }
                    ]
                  },
                  "streamSettings": {
                    "network": "ws",
                    "security": "tls",
                    "tlsSettings": {"serverName": "edge.example.com"}
                  }
                }
              ]
            }
        """.trimIndent()
        val fromJson = ProxyConfigParser.parseRawPayload(xrayJson)
        assertEquals(1, fromJson.size)
        assertEquals("104.16.132.229", fromJson.first().host)
        assertEquals("edge.example.com", fromJson.first().sni)

        val bareIpResult = ProxyConfigParser.fetchSubscription("172.67.109.83")
        assertTrue(bareIpResult.isFailure)
        assertEquals("BARE_IP", bareIpResult.exceptionOrNull()?.message)
    }

    @Test
    fun `one-time access code enforces single use and auto-deactivates on quota exhaustion`() = kotlinx.coroutines.runBlocking {
        val code1Mb = com.example.data.access.AccessCodeCodec.generateCode(1)
        val validated1 = com.example.data.access.AccessCodeCodec.parseAndValidate(code1Mb.lowercase())
        assertNotNull(validated1)
        assertEquals(1, validated1?.quotaMb)
        assertEquals(1024L * 1024L, validated1?.quotaBytes)

        // Tampered code must fail signature check
        val tampered = code1Mb.dropLast(1) + if (code1Mb.last() == 'A') 'B' else 'A'
        assertEquals(null, com.example.data.access.AccessCodeCodec.parseAndValidate(tampered))

        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = com.example.data.prefs.ScannerPreferences(context)

        // Redeem code once -> succeeds
        assertTrue(prefs.redeemOneTimeCode(validated1!!, currentUidTotalBytes = -1L))
        // Re-using the exact same one-time code -> rejected
        assertFalse(prefs.redeemOneTimeCode(validated1, currentUidTotalBytes = -1L))

        // Partial usage keeps app active
        val halfState = prefs.recordNetworkUsage(currentUidTotalBytes = -1L, engineBytesDelta = 512L * 1024L)
        assertTrue(halfState.isActivated)
        assertEquals(512L * 1024L, halfState.effectiveUsedBytes)

        // Reaching 1 MB limit auto-deactivates the app
        val exhaustedState = prefs.recordNetworkUsage(currentUidTotalBytes = -1L, engineBytesDelta = 512L * 1024L)
        assertFalse(exhaustedState.isActivated)
        assertTrue(exhaustedState.isExhausted)
        assertEquals(com.example.data.prefs.AccessQuotaState.REASON_QUOTA_EXHAUSTED, exhaustedState.deactivationReason)

        // Re-entering old code remains blocked, entering a new code reactivates with new quota
        assertFalse(prefs.redeemOneTimeCode(validated1, currentUidTotalBytes = -1L))
        val code50Mb = com.example.data.access.AccessCodeCodec.generateCode(50)
        val validated50 = com.example.data.access.AccessCodeCodec.parseAndValidate(code50Mb)!!
        assertTrue(prefs.redeemOneTimeCode(validated50, currentUidTotalBytes = -1L))
    }

    @Test
    fun `proven working happ ws firefox ed2560 configs parse, round-trip, and patch clean ip`() {
        val workingPayload = """
            vless://5f21598b-f873-4ccf-a8d4-752214bbf684@jahanban24.irvarzesh123.com:443?encryption=none&security=tls&sni=jahanban24.irvarzesh123.com&fp=firefox&type=ws&path=%2Fvr1024%3Fed%3D2560&headers=%7B%0A%20%20%22Host%22%3A%20%22%22%0A%7D#%F0%9F%8C%9FVIP241Jarahzade%F0%9F%8C%9F24%20%7C%202%20%D9%BE%D8%B1%D8%B3%D8%B1%D8%B9%D8%AA

            vless://5f21598b-f873-4ccf-a8d4-752214bbf684@gostar24n.aliperfumeshop123.com:443?encryption=none&security=tls&sni=gostar24n.aliperfumeshop123.com&fp=firefox&type=ws&path=%2Fvr1024%3Fed%3D2560&headers=%7B%0A%20%20%22Host%22%3A%20%22%22%0A%7D#%F0%9F%8C%9FVIP241Jarahzade%F0%9F%8C%9F24%20%7C%20%D9%BE%D8%B1%D8%B3%D8%B1%D8%B9%D8%AA
        """.trimIndent()

        val nodes = ProxyConfigParser.parseRawPayload(workingPayload)
        assertEquals(2, nodes.size)
        assertEquals("jahanban24.irvarzesh123.com", nodes[0].host)
        assertEquals("jahanban24.irvarzesh123.com", nodes[0].sni)
        assertEquals("gostar24n.aliperfumeshop123.com", nodes[1].host)
        assertEquals("gostar24n.aliperfumeshop123.com", nodes[1].sni)

        val manual = com.example.network.HappIntegrationHelper.parseToManualConfig(nodes[0].rawUri)
        assertEquals(com.example.network.HappProtocol.VLESS, manual.protocol)
        assertEquals("firefox", manual.fingerprint)
        assertEquals("ws", manual.network)
        assertEquals("/vr1024?ed=2560", manual.path)
        assertEquals("", manual.alpn)
        assertEquals("", manual.fragmentSpec)
        assertTrue(manual.wsHeadersJson.contains("\"Host\""))

        val rebuiltUri = com.example.network.HappIntegrationHelper.buildUriFromManualConfig(manual)
        assertTrue(rebuiltUri.contains("fp=firefox"))
        assertTrue(rebuiltUri.contains("type=ws"))
        assertTrue(rebuiltUri.contains("path=%2Fvr1024%3Fed%3D2560"))
        assertTrue(rebuiltUri.contains("headers="))
        assertFalse(rebuiltUri.contains("fragment="))
        assertFalse(rebuiltUri.contains("alpn="))

        val xrayJson = com.example.network.HappIntegrationHelper.buildXrayHappJson(rebuiltUri, fragmentSpec = "")
        val root = org.json.JSONObject(xrayJson)
        val proxyOutbound = root.getJSONArray("outbounds").getJSONObject(0)
        val stream = proxyOutbound.getJSONObject("streamSettings")
        assertEquals("firefox", stream.getJSONObject("tlsSettings").getString("fingerprint"))
        assertEquals("/vr1024?ed=2560", stream.getJSONObject("wsSettings").getString("path"))
        assertTrue(stream.getJSONObject("wsSettings").getJSONObject("headers").has("Host"))

        val patched = ProxyConfigParser.injectCleanIp(
            rawUri = nodes[1].rawUri,
            cleanIp = "104.16.132.229",
            colo = "FRA",
            latencyMs = 74,
            happFragmentSpec = null
        )
        assertTrue(patched.contains("@104.16.132.229:443?"))
        assertTrue(patched.contains("sni=gostar24n.aliperfumeshop123.com"))
        assertTrue(patched.contains("fp=firefox"))
        assertTrue(patched.contains("path=%2Fvr1024%3Fed%3D2560"))
        assertTrue(patched.contains("headers="))
        assertFalse(patched.contains("fragment="))
    }

    @Test
    fun `xray json output satisfies strict v2rayng and happ schema with sniffing, routing catch-all, and port checks`() {
        val cfg = com.example.network.HappManualConfig(
            protocol = com.example.network.HappProtocol.VLESS,
            name = "Predator-Style-Route",
            serverAddress = "104.16.132.229",
            port = "443",
            uuidOrPassword = "5f21598b-f873-4ccf-a8d4-752214bbf684",
            network = "ws",
            host = "edge.example.com",
            path = "/vr1024?ed=2560",
            wsHeadersJson = """{"Host":""}""",
            tlsMode = "tls",
            sni = "edge.example.com",
            fingerprint = "firefox",
            fragmentSpec = "10-20,10-20,tlshello"
        )

        val xrayJson = com.example.network.HappIntegrationHelper.buildXrayJsonFromManualConfig(cfg)
        val obj = org.json.JSONObject(xrayJson)
        assertFalse(obj.has("f0rc3run"))

        // Verify sniffing on both SOCKS and HTTP inbounds
        val inbounds = obj.getJSONArray("inbounds")
        assertEquals(2, inbounds.length())
        for (i in 0 until inbounds.length()) {
            val sniffing = inbounds.getJSONObject(i).getJSONObject("sniffing")
            assertTrue(sniffing.getBoolean("enabled"))
            assertTrue(sniffing.getJSONArray("destOverride").toString().contains("tls"))
        }

        // Verify fragment outbound uses domainStrategy=AsIs and proxy uses sockopt
        val outbounds = obj.getJSONArray("outbounds")
        val proxy = outbounds.getJSONObject(0)
        assertEquals("edge.example.com", proxy.getJSONObject("streamSettings").getJSONObject("wsSettings").getJSONObject("headers").getString("Host"))
        assertEquals("fragment", proxy.getJSONObject("streamSettings").getJSONObject("sockopt").getString("dialerProxy"))
        val fragOutbound = outbounds.getJSONObject(1)
        assertEquals("AsIs", fragOutbound.getJSONObject("settings").getString("domainStrategy"))

        // Verify routing has AsIs strategy with fragment and explicit final proxy catch-all rule
        val routing = obj.getJSONObject("routing")
        assertEquals("AsIs", routing.getString("domainStrategy"))
        val rules = routing.getJSONArray("rules")
        assertEquals("proxy", rules.getJSONObject(rules.length() - 1).getString("outboundTag"))

        // Verify gRPC serviceName lowercase fix & XHTTP support
        val grpcUri = "vless://5f21598b-f873-4ccf-a8d4-752214bbf684@104.16.132.229:443?security=tls&sni=edge.example.com&type=grpc&serviceName=mygrpc#gRPC"
        val grpcObj = org.json.JSONObject(com.example.network.HappIntegrationHelper.buildXrayHappJson(grpcUri, ""))
        assertEquals("mygrpc", grpcObj.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings").getJSONObject("grpcSettings").getString("serviceName"))

        // Verify port-vs-TLS validation
        val badHttpPortWithTls = cfg.copy(port = "8080", tlsMode = "tls")
        val warnHttp = com.example.network.HappIntegrationHelper.validateTunnelReadiness(badHttpPortWithTls, isPlaceholderUuid = false)
        assertFalse(warnHttp.isReady)
        assertTrue(warnHttp.warningKeys.contains("PORT_NEEDS_NONTLS"))

        val badTlsPortNoTls = cfg.copy(port = "443", tlsMode = "none")
        val warnTls = com.example.network.HappIntegrationHelper.validateTunnelReadiness(badTlsPortNoTls, isPlaceholderUuid = false)
        assertFalse(warnTls.isReady)
        assertTrue(warnTls.warningKeys.contains("PORT_NEEDS_TLS"))
    }
}
