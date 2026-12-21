package com.fernwallet.creditcards.edit

/**
 * Which bank of the worldwide list (`BankTable`) is which bank of the card catalogue (`card_catalogue.json`), by their
 * stable ids. A link is a decision about one institution: it is never guessed from a name or an abbreviation, which
 * different banks share ("SCB" is Standard Chartered and Siam Commercial Bank, "BCP" a bank in Peru and one in
 * Portugal). A bank of the list that is not here has no card products: it is saved as a custom bank under its name.
 *
 * One row per catalogue bank, in the form `list id | catalogue id`. `BankLinksTest` checks that every catalogue bank
 * is linked once, that both ids exist, and that no list entry links two banks.
 */
object BankLinks {
    private const val Table = """
sbi|state-bank-of-india
hdfcbank|hdfc-bank
icicibank|icici-bank
axisbank|axis-bank
kotak|kotak-mahindra-bank
pnb|punjab-national-bank
bankofbaroda|bank-of-baroda
bobcard|bobcard
canara|canara-bank
federal|federal-bank
idfcfirst|idfc-first-bank
aubank|au-small-finance-bank
indusind|indusind-bank
rblbank|rbl-bank
yesbank|yes-bank
unionbank|union-bank-of-india
indianbank|indian-bank
bankofindia|bank-of-india
bankofmaharashtra|bank-of-maharashtra
centralbank|central-bank-of-india
iob|indian-overseas-bank
psb|punjab-and-sind-bank
idbi|idbi-bank
ucobank|uco-bank
bandhan|bandhan-bank
southindianbank|south-indian-bank
karurvysya|karur-vysya-bank
cityunion|city-union-bank
tmb|tamilnad-mercantile-bank
dcbbank|dcb-bank
equitas|equitas-small-finance-bank
slice|slice-small-finance-bank
jkbank|jammu-and-kashmir-bank
csbbank|csb-bank
dhanlaxmi|dhanlaxmi-bank
esaf|esaf-small-finance-bank
karnatakabank|karnataka-bank
nainital|nainital-bank
sbmindia|sbm-bank-india
suryoday|suryoday-small-finance-bank
unitysfb|unity-small-finance-bank
utkarsh|utkarsh-small-finance-bank
sbicard|sbi-card
hsbcindia|hsbc-india
citiindia|citibank-na
scbindia|standard-chartered-bank
dbsindia|dbs-bank-india
americanexpress|american-express-banking-corp
"""

    private val links: List<Pair<String, String>> by lazy {
        Table.lineSequence()
            .map { it.trim().split('|') }
            .filter { it.size == 2 }
            .map { (list, catalogue) -> list to catalogue }
            .toList()
    }
    private val byListId by lazy { links.toMap() }
    private val byCatalogueId by lazy { links.associate { (list, catalogue) -> catalogue to list } }

    /** The id of the card catalogue's bank that is the bank [listId] of the worldwide list, or null. */
    fun catalogueIdOf(listId: String): String? = byListId[listId]

    /** The id of the worldwide list's entry for the card catalogue's bank [catalogueId], or null. */
    fun listIdOf(catalogueId: String?): String? = catalogueId?.let(byCatalogueId::get)

    /** Every link as (list id, catalogue id), for the tests. */
    val all: List<Pair<String, String>> get() = links
}
