package com.fernwallet.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.frp.test.TestIdlingResource
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.data.model.MainTab
import com.fernwallet.legacy.domain.deprecated.logic.AccountCreator
import com.fernwallet.legacy.utils.asLiveData
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val fernContext: FernWalletCtx,
    private val accountCreator: AccountCreator,
    private val sharedPrefs: SharedPrefs,
    private val currencyRepository: CurrencyRepository,
) : ViewModel() {

    private val _currency = MutableLiveData<String>()
    val currency = _currency.asLiveData()

    /** The + button says "Add" only in the first session after install, until it's tapped. */
    var fabLabelVisible by mutableStateOf(!sharedPrefs.getBoolean(SharedPrefs.FAB_LABEL_SHOWN, false))
        private set

    fun onFabLabelSeen() {
        if (!fabLabelVisible) return
        sharedPrefs.putBoolean(SharedPrefs.FAB_LABEL_SHOWN, true)
        fabLabelVisible = false
    }

    fun start() {
        viewModelScope.launch {
            TestIdlingResource.increment()

            val baseCurrency = currencyRepository.getBaseCurrency()
            _currency.value = baseCurrency.code

            fernContext.dataBackupCompleted =
                sharedPrefs.getBoolean(SharedPrefs.DATA_BACKUP_COMPLETED, false)

            TestIdlingResource.decrement()
        }
    }

    fun selectTab(tab: MainTab) {
        fernContext.selectMainTab(tab)
    }

    fun createAccount(data: CreateAccountData) {
        viewModelScope.launch {
            TestIdlingResource.increment()

            accountCreator.createAccount(data) {}

            TestIdlingResource.decrement()
        }
    }
}
