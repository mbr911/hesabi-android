package sd.hesabi

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Teal = Color(0xFF0F766E)
private val Orange = Color(0xFFC2410C)
private val Canvas = Color(0xFFF6F7F4)
private val Ink = Color(0xFF191C1B)
private val Muted = Color(0xFF6D7773)
private val Line = Color(0xFFE5EAE7)
private val Mint = Color(0xFFE2F2ED)
private val Peach = Color(0xFFFFEEE5)

data class Person(val id:String,val name:String,val phone:String="",val note:String="",val at:Long=System.currentTimeMillis())
data class Debt(val id:String,val personId:String,val iOwe:Boolean,val title:String,val amount:Long,val at:Long=System.currentTimeMillis(),val dueAt:Long?=null,val note:String="")
data class Payment(val id:String,val debtId:String,val amount:Long,val at:Long=System.currentTimeMillis(),val note:String="")
data class ItemRecord(val id:String,val personId:String,val iBorrowed:Boolean,val name:String,val note:String="",val at:Long=System.currentTimeMillis(),val dueAt:Long?=null,val returnedAt:Long?=null)
data class LogEntry(val id:String,val at:Long,val text:String,val personId:String?=null)
data class Settings(val currency:String="ج.س",val theme:Int=0,val lock:Boolean=false)
data class AppData(
    val people:List<Person> = emptyList(),
    val debts:List<Debt> = emptyList(),
    val payments:List<Payment> = emptyList(),
    val items:List<ItemRecord> = emptyList(),
    val logs:List<LogEntry> = emptyList(),
    val settings:Settings = Settings()
)

private fun uid()=UUID.randomUUID().toString()
private fun AppData.paid(d:Debt)=payments.filter{it.debtId==d.id}.sumOf{it.amount}
private fun AppData.left(d:Debt)=(d.amount-paid(d)).coerceAtLeast(0L)
private fun AppData.receivable()=debts.filter{!it.iOwe}.sumOf{left(it)}
private fun AppData.payable()=debts.filter{it.iOwe}.sumOf{left(it)}
private fun AppData.net(pid:String)=debts.filter{it.personId==pid}.sumOf{if(it.iOwe)-left(it) else left(it)}
private fun fmt(v:Long):String {
    val n=DecimalFormat("#,##0.##",DecimalFormatSymbols(Locale.US)).format(v/100.0)
    return n
}
private fun money(v:Long,c:String)=fmt(v)+" "+c
private fun parseMoney(raw:String):Long? {
    val s=buildString { raw.forEach { ch -> when(ch) {
        in '٠'..'٩' -> append(('0'.code+ch.code-'٠'.code).toChar())
        in '۰'..'۹' -> append(('0'.code+ch.code-'۰'.code).toChar())
        '٫' -> append('.')
        ',' -> Unit
        in '0'..'9' -> append(ch)
        else -> Unit
    } } }
    val n=s.toBigDecimalOrNull() ?: return null
    val v=runCatching{n.setScale(2,RoundingMode.HALF_UP).movePointRight(2).longValueExact()}.getOrNull()
    return v?.takeIf{it>0}
}
private fun date(ms:Long)=SimpleDateFormat("d MMM yyyy",Locale.forLanguageTag("ar-SD")).format(Date(ms))
private fun AppData.log(text:String,pid:String?=null)=copy(logs=(listOf(LogEntry(uid(),System.currentTimeMillis(),text,pid))+logs).take(500))

private fun AppData.toJson():String {
    val root=JSONObject().put("version",1)
    root.put("people",JSONArray().also{a->people.forEach{a.put(JSONObject().put("id",it.id).put("name",it.name).put("phone",it.phone).put("note",it.note).put("at",it.at))}})
    root.put("debts",JSONArray().also{a->debts.forEach{a.put(JSONObject().put("id",it.id).put("person",it.personId).put("owe",it.iOwe).put("title",it.title).put("amount",it.amount).put("at",it.at).put("due",it.dueAt?:JSONObject.NULL).put("note",it.note))}})
    root.put("payments",JSONArray().also{a->payments.forEach{a.put(JSONObject().put("id",it.id).put("debt",it.debtId).put("amount",it.amount).put("at",it.at).put("note",it.note))}})
    root.put("items",JSONArray().also{a->items.forEach{a.put(JSONObject().put("id",it.id).put("person",it.personId).put("borrowed",it.iBorrowed).put("name",it.name).put("note",it.note).put("at",it.at).put("due",it.dueAt?:JSONObject.NULL).put("returned",it.returnedAt?:JSONObject.NULL))}})
    root.put("logs",JSONArray().also{a->logs.forEach{a.put(JSONObject().put("id",it.id).put("at",it.at).put("text",it.text).put("person",it.personId?:JSONObject.NULL))}})
    root.put("settings",JSONObject().put("currency",settings.currency).put("theme",settings.theme).put("lock",settings.lock))
    return root.toString()
}
private fun parseData(json:String):AppData {
    val o=JSONObject(json)
    fun arr(key:String,block:(JSONObject)->Unit) { val a=o.optJSONArray(key)?:return; for(i in 0 until a.length()) block(a.getJSONObject(i)) }
    val people=mutableListOf<Person>(); val debts=mutableListOf<Debt>(); val pays=mutableListOf<Payment>(); val goods=mutableListOf<ItemRecord>(); val logs=mutableListOf<LogEntry>()
    arr("people"){people+=Person(it.getString("id"),it.getString("name").take(100),it.optString("phone"),it.optString("note"),it.optLong("at"))}
    arr("debts"){debts+=Debt(it.getString("id"),it.getString("person"),it.optBoolean("owe"),it.optString("title"),it.getLong("amount"),it.optLong("at"),if(it.isNull("due"))null else it.optLong("due"),it.optString("note"))}
    arr("payments"){pays+=Payment(it.getString("id"),it.getString("debt"),it.getLong("amount"),it.optLong("at"),it.optString("note"))}
    arr("items"){goods+=ItemRecord(it.getString("id"),it.getString("person"),it.optBoolean("borrowed"),it.optString("name"),it.optString("note"),it.optLong("at"),if(it.isNull("due"))null else it.optLong("due"),if(it.isNull("returned"))null else it.optLong("returned"))}
    arr("logs"){logs+=LogEntry(it.getString("id"),it.optLong("at"),it.optString("text"),if(it.isNull("person"))null else it.optString("person"))}
    val pids=people.map{it.id}.toSet()
    val cleanDebts=debts.filter{it.personId in pids && it.amount>0}
    val dids=cleanDebts.map{it.id}.toSet()
    val st=o.optJSONObject("settings")
    return AppData(people.distinctBy{it.id},cleanDebts.distinctBy{it.id},pays.filter{it.debtId in dids && it.amount>0},goods.filter{it.personId in pids}.distinctBy{it.id},logs.take(500),
        Settings(st?.optString("currency","ج.س")?.take(12)?: "ج.س",(st?.optInt("theme",0)?:0).coerceIn(0,2),st?.optBoolean("lock",false)?:false))
}

