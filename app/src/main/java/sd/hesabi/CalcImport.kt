package sd.hesabi

import org.json.JSONObject

/** سطر من حاسبة الشريط. rid معرّف ثابت للسطر، والمبلغ بوحدة القرش. */
data class CalcRow(val rid: String, val seq: Int, val op: String, val amount: Long, val note: String)
data class CalcFile(val calcId: String, val name: String, val rows: List<CalcRow>)
/** تغيير على سطر موجود: key = "debt:rid" أو "pay:rid" */
data class ChangeItem(val key: String, val label: String, val oldAmt: Long, val newAmt: Long)
data class ImportPlan(val newCount: Int, val changed: List<ChangeItem>, val skipped: Int, val removed: Int)

fun parseCalcFile(text: String): CalcFile? = runCatching {
    val o = JSONObject(text.trim())
    if (o.optString("format") != "hasiba-calc") return null
    val a = o.getJSONArray("rows")
    val rows = (0 until a.length()).mapNotNull { i ->
        val r = a.getJSONObject(i)
        val amt = parseMoney(r.optString("val")) ?: return@mapNotNull null
        CalcRow(r.getString("rid"), r.optInt("seq", i + 1), r.optString("op"), amt, r.optString("note"))
    }
    CalcFile(o.getString("id"), o.optString("name"), rows)
}.getOrNull()

private fun debtTitle(r: CalcRow) = r.note.ifBlank { "بند ${r.seq}" }

/** + أو أول سطر = دين جديد، − = تسديد، × و÷ = يتجاهلهم. */
fun planCalcImport(d: AppData, f: CalcFile): ImportPlan {
    val pre = f.calcId + "|"
    val oldDebts = d.debts.filter { it.calcKey?.startsWith(pre) == true }.associateBy { it.calcKey!!.removePrefix(pre) }
    val oldPays = d.payments.filter { it.calcKey?.startsWith(pre) == true }.associateBy { it.calcKey!!.removePrefix(pre) }
    var newCount = 0
    var skipped = 0
    val changed = mutableListOf<ChangeItem>()
    for (r in f.rows.sortedBy { it.seq }) {
        if (r.op == "×" || r.op == "÷") { skipped++; continue }
        if (r.op == "−") {
            val old = oldPays[r.rid]
            if (old == null) newCount++
            else if (old.amount != r.amount || old.note != r.note)
                changed.add(ChangeItem("pay:${r.rid}", "تسديد: " + r.note.ifBlank { "بدون بيان" }, old.amount, r.amount))
        } else {
            val old = oldDebts[r.rid]
            if (old == null) newCount++
            else if (old.principal != r.amount || old.title != debtTitle(r))
                changed.add(ChangeItem("debt:${r.rid}", debtTitle(r), old.principal, r.amount))
        }
    }
    val ids = f.rows.map { it.rid }.toSet()
    val removed = (oldDebts.keys + oldPays.keys).count { it !in ids }
    return ImportPlan(newCount, changed, skipped, removed)
}

/** يضيف الجديد فقط، ويحدّث السطور المعلَّمة في accepted، ولا يحذف شيئاً. */
fun applyCalcImport(d: AppData, f: CalcFile, personId: String, iOwe: Boolean, accepted: Set<String>, now: Long): AppData {
    val pre = f.calcId + "|"
    val link = d.calcLinks.firstOrNull { it.calcId == f.calcId }
    val pid = link?.personId ?: personId
    val owe = link?.iOwe ?: iOwe
    var data = if (link == null) d.copy(calcLinks = d.calcLinks + CalcLink(f.calcId, pid, owe, f.name)) else d
    var lastDebtId: String? = null
    var added = 0
    var updated = 0
    var t = now
    for (r in f.rows.sortedBy { it.seq }) {
        val key = pre + r.rid
        if (r.op == "×" || r.op == "÷") continue
        if (r.op == "−") {
            val pay = data.payments.firstOrNull { it.calcKey == key }
            if (pay == null) {
                val parent = lastDebtId ?: continue
                val debt = data.debts.firstOrNull { it.id == parent } ?: continue
                val amt = minOf(r.amount, data.remaining(debt))
                if (amt <= 0) continue
                data = data.copy(payments = data.payments + Payment(uid(), parent, amt, t++, r.note, key))
                added++
            } else if ("pay:${r.rid}" in accepted) {
                data = data.copy(payments = data.payments.map { if (it.id == pay.id) it.copy(amount = r.amount, note = r.note) else it })
                updated++
            }
        } else {
            val debt = data.debts.firstOrNull { it.calcKey == key }
            if (debt == null) {
                val nd = Debt(uid(), pid, owe, debtTitle(r), r.amount, t++, null, "", key)
                data = data.copy(debts = data.debts + nd)
                lastDebtId = nd.id
                added++
            } else {
                lastDebtId = debt.id
                if ("debt:${r.rid}" in accepted) {
                    val snapshot = data
                    val safe = maxOf(r.amount, snapshot.paid(debt))
                    data = data.copy(debts = data.debts.map { if (it.id == debt.id) it.copy(principal = safe, title = debtTitle(r)) else it })
                    updated++
                }
            }
        }
    }
    val label = f.name.ifBlank { "حساب" }
    val log = LogEntry(uid(), now, "backup", "استيراد «$label» من الحاسبة: $added جديد، $updated محدّث", pid)
    return data.copy(logs = listOf(log) + data.logs)
}
