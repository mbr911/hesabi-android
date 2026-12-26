package sd.hesabi

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncoming(intent)
        setContent {
            val d by vm.data.collectAsStateWithLifecycle()
            val s = d.settings
            HesabiTheme(s.theme, s.dynamic) {
                LaunchedEffect(s.lock) {
                    if (s.lock) window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                when {
                    !vm.ready -> Splash()
                    s.lock && vm.locked -> LockScreen { authenticate() }
                    else -> HesabiApp(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    // يستقبل حساب الحاسبة المرسل مباشرة ويفتح شاشة الاستيراد
    private fun handleIncoming(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val t = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
        if (t.contains("hasiba-calc")) vm.receiveCalc(t)
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        // يُقفل التطبيق إذا غاب عن الشاشة أكثر من 30 ثانية
        if (stoppedAt > 0 && vm.data.value.settings.lock && SystemClock.elapsedRealtime() - stoppedAt > 30_000) vm.locked = true
    }

    private fun authenticate() {
        val auth = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(auth) != BiometricManager.BIOMETRIC_SUCCESS) {
            // الجهاز بلا بصمة ولا قفل شاشة: لا يمكن فرض القفل، فيُفتح التطبيق
            vm.locked = false
            return
        }
        val prompt = BiometricPrompt(
            this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vm.locked = false
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("حِسابي")
                .setSubtitle("أثبت هويتك لفتح التطبيق")
                .setAllowedAuthenticators(auth)
                .build()
        )
    }
}

@Composable
fun HesabiApp(vm: AppViewModel) {
    val d by vm.data.collectAsStateWithLifecycle()
    BackHandler(enabled = vm.stack.isNotEmpty()) { vm.back() }
    val top = vm.stack.lastOrNull()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val inner = if (top != null) Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding() else Modifier.fillMaxSize().statusBarsPadding()
        Box(inner) {
            when (top) {
                null -> when (vm.tab) {
                    NavTab.HOME -> HomeScreen(vm, d)
                    NavTab.PEOPLE -> PeopleScreen(vm, d)
                    NavTab.ITEMS -> ItemsScreen(vm, d)
                    NavTab.LOG -> HistoryScreen(d)
                }
                is Route.PersonR -> PersonScreen(vm, d, top.id)
                is Route.DebtR -> DebtScreen(vm, d, top.id)
                is Route.ItemR -> ItemScreen(vm, d, top.id)
                Route.SettingsR -> SettingsScreen(vm, d)
                Route.CalcImportR -> CalcImportScreen(vm, d)
            }
        }
        if (top == null) {
            PillNav(vm.tab, { vm.tab = it }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp))
        }
    }
}

@Composable
private fun Splash() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Text("حِسابي", color = MaterialTheme.colorScheme.onPrimary, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun LockScreen(onAuth: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    LaunchedEffect(Unit) {
        delay(350)
        onAuth()
    }
    Box(Modifier.fillMaxSize().background(cs.primary), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🔒", fontSize = 56.sp)
            Text("حِسابي", color = cs.onPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold)
            Text("حقوقك والتزاماتك في مكان واحد", color = cs.onPrimary.copy(alpha = 0.85f), fontSize = 14.sp)
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onAuth,
                colors = ButtonDefaults.buttonColors(containerColor = cs.onPrimary, contentColor = cs.primary)
            ) { Text("فتح التطبيق", fontWeight = FontWeight.Bold) }
        }
    }
}