private class SecureStore(context:Context) {
    private val dir=context.filesDir
    private val main=File(dir,"hesabi.dat")
    private val backup=File(dir,"hesabi.bak")
    private val alias="hesabi_aes_v1"
    private fun key():SecretKey {
        val ks=java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return it}
        val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return gen.generateKey()
    }
    private fun encrypt(s:String):ByteArray {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key())
        val iv=cipher.iv; return byteArrayOf(iv.size.toByte())+iv+cipher.doFinal(s.toByteArray(Charsets.UTF_8))
    }
    private fun decrypt(b:ByteArray):String {
        require(b.size>29); val n=b[0].toInt() and 255; require(n in 12..16 && b.size>1+n)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,b.copyOfRange(1,1+n)))
        return String(cipher.doFinal(b.copyOfRange(1+n,b.size)),Charsets.UTF_8)
    }
    fun save(s:String) {
        val temp=File(dir,"hesabi.tmp"); temp.writeBytes(encrypt(s))
        if(main.exists()) runCatching{decrypt(main.readBytes())}.onSuccess{main.copyTo(backup,true)}
        if(!temp.renameTo(main)){temp.copyTo(main,true);temp.delete()}
    }
    fun load():AppData? {
        for(f in listOf(main,backup)) if(f.exists()) {
            val value=runCatching{parseData(decrypt(f.readBytes()))}.getOrNull()
            if(value!=null)return value
            runCatching{f.renameTo(File(dir,"hesabi.corrupt."+System.currentTimeMillis()))}
        }
        return null
    }
}

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor=android.graphics.Color.rgb(246,247,244)
        window.navigationBarColor=android.graphics.Color.rgb(246,247,244)
        window.decorView.systemUiVisibility=android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContent { HesabiApp() }
    }
}

private enum class Tab(val title:String,val icon:String) { HOME("الرئيسية","⌂"), PEOPLE("الأشخاص","♙"), ITEMS("الأغراض","▣"), LOG("السجل","◷") }
private enum class DialogKind { NONE, PERSON, DEBT, PAYMENT, ITEM, DELETE_PERSON, DELETE_DEBT, WIPE }

