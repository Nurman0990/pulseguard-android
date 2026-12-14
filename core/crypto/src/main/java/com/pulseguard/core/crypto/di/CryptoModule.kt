package com.pulseguard.core.crypto.di

import com.pulseguard.core.crypto.AndroidKeyStoreCryptoManager
import com.pulseguard.core.crypto.DeviceCryptoManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CryptoModule {

    @Binds
    @Singleton
    abstract fun bindDeviceCryptoManager(
        impl: AndroidKeyStoreCryptoManager,
    ): DeviceCryptoManager
}
