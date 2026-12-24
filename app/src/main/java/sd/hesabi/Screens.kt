@file:OptIn(ExperimentalMaterial3Api::class)

package sd.hesabi

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.material3.Checkbox
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

// ====================== عناصر مشتركة ======================

@Composable
private fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
        Text(title, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
private fun ScreenTitle(text: String) {
    Text(text, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@Composable
private fun Muted(text: String, size: Int = 12) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = size.sp)
}

private fun logIcon(t: String) = when (t) {
    "person" -> "👤"; "debt" -> "💰"; "payment" -> "✅"; "item" -> "📦"
    "return" -> "↩️"; "edit" -> "✏️"; "delete" -> "🗑️"; "backup" -> "💾"; else -> "•"
}

@Composable
private fun LogRow(e: LogEntry) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(cs.surfaceVariant), contentAlignment = Alignment.Center) { Text(logIcon(e.type), fontSize = 16.sp) }
        Column(Modifier.weight(1f)) {
            Text(e.text, fontSize = 14.sp)
            Muted("${Fmt.day(e.at)} · ${Fmt.time(e.at)}")
        }
    }
}

@Composable
private fun PersonRow(d: AppData, p: Person, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val net = d.net(p.id)
    val cur = d.settings.currency
    val open = d.debts.count { it.personId == p.id && d.remaining(it) > 0 }
    val items = d.items.count { it.personId == p.id && it.returnedAt == null }
    Card2(Modifier.fillMaxWidth(), onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(p.name)
            Column(Modifier.weight(1f)) {
                Text(p.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(buildString {
                    append(if (open == 0) "لا ديون مفتوحة" else "$open دين مفتوح")
                    if (items > 0) append(" · $items غرض")
                })
            }
            Column(horizontalAlignment = Alignment.End) {
                if (net == 0L) {
                    Text("متعادل", color = cs.onSurfaceVariant, fontSize = 13.sp)
                } else {
                    Text(Fmt.money(abs(net), cur), color = if (net > 0) goodColor() else badColor(), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(if (net > 0) "لك" else "عليك", color = cs.onSurfaceVariant, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun StatCard(title: String, sub: String, amount: Long, count: Int, color: Color, cur: String, modifier: Modifier) {
    Card2(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.size(8.dp))
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Muted(sub)
        Spacer(Modifier.height(10.dp))
        Text(Fmt.num(amount), color = color, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, maxLines = 1)
        Muted("$cur · $count دين مفتوح")
    }
}

@Composable
private fun DebtCard(d: AppData, x: Debt, onClick: () -> Unit) {
    val rem = d.remaining(x)
    val cur = d.settings.currency
    val col = if (x.iOwe) badColor() else goodColor()
    val progress = if (x.principal <= 0L) 1f else (d.paid(x).toFloat() / x.principal).coerceIn(0f, 1f)
    val overdue = x.dueAt != null && rem > 0 && x.dueAt < System.currentTimeMillis()
    Card2(Modifier.fillMaxWidth(), onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(x.title.ifBlank { "دين" }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (overdue) Chip("متأخر", MaterialTheme.colorScheme.error)
            Chip(if (x.iOwe) "عليّ" else "لي", col)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(if (rem == 0L) "مسدَّد ✓" else Fmt.money(rem, cur), color = col, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, modifier = Modifier.weight(1f))
            Muted("من ${Fmt.money(x.principal, cur)}")
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = col, trackColor = col.copy(alpha = 0.15f))
        if (x.dueAt != null) { Spacer(Modifier.height(6.dp)); Muted("الاستحقاق: ${Fmt.dateUtc(x.dueAt)}") }
    }
}

@Composable
private fun ItemCard(d: AppData, x: Item, onClick: () -> Unit) {
    val who = d.person(x.personId)?.name ?: ""
    val overdue = x.returnedAt == null && x.dueAt != null && x.dueAt < System.currentTimeMillis()
    Card2(Modifier.fillMaxWidth(), onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (x.iBorrowed) "📥" else "📤", fontSize = 26.sp)
            Column(Modifier.weight(1f)) {
                Text(x.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(if (x.iBorrowed) "استعرته من $who" else "أعرته لـ $who")
            }
            when {
                x.returnedAt != null -> Chip("أُرجع ✓", goodColor())
                overdue -> Chip("متأخر", MaterialTheme.colorScheme.error)
                else -> Chip("لم يُسترجع", MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

// ====================== النوافذ ======================

@Composable
fun PersonDialog(p: Person?, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf(p?.name ?: "") }
    var phone by remember { mutableStateOf(p?.phone ?: "") }
    var note by remember { mutableStateOf(p?.note ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (p == null) "شخص جديد" else "تعديل الشخص") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(name, { name = it }, "الاسم")
                Field(phone, { phone = it }, "رقم الهاتف (اختياري)", KeyboardType.Phone)
                Field(note, { note = it }, "ملاحظة (اختياري)", single = false)
            }
        },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onSave(name.trim(), phone.trim(), note.trim()) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun DebtDialog(d: AppData, existing: Debt?, personId: String?, onDismiss: () -> Unit, onSave: (String, Boolean, String, Long, Long?, String) -> Unit) {
    var pid by remember { mutableStateOf(existing?.personId ?: personId ?: d.people.firstOrNull()?.id) }
    var owe by remember { mutableStateOf(existing?.iOwe ?: false) }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amt by remember { mutableStateOf(existing?.let { Fmt.plain(it.principal) } ?: "") }
    var due by remember { mutableStateOf(existing?.dueAt) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var err by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "دين جديد" else "تعديل الدين") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existing == null) {
                    PersonPicker(d.people, pid) { pid = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !owe, onClick = { owe = false }, label = { Text("مستحق لي") })
                        FilterChip(selected = owe, onClick = { owe = true }, label = { Text("مستحق عليّ") })
                    }
                }
                Field(title, { title = it }, "البيان (مثال: سلفة، بضاعة)")
                Field(amt, { amt = it; err = false }, "المبلغ", KeyboardType.Decimal)
                if (err) Text("أدخل مبلغاً صحيحاً", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                DateField("تاريخ الاستحقاق", due) { due = it }
                Field(note, { note = it }, "ملاحظة (اختياري)", single = false)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = parseMoney(amt)
                val p = pid
                if (a == null || p == null) err = true else onSave(p, owe, title.trim(), a, due, note.trim())
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun PaymentDialog(rem: Long, cur: String, onDismiss: () -> Unit, onSave: (Long, String) -> Unit) {
    var amt by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسجيل تسديد") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Muted("المتبقي: ${Fmt.money(rem, cur)}", 14)
                Field(amt, { amt = it; err = false }, "مبلغ التسديد", KeyboardType.Decimal)
                TextButton(onClick = { amt = Fmt.plain(rem); err = false }) { Text("كامل المتبقي") }
                if (err) Text("المبلغ غير صالح أو أكبر من المتبقي", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                Field(note, { note = it }, "ملاحظة (اختياري)")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = parseMoney(amt)
                if (a == null || a > rem) err = true else onSave(a, note.trim())
            }) { Text("تسجيل") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
fun ItemDialog(d: AppData, existing: Item?, personId: String?, onDismiss: () -> Unit, onSave: (String, Boolean, String, String, Long?) -> Unit) {
    var pid by remember { mutableStateOf(existing?.personId ?: personId ?: d.people.firstOrNull()?.id) }
    var bor by remember { mutableStateOf(existing?.iBorrowed ?: false) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var due by remember { mutableStateOf(existing?.dueAt) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "غرض جديد" else "تعديل الغرض") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existing == null) {
                    PersonPicker(d.people, pid) { pid = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !bor, onClick = { bor = false }, label = { Text("أعرتُه لشخص") })
                        FilterChip(selected = bor, onClick = { bor = true }, label = { Text("استعرتُه من شخص") })
                    }
                }
                Field(name, { name = it }, "اسم الغرض")
                DateField("تاريخ الإرجاع المتوقع", due) { due = it }
                Field(note, { note = it }, "ملاحظة (اختياري)", single = false)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val p = pid
                if (name.isNotBlank() && p != null) onSave(p, bor, name.trim(), note.trim(), due)
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

// ====================== الرئيسية ======================

@Composable
fun HomeScreen(vm: AppViewModel, d: AppData) {
    val cs = MaterialTheme.colorScheme
    val cur = d.settings.currency
    val rec = d.receivable()
    val pay = d.payable()
    val net = rec - pay
    var dlg by remember { mutableStateOf("") }
    val clipM = LocalClipboardManager.current
    val hasCalc = remember { clipM.getText()?.text?.contains("hasiba-calc") == true }
    val top = d.people.map { it to d.net(it.id) }.filter { it.second != 0L }.sortedByDescending { abs(it.second) }.take(5)
    val lentOut = d.items.count { !it.iBorrowed && it.returnedAt == null }
    val borrowed = d.items.count { it.iBorrowed && it.returnedAt == null }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (hasCalc) item {
            Card2(Modifier.fillMaxWidth(), onClick = { vm.open(Route.CalcImportR) }) {
                Text("📥 استيراد حساب من الحاسبة", fontWeight = FontWeight.Bold)
                Muted("في الحافظة حساب جاهز. اضغط للمعاينة والاستيراد.")
            }
        }
        item {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                    .background(Brush.verticalGradient(listOf(cs.primary, cs.primary.copy(alpha = 0.78f)))).padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("حِسابي", color = cs.onPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                            Text("حقوقك والتزاماتك في مكان واحد", color = cs.onPrimary.copy(alpha = 0.85f), fontSize = 13.sp)
                        }
                        IconButton(onClick = { vm.open(Route.SettingsR) }) { Icon(Icons.Default.Settings, contentDescription = "الإعدادات", tint = cs.onPrimary) }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("صافي رصيدك", color = cs.onPrimary.copy(alpha = 0.85f), fontSize = 13.sp)
                    Text(Fmt.money(abs(net), cur), color = cs.onPrimary, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        when { net > 0 -> "الفرق لصالحك"; net < 0 -> "الفرق عليك"; else -> "متعادل" },
                        color = cs.onPrimary.copy(alpha = 0.85f), fontSize = 13.sp
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("لي", "مستحق لك", rec, d.debts.count { !it.iOwe && d.remaining(it) > 0 }, goodColor(), cur, Modifier.weight(1f))
                StatCard("عليّ", "مستحق عليك", pay, d.debts.count { it.iOwe && d.remaining(it) > 0 }, badColor(), cur, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = { dlg = if (d.people.isEmpty()) "person" else "debt" }, modifier = Modifier.weight(1f)) { Text("＋ دين") }
                FilledTonalButton(onClick = { dlg = if (d.people.isEmpty()) "person" else "item" }, modifier = Modifier.weight(1f)) { Text("＋ غرض") }
                FilledTonalButton(onClick = { dlg = "person" }, modifier = Modifier.weight(1f)) { Text("＋ شخص") }
            }
        }
        if (lentOut + borrowed > 0) item {
            Card2(Modifier.fillMaxWidth(), onClick = { vm.tab = NavTab.ITEMS }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📦", fontSize = 26.sp)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("أغراض لم تُسترجع", fontWeight = FontWeight.Bold)
                        Muted("$lentOut عند الناس · $borrowed عندك")
                    }
                }
            }
        }
        item { SectionTitle("أبرز الأشخاص", if (d.people.size > 5) "عرض الكل" else null) { vm.tab = NavTab.PEOPLE } }
        if (top.isEmpty()) item { Empty("🤝", if (d.people.isEmpty()) "ابدأ بإضافة أول شخص" else "لا توجد أرصدة مفتوحة") }
        else items(top, key = { it.first.id }) { (p, _) -> PersonRow(d, p) { vm.open(Route.PersonR(p.id)) } }
        item { SectionTitle("آخر العمليات", if (d.logs.size > 5) "السجل كاملاً" else null) { vm.tab = NavTab.LOG } }
        if (d.logs.isEmpty()) item { Empty("🕘", "لا توجد عمليات بعد") }
        else item { Card2(Modifier.fillMaxWidth()) { d.logs.take(5).forEach { LogRow(it) } } }
    }

    when (dlg) {
        "person" -> PersonDialog(null, { dlg = "" }) { n, p, nt -> vm.addPerson(n, p, nt); dlg = "" }
        "debt" -> DebtDialog(d, null, null, { dlg = "" }) { pid, owe, t, a, due, nt -> vm.addDebt(pid, owe, t, a, due, nt); dlg = "" }
        "item" -> ItemDialog(d, null, null, { dlg = "" }) { pid, bor, n, nt, due -> vm.addItem(pid, bor, n, nt, due); dlg = "" }
    }
}

// ====================== الأشخاص ======================

@Composable
fun PeopleScreen(vm: AppViewModel, d: AppData) {
    var q by remember { mutableStateOf("") }
    var add by remember { mutableStateOf(false) }
    val list = d.people.filter { it.name.contains(q.trim(), true) || it.phone.contains(q.trim()) }
        .sortedWith(compareByDescending<Person> { abs(d.net(it.id)) }.thenBy { it.name })
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ScreenTitle("الأشخاص") }
            item { Field(q, { q = it }, "بحث بالاسم أو الرقم") }
            if (list.isEmpty()) item { Empty("👥", if (d.people.isEmpty()) "لا يوجد أشخاص بعد" else "لا نتائج") }
            else items(list, key = { it.id }) { p -> PersonRow(d, p) { vm.open(Route.PersonR(p.id)) } }
        }
        ExtendedFloatingActionButton(
            onClick = { add = true },
            icon = { Icon(Icons.Default.Add, null) }, text = { Text("شخص جديد") },
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 96.dp).navigationBarsPadding()
        )
    }
    if (add) PersonDialog(null, { add = false }) { n, p, nt -> vm.addPerson(n, p, nt); add = false }
}

@Composable
fun PersonScreen(vm: AppViewModel, d: AppData, id: String) {
    val p = d.person(id)
    if (p == null) { LaunchedEffect(Unit) { vm.back() }; return }
    val cur = d.settings.currency
    val net = d.net(id)
    val myDebts = d.debts.filter { it.personId == id }
    val rec = myDebts.filter { !it.iOwe }.sumOf { d.remaining(it) }
    val pay = myDebts.filter { it.iOwe }.sumOf { d.remaining(it) }
    var sub by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf("") }
    var addMenu by remember { mutableStateOf(false) }
    val debts = myDebts.sortedWith(compareBy<Debt> { d.remaining(it) == 0L }.thenByDescending { it.createdAt })
    val theirItems = d.items.filter { it.personId == id }.sortedWith(compareBy<Item> { it.returnedAt != null }.thenByDescending { it.at })
    val logs = d.logs.filter { it.personId == id }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                TopBar(p.name, { vm.back() }) {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "المزيد") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("تعديل") }, onClick = { menu = false; dlg = "edit" })
                            DropdownMenuItem(text = { Text("حذف الشخص") }, onClick = { menu = false; dlg = "del" })
                        }
                    }
                }
            }
            item {
                Card2(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Avatar(p.name, 56)
                        Column(Modifier.weight(1f)) {
                            Muted("الرصيد الصافي", 13)
                            Text(
                                if (net == 0L) "متعادل" else Fmt.money(abs(net), cur) + if (net > 0) " لك" else " عليك",
                                fontWeight = FontWeight.ExtraBold, fontSize = 22.sp,
                                color = if (net > 0) goodColor() else if (net < 0) badColor() else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) { Muted("مستحق لي"); Text(Fmt.num(rec), color = goodColor(), fontWeight = FontWeight.Bold) }
                        Column(Modifier.weight(1f)) { Muted("مستحق عليّ"); Text(Fmt.num(pay), color = badColor(), fontWeight = FontWeight.Bold) }
                    }
                    if (p.phone.isNotBlank()) { Spacer(Modifier.height(8.dp)); Muted("📞 ${p.phone}", 13) }
                    if (p.note.isNotBlank()) { Spacer(Modifier.height(4.dp)); Muted(p.note, 13) }
                }
            }
            item {
                TabRow(selectedTabIndex = sub) {
                    listOf("الديون", "الأغراض", "السجل").forEachIndexed { i, t -> Tab(selected = sub == i, onClick = { sub = i }, text = { Text(t) }) }
                }
            }
            when (sub) {
                0 -> if (debts.isEmpty()) item { Empty("💰", "لا توجد ديون مع هذا الشخص") } else items(debts, key = { it.id }) { x -> DebtCard(d, x) { vm.open(Route.DebtR(x.id)) } }
                1 -> if (theirItems.isEmpty()) item { Empty("📦", "لا توجد أغراض مع هذا الشخص") } else items(theirItems, key = { it.id }) { x -> ItemCard(d, x) { vm.open(Route.ItemR(x.id)) } }
                else -> if (logs.isEmpty()) item { Empty("🕘", "لا توجد عمليات") } else item { Card2(Modifier.fillMaxWidth()) { logs.forEach { LogRow(it) } } }
            }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 16.dp).navigationBarsPadding()) {
            ExtendedFloatingActionButton(onClick = { addMenu = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("إضافة") })
            DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                DropdownMenuItem(text = { Text("💰 دين جديد") }, onClick = { addMenu = false; dlg = "debt" })
                DropdownMenuItem(text = { Text("📦 غرض جديد") }, onClick = { addMenu = false; dlg = "item" })
            }
        }
    }

    when (dlg) {
        "edit" -> PersonDialog(p, { dlg = "" }) { n, ph, nt -> vm.editPerson(id, n, ph, nt); dlg = "" }
        "del" -> ConfirmDialog("حذف ${p.name}؟", "سيُحذف الشخص مع كل ديونه وتسديداته وأغراضه. لا يمكن التراجع.", "حذف", { dlg = "" }) { dlg = ""; vm.back(); vm.deletePerson(id) }
        "debt" -> DebtDialog(d, null, id, { dlg = "" }) { pid, owe, t, a, due, nt -> vm.addDebt(pid, owe, t, a, due, nt); dlg = "" }
        "item" -> ItemDialog(d, null, id, { dlg = "" }) { pid, bor, n, nt, due -> vm.addItem(pid, bor, n, nt, due); dlg = "" }
    }
}

