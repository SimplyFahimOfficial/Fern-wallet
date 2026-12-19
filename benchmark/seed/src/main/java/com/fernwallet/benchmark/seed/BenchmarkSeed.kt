package com.fernwallet.benchmark.seed

import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.model.IntervalType
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.backup.FernWalletCompleteData
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TransactionEntity
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.random.Random

/**
 * The reference data set of docs/PERFORMANCE.md: 20,000 settled transactions spread over five
 * years, 10 accounts, 30 categories, three currencies and 20 planned payment rules (plus three
 * upcoming occurrences per rule, as the app generates them).
 *
 * Everything is invented: names are "Benchmark ...", titles come from a fixed list of generic words
 * and rates are round numbers, not market data. The same [today] gives the same wallet on every
 * run and device (ids come from names, amounts from a seeded generator).
 */
@Suppress("MagicNumber") // the invented amounts, rates and ranges of the sample wallet are the point
object BenchmarkSeed {
    const val TRANSACTION_COUNT = 20_000
    const val ACCOUNT_COUNT = 10
    const val CATEGORY_COUNT = 30
    const val RULE_COUNT = 20
    const val UPCOMING_PER_RULE = 3
    const val HISTORY_YEARS = 5L
    const val BASE_CURRENCY = "USD"
    const val WALLET_NAME = "Benchmark"

    /** A title in the seeded data, for the search journey. */
    const val SEARCH_WORD = "Coffee"

    /** USD-based rates; account currencies cycle through these three. */
    val rates = mapOf("USD" to 1.0, "EUR" to 0.92, "INR" to 83.0)

    private const val RANDOM_SEED = 2_026_1208
    private const val SECONDS_PER_DAY = 86_400
    private const val TRANSFER_SHARE = 8
    private const val INCOME_SHARE = 20 // transfers + incomes, out of 100
    private const val PERCENT = 100
    private const val SETTLED_AT_MOST_SECONDS = 3_600 // keeps today's rows in the past
    private val titles = listOf(
        SEARCH_WORD, "Groceries", "Rent", "Transport", "Lunch", "Books", "Pharmacy", "Cinema",
        "Fuel", "Utilities", "Snacks", "Gym", "Taxi", "Internet", "Phone", "Gifts", "Clothes",
        "Repairs", "Travel", "Dinner", "Coffee beans", "Parking", "Software", "Charity",
    )
    private val colors = listOf(0xFF13876A, 0xFF1E88E5, 0xFFE53935, 0xFFFB8C00, 0xFF8E24AA, 0xFF00897B)
        .map { it.toInt() }

    class Wallet(val data: FernWalletCompleteData, val exchangeRates: List<ExchangeRateEntity>)

    fun accountName(index: Int): String = "Benchmark Account %02d".format(index + 1)
    fun categoryName(index: Int): String = "Benchmark Category %02d".format(index + 1)

