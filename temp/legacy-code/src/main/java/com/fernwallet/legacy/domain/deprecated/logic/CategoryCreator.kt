package com.fernwallet.wallet.domain.deprecated.logic

import com.fernwallet.legacy.LogoutLogic
import androidx.compose.ui.graphics.toArgb
import arrow.core.raise.either
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateCategoryData
import com.fernwallet.wallet.domain.pure.util.nextOrderNum
import java.util.UUID
import javax.inject.Inject
import timber.log.Timber

class CategoryCreator @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val logoutLogic: LogoutLogic,
) {
    suspend fun createCategory(
        data: CreateCategoryData,
        since: Int = LogoutLogic.wipeCount.get(), // taken when the user's action started
        onRefreshUI: suspend (Category) -> Unit
    ) {
        val name = data.name
        if (name.isBlank()) return

        // Writes requested before "Delete all data" ran are dropped: they'd restore erased data.
        try {
            val newCategory = ioThread {
                val newCategory: Category? = either {
                    Category(
                        name = NotBlankTrimmedString.from(name.trim()).bind(),
                        color = ColorInt(data.color.toArgb()),
                        icon = data.icon?.let(IconAsset::from)?.getOrNull(),
                        orderNum = categoryRepository.findMaxOrderNum().nextOrderNum(),
                        id = CategoryId(UUID.randomUUID()),
                    )
                }.getOrNull()

                newCategory?.takeIf { logoutLogic.unlessWiping(since) { categoryRepository.save(it) } != null }
            }

            newCategory?.let { onRefreshUI(it) }
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    suspend fun editCategory(
        updatedCategory: Category,
        since: Int = LogoutLogic.wipeCount.get(),
        onRefreshUI: suspend (Category) -> Unit
    ) {
        if (updatedCategory.name.value.isBlank()) return

        try {
            val saved = ioThread { logoutLogic.unlessWiping(since) { categoryRepository.save(updatedCategory) } }

            if (saved != null) onRefreshUI(updatedCategory)
        } catch (e: Exception) {
            Timber.e(e)
        }
    }
}
