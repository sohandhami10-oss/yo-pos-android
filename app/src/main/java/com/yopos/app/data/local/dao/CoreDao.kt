package com.yopos.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.yopos.app.data.local.entities.OrganizationEntity
import com.yopos.app.data.local.entities.OutletConfigEntity
import com.yopos.app.data.local.entities.OutletEntity
import com.yopos.app.data.local.entities.UserStaffEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CoreDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrganization(org: OrganizationEntity)

    @Query("SELECT * FROM organizations WHERE id = :orgId LIMIT 1")
    suspend fun getOrganization(orgId: String): OrganizationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutlets(outlets: List<OutletEntity>)

    @Query("SELECT * FROM outlets WHERE orgId = :orgId AND archived = 0 AND isActive = 1")
    fun observeActiveOutlets(orgId: String): Flow<List<OutletEntity>>

    @Query("SELECT * FROM outlets WHERE outletId = :outletId LIMIT 1")
    suspend fun getOutlet(outletId: String): OutletEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutletConfig(config: OutletConfigEntity)

    @Query("SELECT * FROM outlet_configs WHERE outletId = :outletId LIMIT 1")
    fun observeOutletConfig(outletId: String): Flow<OutletConfigEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStaff(staff: List<UserStaffEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserStaffEntity)

    @Query("SELECT * FROM users_staff WHERE uid = :uid LIMIT 1")
    suspend fun getUser(uid: String): UserStaffEntity?

    @Query("SELECT * FROM users_staff WHERE orgId = :orgId AND active = 1")
    fun observeActiveStaff(orgId: String): Flow<List<UserStaffEntity>>

    @Query("SELECT * FROM users_staff WHERE orgId = :orgId AND active = 1")
    suspend fun getActiveStaff(orgId: String): List<UserStaffEntity>
}
