package com.example.jarvis.alarm

import com.journeyapps.barcodescanner.CaptureActivity

/** Экран сканера. Отдельный класс, чтобы он открывался поверх экрана блокировки (см. манифест). */
class BarcodeScanActivity : CaptureActivity()
