package com.yopos.app.di

import android.content.Context
import androidx.room.Room
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.yopos.app.data.local.YoPosDatabase
import com.yopos.app.data.local.dao.CoreDao
import com.yopos.app.data.local.dao.OperationsDao
import com.yopos.app.data.local.dao.OutboxDao
import com.yopos.app.data.local.dao.PosDao
import com.yopos.app.data.repository.AdminAndStaffRepository
import com.yopos.app.data.repository.AdminAndStaffRepositoryImpl
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.data.repository.AnalyticsRepositoryImpl
import com.yopos.app.data.repository.AuthRepository
import com.yopos.app.data.repository.AuthRepositoryImpl
import com.yopos.app.data.repository.BillingAndTablesRepository
import com.yopos.app.data.repository.BillingAndTablesRepositoryImpl
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.data.repository.OperationsRepositoryImpl
import com.yopos.app.data.repository.OutboxRepository
import com.yopos.app.data.repository.OutboxRepositoryImpl
import com.yopos.app.data.repository.OutletRepository
import com.yopos.app.data.repository.OutletRepositoryImpl
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.data.repository.PosRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Provides
    @Singleton
    fun provideFirebaseFirestore(): FirebaseFirestore {
        val fs = FirebaseFirestore.getInstance()
        val settings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(
                PersistentCacheSettings.newBuilder().build()
            )
            .build()
        runCatching { fs.firestoreSettings = settings }
        return fs
    }

    @Provides
    @Singleton
    fun provideFirebaseDatabase(): FirebaseDatabase = FirebaseDatabase.getInstance()
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideYoPosDatabase(
        @ApplicationContext context: Context
    ): YoPosDatabase = Room.databaseBuilder(
        context,
        YoPosDatabase::class.java,
        "yopos_native.db"
    )
        .fallbackToDestructiveMigration()
        .build()

    @Provides
    fun provideCoreDao(db: YoPosDatabase): CoreDao = db.coreDao()

    @Provides
    fun provideOutboxDao(db: YoPosDatabase): OutboxDao = db.outboxDao()

    @Provides
    fun providePosDao(db: YoPosDatabase): PosDao = db.posDao()

    @Provides
    fun provideOperationsDao(db: YoPosDatabase): OperationsDao = db.operationsDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun bindOutletRepository(impl: OutletRepositoryImpl): OutletRepository

    @Binds
    @Singleton
    abstract fun bindOutboxRepository(impl: OutboxRepositoryImpl): OutboxRepository

    @Binds
    @Singleton
    abstract fun bindPosRepository(impl: PosRepositoryImpl): PosRepository

    @Binds
    @Singleton
    abstract fun bindBillingAndTablesRepository(impl: BillingAndTablesRepositoryImpl): BillingAndTablesRepository

    @Binds
    @Singleton
    abstract fun bindOperationsRepository(impl: OperationsRepositoryImpl): OperationsRepository

    @Binds
    @Singleton
    abstract fun bindAnalyticsRepository(impl: AnalyticsRepositoryImpl): AnalyticsRepository

    @Binds
    @Singleton
    abstract fun bindAdminAndStaffRepository(impl: AdminAndStaffRepositoryImpl): AdminAndStaffRepository

    @Binds
    @Singleton
    abstract fun bindAdvancedFeaturesRepository(
        impl: com.yopos.app.data.repository.AdvancedFeaturesRepositoryImpl
    ): com.yopos.app.data.repository.AdvancedFeaturesRepository

    @Binds
    @Singleton
    abstract fun bindOrderLifecycleRepository(
        impl: com.yopos.app.data.repository.OrderLifecycleRepositoryImpl
    ): com.yopos.app.data.repository.OrderLifecycleRepository
}
