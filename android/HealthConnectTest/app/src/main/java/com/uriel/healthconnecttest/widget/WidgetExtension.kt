package com.uriel.healthconnecttest.widget

import androidx.compose.runtime.Composable

interface WidgetExtension {
    suspend fun refreshWidgets()
    @Composable fun GalleryEntry()
}
