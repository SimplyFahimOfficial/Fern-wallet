package com.fernwallet.widget.transaction

import android.content.Context
import com.fernwallet.widgets.WidgetBase
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
open class AddTransactionWidgetCompact : AddTransactionWidgetBase(AddTransactionLayout.Compact) {
    companion object {
        fun updateBroadcast(context: Context) {
            WidgetBase.updateBroadcast(context, AddTransactionWidgetCompact::class.java)
            WidgetBase.updateBroadcast(context, com.ivy.widget.transaction.AddTransactionWidgetCompact::class.java)
        }
    }
}