// ====================== الدين ======================

@Composable
fun DebtScreen(vm: AppViewModel, d: AppData, id: String) {
    val x = d.debts.firstOrNull { it.id == id }
    if (x == null) { LaunchedEffect(Unit) { vm.back() }; return }
    val p = d.person(x.personId)
    val cur = d.settings.currency
    val rem = d.remaining(x)
    val paid = d.paid(x)
    val col = if (x.iOwe) badColor() else goodColor()
    val progress = if (x.principal <= 0L) 1f else (paid.toFloat() / x.principal).coerceIn(0f, 1f)
    val pays = d.payments.filter { it.debtId == id }.sortedByDescending { it.at }
    var menu by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf("") }
    var delPay by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TopBar("تفاصيل الدين", { vm.back() }) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "المزيد") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("تعديل") }, onClick = { menu = false; dlg = "edit" })
                        DropdownMenuItem(text = { Text("حذف الدين") }, onClick = { menu = false; dlg = "del" })
                    }
                }
            }
        }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().clickable { vm.back(); vm.open(Route.PersonR(x.personId)) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Avatar(p?.name ?: "؟", 40)
                    Column(Modifier.weight(1f)) {
                        Text(p?.name ?: "—", fontWeight = FontWeight.Bold)
                        Muted(x.title.ifBlank { "دين" })
                    }
                    Chip(if (x.iOwe) "عليّ" else "لي", col)
                }
                Spacer(Modifier.height(14.dp))
                Muted("المتبقي", 13)
                Text(if (rem == 0L) "مسدَّد بالكامل ✓" else Fmt.money(rem, cur), color = col, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp)
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = col, trackColor = col.copy(alpha = 0.15f))
                Spacer(Modifier.height(12.dp))
                Row {
                    Column(Modifier.weight(1f)) { Muted("الأصل"); Text(Fmt.num(x.principal), fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) { Muted("المسدَّد"); Text(Fmt.num(paid), fontWeight = FontWeight.Bold) }
                    Column(Modifier.weight(1f)) { Muted("تاريخ الدين"); Text(Fmt.date(x.createdAt), fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                }
                if (x.dueAt != null) { Spacer(Modifier.height(8.dp)); Muted("الاستحقاق: ${Fmt.dateUtc(x.dueAt)}", 13) }
                if (x.note.isNotBlank()) { Spacer(Modifier.height(8.dp)); Muted(x.note, 13) }
            }
        }
        if (rem > 0) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { dlg = "pay" }, modifier = Modifier.weight(1f)) { Text(if (x.iOwe) "＋ تسديد جزئي" else "＋ استلام جزئي") }
                    FilledTonalButton(onClick = { dlg = "full" }, modifier = Modifier.weight(1f)) { Text("تسديد كامل") }
                }
            }
        }
        val lines = d.calcLines.filter { it.debtId == id }.sortedBy { it.seq }
        if (lines.isNotEmpty()) {
            item { SectionTitle("البنود") }
            items(lines, key = { it.id }) { ln ->
                Card2(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ln.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Text(Fmt.money(ln.amount, cur), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { SectionTitle("سجل التسديدات") }
        if (pays.isEmpty()) item { Empty("🧾", "لا توجد تسديدات بعد") }
        else items(pays, key = { it.id }) { y ->
            Card2(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.money(y.amount, cur), fontWeight = FontWeight.Bold, color = col, fontSize = 17.sp)
                        Muted("${Fmt.day(y.at)} · ${Fmt.time(y.at)}")
                        if (y.note.isNotBlank()) Muted(y.note)
                    }
                    IconButton(onClick = { delPay = y.id }) { Icon(Icons.Default.Delete, contentDescription = "حذف التسديد", tint = MaterialTheme.colorScheme.outline) }
                }
            }
        }
    }

    when (dlg) {
        "edit" -> DebtDialog(d, x, null, { dlg = "" }) { _, _, t, a, due, nt -> vm.editDebt(id, t, a, due, nt); dlg = "" }
        "del" -> ConfirmDialog("حذف الدين؟", "سيُحذف الدين مع كل تسديداته. لا يمكن التراجع.", "حذف", { dlg = "" }) { dlg = ""; vm.back(); vm.deleteDebt(id) }
        "pay" -> PaymentDialog(rem, cur, { dlg = "" }) { a, nt -> vm.addPayment(id, a, nt); dlg = "" }
        "full" -> ConfirmDialog("تسديد كامل", "تسجيل تسديد بمبلغ ${Fmt.money(rem, cur)} وإقفال الدين؟", "تسديد", { dlg = "" }) { dlg = ""; vm.payFull(id) }
    }
    delPay?.let { pid ->
        ConfirmDialog("حذف التسديد؟", "سيعود المبلغ إلى المتبقي.", "حذف", { delPay = null }) { vm.deletePayment(pid); delPay = null }
    }
}

