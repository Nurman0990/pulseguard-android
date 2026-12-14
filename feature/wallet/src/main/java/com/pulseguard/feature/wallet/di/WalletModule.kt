package com.pulseguard.feature.wallet.di

import com.pulseguard.feature.wallet.data.WalletRepositoryImpl
import com.pulseguard.feature.wallet.domain.WalletRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class WalletModule {

    @Binds
    @Singleton
    abstract fun bindWalletRepository(impl: WalletRepositoryImpl): WalletRepository
}
