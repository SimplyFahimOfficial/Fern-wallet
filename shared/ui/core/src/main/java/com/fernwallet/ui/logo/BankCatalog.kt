package com.fernwallet.ui.logo

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.fernwallet.ui.R
import java.text.Normalizer
import java.util.Locale

/** What a bank-like entry is; sets the pictogram shown on its colour and the label under its name. */
enum class BankKind(val code: Char, @StringRes val label: Int, @DrawableRes val glyph: Int) {
    Bank('B', R.string.bank_kind_bank, R.drawable.ic_logo_bank),
    Neobank('N', R.string.bank_kind_neobank, R.drawable.ic_logo_card),
    Wallet('W', R.string.bank_kind_wallet, R.drawable.ic_logo_wallet),
    CardIssuer('C', R.string.bank_kind_card_issuer, R.drawable.ic_logo_credit_card),
    Network('X', R.string.bank_kind_network, R.drawable.ic_logo_credit_card),
    Bnpl('L', R.string.bank_kind_bnpl, R.drawable.ic_logo_payments),
    Investing('I', R.string.bank_kind_investing, R.drawable.ic_logo_investment),
    Crypto('K', R.string.bank_kind_crypto, R.drawable.ic_logo_savings),
}

/** Country (- for none) and kind of the first registry's brands: id | country | kind (as in [BankTable]). */
private const val BrandOriginTable = """
sbi|IN|B
hdfcbank|IN|B
icicibank|IN|B
axisbank|IN|B
kotak|IN|B
idfcfirst|IN|B
indusind|IN|B
yesbank|IN|B
canara|IN|B
pnb|IN|B
bankofbaroda|IN|B
unionbank|IN|B
bankofindia|IN|B
idbi|IN|B
federal|IN|B
aubank|IN|B
slice|IN|N
jupiter|IN|N
fi|IN|N
upi|IN|X
bhim|IN|W
googlepay|-|W
phonepe|IN|W
paytm|IN|W
amazonpay|-|W
cred|IN|W
mobikwik|IN|W
freecharge|IN|W
zerodha|IN|I
groww|IN|I
upstox|IN|I
visa|-|X
mastercard|-|X
rupay|IN|X
americanexpress|-|C
dinersclub|-|C
paypal|-|W
applepay|-|W
wise|-|W
revolut|-|N
chase|US|B
bankofamerica|US|B
citi|US|B
hsbc|GB|B
cashapp|US|W
venmo|US|W
bitcoin|-|K
ethereum|-|K
"""

private val BrandOrigin: Map<String, Pair<String?, BankKind>> = BrandOriginTable.lineSequence()
    .map { it.trim().split('|') }
    .filter { it.size == 3 }
    .associate { (id, country, kind) ->
        id to (country.takeIf { it != "-" } to BankKind.entries.first { it.code == kind.single() })
    }

internal fun LogoSpec.withOrigin(): LogoSpec =
    BrandOrigin[id]?.let { (country, kind) -> copy(country = country, kind = kind) } ?: this

/** A search result or list row: the registry entry and where it came from. */
object BankCatalog {
    /** The worldwide entries of [BankTable], in table order (best known first within a country). */
    val specs: List<LogoSpec> by lazy { BankTable.lineSequence().mapNotNull(::parse).toList() }

    private fun parse(line: String): LogoSpec? {
        val cells = line.trim().split('|')
        if (cells.size != Columns) return null
        val kind = BankKind.entries.first { it.code == cells[KindColumn].single() }
        return LogoSpec(
            id = cells[0],
            name = cells[1],
            aliases = cells[2].split(';').filter { it.isNotBlank() },
            category = when (kind) {
                BankKind.Bank, BankKind.Neobank -> LogoCategory.Banks
                BankKind.Wallet, BankKind.Bnpl -> LogoCategory.Wallets
                BankKind.CardIssuer, BankKind.Network -> LogoCategory.Cards
                BankKind.Investing, BankKind.Crypto -> LogoCategory.Investing
            },
            art = LogoArt.Glyph(kind.glyph),
            brandColor = 0xFF000000L or cells[ColorColumn].toLong(radix = 16),
            country = cells[CountryColumn],
            kind = kind,
        )
    }

    // Names only: an abbreviation is shared by different banks ("SCB" is Standard Chartered and Siam Commercial).
    private val byName: Map<String, LogoSpec> by lazy { banks.associateBy { fold(it.name) } }

    /** The entry whose name is [name] (case and accents aside), or null. An alias never identifies a bank. */
    fun match(name: String): LogoSpec? = byName[fold(name)]

    /** The ids of [specs]. */
    val worldwideIds: Set<String> by lazy { specs.mapTo(HashSet()) { it.id } }

    /** Every bank-like entry of the registry: the first logos and the worldwide catalogue, not the generic icons. */
    val banks: List<LogoSpec> by lazy { Logos.all.filter { it.kind != null } }

