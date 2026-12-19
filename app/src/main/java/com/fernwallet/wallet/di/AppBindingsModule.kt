package com.fernwallet.wallet.di

import com.fernwallet.domain.AppStarter
import com.fernwallet.wallet.FernAppStarter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AppBindingsModule {
    @Binds
    abstract fun appStarter(appStarter: FernAppStarter): AppStarter
}