@Composable
private fun HesabiApp() {
    val context= LocalContext.current
    val activity=context as? Activity
    val store= remember{SecureStore(context)}
    var data by remember{mutableStateOf(store.load()?:AppData())}
    var tab by remember{mutableStateOf(Tab.HOME)}
    var personId by remember{mutableStateOf<String?>(null)}
    var debtId by remember{mutableStateOf<String?>(null)}
    var dialog by remember{mutableStateOf(DialogKind.NONE)}
    var dialogPersonId by remember{mutableStateOf<String?>(null)}
        var search by remember{mutableStateOf("")}
    var unlocked by remember{mutableStateOf(false)}
    var notice by remember{mutableStateOf<String?>(null)}
    var showSettings by remember{mutableStateOf(false)}
    fun commit(next:AppData) { data=next; runCatching{store.save(next.toJson())}.onFailure{notice="تعذّر حفظ البيانات: ${it.localizedMessage}"} }
    fun addLog(text:String,pid:String?=null)=commit(data.log(text,pid))
    val exportLauncher= rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri:Uri? ->
        if(uri!=null) runCatching{context.contentResolver.openOutputStream(uri)?.use{it.write(data.toJson().toByteArray())};notice="تم تصدير النسخة الاحتياطية"} .onFailure{notice="فشل التصدير"}
    }
    val importLauncher= rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri:Uri? ->
        if(uri!=null) runCatching{
            val text=context.contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()}
            val restored=parseData(text); commit(restored.log("تمت استعادة نسخة احتياطية")); notice="تمت الاستعادة بنجاح"
        }.onFailure{notice="الملف غير صالح أو تالف"}
    }
    val dark=data.settings.theme==2 || (data.settings.theme==0 && androidx.compose.foundation.isSystemInDarkTheme())
    val scheme=if(dark) darkColorScheme(primary=Color(0xFF4FD6C4),onPrimary=Color(0xFF00201C),background=Color(0xFF101413),surface=Color(0xFF181D1B),onSurface=Color(0xFFE0E4E1),onBackground=Color(0xFFE0E4E1),surfaceVariant=Color(0xFF2A302E),onSurfaceVariant=Color(0xFFBFC9C5),outlineVariant=Color(0xFF3F4946),error=Color(0xFFFFB4AB))
        else lightColorScheme(primary=Teal,onPrimary=Color.White,background=Canvas,surface=Color.White,onSurface=Ink,onBackground=Ink,surfaceVariant=Color(0xFFE9EFEC),onSurfaceVariant=Muted,outlineVariant=Line,error=Color(0xFFBA1A1A))
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
        MaterialTheme(colorScheme=scheme,typography=Typography()) {
            if(data.settings.lock && !unlocked) {
                LockScreen(onUnlock={
                    if(activity==null){unlocked=true;return@LockScreen}
                    val manager=BiometricManager.from(context)
                    if(manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)==BiometricManager.BIOMETRIC_SUCCESS) {
                        val prompt=BiometricPrompt(activity,ContextCompat.getMainExecutor(context),object:BiometricPrompt.AuthenticationCallback(){
                            override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){unlocked=true}
                        })
                        val info=BiometricPrompt.PromptInfo.Builder().setTitle("فتح حِسابي").setSubtitle("تحقق من هويتك للمتابعة").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
                        prompt.authenticate(info)
                    } else {notice="البصمة أو قفل الجهاز غير متاح";unlocked=true}
                })
            } else {
                Scaffold(
                    containerColor=MaterialTheme.colorScheme.background,
                    topBar={
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal=20.dp, vertical=10.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if(personId!=null) data.people.firstOrNull{it.id==personId}?.name?: "تفاصيل الشخص" else if(showSettings) "الإعدادات" else "حِسابي",fontSize=22.sp,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.onBackground)
                                    Text(if(personId!=null) "تفاصيل الحساب والمعاملات" else if(showSettings) "تحكم في حسابك وبياناتك" else "حساباتك مرتبة وواضحة",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick={if(debtId!=null){debtId=null}else if(personId!=null){personId=null}else showSettings=!showSettings}) { Text(if(showSettings || personId!=null) "رجوع" else "⚙") }
                            }
                        }
                    },
                    bottomBar={
                        if(personId==null && debtId==null && !showSettings) NavigationBar(containerColor=MaterialTheme.colorScheme.surface,tonalElevation=8.dp) {
                            Tab.entries.forEach { t -> NavigationBarItem(selected=tab==t,onClick={tab=t;search=""},icon={Text(t.icon,fontSize=20.sp)},label={Text(t.title,fontSize=11.sp)},alwaysShowLabel=true) }
                        }
                    },
                    floatingActionButton={
                        if(!showSettings && debtId==null) FloatingActionButton(onClick={if(personId!=null)dialogPersonId=personId;dialog=when{personId!=null->DialogKind.DEBT;tab==Tab.PEOPLE->DialogKind.PERSON;tab==Tab.ITEMS->DialogKind.ITEM;else->DialogKind.PERSON}},containerColor=Teal,contentColor=Color.White) { Text("＋",fontSize=28.sp) }
                    },
                    snackbarHost={SnackbarHost(remember{SnackbarHostState()})}
                ) { pad ->
                    Box(Modifier.fillMaxSize().padding(pad)) {
                        when {
                            showSettings -> SettingsScreen(data=data,onTheme={commit(data.copy(settings=data.settings.copy(theme=it)))},onCurrency={commit(data.copy(settings=data.settings.copy(currency=it)))},onLock={enabled->
                                if(enabled && BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)!=BiometricManager.BIOMETRIC_SUCCESS) notice="فعّل قفل الشاشة أو البصمة في جهازك أولاً"
                                else {commit(data.copy(settings=data.settings.copy(lock=enabled)));unlocked=!enabled}
                            },onExport={exportLauncher.launch("hesabi-backup.json")},onImport={importLauncher.launch(arrayOf("application/json","text/*"))},onWipe={dialog=DialogKind.WIPE})
                            debtId!=null -> DebtDetails(data,debtId!!,onBack={debtId=null},onPay={dialog=DialogKind.PAYMENT},onDelete={dialog=DialogKind.DELETE_DEBT},onDeletePayment={paymentId->val payment=data.payments.firstOrNull{it.id==paymentId};commit(data.copy(payments=data.payments.filterNot{it.id==paymentId}).log("أُلغي تسديد ${payment?.let{money(it.amount,data.settings.currency)}?:""}",personId))})
                            personId!=null -> PersonDetails(data,personId!!,onDebt={dialogPersonId=personId;dialog=DialogKind.DEBT},onItem={dialogPersonId=personId;dialog=DialogKind.ITEM},onDebtOpen={debtId=it},onEdit={dialogPersonId=personId;dialog=DialogKind.PERSON},onDelete={dialog=DialogKind.DELETE_PERSON},onReturnItem={item->commit(data.copy(items=data.items.map{if(it.id==item.id)it.copy(returnedAt=System.currentTimeMillis()) else it}).log("تم إرجاع «${item.name}»",item.personId))},onDeleteItem={itemId->commit(data.copy(items=data.items.filterNot{it.id==itemId}).log("حُذف الغرض",personId))})
                            else -> when(tab) {
                                Tab.HOME -> HomeScreen(data,onPerson={personId=it},onDebt={debtId=it},onPeople={tab=Tab.PEOPLE},onAddPerson={dialog=DialogKind.PERSON},onAddDebt={dialog=DialogKind.DEBT})
                                Tab.PEOPLE -> PeopleScreen(data,search,{search=it},{personId=it})
                                Tab.ITEMS -> ItemsScreen(data,{dialogPersonId=null;dialog=DialogKind.ITEM},onReturn={id->val item=data.items.first{it.id==id};commit(data.copy(items=data.items.map{if(it.id==id)it.copy(returnedAt=System.currentTimeMillis()) else it}).log("تم إرجاع «${item.name}»",item.personId))},onDelete={id->commit(data.copy(items=data.items.filterNot{it.id==id}).log("حُذف الغرض"))})
                                Tab.LOG -> LogScreen(data)
                            }
                        }
                    }
                }
            }
            if(dialog!=DialogKind.NONE) {
                when(dialog) {
                    DialogKind.PERSON -> PersonDialog(data.people.firstOrNull{it.id==dialogPersonId},onDismiss={dialog=DialogKind.NONE},onSave={name,phone,note->
                        val old=data.people.firstOrNull{it.id==dialogPersonId}
                        if(old==null){val p=Person(uid(),name,phone,note);commit(data.copy(people=data.people+p).log("أُضيف الشخص «$name»",p.id))}
                        else {commit(data.copy(people=data.people.map{if(it.id==old.id)it.copy(name=name,phone=phone,note=note) else it}).log("عُدّلت بيانات «$name»",old.id))}
                        dialog=DialogKind.NONE
                    })
                    DialogKind.DEBT -> DebtDialog(data,dialogPersonId,onDismiss={dialog=DialogKind.NONE},onSave={pid,owe,title,amount,note->
                        val d=Debt(uid(),pid,owe,title,amount,note=note);val who=data.people.firstOrNull{it.id==pid}?.name?:""
                        commit(data.copy(debts=data.debts+d).log((if(owe)"دين عليك لـ " else "دين لي عند ")+who+" بقيمة "+money(amount,data.settings.currency),pid));dialog=DialogKind.NONE
                    })
                    DialogKind.PAYMENT -> PaymentDialog(data.debts.firstOrNull{it.id==debtId},data,onDismiss={dialog=DialogKind.NONE},onSave={amount,note->
                        val d=data.debts.firstOrNull{it.id==debtId}
                        if(d!=null){val safe=amount.coerceAtMost(data.left(d));commit(data.copy(payments=data.payments+Payment(uid(),d.id,safe,note=note)).log("تسديد "+money(safe,data.settings.currency),d.personId))}
                        dialog=DialogKind.NONE
                    })
                    DialogKind.ITEM -> ItemDialog(data,dialogPersonId,onDismiss={dialog=DialogKind.NONE},onSave={pid,borrowed,name,note->
                        val item=ItemRecord(uid(),pid,borrowed,name,note);val who=data.people.firstOrNull{it.id==pid}?.name?:""
                        commit(data.copy(items=data.items+item).log((if(borrowed)"استعرت «" else "أعرت «")+name+"» "+who,pid));dialog=DialogKind.NONE
                    })
                    DialogKind.DELETE_PERSON -> ConfirmDialog("حذف الشخص","سيتم حذف الشخص وكل ديونه وتسديداته وأغراضه. لا يمكن التراجع.",onDismiss={dialog=DialogKind.NONE},onConfirm={
                        val id=personId;val p=data.people.firstOrNull{it.id==id}
                        if(id!=null){val ds=data.debts.filter{it.personId==id}.map{it.id}.toSet();commit(data.copy(people=data.people.filterNot{it.id==id},debts=data.debts.filterNot{it.personId==id},payments=data.payments.filterNot{it.debtId in ds},items=data.items.filterNot{it.personId==id}).log("حُذف الشخص ${p?.name}"))}
                        personId=null;dialog=DialogKind.NONE
                    })
                    DialogKind.DELETE_DEBT -> ConfirmDialog("حذف الدين","سيتم حذف الدين وكل التسديدات المرتبطة به.",onDismiss={dialog=DialogKind.NONE},onConfirm={
                        val id=debtId;val d=data.debts.firstOrNull{it.id==id}
                        if(id!=null)commit(data.copy(debts=data.debts.filterNot{it.id==id},payments=data.payments.filterNot{it.debtId==id}).log("حُذف دين",d?.personId))
                        debtId=null;dialog=DialogKind.NONE
                    })
                    DialogKind.WIPE -> ConfirmDialog("مسح كل البيانات","سيتم حذف جميع الأشخاص والديون والسجلات نهائياً.",onDismiss={dialog=DialogKind.NONE},onConfirm={commit(AppData(settings=data.settings));showSettings=false;dialog=DialogKind.NONE})
                    else -> Unit
                }
            }
            if(notice!=null) AlertDialog(onDismissRequest={notice=null},title={Text("حِسابي")},text={Text(notice!!)},confirmButton={TextButton(onClick={notice=null}){Text("حسناً")}})
        }
    }
}

