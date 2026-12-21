package com.fernwallet.wallet.ui.theme.modal

import android.content.Context
import androidx.annotation.StringRes
import com.fernwallet.ui.R

/**
 * The words the app already has in the user's language (its default category and account names) for the icons they
 * describe, so a Russian or German user finds the bank icon with their own word. An icon or category without an
 * entry is found by its English words only; the search never needs a translation to work.
 */
private val ENTRY_STRINGS: Map<String, Int> = mapOf(
    "account" to R.string.account,
    "cash" to R.string.cash,
    "bank" to R.string.bank,
    "revolut" to R.string.revoult,
    "clothes" to R.string.clothes,
    "clothes2" to R.string.clothes,
    "family" to R.string.family,
    "education" to R.string.education,
    "fitness" to R.string.fitness,
    "loan" to R.string.loans,
    "orderfood" to R.string.order_food,
    "orderfood2" to R.string.order_food,
    "pet" to R.string.pet,
    "restaurant" to R.string.restaurant,
    "selfdevelopment" to R.string.self_development,
    "work" to R.string.work,
    "vehicle" to R.string.car,
    "bills" to R.string.bills_fees,
    "gift" to R.string.gifts,
    "groceries" to R.string.groceries,
    "health" to R.string.health,
    "house" to R.string.home,
    "makeup" to R.string.beauty,
    "hairdresser" to R.string.beauty,
    "shopping" to R.string.shopping,
    "shopping2" to R.string.shopping,
    "sports" to R.string.sports,
    "transport" to R.string.transport,
    "travel" to R.string.travel,
    "fooddrink" to R.string.food_drinks,
    "ic_vue_building_bank" to R.string.bank,
    "ic_vue_building_house" to R.string.home,
    "ic_vue_main_home" to R.string.home,
    "ic_vue_main_gift" to R.string.gifts,
    "ic_vue_transport_car" to R.string.car,
    "ic_vue_money_wallet_money" to R.string.cash,
)

/** Per category, in the order of [ICON_CATEGORIES]. */
private val CATEGORY_STRINGS: List<List<Int>> = listOf(
    listOf(R.string.bank, R.string.cash, R.string.accounts), // Banking & Payments
    listOf(R.string.income, R.string.expenses), // Income & Expenses
    listOf(R.string.investments), // Savings & Investments
    listOf(R.string.loans), // Loans & Insurance
    listOf(R.string.groceries, R.string.food_drinks, R.string.restaurant), // Food & Groceries
    listOf(R.string.shopping, R.string.clothes), // Shopping
    listOf(R.string.transport, R.string.car), // Transport & Vehicles
    listOf(R.string.travel), // Travel
    listOf(R.string.home, R.string.bills_fees), // Home & Utilities
    listOf(R.string.health, R.string.fitness, R.string.sports), // Health & Fitness
    listOf(R.string.education, R.string.self_development), // Education
    listOf(R.string.entertainment), // Entertainment & Gaming
    listOf(R.string.bills_fees), // Subscriptions & Services
    listOf(R.string.work), // Business & Technology
    listOf(R.string.family, R.string.pet), // Family & Pets
    listOf(R.string.gifts), // Gifts & Donations
    emptyList(), // Brands & Apps
    listOf(R.string.crypto), // Cryptocurrency
    listOf(R.string.other), // Others
)

/** The index of [entries] with the words [context] has in its language (the current locale) added. */
fun localizedIconIndex(context: Context, entries: List<IconEntry> = ICON_CATALOG): IconIndex = IconIndex(
    entries = entries,
    categories = ICON_CATEGORIES,
    localizedName = { entry -> ENTRY_STRINGS[entry.id]?.let { context.getString(it) } },
    localizedCategory = { index -> CATEGORY_STRINGS[index].joinToString(" ") { context.getString(it) } },
)

@StringRes
internal fun localizedLabelRes(id: String): Int? = ENTRY_STRINGS[id]

internal fun localizedCategoryRes(index: Int): List<Int> = CATEGORY_STRINGS[index]
