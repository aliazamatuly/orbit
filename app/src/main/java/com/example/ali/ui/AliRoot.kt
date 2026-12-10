package com.example.ali.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import com.example.ali.budget.BudgetRoot
import com.example.ali.budget.BudgetViewModel
import com.example.calories.ui.CalorieApp
import com.example.calories.ui.MainViewModel
import com.example.jarvis.ui.JarvisRoot
import com.example.jarvis.ui.JarvisViewModel
import com.example.study.ui.StudyApp
import com.example.study.ui.StudyViewModel

private data class Section(val key: String, val label: String, val icon: ImageVector, val accent: Accent)

private val sections = listOf(
    Section("jarvis", "Jarvis", Icons.Filled.GraphicEq, Accent.Jarvis),
    Section("study", "Учёба", Icons.Filled.School, Accent.Study),
    Section("food", "Еда", Icons.Filled.Restaurant, Accent.Food),
    Section("budget", "Бюджет", Icons.Filled.AccountBalanceWallet, Accent.Budget)
)

/** Каркас ALI: общий фон, одна нижняя панель с разделами, внутри каждого свои вкладки сверху. */
@Composable
fun AliRoot(
    studyVm: StudyViewModel,
    foodVm: MainViewModel,
    jarvisVm: JarvisViewModel,
    budgetVm: BudgetViewModel,
    sectionRequest: String?,
    onSectionHandled: () -> Unit,
    jarvisTabRequest: String?,
    onJarvisTabHandled: () -> Unit,
    cameraRequest: Int,
    spendRequest: Int
) {
    var current by rememberSaveable { mutableStateOf("jarvis") }
    // Запросы с виджетов выполняются один раз, а не при каждом возврате в раздел
    var cameraHandled by rememberSaveable { mutableIntStateOf(0) }
    var spendHandled by rememberSaveable { mutableIntStateOf(0) }
    val holder = rememberSaveableStateHolder()
    val section = sections.firstOrNull { it.key == current } ?: sections.first()

    LaunchedEffect(sectionRequest) {
        if (sectionRequest != null) {
            if (sections.any { it.key == sectionRequest }) current = sectionRequest
            onSectionHandled()
        }
    }
    // Свежие цифры для Jarvis каждый раз, когда открываешь его раздел
    LaunchedEffect(current) { if (current == "jarvis") jarvisVm.refresh() }

    BackHandler(enabled = current != "jarvis") { current = "jarvis" }

    AliTheme(section.accent) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            val imeOpen = androidx.compose.foundation.layout.WindowInsets.isImeVisible
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    // Пока открыта клавиатура, нижняя панель не нужна: всё место под ввод
                    if (!imeOpen) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        sections.forEach { s ->
                            val selected = s.key == current
                            NavigationBarItem(
                                selected = selected,
                                onClick = { current = s.key },
                                icon = { Icon(s.icon, contentDescription = s.label) },
                                label = { Text(s.label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = s.accent.primary,
                                    selectedTextColor = s.accent.primary,
                                    indicatorColor = s.accent.container,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            ) { padding ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                ) {
                    CompositionLocalProvider(LocalSectionNav provides { key -> current = key }) {
                        androidx.compose.animation.AnimatedContent(
                            targetState = current,
                            transitionSpec = {
                                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) togetherWith
                                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120))
                            },
                            label = "section"
                        ) { shown ->
                        holder.SaveableStateProvider(shown) {
                            when (shown) {
                                "study" -> StudyApp(viewModel = studyVm)
                                "food" -> CalorieApp(
                                    vm = foodVm,
                                    cameraRequest = if (cameraRequest > cameraHandled) cameraRequest else 0,
                                    onCameraHandled = { cameraHandled = cameraRequest }
                                )
                                "budget" -> AliTheme(Accent.Budget) {
                                    BudgetRoot(
                                        budgetVm,
                                        spendRequest = if (spendRequest > spendHandled) spendRequest else 0,
                                        onSpendHandled = { spendHandled = spendRequest }
                                    )
                                }
                                else -> AliTheme(Accent.Jarvis) {
                                    JarvisRoot(vm = jarvisVm, tabRequest = jarvisTabRequest, onTabHandled = onJarvisTabHandled)
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
}
