package com.ivy.data.di

import com.ivy.data.backup.auto.AutoBackupStore
import com.ivy.data.backup.auto.BackupCredentialVault
import com.ivy.data.backup.auto.BackupFolders
import com.ivy.data.backup.auto.KeystoreCredentialVault
import com.ivy.data.backup.auto.SafBackupFolders
import com.ivy.data.backup.auto.SharedPrefsAutoBackupStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AutoBackupModule {
    @Binds
    @Singleton
    abstract fun bindStore(store: SharedPrefsAutoBackupStore): AutoBackupStore

    @Binds
    @Singleton
    abstract fun bindVault(vault: KeystoreCredentialVault): BackupCredentialVault

    @Binds
    abstract fun bindFolders(folders: SafBackupFolders): BackupFolders
}
