package sd.hesabi

import org.json.JSONObject

/** سطر من حاسبة الشريط. rid معرّف ثابت للسطر، والمبلغ بوحدة القرش. */
data class CalcRow(val rid: String, val seq: Int, val op: String, val amount: Long, val note: String)
data class CalcFile(val calcId: String, val name: String, val rows: List<CalcRow>)
/** تغيير على بند أو تسديد موجود: key = "line:rid" أو "pay:rid" */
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

private fun lineName(r: CalcRow) = r.note.ifBlank { "بند ${r.seq}" }

/**
 * دفتر واحد لكل حساب من الحاسبة:
 * سطر + = بند بمبلغه (يدخل في أصل الدين)، سطر − = تسديد على الدين كله، × و÷ = يتجاهلهم.
 */
fun planCalcImport(d: AppData, f: CalcFile): ImportPlan {
    val pre = f.calcId + "|"
    val bucket = d.debts.firstOrNull { it.calcKey == pre + "debt" }
    val oldLines = if (bucket == null) emptyMap() else d.calcLines.filter { it.debtId == bucket.id }.associateBy { it.rid }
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
            val old = oldLines[r.rid]
            if (old == null) newCount++
            else if (old.amount != r.amount || old.name != lineName(r))
                changed.add(ChangeItem("line:${r.rid}", lineName(r), old.amount, r.amount))
        }
    }
    val ids = f.rows.map { it.rid }.toSet()
    val removed = (oldLines.keys + oldPays.keys).count { it !in ids }
    return ImportPlan(newCount, changed, skipped, removed)
}

/** يضيف الجديد فقط، ويحدّث المعلَّم في accepted، ولا يحذف شيئاً. الأصل = مجموع البنود، ولا ينزل تحت المسدَّد. */
fun applyCalcImport(d: AppData, f: CalcFile, personId: String, iOwe: Boolean, accepted: Set<String>, now: Long): AppData {
    val pre = f.calcId + "|"
    val link = d.calcLinks.firstOrNull { it.calcId == f.calcId }
    val pid = link?.personId ?: personId
    val owe = link?.iOwe ?: iOwe
    val label = f.name.ifBlank { "حساب" }
    var data = if (link == null) d.copy(calcLinks = d.calcLinks + CalcLink(f.calcId, pid, owe, f.name)) else d
    if (data.debts.none { it.calcKey == pre + "debt" }) {
        data = data.copy(debts = data.debts + Debt(uid(), pid, owe, label, 0L, now, null, "", pre + "debt"))
    }
    val bid = data.debts.first { it.calcKey == pre + "debt" }.id
    var added = 0
    var updated = 0
    var t = now
    for (r in f.rows.sortedBy { it.seq }) {
        if (r.op == "×" || r.op == "÷") continue
        val key = pre + r.rid
        if (r.op == "−") {
            val pay = data.payments.firstOrNull { it.calcKey == key }
            if (pay == null) {
                val debt = data.debts.first { it.id == bid }
                val amt = minOf(r.amount, data.remaining(debt))
                if (amt > 0) {
                    data = data.copy(payments = data.payments + Payment(uid(), bid, amt, t++, r.note, key))
                    added++
                }
            } else if ("pay:${r.rid}" in accepted) {
                data = data.copy(payments = data.payments.map { if (it.id == pay.id) it.copy(amount = r.amount, note = r.note) else it })
                updated++
            }
        } else {
            val line = data.calcLines.firstOrNull { it.debtId == bid && it.rid == r.rid }
            if (line == null) {
                data = data.copy(calcLines = data.calcLines + CalcLine(uid(), bid, r.rid, lineName(r), r.amount, r.seq))
                added++
            } else if ("line:${r.rid}" in accepted) {
                data = data.copy(calcLines = data.calcLines.map {
                    if (it.id == line.id) it.copy(name = lineName(r), amount = r.amount, seq = r.seq) else it
                })
                updated++
            }
        }
    }
    val total = data.calcLines.filter { it.debtId == bid }.sumOf { it.amount }
    data = data.copy(debts = data.debts.map { if (it.id == bid) it.copy(principal = maxOf(total, data.paid(it))) else it })
    val log = LogEntry(uid(), now, "backup", "استيراد «$label» من الحاسبة: $added جديد، $updated محدّث", pid)
    return data.copy(logs = listOf(log) + data.logs)
}
