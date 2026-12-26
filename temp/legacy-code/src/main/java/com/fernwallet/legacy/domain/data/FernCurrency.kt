package com.fernwallet.wallet.domain.data

import android.icu.util.Currency
import androidx.compose.runtime.Immutable
import com.fernwallet.legacy.utils.getDefaultFIATCurrency
import timber.log.Timber

@Immutable
data class FernCurrency(
    val code: String,
    val name: String,
    val isCrypto: Boolean
) {
    companion object {
        private const val CRYPTO_DECIMAL = 18
        private const val FIAT_DECIMAL = 2

        private val CRYPTO = setOf(
            FernCurrency(
                code = "BTC",
                name = "Bitcoin",
                isCrypto = true
            ),
            FernCurrency(
                code = "ETH",
                name = "Ethereum",
                isCrypto = true
            ),
            FernCurrency(
                code = "USDT",
                name = "Tether USD",
                isCrypto = true
            ),
            FernCurrency(
                code = "BNB",
                name = "Binance Coin",
                isCrypto = true
            ),
            FernCurrency(
                code = "ADA",
                name = "Cardano",
                isCrypto = true
            ),
            FernCurrency(
                code = "XRP",
                name = "Ripple",
                isCrypto = true
            ),
            FernCurrency(
                code = "DOGE",
                name = "Dogecoin",
                isCrypto = true
            ),
            FernCurrency(
                code = "USDC",
                name = "USD Coin",
                isCrypto = true
            ),
            FernCurrency(
                code = "DOT",
                name = "Polkadot",
                isCrypto = true
            ),
            FernCurrency(
                code = "UNI",
                name = "Uniswap",
                isCrypto = true
            ),
            FernCurrency(
                code = "BUSD",
                name = "Binance USD",
                isCrypto = true
            ),
            FernCurrency(
                code = "BCH",
                name = "Bitcoin Cash",
                isCrypto = true
            ),
            FernCurrency(
                code = "SOL",
                name = "Solana",
                isCrypto = true
            ),
            FernCurrency(
                code = "LTC",
                name = "Litecoin",
                isCrypto = true
            ),
            FernCurrency(
                code = "LINK",
                name = "ChainLink Token",
                isCrypto = true
            ),
            FernCurrency(
                code = "SHIB",
                name = "Shiba Inu coin",
                isCrypto = true
            ),
            FernCurrency(
                code = "LUNA",
                name = "Terra",
                isCrypto = true
            ),
            FernCurrency(
                code = "AVAX",
                name = "Avalanche",
                isCrypto = true
            ),
            FernCurrency(
                code = "MATIC",
                name = "Polygon",
                isCrypto = true
            ),
            FernCurrency(
                code = "CRO",
                name = "Cronos",
                isCrypto = true
            ),
            FernCurrency(
                code = "WBTC",
                name = "Wrapped Bitcoin",
                isCrypto = true
            ),
            FernCurrency(
                code = "ALGO",
                name = "Algorand",
                isCrypto = true
            ),
            FernCurrency(
                code = "XLM",
                name = "Stellar",
                isCrypto = true
            ),
            FernCurrency(
                code = "MANA",
                name = "Decentraland",
                isCrypto = true
            ),
            FernCurrency(
                code = "AXS",
                name = "Axie Infinity",
                isCrypto = true
            ),
            FernCurrency(
                code = "DAI",
                name = "Dai",
                isCrypto = true
            ),
            FernCurrency(
                code = "ICP",
                name = "Internet Computer",
                isCrypto = true
            ),
            FernCurrency(
                code = "ATOM",
                name = "Cosmos",
                isCrypto = true
            ),
            FernCurrency(
                code = "FIL",
                name = "Filecoin",
                isCrypto = true
            ),
            FernCurrency(
                code = "ETC",
                name = "Ethereum Classic",
                isCrypto = true
            ),
            FernCurrency(
                code = "DASH",
                name = "Dash",
                isCrypto = true
            ),
            FernCurrency(
                code = "TRX",
                name = "Tron",
                isCrypto = true
            ),
            FernCurrency(
                code = "TON",
                name = "Tonchain",
                isCrypto = true
            ),
        )

        fun getAvailable(): List<FernCurrency> {
            return Currency.getAvailableCurrencies()
                .map {
                    FernCurrency(
                        code = it.currencyCode,
                        name = it.displayName,
                        isCrypto = false
                    )
                }
                .plus(CRYPTO)
        }

        fun fromCode(code: String): FernCurrency? {
            if (code.isBlank()) return null

            val crypto = CRYPTO.find { it.code == code }
            if (crypto != null) {
                return crypto
            }

            return try {
                val fiat = Currency.getInstance(code)
                FernCurrency(
                    fiatCurrency = fiat
                )
            } catch (e: Exception) {
                Timber.e(e)
                null
            }
        }

        fun getDefault(): FernCurrency = FernCurrency(
            fiatCurrency = getDefaultFIATCurrency()
        )

        /** Without building a [FernCurrency], whose localized name costs a lookup: this runs for every amount shown. */
        fun isCrypto(code: String): Boolean = CRYPTO.any { it.code == code }

        fun getDecimalPlaces(assetCode: String): Int = if (isCrypto(assetCode)) CRYPTO_DECIMAL else FIAT_DECIMAL
    }

    constructor(fiatCurrency: Currency) : this(
        code = fiatCurrency.currencyCode,
        name = fiatCurrency.displayName,
        isCrypto = false
    )
}
