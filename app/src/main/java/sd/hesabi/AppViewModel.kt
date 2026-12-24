package sd.hesabi

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface Route {
    data class PersonR(val id: String) : Route
    data class DebtR(val id: String) : Route
    data class ItemR(val id: String) : Route
    data object SettingsR : Route
    data object CalcImportR : Route
}

enum class NavTab(val label: String, val icon: String) {
    HOME("الرئيسية", "🏠"), PEOPLE("الأشخاص", "👥"), ITEMS("الأغراض", "📦"), LOG("السجل", "🕘")
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureStore(app)
    private val mutex = Mutex()
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data.asStateFlow()

    var ready by mutableStateOf(false)
        private set
    var locked by mutableStateOf(true)
    var pendingCalcText by mutableStateOf<String?>(null)
    var tab by mutableStateOf(NavTab.HOME)
    val stack = mutableStateListOf<Route>()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val d = store.load()?.let { runCatching { parseAppData(it) }.getOrNull() } ?: AppData()
            _data.value = d
            withContext(Dispatchers.Main) {
                locked = d.settings.lock
                ready = true
            }
        }
    }

    fun open(r: Route) { stack.add(r) }

    fun receiveCalc(text: String) {
        pendingCalcText = text
        stack.clear()
        stack.add(Route.CalcImportR)
    }
    fun back(): Boolean {
        if (stack.isEmpty()) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    private fun now() = System.currentTimeMillis()

    private fun update(f: (AppData) -> AppData) {
        _data.update(f)
        viewModelScope.launch(Dispatchers.IO) { mutex.withLock { store.save(_data.value.toJson()) } }
    }

    private fun AppData.log(type: String, text: String, pid: String? = null): AppData =
        copy(logs = listOf(LogEntry(uid(), now(), type, text, pid)) + logs)

    // ---------- الأشخاص ----------
    fun addPerson(name: String, phone: String, note: String): String {
        val id = uid()
        update { it.copy(people = it.people + Person(id, name, phone, note, now())).log("person", "أُضيف الشخص «$name»", id) }
        return id
    }

    fun editPerson(id: String, name: String, phone: String, note: String) = update { d ->
        d.copy(people = d.people.map { p -> if (p.id == id) p.copy(name = name, phone = phone, note = note) else p })
            .log("edit", "عُدّلت بيانات «$name»", id)
    }

    fun deletePerson(id: String) = update { d ->
        val p = d.person(id) ?: return@update d
        val debtIds = d.debts.filter { it.personId == id }.map { it.id }.toSet()
        d.copy(
            people = d.people - p,
            debts = d.debts.filterNot { it.personId == id },
            calcLines = d.calcLines.filterNot { it.debtId in debtIds },
            payments = d.payments.filterNot { it.debtId in debtIds },
            items = d.items.filterNot { it.personId == id }
        ).log("delete", "حُذف «${p.name}» مع كل ديونه وأغراضه")
    }

    // ---------- الديون والتسديد ----------
    fun addDebt(personId: String, iOwe: Boolean, title: String, amount: Long, due: Long?, note: String) = update { d ->
        val p = d.person(personId)?.name ?: ""
        val label = if (iOwe) "دين عليّ لـ $p" else "دين لي عند $p"
        d.copy(debts = d.debts + Debt(uid(), personId, iOwe, title, amount, now(), due, note))
            .log("debt", "$label بمبلغ ${Fmt.money(amount, d.settings.currency)}", personId)
    }

    fun editDebt(id: String, title: String, amount: Long, due: Long?, note: String) = update { d ->
        val debt = d.debts.firstOrNull { it.id == id } ?: return@update d
        val safe = maxOf(amount, d.paid(debt))
        d.copy(debts = d.debts.map { x -> if (x.id == id) x.copy(title = title, principal = safe, dueAt = due, note = note) else x })
            .log("edit", "عُدّل دين ${d.person(debt.personId)?.name ?: ""}", debt.personId)
    }

    fun deleteDebt(id: String) = update { d ->
        val debt = d.debts.firstOrNull { it.id == id } ?: return@update d
        d.copy(debts = d.debts - debt, payments = d.payments.filterNot { it.debtId == id }, calcLines = d.calcLines.filterNot { it.debtId == id })
            .log("delete", "حُذف دين بمبلغ ${Fmt.money(debt.principal, d.settings.currency)} (${d.person(debt.personId)?.name ?: ""})", debt.personId)
    }

    fun addPayment(debtId: String, amount: Long, note: String) = update { d ->
        val debt = d.debts.firstOrNull { it.id == debtId } ?: return@update d
        val a = minOf(amount, d.remaining(debt))
        if (a <= 0) return@update d
        val left = d.remaining(debt) - a
        val who = d.person(debt.personId)?.name ?: ""
        val text = (if (debt.iOwe) "سدّدتَ ${Fmt.money(a, d.settings.currency)} إلى $who" else "استلمتَ ${Fmt.money(a, d.settings.currency)} من $who") +
            if (left == 0L) " — اكتمل السداد ✓" else " — المتبقي ${Fmt.money(left, d.settings.currency)}"
        d.copy(payments = d.payments + Payment(uid(), debtId, a, now(), note)).log("payment", text, debt.personId)
    }

    fun payFull(debtId: String) {
        val d = _data.value
        val debt = d.debts.firstOrNull { it.id == debtId } ?: return
        addPayment(debtId, d.remaining(debt), "تسديد كامل")
    }

    fun deletePayment(id: String) = update { d ->
        val pay = d.payments.firstOrNull { it.id == id } ?: return@update d
        val debt = d.debts.firstOrNull { it.id == pay.debtId }
        d.copy(payments = d.payments - pay).log("delete", "أُلغي تسديد ${Fmt.money(pay.amount, d.settings.currency)}", debt?.personId)
    }

    // ---------- الأغراض ----------
    fun addItem(personId: String, iBorrowed: Boolean, name: String, note: String, due: Long?) = update { d ->
        val who = d.person(personId)?.name ?: ""
        d.copy(items = d.items + Item(uid(), personId, iBorrowed, name, note, now(), due, null))
            .log("item", if (iBorrowed) "استعرتَ «$name» من $who" else "أعرتَ «$name» لـ $who", personId)
    }

    fun editItem(id: String, name: String, note: String, due: Long?) = update { d ->
        val item = d.items.firstOrNull { it.id == id } ?: return@update d
        d.copy(items = d.items.map { x -> if (x.id == id) x.copy(name = name, note = note, dueAt = due) else x })
            .log("edit", "عُدّل الغرض «$name»", item.personId)
    }

    fun returnItem(id: String) = update { d ->
        val item = d.items.firstOrNull { it.id == id } ?: return@update d
        val who = d.person(item.personId)?.name ?: ""
        d.copy(items = d.items.map { x -> if (x.id == id) x.copy(returnedAt = now()) else x })
            .log("return", if (item.iBorrowed) "أرجعتَ «${item.name}» إلى $who" else "استرجعتَ «${item.name}» من $who", item.personId)
    }

    fun undoReturn(id: String) = update { d ->
        val item = d.items.firstOrNull { it.id == id } ?: return@update d
        d.copy(items = d.items.map { x -> if (x.id == id) x.copy(returnedAt = null) else x })
            .log("edit", "أُلغي تأكيد استرجاع «${item.name}»", item.personId)
    }

    fun deleteItem(id: String) = update { d ->
        val item = d.items.firstOrNull { it.id == id } ?: return@update d
        d.copy(items = d.items - item).log("delete", "حُذف الغرض «${item.name}»", item.personId)
    }

    // ---------- الإعدادات والنسخ الاحتياطي ----------
    fun setSettings(s: Settings) = update { it.copy(settings = s) }

    fun exportJson(): String = _data.value.toJson()

    fun importJson(text: String): Boolean {
        val d = runCatching { parseAppData(text) }.getOrNull() ?: return false
        update { d.log("backup", "استُعيدت نسخة احتياطية") }
        return true
    }

    fun importCalc(f: CalcFile, pid: String, iOwe: Boolean, accepted: Set<String>) =
        update { applyCalcImport(it, f, pid, iOwe, accepted, now()) }

    fun wipe() = update { AppData(settings = it.settings).log("delete", "حُذفت كل البيانات") }
}