// ====================== الأغراض ======================

@Composable
fun ItemsScreen(vm: AppViewModel, d: AppData) {
    var f by remember { mutableIntStateOf(0) }
    var add by remember { mutableStateOf(false) }
    val list = when (f) {
        0 -> d.items.filter { it.iBorrowed && it.returnedAt == null }
        1 -> d.items.filter { !it.iBorrowed && it.returnedAt == null }
        2 -> d.items.filter { it.returnedAt != null }
        else -> d.items
    }.sortedByDescending { it.at }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { ScreenTitle("الأغراض") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("عندي (استعرتها)", "عند غيري (أعرتها)", "المُرجَعة", "الكل").forEachIndexed { i, t ->
                        FilterChip(selected = f == i, onClick = { f = i }, label = { Text(t) })
                    }
                }
            }
            if (list.isEmpty()) item { Empty("📦", "لا توجد أغراض هنا") }
            else items(list, key = { it.id }) { x -> ItemCard(d, x) { vm.open(Route.ItemR(x.id)) } }
        }
        ExtendedFloatingActionButton(
            onClick = { add = true },
            icon = { Icon(Icons.Default.Add, null) }, text = { Text("غرض جديد") },
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 96.dp).navigationBarsPadding()
        )
    }
    if (add) {
        if (d.people.isEmpty()) PersonDialog(null, { add = false }) { n, p, nt -> vm.addPerson(n, p, nt) }
        else ItemDialog(d, null, null, { add = false }) { pid, bor, n, nt, due -> vm.addItem(pid, bor, n, nt, due); add = false }
    }
}