    /**
     * Banks matching [query] by name, abbreviation, alias or country (its name in the device's language, or its code),
     * best first. A blank query matches none. Case, accents and punctuation do not matter.
     */
    fun search(query: String, locale: Locale = Locale.getDefault(), among: List<LogoSpec> = banks): List<LogoSpec> {
        val tokens = fold(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        return among.mapIndexedNotNull { index, spec ->
            val rank = rankOf(spec, tokens, locale)
            if (rank == null) null else Triple(rank, index, spec)
        }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
    }

    // The rank is the position in the list below: name, alias, prefix, word, alias part, name part, country.
    @Suppress("MagicNumber")
    // The worst rank of any token (every token must match something); lower is better.
    private fun rankOf(spec: LogoSpec, tokens: List<String>, locale: Locale): Int? {
        val name = fold(spec.name)
        val aliases = spec.aliases.map(::fold)
        val country = spec.country?.let { fold(countryName(it, locale)) + " " + it.lowercase() }.orEmpty()
        return tokens.maxOfOrNull { token ->
            when {
                name == token -> 0
                token in aliases -> 1
                name.startsWith(token) -> 2
                name.startsWithWord(token) || aliases.any { it.startsWithWord(token) } -> 3
                aliases.any { it.contains(token) } -> 4
                name.contains(token) -> 5
                country.split(' ').any { it.startsWith(token) } -> 6
                else -> return null
            }
        }
    }

    private fun String.startsWithWord(prefix: String): Boolean = split(' ').any { it.startsWith(prefix) }

    private val Spaces = Regex("\\s+")

    /** Lower case, no accents, letters and digits only: "Société Générale" is "societe generale". */
    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).lowercase()
            .filter { it.isLetterOrDigit() || it == ' ' }
            .replace(Spaces, " ").trim()

    /** A country's name in [locale] (its code if the platform has none). */
    fun countryName(code: String, locale: Locale = Locale.getDefault()): String =
        Locale.Builder().setRegion(code).build().getDisplayCountry(locale).ifBlank { code }

    /** The region a country belongs to; [Region.Global] for none. */
    fun regionOf(country: String?): Region = Region.entries.firstOrNull { country in it.countries } ?: Region.Global

    /**
     * The initial offer, [limit] entries: the device's country first, a few widely used wallets after. A country the
     * catalogue lacks gets its region's banks, and failing that the best known of a few large markets.
     */
    fun suggestions(country: String?, limit: Int = SuggestionLimit, among: List<LogoSpec> = banks): List<LogoSpec> {
        val banksOnly = among.filter { it.kind != BankKind.Network }
        val home = regionOf(country)
        val local = banksOnly.filter { it.country != null && it.country == country }
            .ifEmpty { banksOnly.filter { country != null && it.country != null && regionOf(it.country) == home } }
            .ifEmpty { banksOnly.filter { it.country in FallbackCountries } }
        val wallets = banksOnly.filter { it.id in Popular }
        return (local.take(limit - wallets.size) + wallets).distinctBy { it.id }.take(limit)
    }

    /**
     * Every entry grouped by country for browsing: the device's country, then its region's, then the other regions,
     * each country's entries in table order. Entries without a country (global networks and wallets) come last.
     */
    fun grouped(
        country: String?,
        locale: Locale = Locale.getDefault(),
        among: List<LogoSpec> = banks
    ): List<Pair<String?, List<LogoSpec>>> {
        val home = regionOf(country)
        return among.groupBy { it.country }.toList().sortedWith(
            compareBy<Pair<String?, List<LogoSpec>>>(
                { if (it.first == null) 2 else if (it.first == country) 0 else 1 },
                { if (regionOf(it.first) == home) 0 else regionOf(it.first).ordinal + 1 },
                { it.first?.let { cc -> countryName(cc, locale) } ?: "" },
            )
        )
    }

    private const val Columns = 6
    private const val KindColumn = 4
    private const val ColorColumn = 5
    private const val CountryColumn = 3
    private const val SuggestionLimit = 12

    // The few widely used wallets offered next to the local banks in the first view.
    private val Popular = setOf("paypal", "wise", "googlepay", "applepay")
    private val FallbackCountries = setOf("US", "GB", "IN", "DE")
}

/** The regions the selector groups countries by. */
enum class Region(@StringRes val label: Int, val countries: Set<String>) {
    SouthAsia(R.string.bank_region_south_asia, setOf("IN", "PK", "BD", "LK", "NP")),
    NorthAmerica(R.string.bank_region_north_america, setOf("US", "CA")),
    Europe(
        R.string.bank_region_europe,
        setOf(
            "GB", "DE", "FR", "NL", "BE", "IT", "ES", "PT", "CH", "AT", "FI", "DK", "SE", "NO", "PL", "LT", "CZ", "HU",
            "GR", "TR", "RU", "UA",
        )
    ),
    MiddleEastAfrica(
        R.string.bank_region_middle_east_africa,
        setOf("AE", "SA", "QA", "KW", "IL", "EG", "MA", "KE", "ZA", "NG", "GH", "SN", "CI")
    ),
    EastSoutheastAsia(
        R.string.bank_region_east_southeast_asia,
        setOf("CN", "JP", "KR", "SG", "MY", "TH", "ID", "PH", "VN", "HK", "TW")
    ),
    Oceania(R.string.bank_region_oceania, setOf("AU", "NZ")),
    LatinAmerica(R.string.bank_region_latin_america, setOf("BR", "MX", "AR", "CL", "CO", "PE")),
    Global(R.string.bank_region_global, emptySet()),
}
