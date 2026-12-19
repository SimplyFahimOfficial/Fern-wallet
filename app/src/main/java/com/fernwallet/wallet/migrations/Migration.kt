package com.fernwallet.wallet.migrations

interface Migration {
    val key: String

    suspend fun migrate()
}
