package com.pulseguard.app.di

import com.pulseguard.core.network.di.BaseUrl
import com.pulseguard.core.network.di.WsUrl
import com.pulseguard.app.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object AppConfigModule {

    @Provides
    @BaseUrl
    fun provideBaseUrl(): String = BuildConfig.BASE_URL

    @Provides
    @WsUrl
    fun provideWsUrl(): String = BuildConfig.WS_URL
}
