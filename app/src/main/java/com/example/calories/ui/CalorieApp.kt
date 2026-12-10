package com.example.calories.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.example.ali.ui.AliSubTabs
import com.example.ali.ui.SubTab
import com.example.calories.ui.screens.AddFoodSheet
import com.example.calories.ui.screens.MenuScreen
import com.example.calories.ui.screens.ProgressScreen
import com.example.calories.ui.screens.SettingsScreen
import com.example.calories.ui.screens.TodayScreen
import com.example.calories.ui.theme.CaloriesTheme
import com.example.calories.util.ImageUtils
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch

@Composable
fun CalorieApp(vm: MainViewModel, cameraRequest: Int = 0, onCameraHandled: () -> Unit = {}) {
    CaloriesTheme {
        val context = LocalContext.current
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var showAdd by rememberSaveable { mutableStateOf(false) }
        var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()

        fun message(text: String, undo: (() -> Unit)? = null) {
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar(
                    message = text,
                    actionLabel = if (undo != null) "Отменить" else null,
                    duration = SnackbarDuration.Short
                )
                if (result == SnackbarResult.ActionPerformed) undo?.invoke()
            }
        }

        val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val uri = pendingCameraUri
            if (ok && uri != null) {
                vm.estimateFromPhoto(uri)
                showAdd = true
            }
        }
        val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                vm.estimateFromPhoto(uri)
                showAdd = true
            }
        }
        val openCamera: () -> Unit = {
            try {
                val uri = ImageUtils.newCaptureUri(context)
                pendingCameraUri = uri
                cameraLauncher.launch(uri)
            } catch (e: ActivityNotFoundException) {
                message("Не нашлось приложения камеры")
            }
        }
        val openScanner: () -> Unit = {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E
                )
                .enableAutoZoom()
                .build()
            GmsBarcodeScanning.getClient(context, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    val code = barcode.rawValue
                    if (!code.isNullOrBlank()) {
                        vm.estimateFromBarcode(code)
                        showAdd = true
                    }
                }
                .addOnFailureListener { message("Сканер не открылся: ${it.message ?: "ошибка Google Play"}") }
        }
        val openGallery: () -> Unit = {
            galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        // Виджет «Сфоткать еду» открывает приложение сразу с камерой
        LaunchedEffect(cameraRequest) {
            if (cameraRequest > 0) {
                tab = 0
                vm.resetEstimate()
                openCamera()
                onCameraHandled()
            }
        }

        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                AliSubTabs(
                    tabs = listOf(
                        SubTab(0, "Дневник", Icons.Filled.Restaurant),
                        SubTab(3, "Меню", Icons.AutoMirrored.Filled.MenuBook),
                        SubTab(1, "Прогресс", Icons.AutoMirrored.Filled.ShowChart),
                        SubTab(2, "Настройки", Icons.Filled.Settings)
                    ),
                    selected = tab,
                    onSelect = { tab = it }
                )
            },
            floatingActionButton = {
                if (tab == 0) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FloatingActionButton(
                            onClick = openCamera,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = "Сфоткать еду")
                        }
                        ExtendedFloatingActionButton(
                            onClick = { vm.resetEstimate(); showAdd = true },
                            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                            text = { Text("Добавить") }
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (tab) {
                    0 -> TodayScreen(
                        vm = vm,
                        onOpenProgress = { tab = 1 },
                        onDeleted = { entry -> message("Удалено: ${entry.name}") { vm.restoreFood(entry) } }
                    )
                    1 -> ProgressScreen(vm)
                    3 -> MenuScreen(vm) { name, id -> message("Записано: $name") { vm.deleteFood(id) } }
                    else -> SettingsScreen(vm) { message(it) }
                }
            }
        }

        if (showAdd) {
            AddFoodSheet(
                vm = vm,
                onDismiss = {
                    showAdd = false
                    vm.resetEstimate()
                },
                openCamera = openCamera,
                openGallery = openGallery,
                openScanner = openScanner,
                onQuickAdded = { food, id ->
                    showAdd = false
                    vm.resetEstimate()
                    message("Добавлено: ${food.name}, ${food.kcal} ккал") { vm.deleteFood(id) }
                }
            )
        }
    }
}
