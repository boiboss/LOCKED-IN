package com.pause.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pause.app.data.*
import com.pause.app.service.PauseService
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable fun PauseTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
) { Surface(Modifier.fillMaxSize()) { content() } }

private data class Request(val pkg: String, val expired: Boolean)

class GateActivity : ComponentActivity() {
    private var request by mutableStateOf(Request("", false))
    private val app get() = application as PauseApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        read(intent)
        setContent { PauseTheme { key(request) { Gate(request) } } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }
    private fun read(i: Intent) {
        request = Request(i.getStringExtra("pkg").orEmpty(), i.getBooleanExtra("expired", false))
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable private fun Gate(r: Request) {
        val name = remember { runCatching {
            getSystemService(android.content.pm.LauncherApps::class.java)
                .getApplicationInfo(r.pkg, 0, android.os.Process.myUserHandle()).loadLabel(packageManager).toString()
        }.getOrDefault("this app") }
        val custom by remember { app.dao.questions() }.collectAsState(emptyList())
        var extending by remember { mutableStateOf(false) }
        var step by remember { mutableIntStateOf(0) }
        var why by remember { mutableStateOf("") }
        var feeling by remember { mutableStateOf("") }
        var minutes by remember { mutableIntStateOf(if (r.expired) 2 else 0) }
        val last = if (r.expired) 0 else 2
        val ready = why.isNotBlank() && (r.expired || (feeling.isNotEmpty() && minutes > 0))

        fun entry(proceeded: Boolean) =
            ReflectionLog(appName = name, timestamp = System.currentTimeMillis(), intent = why,
                feeling = feeling, minutes = minutes, proceeded = proceeded)
        fun leave() {
            val log = entry(false)
            app.scope.launch { app.dao.log(log) }
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finishAndRemoveTask()
        }
        fun proceed() {
            val log = entry(true)
            val until = System.currentTimeMillis() + minutes * 60_000L
            app.scope.launch {
                app.dao.allow(r.pkg, until) // write BEFORE returning, or we loop
                app.dao.log(log)
                PauseService.instance?.schedule(r.pkg, until)
                packageManager.getLaunchIntentForPackage(r.pkg)?.let { startActivity(it) }
                finishAndRemoveTask()
            }
        }
        BackHandler { leave() }

        @Composable fun chips(options: List<String>, selected: String, pick: (String) -> Unit) =
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { FilterChip(it == selected, { pick(it) }, { Text(it) }) }
            }

        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (r.expired) Text("Time's up on $name", style = MaterialTheme.typography.headlineMedium)
            if (r.expired && !extending) {
                Button({ leave() }, Modifier.fillMaxWidth()) { Text("Close App & Return Home") }
                OutlinedButton({ extending = true }, Modifier.fillMaxWidth()) { Text("Request 2 More Minutes") }
            } else {
                LinearProgressIndicator(progress = { (step + 1f) / (last + 1) }, Modifier.fillMaxWidth())
                AnimatedContent(step, label = "step") { s ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val title = custom.find { it.number == s + 1 }?.text ?: listOf(
                            "Why are you opening $name right now?",
                            "How are you feeling at this moment?",
                            "How many minutes do you actually need?")[s]
                        Text(title, style = MaterialTheme.typography.headlineSmall)
                        when (s) {
                            0 -> {
                                chips(listOf("Boredom", "Work/Study", "Specific Message", "Habit/FOMO"), why) { why = it }
                                OutlinedTextField(why, { why = it }, Modifier.fillMaxWidth(), label = { Text("Or in your words") })
                            }
                            1 -> chips(listOf("😣 Stressed", "😴 Tired", "😟 Anxious", "🎯 Focused", "😐 Neutral"), feeling) { feeling = it }
                            else -> {
                                chips(listOf("2", "5", "10", "15"), "$minutes") { minutes = it.toInt() }
                                Slider(minutes.toFloat(), { minutes = it.roundToInt() }, valueRange = 1f..60f)
                                Text(if (minutes > 0) "$minutes min" else "Pick a time")
                            }
                        }
                    }
                }
                if (step < last) Button({ step++ },
                    enabled = if (step == 0) why.isNotBlank() else feeling.isNotEmpty()) { Text("Next") }
                if (step > 0) TextButton({ step-- }) { Text("Previous") }
                Button({ leave() }, Modifier.fillMaxWidth()) { Text("Go Back") }
                var sent by remember { mutableStateOf(false) }
                OutlinedButton({ sent = true; proceed() }, Modifier.fillMaxWidth(), enabled = ready && !sent) {
                    Text(if (minutes > 0) "Proceed for $minutes min" else "Proceed")
                }
            }
        }
    }
}
