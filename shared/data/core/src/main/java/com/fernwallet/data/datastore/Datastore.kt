package com.fernwallet.data.datastore

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.fernwallet.base.storage.StorageIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

typealias FernDataStore = DataStore<Preferences>

@Volatile
private var instance: FernDataStore? = null
private val lock = Any()

/**
 * The app's one Preferences DataStore. Built like the `preferencesDataStore` delegate (one instance per process,
 * IO scope), but its file name is decided at run time: see [StorageIdentity].
 */
val Context.dataStore: FernDataStore
    get() = instance ?: synchronized(lock) {
        instance ?: PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + SupervisorJob())) {
            applicationContext.preferencesDataStoreFile(StorageIdentity.names(applicationContext).dataStore)
        }.also { instance = it }
    }

@Composable
fun datastore(): FernDataStore {
    return LocalContext.current.dataStore
}