@Composable
fun ItemScreen(vm: AppViewModel, d: AppData, id: String) {
    val x = d.items.firstOrNull { it.id == id }
    if (x == null) { LaunchedEffect(Unit) { vm.back() }; return }
    val who = d.person(x.personId)
    var menu by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf("") }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TopBar("تفاصيل الغرض", { vm.back() }) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "المزيد") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("تعديل") }, onClick = { menu = false; dlg = "edit" })
                        DropdownMenuItem(text = { Text("حذف الغرض") }, onClick = { menu = false; dlg = "del" })
                    }
                }
            }
        }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Text(if (x.iBorrowed) "📥" else "📤", fontSize = 40.sp)
                Spacer(Modifier.height(6.dp))
                Text(x.name, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                Muted(if (x.iBorrowed) "استعرته من ${who?.name ?: "—"}" else "أعرته لـ ${who?.name ?: "—"}", 14)
                Spacer(Modifier.height(12.dp))
                Row {
                    Column(Modifier.weight(1f)) { Muted("تاريخ التسجيل"); Text(Fmt.date(x.at), fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                    Column(Modifier.weight(1f)) { Muted("الإرجاع المتوقع"); Text(if (x.dueAt == null) "—" else Fmt.dateUtc(x.dueAt), fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                }
                if (x.note.isNotBlank()) { Spacer(Modifier.height(8.dp)); Muted(x.note, 13) }
                Spacer(Modifier.height(12.dp))
                if (x.returnedAt != null) Chip("تم الاسترجاع في ${Fmt.date(x.returnedAt)} ✓", goodColor())
                else Chip("لم يُسترجع بعد", MaterialTheme.colorScheme.tertiary)
            }
        }
        item {
            if (x.returnedAt == null) {
                Button(onClick = { dlg = "ret" }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (x.iBorrowed) "✓ تأكيد أنني أرجعته" else "✓ تأكيد أنه رجع إليّ")
                }
            } else {
                OutlinedButton(onClick = { vm.undoReturn(id) }, modifier = Modifier.fillMaxWidth()) { Text("التراجع عن تأكيد الاسترجاع") }
            }
        }
    }
    when (dlg) {
        "edit" -> ItemDialog(d, x, null, { dlg = "" }) { _, _, n, nt, due -> vm.editItem(id, n, nt, due); dlg = "" }
        "del" -> ConfirmDialog("حذف الغرض؟", "لا يمكن التراجع.", "حذف", { dlg = "" }) { dlg = ""; vm.back(); vm.deleteItem(id) }
        "ret" -> ConfirmDialog("تأكيد الاسترجاع", if (x.iBorrowed) "هل أرجعتَ «${x.name}» فعلاً؟" else "هل استلمتَ «${x.name}» فعلاً؟", "تأكيد", { dlg = "" }) { dlg = ""; vm.returnItem(id) }
    }
}

