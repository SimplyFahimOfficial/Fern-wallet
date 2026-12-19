// Compatibility only: the receiver name builds from before the package rename were installed with, so a
// placed balance widget survives the update. Hidden from the widget picker (xml/legacy_wallet_balance_widget_info.xml).
package com.ivy.widget.balance

import androidx.annotation.Keep

@Keep
class WalletBalanceWidgetReceiver : com.fernwallet.widget.balance.WalletBalanceWidgetReceiver()
