package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CleanIpDao {
    @Query("SELECT * FROM clean_ips ORDER BY isStarred DESC, tlsPingMs ASC")
    fun observeAll(): Flow<List<CleanIpEntity>>

    @Query("SELECT * FROM clean_ips WHERE isStarred = 1 ORDER BY tlsPingMs ASC")
    fun observeStarred(): Flow<List<CleanIpEntity>>

    @Query("SELECT * FROM clean_ips ORDER BY tlsPingMs ASC")
    suspend fun getAllOnce(): List<CleanIpEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CleanIpEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CleanIpEntity>)

    @Query("UPDATE clean_ips SET isStarred = :starred WHERE ip = :ip")
    suspend fun setStarred(ip: String, starred: Boolean)

    @Query("DELETE FROM clean_ips WHERE ip = :ip")
    suspend fun deleteByIp(ip: String)

    @Query("DELETE FROM clean_ips WHERE isStarred = 0")
    suspend fun clearUnstarred()
}

@Dao
interface CidrPresetDao {
    @Query("SELECT * FROM cidr_presets ORDER BY priority ASC, cidr ASC")
    fun observeAll(): Flow<List<CidrPresetEntity>>

    @Query("SELECT * FROM cidr_presets WHERE enabled = 1 ORDER BY priority ASC")
    suspend fun getEnabledOnce(): List<CidrPresetEntity>

    @Query("SELECT COUNT(*) FROM cidr_presets")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: CidrPresetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(presets: List<CidrPresetEntity>)

    @Query("UPDATE cidr_presets SET enabled = :enabled WHERE cidr = :cidr")
    suspend fun setEnabled(cidr: String, enabled: Boolean)

    @Query("DELETE FROM cidr_presets WHERE cidr = :cidr")
    suspend fun delete(cidr: String)

    @Query("DELETE FROM cidr_presets WHERE isCustom = 0")
    suspend fun clearBuiltIn()
}

@Dao
interface ScanSessionDao {
    @Query("SELECT * FROM scan_sessions ORDER BY startedAt DESC LIMIT 50")
    fun observeRecent(): Flow<List<ScanSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: ScanSessionEntity)

    @Query("DELETE FROM scan_sessions")
    suspend fun clearAll()
}

@Dao
interface ProxyNodeDao {
    @Query("SELECT * FROM proxy_nodes ORDER BY createdAt DESC, id ASC")
    fun observeAll(): Flow<List<ProxyNodeEntity>>

    @Query("SELECT * FROM proxy_nodes ORDER BY id ASC")
    suspend fun getAllOnce(): List<ProxyNodeEntity>

    @Query("SELECT * FROM proxy_nodes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ProxyNodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(node: ProxyNodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(nodes: List<ProxyNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun update(node: ProxyNodeEntity)

    @Query("DELETE FROM proxy_nodes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM proxy_nodes")
    suspend fun clearAll()
}
