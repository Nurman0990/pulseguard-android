package com.pulseguard.core.database.di

import android.content.Context
import androidx.room.Room
import com.pulseguard.core.database.PulseGuardDatabase
import com.pulseguard.core.database.dao.SecurityAlertDao
import com.pulseguard.core.database.dao.TransactionDao
import com.pulseguard.core.database.dao.WalletDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun providePulseGuardDatabase(
        @ApplicationContext context: Context,
    ): PulseGuardDatabase = Room.databaseBuilder(
        context,
        PulseGuardDatabase::class.java,
        PulseGuardDatabase.DATABASE_NAME,
    )
        .addMigrations(PulseGuardDatabase.MIGRATION_1_2)
        .build()

    @Provides
    fun provideWalletDao(database: PulseGuardDatabase): WalletDao = database.walletDao()

    @Provides
    fun provideTransactionDao(database: PulseGuardDatabase): TransactionDao = database.transactionDao()

    @Provides
    fun provideSecurityAlertDao(database: PulseGuardDatabase): SecurityAlertDao = database.securityAlertDao()
}