    @Suppress("LongMethod")
    fun generate(today: LocalDate): Wallet {
        val random = Random(RANDOM_SEED)
        val accounts = List(ACCOUNT_COUNT) { i ->
            AccountEntity(
                name = accountName(i),
                currency = currencyOf(i),
                color = colors[i % colors.size],
                orderNum = i.toDouble(),
                id = id("account", i),
            )
        }
        val categories = List(CATEGORY_COUNT) { i ->
            CategoryEntity(
                name = categoryName(i),
                color = colors[i % colors.size],
                orderNum = i.toDouble(),
                id = id("category", i),
            )
        }

        val firstDay = today.minusYears(HISTORY_YEARS)
        val days = ChronoUnit.DAYS.between(firstDay, today)
        val settled = List(TRANSACTION_COUNT) { i ->
            val dayOffset = i * (days + 1) / TRANSACTION_COUNT
            val drawn = random.nextInt(SECONDS_PER_DAY)
            val seconds = if (dayOffset == days) drawn % SETTLED_AT_MOST_SECONDS else drawn
            val at = firstDay.plusDays(dayOffset).atStartOfDay().toInstant(ZoneOffset.UTC).plusSeconds(seconds.toLong())
            val roll = random.nextInt(PERCENT)
            val type = when {
                roll < TRANSFER_SHARE -> TransactionType.TRANSFER
                roll < INCOME_SHARE -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
            val from = random.nextInt(ACCOUNT_COUNT)
            val to = (from + 1 + random.nextInt(ACCOUNT_COUNT - 1)) % ACCOUNT_COUNT
            val isTransfer = type == TransactionType.TRANSFER
            val amount = amountIn(currencyOf(from), random) * if (type == TransactionType.INCOME) 10 else 1
            TransactionEntity(
                accountId = accounts[from].id,
                type = type,
                amount = amount,
                toAccountId = accounts[to].id.takeIf { isTransfer },
                toAmount = convert(amount, currencyOf(from), currencyOf(to)).takeIf { isTransfer },
                title = titles[random.nextInt(titles.size)],
                dateTime = at,
                categoryId = categories[random.nextInt(CATEGORY_COUNT)].id.takeIf { !isTransfer },
                id = id("transaction", i),
            )
        }

        val rules = List(RULE_COUNT) { i ->
            PlannedPaymentRuleEntity(
                startDate = today.minusMonths(6).plusDays(i.toLong()).atStartOfDay().toInstant(ZoneOffset.UTC),
                intervalN = 1,
                intervalType = if (i % 2 == 0) IntervalType.MONTH else IntervalType.WEEK,
                oneTime = false,
                type = if (i % 5 == 0) TransactionType.INCOME else TransactionType.EXPENSE,
                accountId = accounts[i % ACCOUNT_COUNT].id,
                amount = amountIn(currencyOf(i % ACCOUNT_COUNT), random),
                categoryId = categories[i % CATEGORY_COUNT].id,
                title = "Benchmark rule ${i + 1}",
                id = id("rule", i),
            )
        }
        val upcoming = rules.flatMapIndexed { i, rule ->
            List(UPCOMING_PER_RULE) { k ->
                TransactionEntity(
                    accountId = rule.accountId,
                    type = rule.type,
                    amount = rule.amount,
                    title = rule.title,
                    categoryId = rule.categoryId,
                    dueDate = today.plusDays(1L + i + 7L * k).atStartOfDay().toInstant(ZoneOffset.UTC),
                    recurringRuleId = rule.id,
                    id = id("upcoming", i * UPCOMING_PER_RULE + k),
                )
            }
        }

        val settings = SettingsEntity(
            theme = Theme.LIGHT,
            currency = BASE_CURRENCY,
            bufferAmount = 0.0,
            name = WALLET_NAME,
            id = id("settings", 0),
        )
        val exchangeRates = rates.filterKeys { it != BASE_CURRENCY }
            .map { (currency, rate) -> ExchangeRateEntity(BASE_CURRENCY, currency, rate) }
        val data = FernWalletCompleteData(
            formatVersion = FernWalletCompleteData.FORMAT_VERSION_WITH_RATES,
            accounts = accounts,
            categories = categories,
            plannedPaymentRules = rules,
            settings = listOf(settings),
            transactions = settled + upcoming,
        )
        return Wallet(data, exchangeRates)
    }

    // Three currencies in a fixed rotation: USD, EUR, INR, USD, ...
    private fun currencyOf(account: Int): String = rates.keys.elementAt(account % rates.size)

    // Whole units for INR (no minor unit in practice), cents for the others.
    private fun amountIn(currency: String, random: Random): Double =
        if (currency == "INR") (50 + random.nextInt(30_000)).toDouble() else (100 + random.nextInt(40_000)) / 100.0

    private fun convert(amount: Double, from: String, to: String): Double =
        Math.round(amount / rates.getValue(from) * rates.getValue(to) * 100) / 100.0

    private fun id(kind: String, index: Int): UUID = UUID.nameUUIDFromBytes("fern-benchmark/$kind/$index".toByteArray())
}
