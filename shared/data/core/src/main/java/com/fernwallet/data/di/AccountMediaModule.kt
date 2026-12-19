package com.fernwallet.data.di

import com.fernwallet.data.backup.BackupMedia
import com.fernwallet.data.backup.BackupPreferences
import com.fernwallet.data.backup.DataStoreBackupPreferences
import com.fernwallet.data.media.AccountMediaFiles
import com.fernwallet.data.media.AccountMediaStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class AccountMediaModule {
    @Binds
    abstract fun bindAccountMediaFiles(store: AccountMediaStore): AccountMediaFiles

    @Binds
    abstract fun bindBackupMedia(store: AccountMediaStore): BackupMedia

    @Binds
    abstract fun bindBackupPreferences(preferences: DataStoreBackupPreferences): BackupPreferences
}
