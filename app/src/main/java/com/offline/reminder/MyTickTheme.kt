package com.offline.reminder

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.view.WindowCompat
import android.app.Activity

enum class AppearanceMode(val preferenceValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPreference(value: String?): AppearanceMode =
            entries.firstOrNull { it.preferenceValue == value } ?: LIGHT
    }
}

data class ThemePalette(
    val themeId: String,
    val displayName: String,
    val isDark: Boolean,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val tertiary: Color,
    val background: Color,
    val surface: Color,
    val card: Color,
    val elevatedSurface: Color,
    val surfaceVariant: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val inputBackground: Color,
    val border: Color,
    val iconBackground: Color,
    val selectedBackground: Color,
    val selectedBorder: Color,
    val controlSurface: Color,
    val dialogSurface: Color,
    val popupSurface: Color,
    val popupField: Color,
    val error: Color,
    val errorContainer: Color,
    val success: Color,
    val disabled: Color,
    val sliderInactive: Color,
    val headerStart: Color,
    val headerMiddle: Color,
    val headerEnd: Color,
    val headerContent: Color,
    val actionGradientStart: Color,
    val actionGradientEnd: Color,
    val navigationSurface: Color,
    val navigationSelected: Color,
    val navigationUnselected: Color
) {
    val label: Color get() = textPrimary
    val secondaryText: Color get() = textSecondary
    val outline: Color get() = border
    val fieldSurface: Color get() = inputBackground
    val popupText: Color get() = textPrimary
    val popupSecondary: Color get() = textSecondary
    val popupAccent: Color get() = primary
    val text: Color get() = textPrimary
    val secondaryTextColor: Color get() = textSecondary
    val accent: Color get() = primary
    val field: Color get() = popupField
    val secondaryColor: Color get() = textSecondary
}

data class ThemeDefinition(
    val id: String,
    val displayName: String,
    val description: String,
    val previewColors: List<Color>,
    val light: ThemePalette,
    val dark: ThemePalette
) {
    fun palette(isDark: Boolean): ThemePalette = if (isDark) dark else light
}

object ThemeRegistry {
    const val DEFAULT_THEME_ID = "emerald_mint"

    private val emeraldMint = ThemeDefinition(
        id = DEFAULT_THEME_ID,
        displayName = "Emerald & Mint",
        description = "Calm emerald green with soft mint accents.",
        previewColors = listOf(Color(0xFF08783E), Color(0xFFE0F8E3), Color(0xFFF0F7F5)),
        light = ThemePalette(
            themeId = DEFAULT_THEME_ID,
            displayName = "Emerald & Mint",
            isDark = false,
            primary = Color(0xFF08783E),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE0F8E3),
            onPrimaryContainer = Color(0xFF075F31),
            secondary = Color(0xFF65C995),
            tertiary = Color(0xFF65C995),
            background = Color(0xFFF0F7F5),
            surface = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            elevatedSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE7F8F3),
            textPrimary = Color(0xFF101116),
            textSecondary = Color(0xFF535D69),
            divider = Color(0xFFE0E6EA),
            inputBackground = Color(0xFFFCFDFD),
            border = Color(0xFFB7C0C9),
            iconBackground = Color(0xFFE0F8E3),
            selectedBackground = Color(0xFFE0F8E3),
            selectedBorder = Color(0xFF08783E),
            controlSurface = Color(0xFFFFFFFF),
            dialogSurface = Color(0xFFFFFFFF),
            popupSurface = Color(0xFFFFFFFF),
            popupField = Color(0xFFFCFDFD),
            error = Color(0xFFB3261E),
            errorContainer = Color(0xFFFCE8E6),
            success = Color(0xFF08783E),
            disabled = Color(0xFFA6ABB1),
            sliderInactive = Color(0xFFD8E1DD),
            headerStart = Color(0xFFE7F8F3),
            headerMiddle = Color(0xFFD8F4E6),
            headerEnd = Color(0xFF65C995),
            headerContent = Color(0xFFFFFFFF),
            actionGradientStart = Color(0xFF12954F),
            actionGradientEnd = Color(0xFF00612F),
            navigationSurface = Color(0xFFFFFFFF),
            navigationSelected = Color(0xFF08783E),
            navigationUnselected = Color(0xFF535D69)
        ),
        dark = ThemePalette(
            themeId = DEFAULT_THEME_ID,
            displayName = "Emerald & Mint",
            isDark = true,
            primary = Color(0xFF72CDA5),
            onPrimary = Color(0xFF192320),
            primaryContainer = Color(0xFF30483C),
            onPrimaryContainer = Color(0xFFD1EBDD),
            secondary = Color(0xFF72CDA5),
            tertiary = Color(0xFF72CDA5),
            background = Color(0xFF192320),
            surface = Color(0xFF24312D),
            card = Color(0xFF24312D),
            elevatedSurface = Color(0xFF293832),
            surfaceVariant = Color(0xFF293832),
            textPrimary = Color(0xFFF0F4F1),
            textSecondary = Color(0xFFB9C8C0),
            divider = Color(0xFF405149),
            inputBackground = Color(0xFF293832),
            border = Color(0xFF63716A),
            iconBackground = Color(0xFF30483C),
            selectedBackground = Color(0xFF30483C),
            selectedBorder = Color(0xFF72CDA5),
            controlSurface = Color(0xFF293832),
            dialogSurface = Color(0xFF24312D),
            popupSurface = Color(0xFF24312D),
            popupField = Color(0xFF293832),
            error = Color(0xFFFF8B95),
            errorContainer = Color(0xFF3B2227),
            success = Color(0xFF72CDA5),
            disabled = Color(0xFF58635D),
            sliderInactive = Color(0xFF405149),
            headerStart = Color(0xFF203D32),
            headerMiddle = Color(0xFF28664A),
            headerEnd = Color(0xFF32895E),
            headerContent = Color(0xFFFFFFFF),
            actionGradientStart = Color(0xFF72CDA5),
            actionGradientEnd = Color(0xFF4EA980),
            navigationSurface = Color(0xFF24312D),
            navigationSelected = Color(0xFF72CDA5),
            navigationUnselected = Color(0xFFB9C8C0)
        )
    )

    val themes: List<ThemeDefinition> = listOf(emeraldMint)

    fun find(themeId: String?): ThemeDefinition =
        themes.firstOrNull { it.id == themeId } ?: emeraldMint
}

