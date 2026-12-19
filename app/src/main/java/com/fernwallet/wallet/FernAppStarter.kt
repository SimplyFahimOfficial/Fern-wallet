package com.fernwallet.wallet

import android.content.Context
import android.content.Intent
import com.fernwallet.base.model.TransactionType
import com.fernwallet.domain.AppStarter
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class FernAppStarter @Inject constructor(
    @ApplicationContext
    private val context: Context
) : AppStarter {

    override fun getRootIntent(): Intent {
        return Intent(context, RootActivity::class.java)
    }

    override fun defaultStart() {
        context.startActivity(
            getRootIntent().apply {
                applyWidgetStartFlags()
            }
        )
    }

    override fun addTransactionStart(type: TransactionType) {
        context.startActivity(
            getRootIntent().apply {
                putExtra(RootViewModel.EXTRA_ADD_TRANSACTION_TYPE, type.name) // a string, like the shortcuts
                applyWidgetStartFlags()
            }
        )
    }

    // RootActivity is singleTask: a running app gets onNewIntent (keeping its lock state) instead of
    // being torn down; a new one starts locked.
    private fun Intent.applyWidgetStartFlags() {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
}
