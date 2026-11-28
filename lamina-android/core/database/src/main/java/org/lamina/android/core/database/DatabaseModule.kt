package org.lamina.android.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

interface DatabaseTransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

@Singleton
class RoomTransactionRunner @Inject constructor(
    private val database: LaminaDatabase,
) : DatabaseTransactionRunner {
    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction { block() }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideLaminaDatabase(@ApplicationContext context: Context): LaminaDatabase =
        Room.databaseBuilder(
            context,
            LaminaDatabase::class.java,
            "lamina_android.db",
        )
            .addMigrations(LaminaDatabase.MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    @Singleton
    fun provideTransactionRunner(impl: RoomTransactionRunner): DatabaseTransactionRunner = impl

    @Provides
    fun provideThemeDao(db: LaminaDatabase): ThemeDao = db.themeDao()

    @Provides
    fun provideBackupDao(db: LaminaDatabase): BackupDao = db.backupDao()

    @Provides
    fun provideOperationLogDao(db: LaminaDatabase): OperationLogDao = db.operationLogDao()

    @Provides
    fun provideLauncherDao(db: LaminaDatabase): LauncherDao = db.launcherDao()
}
