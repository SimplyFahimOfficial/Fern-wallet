package com.fernwallet.data.repository

import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.data.db.dao.fake.FakeAccountDao
import com.fernwallet.data.db.dao.fake.FakeSettingsDao
import com.fernwallet.data.media.FakeAccountMediaFiles
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.fake.fakeRepositoryMemoFactory
import com.fernwallet.data.repository.mapper.AccountMapper
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.UUID

private const val OriginalLogoPath = "/media/logo1.png"
private const val ReplacementLogoPath = "/media/logo2.png"
private const val BackgroundImagePath = "/media/bg1.jpg"

/** An account's logo and background files go when they're replaced or the account is deleted. */
class AccountMediaCleanupTest {
    private val dao = FakeAccountDao()
    private val files = FakeAccountMediaFiles()
    private val settingsDao = FakeSettingsDao()
    private val repository = AccountRepository(
        mapper = AccountMapper(CurrencyRepository(settingsDao, settingsDao, TestDispatchersProvider)),
        accountDao = dao,
        writeAccountDao = dao,
        dispatchersProvider = TestDispatchersProvider,
        memoFactory = fakeRepositoryMemoFactory(),
        mediaFiles = files,
    )
    private val account = Account(
        id = AccountId(UUID.randomUUID()),
        name = NotBlankTrimmedString.unsafe("Indie"),
        asset = AssetCode.unsafe("INR"),
        color = ColorInt(1),
        icon = null,
        includeInBalance = true,
        orderNum = 0.0,
        appearance = AccountAppearance(
            customLogoPath = OriginalLogoPath,
            backgroundStyle = AccountBackgroundStyle.Image,
            backgroundImagePath = BackgroundImagePath,
        ),
    )

    @Test
    fun `replacing the logo deletes the old file only`() = runTest {
        repository.save(account)
        files.deleted.shouldBeEmpty()

        repository.save(account.copy(appearance = account.appearance.copy(customLogoPath = ReplacementLogoPath)))

        files.deleted shouldContainExactly listOf(OriginalLogoPath)
    }

    @Test
    fun `deleting the account deletes its files`() = runTest {
        repository.save(account)
        repository.deleteById(account.id)
        files.deleted shouldContainExactly listOf(OriginalLogoPath, BackgroundImagePath)
    }

    @Test
    fun `wiping all accounts clears the media folder`() = runTest {
        repository.deleteAll()
        files.deletedAll shouldBe true
    }
}
