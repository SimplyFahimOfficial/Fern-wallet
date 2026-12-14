package com.ivy.widget.transaction

import android.content.Context
import com.ivy.widgets.WidgetBase
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class AddTransactionWidget : AddTransactionWidgetBase(AddTransactionLayout.Full) {
    companion object {
        fun updateBroadcast(context: Context) {
            WidgetBase.updateBroadcast(context, AddTransactionWidget::class.java)
        }
    }
}
