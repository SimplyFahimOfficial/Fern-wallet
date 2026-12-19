package com.fernwallet.widget.transaction

import android.content.Context
import com.fernwallet.widgets.WidgetBase
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
open class AddTransactionWidget : AddTransactionWidgetBase(AddTransactionLayout.Full) {
    companion object {
        fun updateBroadcast(context: Context) {
            WidgetBase.updateBroadcast(context, AddTransactionWidget::class.java)
            WidgetBase.updateBroadcast(context, com.ivy.widget.transaction.AddTransactionWidget::class.java)
        }
    }
}