@Composable
private fun PageColumn(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(14.dp),content=content)
}
@Composable
private fun Section(text:String,action:String?=null,onAction:()->Unit={}) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(text,fontSize=17.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
        if(action!=null) TextButton(onClick=onAction){Text(action,color=Teal)}
    }
}
@Composable
private fun Panel(modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface).border(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.65f),RoundedCornerShape(20.dp)).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
}
@Composable
private fun BalanceCard(title:String,amount:Long,subtitle:String,color:Color,background:Color,modifier:Modifier=Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(background).padding(16.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Text(title,color=color.copy(alpha=.85f),fontSize=13.sp,fontWeight=FontWeight.Medium)
        Text(money(amount,"ج.س"),color=color,fontSize=21.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(subtitle,color=color.copy(alpha=.72f),fontSize=11.sp)
    }
}
@Composable
private fun HomeScreen(data:AppData,onPerson:(String)->Unit,onDebt:(String)->Unit,onPeople:()->Unit,onAddPerson:()->Unit,onAddDebt:()->Unit) {
    PageColumn {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("أهلاً بيك 👋",fontSize=14.sp,color=Muted)
                Text("خلّ حساباتك واضحة",fontSize=22.sp,fontWeight=FontWeight.Bold)
            }
            Box(Modifier.size(46.dp).clip(CircleShape).background(Mint),contentAlignment=Alignment.Center){Text("ح",fontSize=23.sp,color=Teal,fontWeight=FontWeight.Bold)}
        }
        Panel {
            Text("صافي حساباتك",fontSize=13.sp,color=Muted)
            Text(money(data.receivable()-data.payable(),data.settings.currency),fontSize=30.sp,fontWeight=FontWeight.Bold,color=if(data.receivable()>=data.payable())Teal else Orange)
            Text("المبالغ المستحقة لي ناقص المبالغ المستحقة عليّ",fontSize=11.sp,color=Muted)
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                BalanceCard("مستحق لي",data.receivable(),"عند ${data.debts.filter{!it.iOwe&&data.left(it)>0}.map{it.personId}.distinct().size} أشخاص",Teal,Mint,Modifier.weight(1f))
                BalanceCard("مستحق عليّ",data.payable(),"لـ ${data.debts.filter{it.iOwe&&data.left(it)>0}.map{it.personId}.distinct().size} أشخاص",Orange,Peach,Modifier.weight(1f))
            }
        }
        Section("إجراءات سريعة")
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            QuickAction("＋","إضافة شخص",onAddPerson,Modifier.weight(1f))
            QuickAction("↕","تسجيل دين",onAddDebt,Modifier.weight(1f))
            QuickAction("♙","الأشخاص",onPeople,Modifier.weight(1f))
        }
        Section("الأشخاص",if(data.people.isNotEmpty())"عرض الكل" else null,onPeople)
        if(data.people.isEmpty()) EmptyState("👥","لسه ما أضفت أي شخص","ابدأ بإضافة أول شخص عندك",onAddPerson)
        else data.people.sortedByDescending{data.net(it.id)}.take(4).forEach{PersonRow(it,data,onClick={onPerson(it.id)})}
        Section("آخر النشاطات")
        if(data.logs.isEmpty()) EmptyState("🧾","ما في عمليات لحدي هسع","عملياتك الجديدة حتظهر هنا")
        else data.logs.take(5).forEach{LogRow(it,data)}
        Spacer(Modifier.height(8.dp))
    }
}
@Composable
private fun QuickAction(icon:String,label:String,onClick:()->Unit,modifier:Modifier=Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick=onClick).padding(vertical=14.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Text(icon,fontSize=23.sp,color=Teal);Text(label,fontSize=11.sp,fontWeight=FontWeight.SemiBold)
    }
}
@Composable
private fun EmptyState(icon:String,title:String,subtitle:String,onClick:(()->Unit)?=null) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Text(icon,fontSize=34.sp);Text(title,fontWeight=FontWeight.Bold);Text(subtitle,color=Muted,fontSize=12.sp)
        if(onClick!=null) TextButton(onClick=onClick){Text("ابدأ الآن",color=Teal)}
    }
}
@Composable
private fun Avatar(name:String) {
    val colors=listOf(Color(0xFF0F766E),Color(0xFFB45309),Color(0xFF1D4ED8),Color(0xFF9D174D),Color(0xFF6D28D9))
    val c=colors[(name.hashCode() and Int.MAX_VALUE)%colors.size]
    Box(Modifier.size(46.dp).clip(CircleShape).background(c.copy(alpha=.13f)),contentAlignment=Alignment.Center){Text(name.take(1),color=c,fontSize=19.sp,fontWeight=FontWeight.Bold)}
}
@Composable
private fun PersonRow(p:Person,data:AppData,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick=onClick).padding(13.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(11.dp)) {
        Avatar(p.name)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {Text(p.name,fontWeight=FontWeight.Bold,fontSize=14.sp);Text(if(p.phone.isBlank())"لا يوجد رقم هاتف" else p.phone,fontSize=11.sp,color=Muted)}
        Column(horizontalAlignment=Alignment.End) {
            val n=data.net(p.id)
            Text(money(kotlin.math.abs(n),data.settings.currency),fontWeight=FontWeight.Bold,fontSize=13.sp,color=if(n>=0)Teal else Orange)
            Text(if(n>0)"لي عنده" else if(n<0)"عليّ ليه" else "متصفّي",fontSize=10.sp,color=Muted)
        }
    }
}
@Composable
private fun PeopleScreen(data:AppData,search:String,onSearch:(String)->Unit,onOpen:(String)->Unit) {
    PageColumn {
        Text("كل الأشخاص",fontSize=22.sp,fontWeight=FontWeight.Bold)
        OutlinedTextField(search,onSearch,Modifier.fillMaxWidth(),placeholder={Text("ابحث بالاسم أو الرقم")},singleLine=true,shape=RoundedCornerShape(14.dp))
        Text("${data.people.size} شخص",fontSize=12.sp,color=Muted)
        val list=data.people.filter{it.name.contains(search,true)||it.phone.contains(search)}
        if(list.isEmpty()) EmptyState("👥",if(search.isBlank())"قائمة الأشخاص فاضية" else "ما لقينا نتيجة","أضف شخص جديد أو غيّر كلمة البحث")
        else list.forEach{PersonRow(it,data,{onOpen(it.id)})}
    }
}
@Composable
private fun PersonDetails(data:AppData,id:String,onDebt:()->Unit,onItem:()->Unit,onDebtOpen:(String)->Unit,onEdit:()->Unit,onDelete:()->Unit,onReturnItem:(ItemRecord)->Unit,onDeleteItem:(String)->Unit) {
    val p=data.people.firstOrNull{it.id==id}?:return
    val debts=data.debts.filter{it.personId==id}
    val goods=data.items.filter{it.personId==id}
    PageColumn {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {Avatar(p.name);Column {Text(p.name,fontSize=21.sp,fontWeight=FontWeight.Bold);Text(p.phone.ifBlank{"لا يوجد رقم هاتف"},color=Muted,fontSize=12.sp)}}
        Panel {
            Text("صافي الحساب",color=Muted,fontSize=12.sp)
            val net=data.net(id)
            Text(money(kotlin.math.abs(net),data.settings.currency),fontSize=27.sp,fontWeight=FontWeight.Bold,color=if(net>=0)Teal else Orange)
            Text(if(net>0)"المبلغ ده مستحق ليك عند ${p.name}" else if(net<0)"المبلغ ده مستحق عليك لـ ${p.name}" else "الحساب متصفّي حالياً",fontSize=12.sp,color=Muted)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {Button(onClick=onDebt,modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Teal)){Text("＋ دين جديد")};OutlinedButton(onClick=onItem,modifier=Modifier.weight(1f)){Text("＋ غرض")}}
        Section("الديون والتسديدات")
        if(debts.isEmpty()) EmptyState("💰","ما في ديون مسجلة","سجّل أول دين بينك وبين ${p.name}")
        debts.forEach{d->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(MaterialTheme.colorScheme.surface).clickable{onDebtOpen(d.id)}.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically){Text(d.title.ifBlank{"دين بدون وصف"},Modifier.weight(1f),fontWeight=FontWeight.Bold);Text(if(d.iOwe)"عليّ" else "لي",fontSize=11.sp,color=if(d.iOwe)Orange else Teal)}
                Text(money(data.left(d),data.settings.currency),fontSize=18.sp,fontWeight=FontWeight.Bold,color=if(d.iOwe)Orange else Teal)
                Text("الأصل ${money(d.amount,data.settings.currency)} • ${date(d.at)}",fontSize=11.sp,color=Muted)
            }
        }
        Section("الأغراض")
        if(goods.isEmpty()) EmptyState("📦","ما في أغراض مسجلة","الأغراض المعارة والمستعارة حتظهر هنا")
        goods.forEach{ItemCard(it,data,onReturn=onReturnItem,onDelete=onDeleteItem)}
        Row {OutlinedButton(onClick=onEdit,modifier=Modifier.weight(1f)){Text("تعديل البيانات")};TextButton(onClick=onDelete){Text("حذف الشخص",color=MaterialTheme.colorScheme.error)}}
    }
}
@Composable
private fun DebtDetails(data:AppData,id:String,onBack:()->Unit,onPay:()->Unit,onDelete:()->Unit,onDeletePayment:(String)->Unit) {
    val d=data.debts.firstOrNull{it.id==id}?:return
    val p=data.people.firstOrNull{it.id==d.personId}
    val pays=data.payments.filter{it.debtId==id}.sortedByDescending{it.at}
    var deletingPayment by remember{mutableStateOf<String?>(null)}
    PageColumn {
        Text(d.title.ifBlank{"تفاصيل الدين"},fontSize=22.sp,fontWeight=FontWeight.Bold)
        Text(p?.name?:"شخص غير معروف",fontSize=13.sp,color=Muted)
        Panel {
            Text("المتبقي",fontSize=12.sp,color=Muted)
            Text(money(data.left(d),data.settings.currency),fontSize=28.sp,fontWeight=FontWeight.Bold,color=if(d.iOwe)Orange else Teal)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("المبلغ الأصلي",color=Muted,fontSize=12.sp);Text(money(d.amount,data.settings.currency),fontWeight=FontWeight.SemiBold)}
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("المسدّد",color=Muted,fontSize=12.sp);Text(money(data.paid(d),data.settings.currency),fontWeight=FontWeight.SemiBold,color=Teal)}
            LinearProgressIndicator(progress={if(d.amount==0L)1f else data.paid(d).toFloat()/d.amount},modifier=Modifier.fillMaxWidth(),color=Teal,trackColor=Line)
        }
        if(data.left(d)>0) Button(onClick=onPay,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Teal)){Text("＋ تسجيل تسديد")}
        Section("سجل التسديد")
        if(pays.isEmpty()) EmptyState("🧾","ما في تسديدات","أي مبلغ تسدده حتلقاه هنا")
        pays.forEach{pay->Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp)).padding(13.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(date(pay.at),fontSize=12.sp,color=Muted);Text(pay.note.ifBlank{"تسديد"},fontSize=13.sp)};Text(money(pay.amount,data.settings.currency),fontWeight=FontWeight.Bold,color=Teal);TextButton(onClick={deletingPayment=pay.id}){Text("حذف",fontSize=11.sp,color=Orange)}}}
        TextButton(onClick=onDelete){Text("حذف الدين",color=MaterialTheme.colorScheme.error)}
    }
    if(deletingPayment!=null) ConfirmDialog("حذف التسديد","سيتم إلغاء هذا التسديد وإعادة المبلغ إلى المتبقي.",onDismiss={deletingPayment=null},onConfirm={onDeletePayment(deletingPayment!!);deletingPayment=null})
}
@Composable
private fun ItemsScreen(data:AppData,onAdd:()->Unit,onReturn:(String)->Unit,onDelete:(String)->Unit) {
    var filter by remember{mutableIntStateOf(0)}
    PageColumn {
        Text("الأغراض",fontSize=22.sp,fontWeight=FontWeight.Bold)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(4.dp)) {
            listOf("الكل","مستعيرها","معيرها","المُرجعة").forEachIndexed{i,s->Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if(filter==i)Mint else Color.Transparent).clickable{filter=i}.padding(vertical=10.dp),contentAlignment=Alignment.Center){Text(s,fontSize=11.sp,color=if(filter==i)Teal else Muted,fontWeight=FontWeight.SemiBold)}}
        }
        val list=data.items.filter{when(filter){1->it.iBorrowed&&it.returnedAt==null;2->!it.iBorrowed&&it.returnedAt==null;3->it.returnedAt!=null;else->true}}
        if(list.isEmpty()) EmptyState("📦","ما في أغراض هنا","سجّل غرض مستعار أو معار")
        list.forEach{ItemCard(it,data,onReturn,onDelete)}
        TextButton(onClick=onAdd){Text("＋ تسجيل غرض",color=Teal)}
    }
}
@Composable
private fun ItemCard(item:ItemRecord,data:AppData,onReturn:(ItemRecord)->Unit,onDelete:(String)->Unit={}) {
    val p=data.people.firstOrNull{it.id==item.personId}
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(13.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("📦",fontSize=23.sp)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){Text(item.name,fontWeight=FontWeight.Bold,fontSize=13.sp);Text((if(item.iBorrowed)"من " else "إلى ")+(p?.name?:"—"),fontSize=11.sp,color=Muted);if(item.returnedAt!=null)Text("تم الإرجاع",fontSize=10.sp,color=Teal)}
        if(item.returnedAt==null) TextButton(onClick={onReturn(item)}){Text("إرجاع",color=Teal)}
        else TextButton(onClick={onDelete(item.id)}){Text("حذف",color=Orange)}
    }
}
@Composable
private fun LogScreen(data:AppData) {
    PageColumn {
        Text("سجل العمليات",fontSize=22.sp,fontWeight=FontWeight.Bold)
        if(data.logs.isEmpty()) EmptyState("🕘","السجل فاضي","كل عملياتك حتظهر هنا تلقائياً")
        else data.logs.forEach{LogRow(it,data)}
    }
}
@Composable
private fun LogRow(entry:LogEntry,data:AppData) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.surface).padding(13.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Mint),contentAlignment=Alignment.Center){Text("↗",color=Teal,fontSize=18.sp)}
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){Text(entry.text,fontSize=12.sp,fontWeight=FontWeight.Medium);Text(date(entry.at),fontSize=10.sp,color=Muted)}
    }
}
@Composable
private fun SettingsScreen(data:AppData,onTheme:(Int)->Unit,onCurrency:(String)->Unit,onLock:(Boolean)->Unit,onExport:()->Unit,onImport:()->Unit,onWipe:()->Unit) {
    PageColumn {
        Text("الإعدادات",fontSize=22.sp,fontWeight=FontWeight.Bold)
        Panel {
            Text("المظهر",fontWeight=FontWeight.Bold)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("تلقائي" to 0,"فاتح" to 1,"داكن" to 2).forEach{(label,value)->FilterChip(selected=data.settings.theme==value,onClick={onTheme(value)},label={Text(label)})}}
        }
        Panel {
            Text("العملة",fontWeight=FontWeight.Bold)
            OutlinedTextField(data.settings.currency,onValueChange=onCurrency,modifier=Modifier.fillMaxWidth(),singleLine=true,label={Text("رمز العملة")})
        }
        Panel {
            Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("قفل التطبيق",fontWeight=FontWeight.Bold);Text("استخدم بصمة أو قفل الجهاز",fontSize=11.sp,color=Muted)};Switch(checked=data.settings.lock,onCheckedChange=onLock)}
        }
        Panel {
            Text("النسخ الاحتياطي",fontWeight=FontWeight.Bold)
            Text("احفظ نسخة من بياناتك أو استعد نسخة سابقة. النسخة المصدّرة ملف JSON غير مشفّر؛ احتفظ به في مكان آمن.",fontSize=12.sp,color=Muted)
            Button(onClick=onExport,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Teal)){Text("تصدير نسخة احتياطية")}
            OutlinedButton(onClick=onImport,modifier=Modifier.fillMaxWidth()){Text("استعادة نسخة احتياطية")}
        }
        Panel {
            Text("منطقة الخطر",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.error)
            Text("مسح جميع البيانات من هذا الجهاز.",fontSize=12.sp,color=Muted)
            OutlinedButton(onClick=onWipe,modifier=Modifier.fillMaxWidth()){Text("مسح كل البيانات",color=MaterialTheme.colorScheme.error)}
        }
        Text("حِسابي • إصدار 1.0.0",Modifier.fillMaxWidth(),fontSize=11.sp,color=Muted)
    }
}
@Composable
private fun LockScreen(onUnlock:()->Unit) {
    Column(Modifier.fillMaxSize().background(Canvas).padding(30.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Box(Modifier.size(82.dp).clip(RoundedCornerShape(26.dp)).background(Teal),contentAlignment=Alignment.Center){Text("ح",fontSize=42.sp,color=Color.White,fontWeight=FontWeight.Bold)}
        Spacer(Modifier.height(20.dp));Text("حِسابي",fontSize=28.sp,fontWeight=FontWeight.Bold,color=Ink);Text("بياناتك محفوظة بأمان",fontSize=13.sp,color=Muted)
        Spacer(Modifier.height(25.dp));Button(onClick=onUnlock,colors=ButtonDefaults.buttonColors(containerColor=Teal)){Text("فتح التطبيق")}
    }
}

@Composable
private fun TextInput(value:String,onChange:(String)->Unit,label:String,keyboard:KeyboardType=KeyboardType.Text) {
    OutlinedTextField(value,onChange,modifier=Modifier.fillMaxWidth(),label={Text(label)},singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=keyboard),shape=RoundedCornerShape(13.dp))
}
@Composable
private fun PersonDialog(existing:Person?,onDismiss:()->Unit,onSave:(String,String,String)->Unit) {
    var name by remember(existing?.id){mutableStateOf(existing?.name?:"")}
    var phone by remember(existing?.id){mutableStateOf(existing?.phone?:"")}
    var note by remember(existing?.id){mutableStateOf(existing?.note?:"")}
    AlertDialog(onDismissRequest=onDismiss,title={Text(if(existing==null)"إضافة شخص" else "تعديل بيانات الشخص")},text={
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)){TextInput(name,{name=it},"الاسم");TextInput(phone,{phone=it},"رقم الهاتف",KeyboardType.Phone);TextInput(note,{note=it},"ملاحظات")}
    },confirmButton={TextButton(onClick={if(name.isNotBlank())onSave(name.trim(),phone.trim(),note.trim())}){Text("حفظ",color=Teal)}},dismissButton={TextButton(onClick=onDismiss){Text("إلغاء")}})
}
@Composable
private fun DebtDialog(data:AppData,initialPerson:String?,onDismiss:()->Unit,onSave:(String,Boolean,String,Long,String)->Unit) {
    var pid by remember{mutableStateOf(initialPerson?:data.people.firstOrNull()?.id?:"")}
    var owe by remember{mutableStateOf(false)}
    var title by remember{mutableStateOf("")}
    var amount by remember{mutableStateOf("")}
    var note by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text("تسجيل دين")},text={
        Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            if(data.people.isEmpty()) Text("أضف شخص أولاً قبل تسجيل الدين",color=Orange)
            else {Text("الشخص",fontSize=12.sp,color=Muted);data.people.forEach{p->FilterChip(selected=pid==p.id,onClick={pid=p.id},label={Text(p.name)})}}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(selected=!owe,onClick={owe=false},label={Text("لي عنده")});FilterChip(selected=owe,onClick={owe=true},label={Text("عليّ ليه")})}
            TextInput(title,{title=it},"وصف الدين")
            TextInput(amount,{amount=it},"المبلغ",KeyboardType.Decimal)
            TextInput(note,{note=it},"ملاحظات")
        }
    },confirmButton={TextButton(onClick={val a=parseMoney(amount);if(pid.isNotBlank()&&a!=null)onSave(pid,owe,title.ifBlank{"دين"},a,note)}){Text("حفظ",color=Teal)}},dismissButton={TextButton(onClick=onDismiss){Text("إلغاء")}})
}
@Composable
private fun PaymentDialog(debt:Debt?,data:AppData,onDismiss:()->Unit,onSave:(Long,String)->Unit) {
    var amount by remember{mutableStateOf(debt?.let{fmt(data.left(it))}?:"")}
    var note by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text("تسجيل تسديد")},text={
        Column(verticalArrangement=Arrangement.spacedBy(9.dp)){Text("المتبقي: ${debt?.let{money(data.left(it),data.settings.currency) }?:"—"}",fontWeight=FontWeight.Bold,color=Teal);TextInput(amount,{amount=it},"مبلغ التسديد",KeyboardType.Decimal);TextInput(note,{note=it},"ملاحظة")}
    },confirmButton={TextButton(onClick={val a=parseMoney(amount);if(a!=null&&debt!=null)onSave(a.coerceAtMost(data.left(debt)),note)}){Text("تأكيد",color=Teal)}},dismissButton={TextButton(onClick=onDismiss){Text("إلغاء")}})
}
@Composable
private fun ItemDialog(data:AppData,initialPerson:String?,onDismiss:()->Unit,onSave:(String,Boolean,String,String)->Unit) {
    var pid by remember{mutableStateOf(initialPerson?:data.people.firstOrNull()?.id?:"")}
    var borrowed by remember{mutableStateOf(true)}
    var name by remember{mutableStateOf("")}
    var note by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=onDismiss,title={Text("تسجيل غرض")},text={
        Column(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
            if(data.people.isEmpty()) Text("أضف شخص أولاً",color=Orange) else data.people.forEach{p->FilterChip(selected=pid==p.id,onClick={pid=p.id},label={Text(p.name)})}
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(selected=borrowed,onClick={borrowed=true},label={Text("استعرت منه")});FilterChip(selected=!borrowed,onClick={borrowed=false},label={Text("أعرته")})}
            TextInput(name,{name=it},"اسم الغرض");TextInput(note,{note=it},"ملاحظات")
        }
    },confirmButton={TextButton(onClick={if(pid.isNotBlank()&&name.isNotBlank())onSave(pid,borrowed,name,note)}){Text("حفظ",color=Teal)}},dismissButton={TextButton(onClick=onDismiss){Text("إلغاء")}})
}
@Composable
private fun ConfirmDialog(title:String,text:String,onDismiss:()->Unit,onConfirm:()->Unit) {
    AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={Text(text)},confirmButton={TextButton(onClick=onConfirm){Text("تأكيد",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton(onClick=onDismiss){Text("إلغاء")}})
}
