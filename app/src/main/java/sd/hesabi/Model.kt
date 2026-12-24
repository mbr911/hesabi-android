package sd.hesabi

import org.json.JSONArray
import org.json.JSONObject
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class Person(val id: String, val name: String, val phone: String, val note: String, val createdAt: Long)

data class Debt(
    val id: String, val personId: String, val iOwe: Boolean, val title: String,
    val principal: Long, val createdAt: Long, val dueAt: Long?, val note: String,
    val calcKey: String? = null
)

data class Payment(val id: String, val debtId: String, val amount: Long, val at: Long, val note: String, val calcKey: String? = null)

/** ربط حساب من حاسبة الشريط بشخص واتجاه الدين، ليُعاد استعماله في كل استيراد لاحق. */
data class CalcLink(val calcId: String, val personId: String, val iOwe: Boolean, val name: String)

/** بند في دفتر الدين: اسم وقصاده المبلغ. rid يربطه بسطر الحاسبة. */
data class CalcLine(val id: String, val debtId: String, val rid: String, val name: String, val amount: Long, val seq: Int)

data class Item(
    val id: String, val personId: String, val iBorrowed: Boolean, val name: String,
    val note: String, val at: Long, val dueAt: Long?, val returnedAt: Long?
)

data class LogEntry(val id: String, val at: Long, val type: String, val text: String, val personId: String?)

data class Settings(
    val lock: Boolean = true, val currency: String = "ج.س", val theme: Int = 0, val dynamic: Boolean = false
)

data class AppData(
    val people: List<Person> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val payments: List<Payment> = emptyList(),
    val items: List<Item> = emptyList(),
    val logs: List<LogEntry> = emptyList(),
    val settings: Settings = Settings(),
    val calcLinks: List<CalcLink> = emptyList(),
    val calcLines: List<CalcLine> = emptyList()
)

fun uid(): String = UUID.randomUUID().toString()

// المبالغ تُخزَّن كأعداد صحيحة بوحدة المئة (قرش) لتفادي أخطاء الكسور العشرية.
fun AppData.paid(d: Debt): Long = payments.filter { it.debtId == d.id }.sumOf { it.amount }
fun AppData.remaining(d: Debt): Long = (d.principal - paid(d)).coerceAtLeast(0L)
fun AppData.person(id: String?): Person? = people.firstOrNull { it.id == id }
fun AppData.receivable(): Long = debts.filter { !it.iOwe }.sumOf { remaining(it) }
fun AppData.payable(): Long = debts.filter { it.iOwe }.sumOf { remaining(it) }
fun AppData.net(personId: String): Long =
    debts.filter { it.personId == personId }.sumOf { if (it.iOwe) -remaining(it) else remaining(it) }

object Fmt {
    private val loc: Locale = Locale.forLanguageTag("ar-SD-u-nu-latn")
    private fun df(p: String) = DecimalFormat(p, DecimalFormatSymbols(Locale.US))
    fun num(minor: Long): String = df("#,##0.##").format(minor / 100.0)
    fun money(minor: Long, cur: String): String = num(minor) + " " + cur
    fun plain(minor: Long): String = df("0.##").format(minor / 100.0)
    fun date(ms: Long): String = SimpleDateFormat("d MMM yyyy", loc).format(Date(ms))
    fun dateUtc(ms: Long): String =
        SimpleDateFormat("d MMM yyyy", loc).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))
    fun time(ms: Long): String = SimpleDateFormat("h:mm a", loc).format(Date(ms))
    fun day(ms: Long): String {
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val a = (ms + TimeZone.getDefault().getOffset(ms)) / dayMs
        val b = (now + TimeZone.getDefault().getOffset(now)) / dayMs
        return when (b - a) {
            0L -> "اليوم"
            1L -> "أمس"
            else -> date(ms)
        }
    }
}

/** يقبل الأرقام العربية والهندية والفاصلة العشرية العربية ويعيد المبلغ بوحدة المئة، أو null إن لم يكن صالحاً. */
fun parseMoney(raw: String): Long? {
    val s = buildString {
        for (c in raw) {
            when (c) {
                in '٠'..'٩' -> append('0' + (c - '٠'))
                in '۰'..'۹' -> append('0' + (c - '۰'))
                '٫', '.' -> append('.')
                in '0'..'9' -> append(c)
                else -> {}
            }
        }
    }
    val v = s.toBigDecimalOrNull() ?: return null
    val minor = v.setScale(2, RoundingMode.HALF_UP).unscaledValue().toLong()
    return if (minor > 0) minor else null
}

