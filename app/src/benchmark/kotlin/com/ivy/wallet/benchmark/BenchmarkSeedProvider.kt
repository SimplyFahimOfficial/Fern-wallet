package com.ivy.wallet.benchmark

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import com.ivy.base.legacy.SharedPrefs
import com.ivy.benchmark.seed.BenchmarkSeed
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.db.dao.read.AccountDao
import com.ivy.data.db.dao.write.WriteExchangeRatesDao
import com.ivy.data.repository.LegalRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Fills a freshly installed benchmark build with [BenchmarkSeed] and skips onboarding, so the
 * macrobenchmarks measure a realistic wallet. Exists only in the benchmark build types.
 * Refuses to touch a wallet that already has accounts.
 */
class BenchmarkSeedProvider : ContentProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun backup(): BackupDataUseCase
        fun accounts(): AccountDao
        fun rates(): WriteExchangeRatesDao
        fun prefs(): SharedPrefs
        fun legal(): LegalRepository
        fun json(): Json
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != SEED) return null
        // Exported so the benchmark APK (another app) can reach it; nobody else may. The caller is
        // checked by package name only: this build holds nothing but invented data, and it only
        // fills a wallet that is empty. The shell is how a developer calls it by hand.
        if (callingPackage !in ALLOWED_CALLERS) throw SecurityException("Not allowed: $callingPackage")
        val deps = EntryPointAccessors.fromApplication(requireNotNull(context).applicationContext, Deps::class.java)
        return Bundle().apply { putString(SEEDED_ON, runBlocking { seed(deps) }) }
    }

    /**
     * Fills an empty wallet and returns the (UTC) day the wallet was seeded on: its dates are
     * relative to that day, so the benchmarks refuse a wallet seeded on an earlier one. Null for a
     * wallet that wasn't seeded here.
     */
    private suspend fun seed(deps: Deps): String? {
        if (deps.accounts().findAll().isNotEmpty()) return deps.prefs().getString(SEEDED_ON, null)
        val today = LocalDate.now(ZoneOffset.UTC)
        val wallet = BenchmarkSeed.generate(today)
        // The accounts are what "already seeded" means (above), so they are written last: a failure
        // before that leaves a wallet that a retry seeds again.
        deps.rates().saveMany(wallet.exchangeRates)
        deps.prefs().putBoolean(SharedPrefs.ONBOARDING_COMPLETED, true)
        deps.legal().setDisclaimerAccepted(true)
        val result = deps.backup().importJson(deps.json().encodeToString(wallet.data))
        check(result.failure == null) { "Seeding failed: ${result.failure}" }
        deps.prefs().putString(SEEDED_ON, today.toString())
        return today.toString()
    }

    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ): Int = 0

    companion object {
        const val SEED = "seed"
        const val SEEDED_ON = "benchmark_seeded_on"

        // The macrobenchmark test APK (benchmark/macro) and `adb shell content call`.
        private val ALLOWED_CALLERS = setOf("com.ivy.benchmark.macro", "com.android.shell")
    }
}
