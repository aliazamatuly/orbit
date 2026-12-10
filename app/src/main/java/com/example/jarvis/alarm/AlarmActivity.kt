package com.example.jarvis.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ali.MainActivity
import com.example.jarvis.ai.JarvisBrain
import com.example.jarvis.ui.scanOptions
import com.journeyapps.barcodescanner.ScanContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.TextButton
import com.example.jarvis.core.AppSettings
import com.example.jarvis.core.TimeText
import com.example.jarvis.summary.MorningSummary
import com.example.jarvis.summary.Speaker
import com.example.jarvis.summary.SummaryBuilder
import com.example.jarvis.ui.JarvisTheme
import com.example.jarvis.ui.MathProblem
import com.example.jarvis.ui.SummaryContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalTime

/** Экран будильника поверх экрана блокировки. Кнопки «Назад» и «Стоп» нет, пока не решишь примеры. */
class AlarmActivity : ComponentActivity() {

    private var speaker: Speaker? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val phase = AlarmSession(this@AlarmActivity).phase
                if (phase != AlarmSession.RINGING && phase != AlarmSession.CHECKING) finish()
            }
        })

        val sp = Speaker(this, respectQuiet = false)
        speaker = sp
        setContent {
            JarvisTheme {
                AlarmScreen(
                    settings = AppSettings(this),
                    readPhase = { AlarmSession(this).phase },
                    onSolved = { AlarmService.send(this, AlarmService.ACTION_SOLVED) },
                    onCheckOk = { AlarmService.send(this, AlarmService.ACTION_CHECK_OK) },
                    onSpeak = { sp.speak(it) },
                    onOpenApp = {
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onDestroy() {
        speaker?.shutdown()
        super.onDestroy()
    }
}

private enum class Stage { RING, SOLVED, CHECK, CHECKED, WAITING, SUMMARY }

@Composable
private fun AlarmScreen(
    settings: AppSettings,
    readPhase: () -> String,
    onSolved: () -> Unit,
    onCheckOk: () -> Unit,
    onSpeak: (String) -> Unit,
    onOpenApp: () -> Unit,
    onClose: () -> Unit
) {
    var phase by remember { mutableStateOf(readPhase()) }
    var localStage by remember { mutableStateOf<Stage?>(null) }
    var now by remember { mutableStateOf(LocalTime.now()) }
    var barcodeFallback by remember { mutableStateOf(false) }

    // Сервис меняет фазу сам (например, проверка не пройдена: снова звонок), поэтому опрашиваем раз в секунду
    LaunchedEffect(Unit) {
        while (true) {
            phase = readPhase()
            now = LocalTime.now()
            delay(1000)
        }
    }

    val stage = when (phase) {
        AlarmSession.RINGING -> if (localStage == Stage.SOLVED) Stage.SOLVED else Stage.RING
        AlarmSession.CHECKING -> if (localStage == Stage.CHECKED) Stage.CHECKED else Stage.CHECK
        AlarmSession.WAIT_CHECK -> if (localStage == Stage.SOLVED || localStage == Stage.CHECKED) (localStage ?: Stage.WAITING) else Stage.WAITING
        AlarmSession.WAIT_RETRY -> Stage.WAITING
        else -> Stage.SUMMARY
    }
    // Когда звонок начался заново, сбрасываем локальное состояние
    LaunchedEffect(phase) {
        if (phase == AlarmSession.RINGING && localStage == Stage.CHECKED) localStage = null
        if (phase == AlarmSession.CHECKING && localStage == Stage.SOLVED) localStage = null
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            TimeText.hm(now.hour * 60 + now.minute),
            fontSize = 72.sp, fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.primary
        )
        when (stage) {
            Stage.RING -> {
                val done = {
                    localStage = Stage.SOLVED
                    onSolved()
                }
                if (settings.alarmMethod == "barcode" && settings.wakeBarcode.isNotBlank() && !barcodeFallback) {
                    BarcodeChallenge(settings.wakeBarcode, onDone = done, onFallback = { barcodeFallback = true })
                } else {
                    RingChallenge(if (barcodeFallback) settings.mathCount * 3 else settings.mathCount, done)
                }
            }

            Stage.SOLVED -> Message(
                title = "Доброе утро",
                text = if (settings.requiredChecks > 0)
                    "Через ${settings.checkIntervalMinutes} минут я проверю, что ты не уснул снова. " +
                        "Встань, включи свет, умойся."
                else "Хорошего дня!",
                button = "Я встал",
                onClick = onClose
            )

            Stage.CHECK -> {
                Text("Ты не спишь?", style = MaterialTheme.typography.headlineMedium)
                Text("Нажми кнопку, иначе будильник зазвонит снова.", textAlign = TextAlign.Center)
                Button(
                    onClick = {
                        localStage = Stage.CHECKED
                        onCheckOk()
                    },
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) { Text("Я не сплю", fontSize = 26.sp) }
            }

            Stage.CHECKED -> Message(
                title = "Отлично",
                text = "Ещё одна проверка через ${settings.checkIntervalMinutes} минут. Не ложись обратно.",
                button = "Ок",
                onClick = onClose
            )

            Stage.WAITING -> Message(
                title = "Будильник ещё не закончен",
                text = "Я позвоню снова через несколько минут.",
                button = "Закрыть",
                onClick = onClose
            )

            Stage.SUMMARY -> SummaryStage(
                autoSpeak = localStage == Stage.CHECKED || localStage == Stage.SOLVED,
                onSpeak = onSpeak,
                onOpenApp = onOpenApp,
                onClose = onClose
            )
        }
    }
}

@Composable
private fun RingChallenge(count: Int, onDone: () -> Unit) {
    var solved by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf(MathProblem.random()) }
    var answer by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(solved) { runCatching { focus.requestFocus() } }

    fun submit() {
        if (answer.trim().toIntOrNull() == problem.answer) {
            solved += 1
            error = null
            if (solved >= count) onDone()
        } else {
            error = "Неверно. Вот другой пример."
        }
        problem = MathProblem.random()
        answer = ""
    }

    Text("Подъём!", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text("Реши примеры, чтобы выключить будильник. Пример ${solved + 1} из $count.", textAlign = TextAlign.Center)
    Text("${problem.text} = ?", fontSize = 40.sp, fontWeight = FontWeight.SemiBold)
    OutlinedTextField(
        value = answer,
        onValueChange = { v -> answer = v.filter { it.isDigit() }.take(4) },
        singleLine = true,
        label = { Text("Ответ") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(onClick = { submit() }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Проверить") }
}

@Composable
private fun BarcodeChallenge(expected: String, onDone: () -> Unit, onFallback: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val code = r.contents
        when {
            code.isNullOrBlank() -> error = null
            code.trim() == expected.trim() -> onDone()
            else -> error = "Это не тот код. Нужен предмет из ванной."
        }
    }
    Text("Подъём!", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text("Дойди до ванной и отсканируй штрихкод. Тогда будильник замолчит.", textAlign = TextAlign.Center)
    Button(
        onClick = { scan.launch(scanOptions("Отсканируй код из ванной")) },
        modifier = Modifier.fillMaxWidth().height(72.dp)
    ) { Text("Сканировать штрихкод", fontSize = 20.sp) }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    TextButton(onClick = onFallback) { Text("Не могу найти код (будет много примеров)") }
}

@Composable
private fun Message(title: String, text: String, button: String, onClick: () -> Unit) {
    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    Text(text, textAlign = TextAlign.Center)
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(button) }
}

@Composable
private fun SummaryStage(autoSpeak: Boolean, onSpeak: (String) -> Unit, onOpenApp: () -> Unit, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var summary by remember { mutableStateOf<MorningSummary?>(null) }
    LaunchedEffect(Unit) {
        val s = withContext(Dispatchers.IO) { SummaryBuilder.build(context) }
        summary = s
        if (autoSpeak) onSpeak(JarvisBrain.morningLine(context) + s.speech())
    }
    val s = summary
    if (s == null) {
        Text("Собираю сводку…")
        return
    }
    Text(s.greeting, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    SummaryContent(s)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onSpeak(JarvisBrain.morningLine(context) + s.speech()) }) { Text("Прочитать вслух") }
        Button(onClick = onOpenApp) { Text("Открыть Jarvis") }
    }
    OutlinedButton(onClick = onClose) { Text("Закрыть") }
}