object ThemeManager {
    private const val PREFERENCES = "reminder_settings"
    private const val THEME_ID_KEY = "theme_id"
    private const val APPEARANCE_MODE_KEY = "appearance_mode"

    var themeId by mutableStateOf(ThemeRegistry.DEFAULT_THEME_ID)
        private set
    var appearanceMode by mutableStateOf(AppearanceMode.LIGHT)
        private set
    val isDark = mutableStateOf(false)

    fun initialize(context: Context, systemDark: Boolean) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val storedThemeId = preferences.getString(THEME_ID_KEY, null)
        themeId = ThemeRegistry.find(storedThemeId).id
        val storedMode = preferences.getString(APPEARANCE_MODE_KEY, null)
        appearanceMode = when {
            storedMode == null || storedMode == AppearanceMode.SYSTEM.preferenceValue ->
                if (preferences.getBoolean("dark", false)) AppearanceMode.DARK else AppearanceMode.LIGHT
            else -> AppearanceMode.fromPreference(storedMode)
        }
        isDark.value = resolveDark(appearanceMode, systemDark)
        preferences.edit()
            .putString(THEME_ID_KEY, themeId)
            .putString(APPEARANCE_MODE_KEY, appearanceMode.preferenceValue)
            .apply()
    }

    fun setAppearance(context: Context, mode: AppearanceMode, systemDark: Boolean) {
        appearanceMode = mode
        isDark.value = resolveDark(mode, systemDark)
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(APPEARANCE_MODE_KEY, mode.preferenceValue)
            .putBoolean("dark", isDark.value)
            .apply()
    }

    fun setTheme(context: Context, id: String) {
        themeId = ThemeRegistry.find(id).id
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(THEME_ID_KEY, themeId)
            .apply()
    }

    fun updateSystemAppearance(systemDark: Boolean) {
        if (appearanceMode == AppearanceMode.SYSTEM) {
            isDark.value = systemDark
        }
    }

    fun palette(dark: Boolean = isDark.value): ThemePalette =
        ThemeRegistry.find(themeId).palette(dark)

    private fun resolveDark(mode: AppearanceMode, systemDark: Boolean): Boolean =
        when (mode) {
            AppearanceMode.SYSTEM -> systemDark
            AppearanceMode.LIGHT -> false
            AppearanceMode.DARK -> true
        }
}

@Composable
fun MyTickTheme(content: @Composable () -> Unit) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (ThemeManager.appearanceMode) {
        AppearanceMode.SYSTEM -> systemDark
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
    val palette = ThemeManager.palette(dark)
    val view = LocalView.current
    LaunchedEffect(systemDark) {
        ThemeManager.updateSystemAppearance(systemDark)
    }
    SideEffect {
        val activity = view.context as? Activity
        activity?.window?.let { window ->
            window.statusBarColor = palette.background.toArgb()
            window.navigationBarColor = palette.navigationSurface.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val scheme = if (dark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.secondary,
            secondaryContainer = palette.primaryContainer,
            tertiary = palette.tertiary,
            tertiaryContainer = palette.primaryContainer,
            background = palette.background,
            surface = palette.surface,
            surfaceVariant = palette.surfaceVariant,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.divider,
            error = palette.error,
            errorContainer = palette.errorContainer
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.secondary,
            secondaryContainer = palette.primaryContainer,
            tertiary = palette.tertiary,
            tertiaryContainer = palette.primaryContainer,
            background = palette.background,
            surface = palette.surface,
            surfaceVariant = palette.surfaceVariant,
            onSurface = palette.textPrimary,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.divider,
            error = palette.error,
            errorContainer = palette.errorContainer
        )
    }
    val defaults = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = defaults.copy(
            headlineLarge = defaults.headlineLarge.copy(fontFamily = FontFamily.Serif),
            headlineMedium = defaults.headlineMedium.copy(fontFamily = FontFamily.Serif),
            headlineSmall = defaults.headlineSmall.copy(fontFamily = FontFamily.Serif),
            titleLarge = defaults.titleLarge.copy(fontFamily = FontFamily.Serif)
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}
