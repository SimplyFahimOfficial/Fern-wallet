package com.fernwallet.data.backup.auto

import android.content.Context
import android.content.SharedPreferences
import com.fernwallet.base.legacy.SharedPrefs
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * The real store on preferences that behave like Android's: a commit changes memory first and then writes the file,
 * and a process that dies leaves the file as it was. "Restart" is a store on what the file holds.
 */
class SharedPrefsAutoBackupStoreTest {
    private class ProcessKilled : Error()

    /** What a kill, or a full disk, can do to preferences. */
    private class FakePreferences(var disk: Map<String, Any?> = emptyMap()) : SharedPreferences {
        val memory = disk.toMutableMap()
        val commits = mutableListOf<Set<String>>()
        var killBeforeWrite = false
        var failWrite = false

        private object Removed

        inner class Ed : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private fun put(key: String?, value: Any?): SharedPreferences.Editor = apply { pending[key!!] = value }
            override fun putString(key: String?, value: String?): SharedPreferences.Editor = put(key, value ?: Removed)
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor =
                put(key, values)
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = put(key, value)
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = put(key, value)
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = put(key, value)
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = put(key, value)
            override fun remove(key: String?): SharedPreferences.Editor = put(key, Removed)
            override fun clear(): SharedPreferences.Editor = apply { memory.clear() }

            override fun commit(): Boolean {
                pending.forEach { (key, value) -> if (value === Removed) memory.remove(key) else memory[key] = value }
                commits += pending.keys.toSet()
                if (killBeforeWrite) throw ProcessKilled()
                if (failWrite) return false
                disk = memory.toMap()
                return true
            }

            override fun apply(): Unit = throw AssertionError("apply(): not on disk when it returns")
        }

        override fun getAll(): MutableMap<String, *> = memory.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = memory[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = memory[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = memory[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = memory[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = memory.containsKey(key)
        override fun edit(): SharedPreferences.Editor = Ed()
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ): Unit = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ): Unit = Unit
    }

    private fun storeOn(preferences: SharedPreferences): SharedPrefsAutoBackupStore {
        val context = mockk<Context>()
        val dir = createTempDirectory().toFile() // empty: nothing for the storage migration to move
        every { context.applicationContext } returns context
        every { context.getDatabasePath(any()) } answers { File(dir, firstArg<String>()) }
        every { context.filesDir } returns dir
        every { context.dataDir } returns dir
        every { context.getSharedPreferences(any(), any()) } returns preferences
        return SharedPrefsAutoBackupStore(SharedPrefs(context))
    }

    private val plain = AutoBackupConfig(enabled = true, folderUri = "content://tree/b", folderName = "B")

    private fun FakePreferences.restart() = FakePreferences(disk)

    @Test
    fun `turning encryption on is one write with the setting, the password and the revision`() {
        val file = FakePreferences()
        val store = storeOn(file)
        store.saveConfig(plain)
        file.commits.clear()

        store.saveConfigWithCredential(plain.copy(encrypted = true), "v1:wrapped")

        file.commits.size shouldBe 1
        file.commits.single().containsAll(
            listOf(
                SharedPrefsAutoBackupStore.ENCRYPTED,
                SharedPrefsAutoBackupStore.CREDENTIAL,
                SharedPrefsAutoBackupStore.REVISION
            )
        ) shouldBe true
    }

    @Test
    fun `a process killed before the write ends has neither the setting nor the password, after it both`() {
        val file = FakePreferences()
        storeOn(file).saveConfig(plain)
        val saved = file.restart()
        saved.killBeforeWrite = true

        shouldThrow<ProcessKilled> { storeOn(saved).saveConfigWithCredential(plain.copy(encrypted = true), "v1:w") }

        val after = storeOn(saved.restart())
        after.config().encrypted shouldBe false
        after.wrappedCredential() shouldBe null

        saved.restart().also { storeOn(it).saveConfigWithCredential(plain.copy(encrypted = true), "v1:w") }
            .let { storeOn(it.restart()) }.let {
                it.config().encrypted shouldBe true
                it.wrappedCredential() shouldBe "v1:w"
            }
    }

    @Test
    fun `a write that fails throws and leaves memory and disk as they were`() {
        val file = FakePreferences()
        val store = storeOn(file)
        store.saveConfigWithCredential(plain.copy(encrypted = true), "v1:old")
        val revision = store.revision()
        file.failWrite = true

        shouldThrow<IllegalStateException> { store.saveConfigWithCredential(plain.copy(encrypted = false), null) }
        shouldThrow<IllegalStateException> { store.saveConfigWithCredential(plain.copy(keep = 30), "v1:new") }

        // Android keeps a failed commit's values in memory; the store puts the old ones back.
        store.config().encrypted shouldBe true
        store.wrappedCredential() shouldBe "v1:old"
        store.revision() shouldBe revision
        file.disk[SharedPrefsAutoBackupStore.CREDENTIAL] shouldBe "v1:old"
    }

    @Test
    fun `turning encryption off removes the setting and the password in one write`() {
        val file = FakePreferences()
        val store = storeOn(file)
        store.saveConfigWithCredential(plain.copy(encrypted = true), "v1:w")
        file.commits.clear()

        store.saveConfigWithCredential(plain, null)

        file.commits.size shouldBe 1
        storeOn(file.restart()).let {
            it.config().encrypted shouldBe false
            it.wrappedCredential() shouldBe null
        }
    }

    @Test
    fun `settings, the password, the journal and the wipe are on disk when they return`() {
        val file = FakePreferences() // apply() fails the test: it returns before the file is written
        val store = storeOn(file)

        store.saveConfig(plain)
        store.saveWrappedCredential("v1:w")
        store.saveUnfinished(UnfinishedBackup("n", fileId = "f"))

        storeOn(file.restart()).let {
            it.config().folderUri shouldBe "content://tree/b"
            it.wrappedCredential() shouldBe "v1:w"
            it.unfinished() shouldBe listOf(UnfinishedBackup("n", fileId = "f"))
        }
        store.clear()
        storeOn(file.restart()).let {
            it.config().enabled shouldBe false
            it.wrappedCredential() shouldBe null
            it.unfinished() shouldBe emptyList()
        }
    }
}
