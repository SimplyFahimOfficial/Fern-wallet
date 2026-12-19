package com.fernwallet.ui.di

import com.fernwallet.ui.time.DevicePreferences
import com.fernwallet.ui.time.TimeFormatter
import com.fernwallet.ui.time.impl.AndroidDateTimePicker
import com.fernwallet.ui.time.impl.AndroidDevicePreferences
import com.fernwallet.ui.time.impl.DateTimePicker
import com.fernwallet.ui.time.impl.FernTimeFormatter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
interface FernUiBindings {
    @Binds
    fun timeFormatter(impl: FernTimeFormatter): TimeFormatter

    @Binds
    fun deviceTimePreferences(impl: AndroidDevicePreferences): DevicePreferences

    @Binds
    fun dateTimePicker(impl: AndroidDateTimePicker): DateTimePicker
}