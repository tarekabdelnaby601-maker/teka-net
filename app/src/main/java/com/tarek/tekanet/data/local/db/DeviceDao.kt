package com.tarek.tekanet.data.local.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {

    @Query("SELECT * FROM devices WHERE familyId = :familyId ORDER BY role ASC, displayName ASC")
    fun observeFamily(familyId: String): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM devices WHERE deviceId = :deviceId LIMIT 1")
    fun observeOne(deviceId: String): Flow<DeviceEntity?>

    @Upsert
    suspend fun upsert(device: DeviceEntity)

    @Upsert
    suspend fun upsertAll(devices: List<DeviceEntity>)

    @Query("DELETE FROM devices WHERE familyId = :familyId AND deviceId NOT IN (:keepDeviceIds)")
    suspend fun pruneFamily(familyId: String, keepDeviceIds: List<String>)
}
