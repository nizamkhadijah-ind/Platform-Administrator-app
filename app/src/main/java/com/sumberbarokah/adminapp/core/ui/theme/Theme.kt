package com.sumberbarokah.adminapp.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val AdminLightColorScheme = lightColorScheme(
    primary = AdminPrimary,
    onPrimary = AdminOnPrimary,
    primaryContainer = AdminPrimaryContainer,
    onPrimaryContainer = AdminOnPrimaryContainer,
    secondary = AdminSecondary,
    onSecondary = AdminOnSecondary,
    secondaryContainer = AdminSecondaryContainer,
    onSecondaryContainer = AdminOnSecondaryContainer,
    background = AdminBackground,
    onBackground = AdminTextPrimary,
    surface = AdminSurface,
    onSurface = AdminTextPrimary,
    surfaceVariant = AdminSurfaceVariant,
    onSurfaceVariant = AdminTextSecondary,
    outline = AdminOutline,
    outlineVariant = AdminOutline,
    error = AdminError,
    onError = AdminOnPrimary,
    errorContainer = AdminErrorContainer,
    onErrorContainer = AdminError,
)

@Composable
fun AdminAppTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AdminLightColorScheme,
        typography = AdminTypography,
        shapes = AdminShapes,
        content = content,
    )
}
