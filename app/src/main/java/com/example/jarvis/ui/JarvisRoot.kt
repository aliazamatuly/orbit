package com.example.jarvis.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import com.example.ali.ui.AliSubTabs
import com.example.ali.ui.SubTab
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class Tab(val key: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("today", "Сегодня", Icons.Default.Home),
    Tab("jarvis", "Голос", Icons.Default.GraphicEq),
    Tab("routine", "Режим", Icons.Default.Alarm),
    Tab("gym", "Зал", Icons.Default.FitnessCenter),
    Tab("notes", "Заметки", Icons.Default.EditNote)
)

@Composable
fun JarvisRoot(vm: JarvisViewModel, tabRequest: String?, onTabHandled: () -> Unit) {
    var current by rememberSaveable { mutableStateOf("today") }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(tabRequest) {
        when (tabRequest) {
            null -> {}
            "settings" -> settingsOpen = true
            else -> if (tabs.any { it.key == tabRequest }) {
                current = tabRequest
                settingsOpen = false
            }
        }
        if (tabRequest != null) onTabHandled()
    }
    val quickChanged by com.example.ali.quick.QuickCapture.changed.collectAsState()
    LaunchedEffect(quickChanged) { if (quickChanged > 0) vm.refresh() }

    // Быстрая строка не поняла фразу: открываем чат и спрашиваем Jarvis
    val quickAsk by com.example.ali.quick.QuickCapture.toJarvis.collectAsState()
    LaunchedEffect(quickAsk) {
        val t = quickAsk ?: return@LaunchedEffect
        com.example.ali.quick.QuickCapture.toJarvis.value = null
        settingsOpen = false
        current = "jarvis"
        vm.send(t)
    }
    // «Мне скучно», «что поделать»: открываем главный экран с одним делом
    val todoAsk by com.example.ali.todo.WhatToDo.open.collectAsState()
    LaunchedEffect(todoAsk) {
        if (todoAsk) { settingsOpen = false; current = "today" }
    }
    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    // Фон и нижнюю панель рисует общий каркас ALI, здесь только внутренние вкладки Jarvis
    Box(Modifier.fillMaxSize()) {
        if (settingsOpen) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    IconButton(onClick = { settingsOpen = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                    Text("Настройки Jarvis", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                SettingsScreen(vm, Modifier.weight(1f))
            }
            return@Box
        }
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                AliSubTabs(
                    tabs = tabs.map { SubTab(it.key, it.label, it.icon) },
                    selected = current,
                    onSelect = { current = it },
                    trailing = {
                        IconButton(onClick = { settingsOpen = true }) {
                            Icon(Icons.Default.Settings, "Настройки", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                )
            }
        ) { padding ->
            val m = Modifier.padding(padding)
            androidx.compose.animation.Crossfade(targetState = current, label = "jarvisTab") { shownTab ->
            when (shownTab) {
                "today" -> TodayScreen(vm, m, goTo = { current = it }, openSettings = { settingsOpen = true })
                "routine" -> RoutineScreen(vm, m)
                "jarvis" -> JarvisScreen(vm, m, openSettings = { settingsOpen = true })
                "gym" -> GymScreen(vm, m)
                else -> NotesScreen(vm, m)
            }
            }
        }
    }
}
