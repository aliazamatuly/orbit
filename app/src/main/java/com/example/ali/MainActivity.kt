package com.example.ali

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ali.budget.BudgetViewModel
import com.example.ali.ui.AliRoot
import com.example.calories.ui.MainViewModel
import com.example.jarvis.ui.JarvisViewModel
import com.example.study.ui.StudyViewModel

class MainActivity : ComponentActivity() {

    private val studyVm: StudyViewModel by viewModels {
        StudyViewModel.Factory((application as AliApp).container.studyRepository)
    }
    private val foodVm: MainViewModel by viewModels()
    private val jarvisVm: JarvisViewModel by viewModels()
    private val budgetVm: BudgetViewModel by viewModels()

    /** Какой раздел открыть: jarvis, study, food, budget. */
    private var sectionRequest by mutableStateOf<String?>(null)
    /** Внутренняя вкладка Jarvis: today, routine, jarvis, gym, notes, settings. */
    private var jarvisTabRequest by mutableStateOf<String?>(null)
    /** Растёт при каждом «Сфоткать еду» с виджета. */
    private val cameraRequest = mutableIntStateOf(0)
    /** Растёт при каждом «Записать трату» с виджета или ярлыка. */
    private val spendRequest = mutableIntStateOf(0)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleIntent(intent)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        setContent {
            AliRoot(
                studyVm = studyVm,
                foodVm = foodVm,
                jarvisVm = jarvisVm,
                budgetVm = budgetVm,
                sectionRequest = sectionRequest,
                onSectionHandled = { sectionRequest = null },
                jarvisTabRequest = jarvisTabRequest,
                onJarvisTabHandled = { jarvisTabRequest = null },
                cameraRequest = cameraRequest.intValue,
                spendRequest = spendRequest.intValue
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra(EXTRA_SECTION)?.let { sectionRequest = it }
        intent.getStringExtra(EXTRA_TAB)?.let {
            sectionRequest = SECTION_JARVIS
            jarvisTabRequest = it
        }
        when (intent.action) {
            Intent.ACTION_SEND -> {
                // «Поделиться» из другого приложения: текст попадает в поле ввода Jarvis
                val text = listOfNotNull(
                    intent.getStringExtra(Intent.EXTRA_SUBJECT),
                    intent.getStringExtra(Intent.EXTRA_TEXT)
                ).joinToString("\n").trim()
                if (text.isNotEmpty()) {
                    sectionRequest = SECTION_JARVIS
                    jarvisTabRequest = "jarvis"
                    jarvisVm.draft.value = text.take(4000)
                }
            }
            ACTION_LISTEN -> {
                sectionRequest = SECTION_JARVIS
                jarvisTabRequest = "jarvis"
                jarvisVm.listenRequest.value = true
            }
            ACTION_CAMERA -> {
                sectionRequest = SECTION_FOOD
                cameraRequest.intValue += 1
            }
            ACTION_SPEND, ACTION_INCOME -> {
                com.example.ali.budget.BudgetRequests.income = intent.action == ACTION_INCOME
                sectionRequest = SECTION_BUDGET
                spendRequest.intValue += 1
            }
        }
        // Чтобы при повороте экрана камера или запись не открылись снова
        if (intent.action != Intent.ACTION_MAIN) intent.action = Intent.ACTION_MAIN
        intent.removeExtra(EXTRA_SECTION)
        intent.removeExtra(EXTRA_TAB)
    }

    override fun onStop() {
        super.onStop()
        // Вышел из приложения: Jarvis сразу замолкает (будильник работает отдельно)
        if (!isChangingConfigurations) jarvisVm.goQuietForBackground()
    }

    override fun onResume() {
        super.onResume()
        jarvisVm.refresh()
        budgetVm.refreshDay()
    }

    companion object {
        const val EXTRA_SECTION = "section"
        const val EXTRA_TAB = "tab"

        const val SECTION_JARVIS = "jarvis"
        const val SECTION_STUDY = "study"
        const val SECTION_FOOD = "food"
        const val SECTION_BUDGET = "budget"

        const val ACTION_LISTEN = "com.example.ali.LISTEN"
        const val ACTION_CAMERA = "com.example.ali.ACTION_CAMERA"
        const val ACTION_SPEND = "com.example.ali.SPEND"
        const val ACTION_INCOME = "com.example.ali.INCOME"
    }
}
