package com.fernwallet.widgets

import android.content.Context
import com.fernwallet.base.legacy.sendWidgetUpdates
import timber.log.Timber

class WidgetBase {
    companion object {
        /** Updates the widgets of [widget] and of its legacy receiver (see `sendWidgetUpdates`). */
        fun <T> updateBroadcast(context: Context, widget: Class<T>) {
            Timber.d("update()")
            sendWidgetUpdates(context, widget)
        }
    }
}
