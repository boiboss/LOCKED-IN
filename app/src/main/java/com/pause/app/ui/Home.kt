package com.pause.app.ui

import android.app.AppOpsManager
import android.app.Application
import android.content.*
import android.content.pm.LauncherApps
import android.os.*
import android.provider.Settings
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pause.app.data.*
import com.pause.app.service.PauseService
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.*

fun Context.accessibilityOn(): Boolean {
    val me = ComponentName(this, PauseService::class.java)
    return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
}
fun Context.usageAccessOn() = getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED

data class InstalledApp(val pkg: String, val label: String)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = (app as PauseApp).dao
    private val today = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val apps = app.getSystemService(LauncherApps::class.java)
        .getActivityList(null, Process.myUserHandle())
        .map { InstalledApp(it.applicationInfo.packageName, it.label.toString()) }
        .filter { it.pkg != app.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    val monitored = dao.monitored().map { list -> list.map { it.pkg }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val stats = dao.stats(today).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Stats(0, 0))
    val feeling = dao.topFeeling(today).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun toggle(pkg: String, on: Boolean) = viewModelScope.launch {
        if (on) dao.save(MonitoredApp(pkg)) else dao.remove(MonitoredApp(pkg))
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PauseTheme { Home() } }
    }
}

@Composable fun Home(vm: HomeViewModel = viewModel()) {
    val context = LocalContext.current
    var access by remember { mutableStateOf(context.accessibilityOn()) }
    var usage by remember { mutableStateOf(context.usageAccessOn()) }
    LifecycleResumeEffect(Unit) { // re-check after returning from Settings
        access = context.accessibilityOn(); usage = context.usageAccessOn()
        onPauseOrDispose { }
    }
    val monitored by vm.monitored.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val feeling by vm.feeling.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    fun open(action: String) = context.startActivity(Intent(action))

    LazyColumn(Modifier.safeDrawingPadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Pause", style = MaterialTheme.typography.headlineLarge) }
        if (!access) item {
            Text("Required: Pause uses Accessibility only to see which app is in front, so it can show your check-in. Nothing on screen is read or uploaded.")
            Button({ open(Settings.ACTION_ACCESSIBILITY_SETTINGS) }) { Text("Agree and enable") }
        }
        if (!usage) item {
            TextButton({ open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }) { Text("Allow Usage Access (optional)") }
        }
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            Text("Today: resisted ${stats.resisted} · opened ${stats.opened}")
            Text("Top trigger emotion: ${feeling ?: "none yet"}")
        } } }
        item { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search apps") }) }
        items(vm.apps.filter { it.label.contains(query, true) }, key = { it.pkg }) { app ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.label, Modifier.weight(1f))
                Switch(app.pkg in monitored, { vm.toggle(app.pkg, it) })
            }
        }
    }
}