// ====================== السجل ======================

@Composable
fun HistoryScreen(d: AppData) {
    var f by remember { mutableIntStateOf(0) }
    val list = when (f) {
        1 -> d.logs.filter { it.type == "debt" || it.type == "payment" }
        2 -> d.logs.filter { it.type == "item" || it.type == "return" }
        3 -> d.logs.filter { it.type == "edit" || it.type == "delete" || it.type == "backup" }
        else -> d.logs
    }
    val groups = list.groupBy { Fmt.day(it.at) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item { ScreenTitle("سجل العمليات") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("الكل", "الديون والتسديد", "الأغراض", "التعديلات").forEachIndexed { i, t ->
                    FilterChip(selected = f == i, onClick = { f = i }, label = { Text(t) })
                }
            }
        }
        if (list.isEmpty()) item { Empty("🕘", "لا توجد عمليات") }
        groups.forEach { (day, es) ->
            item(key = "h$day") { Text(day, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp)) }
            items(es, key = { it.id }) { LogRow(it) }
        }
    }
}

// ====================== الإعدادات ======================

@Composable
fun SettingsScreen(vm: AppViewModel, d: AppData) {
    val s = d.settings
    val ctx = LocalContext.current
    var cur by remember(s.currency) { mutableStateOf(s.currency) }
    var pendingImport by remember { mutableStateOf<String?>(null) }
    var wipe by remember { mutableStateOf(false) }

    val exp = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportJson().toByteArray(Charsets.UTF_8)) }; true }.getOrDefault(false)
            Toast.makeText(ctx, if (ok) "تم حفظ النسخة الاحتياطية" else "تعذّر حفظ النسخة", Toast.LENGTH_SHORT).show()
        }
    }
    val imp = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val t = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            if (t == null) Toast.makeText(ctx, "تعذّر قراءة الملف", Toast.LENGTH_SHORT).show() else pendingImport = t
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { TopBar("الإعدادات", { vm.back() }) }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("🔒 قفل التطبيق", fontWeight = FontWeight.Bold)
                        Muted("بصمة الإصبع أو قفل الجهاز. يخفي المحتوى أيضاً في التطبيقات الأخيرة ويمنع لقطات الشاشة.")
                    }
                    Switch(checked = s.lock, onCheckedChange = { vm.setSettings(s.copy(lock = it)) })
                }
            }
        }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Text("🎨 المظهر", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("تلقائي", "فاتح", "داكن").forEachIndexed { i, t ->
                        FilterChip(selected = s.theme == i, onClick = { vm.setSettings(s.copy(theme = i)) }, label = { Text(t) })
                    }
                }
                if (Build.VERSION.SDK_INT >= 31) {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("ألوان النظام (Material You)"); Muted("يستعير ألوان خلفية هاتفك") }
                        Switch(checked = s.dynamic, onCheckedChange = { vm.setSettings(s.copy(dynamic = it)) })
                    }
                }
            }
        }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Text("💱 العملة", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Field(cur, { cur = it }, "رمز العملة (مثال: ج.س)")
                TextButton(onClick = { if (cur.isNotBlank()) vm.setSettings(s.copy(currency = cur.trim())) }) { Text("حفظ العملة") }
            }
        }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Text("💾 النسخ الاحتياطي", fontWeight = FontWeight.Bold)
                Muted("ملف JSON غير مشفّر. احتفظ به في مكان آمن.")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { exp.launch("hesabi-backup.json") }, modifier = Modifier.weight(1f)) { Text("تصدير") }
                    OutlinedButton(onClick = { imp.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.weight(1f)) { Text("استعادة") }
                }
            }
        }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Text("📥 استيراد من حاسبة الشريط", fontWeight = FontWeight.Bold)
                Muted("انسخ الحساب من الحاسبة بزر «تصدير»، ثم اضغط هنا. يضيف الجديد ويعرض التغييرات قبل تطبيقها.")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.open(Route.CalcImportR) }, modifier = Modifier.fillMaxWidth()) { Text("استيراد من الحافظة") }
            }
        }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Text("⚠️ منطقة الخطر", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { wipe = true }, modifier = Modifier.fillMaxWidth()) { Text("حذف كل البيانات", color = MaterialTheme.colorScheme.error) }
            }
        }
        item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Muted("حِسابي · الإصدار 1.0") } }
    }

    pendingImport?.let { t ->
        ConfirmDialog("استعادة نسخة احتياطية", "ستُستبدل كل بياناتك الحالية بمحتوى الملف.", "استعادة", { pendingImport = null }) {
            val ok = vm.importJson(t)
            pendingImport = null
            Toast.makeText(ctx, if (ok) "تمت الاستعادة" else "الملف غير صالح", Toast.LENGTH_SHORT).show()
        }
    }
    if (wipe) ConfirmDialog("حذف كل البيانات؟", "سيُحذف كل شيء نهائياً. يُنصح بتصدير نسخة أولاً.", "حذف الكل", { wipe = false }) { wipe = false; vm.wipe() }
}