private fun JSONObject.lng(k: String): Long? = if (!has(k) || isNull(k)) null else getLong(k)

fun AppData.toJson(): String {
    val o = JSONObject()
    o.put("v", 1)
    o.put("people", JSONArray().also { a ->
        people.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone).put("note", it.note).put("at", it.createdAt)) }
    })
    o.put("debts", JSONArray().also { a ->
        debts.forEach {
            a.put(JSONObject().put("id", it.id).put("p", it.personId).put("owe", it.iOwe).put("title", it.title)
                .put("amt", it.principal).put("at", it.createdAt).put("due", it.dueAt ?: JSONObject.NULL).put("note", it.note).put("ck", it.calcKey ?: JSONObject.NULL))
        }
    })
    o.put("payments", JSONArray().also { a ->
        payments.forEach { a.put(JSONObject().put("id", it.id).put("d", it.debtId).put("amt", it.amount).put("at", it.at).put("note", it.note).put("ck", it.calcKey ?: JSONObject.NULL)) }
    })
    o.put("items", JSONArray().also { a ->
        items.forEach {
            a.put(JSONObject().put("id", it.id).put("p", it.personId).put("bor", it.iBorrowed).put("name", it.name)
                .put("note", it.note).put("at", it.at).put("due", it.dueAt ?: JSONObject.NULL).put("ret", it.returnedAt ?: JSONObject.NULL))
        }
    })
    o.put("logs", JSONArray().also { a ->
        logs.forEach { a.put(JSONObject().put("id", it.id).put("at", it.at).put("type", it.type).put("text", it.text).put("p", it.personId ?: JSONObject.NULL)) }
    })
    o.put("cl", JSONArray().also { a -> calcLinks.forEach { a.put(JSONObject().put("cid", it.calcId).put("p", it.personId).put("owe", it.iOwe).put("name", it.name)) } })
    o.put("lines", JSONArray().also { a -> calcLines.forEach { a.put(JSONObject().put("id", it.id).put("d", it.debtId).put("rid", it.rid).put("name", it.name).put("amt", it.amount).put("seq", it.seq)) } })
    o.put("set", JSONObject().put("lock", settings.lock).put("cur", settings.currency).put("theme", settings.theme).put("dyn", settings.dynamic))
    return o.toString()
}

fun parseAppData(s: String): AppData {
    val o = JSONObject(s)
    fun <T> arr(k: String, f: (JSONObject) -> T): List<T> {
        val a = o.optJSONArray(k) ?: return emptyList()
        return (0 until a.length()).map { f(a.getJSONObject(it)) }
    }
    val st = o.optJSONObject("set")
    return AppData(
        people = arr("people") { Person(it.getString("id"), it.getString("name"), it.optString("phone"), it.optString("note"), it.optLong("at")) },
        debts = arr("debts") {
            Debt(it.getString("id"), it.getString("p"), it.optBoolean("owe"), it.optString("title"), it.getLong("amt"), it.optLong("at"), it.lng("due"), it.optString("note"), it.optString("ck").ifEmpty { null })
        },
        payments = arr("payments") { Payment(it.getString("id"), it.getString("d"), it.getLong("amt"), it.optLong("at"), it.optString("note"), it.optString("ck").ifEmpty { null }) },
        calcLinks = arr("cl") { CalcLink(it.getString("cid"), it.getString("p"), it.optBoolean("owe"), it.optString("name")) },
        calcLines = arr("lines") { CalcLine(it.getString("id"), it.getString("d"), it.getString("rid"), it.optString("name"), it.getLong("amt"), it.optInt("seq")) },
        items = arr("items") {
            Item(it.getString("id"), it.getString("p"), it.optBoolean("bor"), it.optString("name"), it.optString("note"), it.optLong("at"), it.lng("due"), it.lng("ret"))
        },
        logs = arr("logs") {
            LogEntry(it.getString("id"), it.optLong("at"), it.optString("type"), it.optString("text"), if (it.isNull("p")) null else it.optString("p"))
        },
        settings = if (st == null) Settings() else Settings(
            st.optBoolean("lock", true), st.optString("cur", "ج.س"), st.optInt("theme", 0), st.optBoolean("dyn", false)
        )
    )
}
