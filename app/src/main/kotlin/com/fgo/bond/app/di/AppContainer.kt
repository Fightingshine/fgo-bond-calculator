package com.fgo.bond.app.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.fgo.bond.app.state.FormationOptionStore
import com.fgo.bond.app.state.MainViewModel
import com.fgo.bond.core.data.DefaultDatasetRepository
import com.fgo.bond.core.model.AccountRepository
import com.fgo.bond.core.model.DatasetRepository
import com.fgo.bond.core.sniff.DefaultAccountRepository
import java.io.File

class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext ?: context

    val datasetRepository: DatasetRepository = DefaultDatasetRepository(
        directory = File(appContext.filesDir, "fgo_bond_data")
    )

    val accountRepository: AccountRepository = DefaultAccountRepository(
        directory = File(appContext.filesDir, "fgo_bond_account")
    )

    val optionStore: FormationOptionStore = FormationOptionStore(
        directory = File(appContext.filesDir, "fgo_bond_prefs")
    )

    fun mainViewModelFactory(): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(
                    datasetRepository = datasetRepository,
                    accountRepository = accountRepository,
                    optionStore = optionStore
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
