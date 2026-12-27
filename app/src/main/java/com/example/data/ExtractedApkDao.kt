package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExtractedApkDao {

    @Query("SELECT * FROM extracted_apks ORDER BY extractedAtMillis DESC")
    fun observeAll(): Flow<List<ExtractedApkEntity>>

    @Query("SELECT * FROM extracted_apks")
    suspend fun getAll(): List<ExtractedApkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ExtractedApkEntity)

    @Query("DELETE FROM extracted_apks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM extracted_apks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("UPDATE extracted_apks SET savedLocallyLabel = :label WHERE id = :id")
    suspend fun updateSavedLocallyLabel(id: String, label: String)
}
