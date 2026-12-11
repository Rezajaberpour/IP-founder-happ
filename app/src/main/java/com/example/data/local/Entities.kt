package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "clean_ips")
data class CleanIpEntity(
    @PrimaryKey val ip: String,
    val port: Int,
    val sni: String,
    val tcpPingMs: Int,
    val tlsPingMs: Int,
    val httpStatusCode: Int,
    val colo: String,
    val downloadKbps: Int,
    val jitterMs: Int,
    val lossPercent: Int,
    val provider: String,
    val isStarred: Boolean = false,
    val lastCheckedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cidr_presets")
data class CidrPresetEntity(
    @PrimaryKey val cidr: String,
    val provider: String,
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
    val priority: Int = 0
)

@Entity(tableName = "scan_sessions")
data class ScanSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val mode: String,
    val probedCount: Int,
    val cleanFoundCount: Int,
    val bestLatencyMs: Int,
    val bestIp: String,
    val bestColo: String,
    val port: Int,
    val sni: String
)

@Entity(tableName = "proxy_nodes")
data class ProxyNodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawUri: String,
    val patchedUri: String,
    val protocol: String,
    val remark: String,
    val originalHost: String,
    val port: Int,
    val sni: String,
    val transport: String,
    val injectedIp: String?,
    val latencyMs: Int?,
    val sourceTag: String,
    val createdAt: Long = System.currentTimeMillis()
)
