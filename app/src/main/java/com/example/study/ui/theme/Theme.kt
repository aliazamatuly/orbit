package com.example.study.ui.theme

import androidx.compose.runtime.Composable
import com.example.ali.ui.Accent
import com.example.ali.ui.AliTheme

/** Учёба использует общий дизайн ALI (сиреневый акцент). Светлая тема больше не используется. */
@Composable
fun StudyTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = true,
    content: @Composable () -> Unit
) = AliTheme(Accent.Study, content)
