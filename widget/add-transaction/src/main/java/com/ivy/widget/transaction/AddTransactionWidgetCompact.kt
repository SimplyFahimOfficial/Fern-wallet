package com.ivy.widget.transaction

import android.content.Context
import com.ivy.widgets.WidgetBase
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AddTransactionWidgetCompact : AddTransactionWidgetBase(AddTransactionLayout.Compact) {
    companion object {
        fun updateBroadcast(context: Context) {
            WidgetBase.updateBroadcast(context, AddTransactionWidgetCompact::class.java)
        }
    }
}
