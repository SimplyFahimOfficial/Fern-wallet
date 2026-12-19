package com.fernwallet.base.di

import com.fernwallet.base.resource.AndroidResourceProvider
import com.fernwallet.base.resource.ResourceProvider
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.base.threading.FernDispatchersProvider
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.base.time.impl.DeviceTimeProvider
import com.fernwallet.base.time.impl.StandardTimeConverter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
interface BaseHiltBindings {
    @Binds
    fun dispatchersProvider(impl: FernDispatchersProvider): DispatchersProvider

    @Binds
    fun bindTimezoneProvider(impl: DeviceTimeProvider): TimeProvider

    @Binds
    fun bindTimeConverter(impl: StandardTimeConverter): TimeConverter

    @Binds
    fun resourceProvider(impl: AndroidResourceProvider): ResourceProvider
}