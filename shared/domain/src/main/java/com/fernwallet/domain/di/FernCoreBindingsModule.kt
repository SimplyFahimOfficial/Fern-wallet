package com.fernwallet.domain.di

import com.fernwallet.domain.features.Features
import com.fernwallet.domain.features.FernFeatures
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
interface FernCoreBindingsModule {
    @Binds
    fun bindFeatures(features: FernFeatures): Features
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface FeaturesEntryPoint {
    fun getFeatures(): Features
}
