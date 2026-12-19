package com.fernwallet.data.datastore

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

typealias FernDataStore = DataStore<Preferences>

val Context.dataStore: FernDataStore by preferencesDataStore(
    name = "ivy_wallet_datastore_v1"
)

@Composable
fun datastore(): FernDataStore {
    return LocalContext.current.dataStore
}
