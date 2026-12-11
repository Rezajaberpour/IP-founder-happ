package com.example.network

import com.example.data.local.CidrPresetEntity
import kotlin.random.Random

object CidrUtils {

    data class CidrBlock(
        val cidr: String,
        val provider: String,
        val networkAddress: Long,
        val prefix: Int,
        val hostCount: Long
    )

    private val IPV4_CIDR_REGEX = Regex(
        """^((25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)/([0-9]|[12][0-9]|3[0-2])$"""
    )

    fun isValidCidr(cidr: String): Boolean = IPV4_CIDR_REGEX.matches(cidr.trim())

    fun parseCidr(cidr: String, provider: String = "Custom"): CidrBlock? {
        val trimmed = cidr.trim()
        if (!isValidCidr(trimmed)) return null
        val parts = trimmed.split("/")
        val ipLong = ipToLong(parts[0]) ?: return null
        val prefix = parts[1].toIntOrNull() ?: return null
        val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val network = ipLong and mask
        val totalAddresses = 1L shl (32 - prefix)
        return CidrBlock(
            cidr = trimmed,
            provider = provider,
            networkAddress = network,
            prefix = prefix,
            hostCount = totalAddresses
        )
    }

    fun ipToLong(ip: String): Long? {
        val octets = ip.trim().split(".")
        if (octets.size != 4) return null
        var result = 0L
        for (octet in octets) {
            val value = octet.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            result = (result shl 8) or value.toLong()
        }
        return result
    }

    fun longToIp(value: Long): String {
        val b1 = (value shr 24) and 0xFF
        val b2 = (value shr 16) and 0xFF
        val b3 = (value shr 8) and 0xFF
        val b4 = value and 0xFF
        return "$b1.$b2.$b3.$b4"
    }

    /**
     * Generates diverse candidate IPs across enabled CIDR presets using /24 subnet-stratified
     * random sampling so large blocks like /13 don't cluster in a single potentially throttled /24.
     */
    fun sampleCandidateIps(
        presets: List<CidrPresetEntity>,
        maxSamples: Int,
        adaptiveBoostCidrs: Set<String> = emptySet(),
        cooledDownCidrs: Set<String> = emptySet()
    ): List<Pair<String, String>> {
        val blocks = presets.mapNotNull { parseCidr(it.cidr, it.provider) }
        if (blocks.isEmpty()) return emptyList()

        val weightedBlocks = mutableListOf<CidrBlock>()
        for (block in blocks) {
            if (block.cidr in cooledDownCidrs && blocks.size > 1) continue
            val copies = if (block.cidr in adaptiveBoostCidrs) 3 else 1
            repeat(copies) { weightedBlocks.add(block) }
        }
        val pool = if (weightedBlocks.isEmpty()) blocks else weightedBlocks

        val seen = HashSet<String>(maxSamples * 2)
        val results = ArrayList<Pair<String, String>>(maxSamples)
        var attempts = 0
        val maxAttempts = maxSamples * 6

        while (results.size < maxSamples && attempts < maxAttempts) {
            attempts++
            val block = pool[Random.nextInt(pool.size)]
            val candidateLong = pickHostFromBlock(block)
            val ip = longToIp(candidateLong)
            if (seen.add(ip)) {
                results.add(ip to block.provider)
            }
        }
        return results
    }

    fun pickSingleIpFromBlock(block: CidrBlock): String = longToIp(pickHostFromBlock(block))

    private fun pickHostFromBlock(block: CidrBlock): Long {
        if (block.prefix >= 31) {
            val offset = if (block.hostCount <= 1L) 0L else Random.nextLong(block.hostCount)
            return block.networkAddress + offset
        }
        // Stratify by /24 when block is larger than /24
        if (block.prefix < 24) {
            val subnetCount = 1L shl (24 - block.prefix)
            val chosenSubnet = Random.nextLong(subnetCount)
            val hostOctet = Random.nextInt(2, 254).toLong()
            return block.networkAddress + (chosenSubnet shl 8) + hostOctet
        }
        val minHost = 1L
        val maxHost = (block.hostCount - 1L).coerceAtLeast(1L)
        val offset = if (maxHost <= minHost) minHost else Random.nextLong(minHost, maxHost)
        return block.networkAddress + offset
    }
}