// ====================== استيراد من حاسبة الشريط ======================

@Composable
fun CalcImportScreen(vm: AppViewModel, d: AppData) {
    val clip = LocalClipboardManager.current
    val text = remember(vm.pendingCalcText) { vm.pendingCalcText ?: clip.getText()?.text.orEmpty() }
    DisposableEffect(Unit) { onDispose { vm.pendingCalcText = null } }
    val f = remember(text) { parseCalcFile(text) }
    val ctx = LocalContext.current

    if (f == null) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item { TopBar("استيراد من الحاسبة", { vm.back() }) }
            item { Empty("📋", "الحافظة ما فيها حساب من الحاسبة. افتح الحاسبة واضغط «تصدير» على الحساب، ثم ارجع هنا.") }
        }
        return
    }

    val plan = remember(text, d) { planCalcImport(d, f) }
    val link = d.calcLinks.firstOrNull { it.calcId == f.calcId }
    var personId by remember { mutableStateOf(link?.personId) }
    var iOwe by remember { mutableStateOf(link?.iOwe ?: true) }
    val accepted = remember { mutableStateListOf<String>() }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { TopBar("استيراد من الحاسبة", { vm.back() }) }
        item {
            Card2(Modifier.fillMaxWidth()) {
                Text("📥 " + f.name.ifBlank { "حساب بدون اسم" }, fontWeight = FontWeight.Bold)
                Muted("جديد: ${plan.newCount} · بتغييرات: ${plan.changed.size} · متجاهل (× ÷): ${plan.skipped} · محذوف من الحاسبة: ${plan.removed}")
                if (plan.removed > 0) Muted("الأسطر المحذوفة من الحاسبة ما بتتحذف من هنا.")
            }
        }
        if (link == null) item {
            Card2(Modifier.fillMaxWidth()) {
                Text("لمين الحساب؟", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                PersonPicker(d.people, personId) { personId = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = iOwe, onClick = { iOwe = true }, label = { Text("عليّ") })
                    FilterChip(selected = !iOwe, onClick = { iOwe = false }, label = { Text("لي") })
                }
            }
        }
        if (plan.changed.isNotEmpty()) item {
            Card2(Modifier.fillMaxWidth()) {
                Text("✏️ تغييرات في الحاسبة", fontWeight = FontWeight.Bold)
                Muted("علّم اللي تبي تحدّثه هنا")
                plan.changed.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = c.key in accepted,
                            onCheckedChange = { on -> if (on) accepted.add(c.key) else accepted.remove(c.key) }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(c.label)
                            Muted(Fmt.num(c.oldAmt) + "  ←  " + Fmt.num(c.newAmt))
                        }
                    }
                }
            }
        }
        item {
            Button(
                onClick = {
                    val pid = personId ?: return@Button
                    vm.importCalc(f, pid, iOwe, accepted.toSet())
                    Toast.makeText(ctx, "تم الاستيراد", Toast.LENGTH_SHORT).show()
                    vm.back()
                },
                enabled = personId != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text("استيراد") }
        }
    }
}
