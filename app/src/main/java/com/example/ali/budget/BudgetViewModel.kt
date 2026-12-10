package com.example.ali.budget

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ali.AliApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class BudgetViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as AliApp).budget
    private val ctx = app

    /** Меняется в полночь и при возврате в приложение, чтобы «сегодня» и неделя были верными. */
    private val today = MutableStateFlow(LocalDate.now())

    val config: StateFlow<BudgetConfig> = repo.config

    val expenses: StateFlow<List<Expense>> =
        repo.expenses.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val summary: StateFlow<BudgetSummary> =
        combine(repo.expenses, repo.config, today) { list, c, d -> BudgetMath.summarize(list, c, d) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudgetMath.summarize(emptyList(), repo.config.value))

    val frequent: StateFlow<List<Expense>> =
        repo.expenses.map { repo.frequent(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refreshDay() {
        today.value = LocalDate.now()
    }

    fun add(amount: Double, currency: String, category: Category, note: String, onDone: (Expense) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val e = repo.add(amount, currency, category, note)
            BudgetWidget.refresh(ctx)
            launch(Dispatchers.Main) { onDone(e) }
        }
    }

    fun repeat(e: Expense, onDone: (Expense) -> Unit = {}) =
        add(e.originalAmount, e.originalCurrency, Category.of(e.category), e.note, onDone)

    fun update(e: Expense) = io { repo.update(e) }

    fun delete(e: Expense) = io { repo.delete(e.id) }

    fun restore(e: Expense) = io { repo.restore(e) }

    fun saveConfig(c: BudgetConfig) = io { repo.saveConfig(c) }

    /** Пришли новые деньги: новый «месяц» начинается сегодня. */
    fun newPool(amount: Double, days: Long) = io {
        val now = LocalDate.now()
        repo.saveConfig(repo.config.value.copy(poolAmount = amount, poolStart = now, poolEnd = now.plusDays(days - 1)))
    }

    fun importWeb(json: String, onResult: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val r = repo.importWebTracker(json)
            BudgetWidget.refresh(ctx)
            val msg = r.fold({ "Перенесено трат: $it" }, { "Не похоже на копию данных из трекера" })
            launch(Dispatchers.Main) { onResult(msg) }
        }
    }

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            block()
            BudgetWidget.refresh(ctx)
        }
    }
}
