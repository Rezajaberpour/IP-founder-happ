package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CleanIpEntity::class,
        CidrPresetEntity::class,
        ScanSessionEntity::class,
        ProxyNodeEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cleanIpDao(): CleanIpDao
    abstract fun cidrPresetDao(): CidrPresetDao
    abstract fun scanSessionDao(): ScanSessionDao
    abstract fun proxyNodeDao(): ProxyNodeDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ip_founder_db"
                ).build().also { INSTANCE = it }
            }
        }

        val DEFAULT_CIDR_PRESETS: List<CidrPresetEntity> = listOf(
            CidrPresetEntity("104.16.0.0/13", "Cloudflare Core", enabled = true, priority = 1),
            CidrPresetEntity("172.64.0.0/13", "Cloudflare Edge", enabled = true, priority = 2),
            CidrPresetEntity("162.158.0.0/15", "Cloudflare Global", enabled = true, priority = 3),
            CidrPresetEntity("188.114.96.0/20", "Cloudflare EU/MENA", enabled = true, priority = 4),
            CidrPresetEntity("141.101.64.0/18", "Cloudflare Relay", enabled = true, priority = 5),
            CidrPresetEntity("198.41.128.0/17", "Cloudflare Transit", enabled = true, priority = 6),
            CidrPresetEntity("108.162.192.0/18", "Cloudflare Anycast", enabled = true, priority = 7),
            CidrPresetEntity("190.93.240.0/20", "Cloudflare West", enabled = true, priority = 8),
            CidrPresetEntity("103.21.244.0/22", "Cloudflare APAC", enabled = false, priority = 9),
            CidrPresetEntity("103.22.200.0/22", "Cloudflare APAC-2", enabled = false, priority = 10),
            CidrPresetEntity("151.101.0.0/16", "Fastly CDN", enabled = false, priority = 11),
            CidrPresetEntity("199.232.0.0/16", "Fastly Edge", enabled = false, priority = 12),
            CidrPresetEntity("92.223.64.0/18", "Gcore CDN", enabled = false, priority = 13)
        )
    }
}
