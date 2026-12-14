package com.pulseguard.core.common.di

import com.pulseguard.core.common.coroutines.DefaultDispatcherProvider
import com.pulseguard.core.common.coroutines.DispatcherProvider
import com.pulseguard.core.common.session.DefaultSessionEventBus
import com.pulseguard.core.common.session.SessionEventBus
import com.pulseguard.core.common.storage.EncryptedTokenStorage
import com.pulseguard.core.common.storage.TokenStorage
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CommonModule {

    @Binds
    @Singleton
    abstract fun bindDispatcherProvider(impl: DefaultDispatcherProvider): DispatcherProvider

    @Binds
    @Singleton
    abstract fun bindTokenStorage(impl: EncryptedTokenStorage): TokenStorage

    @Binds
    @Singleton
    abstract fun bindSessionEventBus(impl: DefaultSessionEventBus): SessionEventBus
}
