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
    val light: ThemePalette,
    val dark: ThemePalette
) {
    val previewColors: List<Color>
        get() = listOf(light.primary, light.primaryContainer, light.background)

    fun palette(isDark: Boolean): ThemePalette = if (isDark) dark else light
}

object ThemeRegistry {
    const val DEFAULT_THEME_ID = "ocean_blue"
    private const val EMERALD_MINT_THEME_ID = "emerald_mint"

    private val emeraldMint = ThemeDefinition(
        id = EMERALD_MINT_THEME_ID,
        displayName = "Emerald & Mint",
        description = "Calm emerald green with soft mint accents.",
        light = ThemePalette(
            themeId = EMERALD_MINT_THEME_ID,
            displayName = "Emerald & Mint",
            isDark = false,
            primary = Color(0xFF08783E),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE0F8E3),
            onPrimaryContainer = Color(0xFF075F31),
            secondary = Color(0xFF12954F),
            tertiary = Color(0xFF12954F),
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
            controlSurface = Color(0xFFFCFDFD),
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
            headerContent = Color(0xFF075F31),
            navigationSurface = Color(0xFFFFFFFF),
            navigationSelected = Color(0xFF08783E),
            navigationUnselected = Color(0xFF535D69)
        ),
        dark = ThemePalette(
            themeId = EMERALD_MINT_THEME_ID,
            displayName = "Emerald & Mint",
            isDark = true,
            primary = Color(0xFF72CDA5),
            onPrimary = Color(0xFF192320),
            primaryContainer = Color(0xFF30483C),
            onPrimaryContainer = Color(0xFFD1EBDD),
            secondary = Color(0xFF4EA980),
            tertiary = Color(0xFF4EA980),
            background = Color(0xFF192320),
            surface = Color(0xFF2D3B36),
            card = Color(0xFF2D3B36),
            elevatedSurface = Color(0xFF2D3B36),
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
            dialogSurface = Color(0xFF2D3B36),
            popupSurface = Color(0xFF2D3B36),
            popupField = Color(0xFF293832),
            error = Color(0xFFFF8B95),
            errorContainer = Color(0xFF3B2227),
            success = Color(0xFF72CDA5),
            disabled = Color(0xFF58635D),
            sliderInactive = Color(0xFF405149),
            headerStart = Color(0xFF203D32),
            headerMiddle = Color(0xFF28664A),
            headerEnd = Color(0xFF32895E),
            headerContent = Color(0xFFF0F4F1),
            navigationSurface = Color(0xFF2D3B36),
            navigationSelected = Color(0xFF72CDA5),
            navigationUnselected = Color(0xFFB9C8C0)
        )
    )

    private val oceanBlue = ThemeDefinition(
        id = "ocean_blue",
        displayName = "Ocean Blue",
        description = "Calm ocean blue with soft ice-blue accents.",
        light = ThemePalette(
            themeId = "ocean_blue",
            displayName = "Ocean Blue",
            isDark = false,
            primary = Color(0xFF286B86),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDCEFF4),
            onPrimaryContainer = Color(0xFF17495A),
            secondary = Color(0xFF39869B),
            tertiary = Color(0xFF39869B),
            background = Color(0xFFF4F8FA),
            surface = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            elevatedSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFEAF3F6),
            textPrimary = Color(0xFF172A33),
            textSecondary = Color(0xFF526670),
            divider = Color(0xFFE2E9EC),
            inputBackground = Color(0xFFFBFDFE),
            border = Color(0xFFBCCBD1),
            iconBackground = Color(0xFFDCEFF4),
            selectedBackground = Color(0xFFDCEFF4),
            selectedBorder = Color(0xFF286B86),
            controlSurface = Color(0xFFFBFDFE),
            dialogSurface = Color(0xFFFFFFFF),
            popupSurface = Color(0xFFFFFFFF),
            popupField = Color(0xFFFBFDFE),
            error = Color(0xFFB3261E),
            errorContainer = Color(0xFFFCE8E6),
            success = Color(0xFF286B86),
            disabled = Color(0xFFA4AFB5),
            sliderInactive = Color(0xFFDCE5E9),
            headerStart = Color(0xFFEAF6F8),
            headerMiddle = Color(0xFFDCEFF2),
            headerEnd = Color(0xFFB8E0E8),
            headerContent = Color(0xFF17495A),
            navigationSurface = Color(0xFFFFFFFF),
            navigationSelected = Color(0xFF286B86),
            navigationUnselected = Color(0xFF526670)
        ),
        dark = ThemePalette(
            themeId = "ocean_blue",
            displayName = "Ocean Blue",
            isDark = true,
            primary = Color(0xFF83CDE0),
            onPrimary = Color(0xFF142A31),
            primaryContainer = Color(0xFF294956),
            onPrimaryContainer = Color(0xFFD8F0F5),
            secondary = Color(0xFF65AFC0),
            tertiary = Color(0xFF65AFC0),
            background = Color(0xFF17252B),
            surface = Color(0xFF2D4049),
            card = Color(0xFF2D4049),
            elevatedSurface = Color(0xFF2D4049),
            surfaceVariant = Color(0xFF293D46),
            textPrimary = Color(0xFFEDF4F6),
            textSecondary = Color(0xFFB4C5CC),
            divider = Color(0xFF3B4D55),
            inputBackground = Color(0xFF293D46),
            border = Color(0xFF60747D),
            iconBackground = Color(0xFF294956),
            selectedBackground = Color(0xFF294956),
            selectedBorder = Color(0xFF83CDE0),
            controlSurface = Color(0xFF293D46),
            dialogSurface = Color(0xFF2D4049),
            popupSurface = Color(0xFF2D4049),
            popupField = Color(0xFF293D46),
            error = Color(0xFFFF8B95),
            errorContainer = Color(0xFF482B32),
            success = Color(0xFF83CDE0),
            disabled = Color(0xFF718087),
            sliderInactive = Color(0xFF40545D),
            headerStart = Color(0xFF1C3039),
            headerMiddle = Color(0xFF244B5A),
            headerEnd = Color(0xFF2F7183),
            headerContent = Color(0xFFEDF4F6),
            navigationSurface = Color(0xFF2D4049),
            navigationSelected = Color(0xFF83CDE0),
            navigationUnselected = Color(0xFFB4C5CC)
        )
    )

    private val skyTeal = ThemeDefinition(
        id = "sky_teal",
        displayName = "Sky Teal",
        description = "Fresh soft teal with pale aqua accents.",
        light = ThemePalette(
            themeId = "sky_teal",
            displayName = "Sky Teal",
            isDark = false,
            primary = Color(0xFF147F7B),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDDF4F1),
            onPrimaryContainer = Color(0xFF145B58),
            secondary = Color(0xFF55AAA0),
            tertiary = Color(0xFF55AAA0),
            background = Color(0xFFF3FAF9),
            surface = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            elevatedSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9F5F3),
            textPrimary = Color(0xFF172D30),
            textSecondary = Color(0xFF586D70),
            divider = Color(0xFFE1EBE9),
            inputBackground = Color(0xFFFCFEFE),
            border = Color(0xFFBFCFCD),
            iconBackground = Color(0xFFDDF4F1),
            selectedBackground = Color(0xFFDDF4F1),
            selectedBorder = Color(0xFF147F7B),
            controlSurface = Color(0xFFFCFEFE),
            dialogSurface = Color(0xFFFFFFFF),
            popupSurface = Color(0xFFFFFFFF),
            popupField = Color(0xFFFCFEFE),
            error = Color(0xFFB3261E),
            errorContainer = Color(0xFFFCE8E6),
            success = Color(0xFF147F7B),
            disabled = Color(0xFFA7B3B1),
            sliderInactive = Color(0xFFDCE8E5),
            headerStart = Color(0xFFE9F8F6),
            headerMiddle = Color(0xFFD5F1ED),
            headerEnd = Color(0xFFA8DDD5),
            headerContent = Color(0xFF145B58),
            navigationSurface = Color(0xFFFFFFFF),
            navigationSelected = Color(0xFF147F7B),
            navigationUnselected = Color(0xFF586D70)
        ),
        dark = ThemePalette(
            themeId = "sky_teal",
            displayName = "Sky Teal",
            isDark = true,
            primary = Color(0xFF78CFC3),
            onPrimary = Color(0xFF16302E),
            primaryContainer = Color(0xFF294C48),
            onPrimaryContainer = Color(0xFFD8F2ED),
            secondary = Color(0xFF69B8AD),
            tertiary = Color(0xFF69B8AD),
            background = Color(0xFF192724),
            surface = Color(0xFF243632),
            card = Color(0xFF243632),
            elevatedSurface = Color(0xFF243632),
            surfaceVariant = Color(0xFF2B403B),
            textPrimary = Color(0xFFEFF5F2),
            textSecondary = Color(0xFFB9CBC5),
            divider = Color(0xFF405650),
            inputBackground = Color(0xFF2B403B),
            border = Color(0xFF657A73),
            iconBackground = Color(0xFF294C48),
            selectedBackground = Color(0xFF294C48),
            selectedBorder = Color(0xFF78CFC3),
            controlSurface = Color(0xFF2B403B),
            dialogSurface = Color(0xFF243632),
            popupSurface = Color(0xFF243632),
            popupField = Color(0xFF2B403B),
            error = Color(0xFFFF8B95),
            errorContainer = Color(0xFF482B32),
            success = Color(0xFF78CFC3),
            disabled = Color(0xFF75857F),
            sliderInactive = Color(0xFF405650),
            headerStart = Color(0xFF203B36),
            headerMiddle = Color(0xFF285B51),
            headerEnd = Color(0xFF327A6D),
            headerContent = Color(0xFFEFF5F2),
            navigationSurface = Color(0xFF243632),
            navigationSelected = Color(0xFF78CFC3),
            navigationUnselected = Color(0xFFB9CBC5)
        )
    )

    val themes: List<ThemeDefinition> = listOf(emeraldMint, oceanBlue, skyTeal)

    fun find(themeId: String?): ThemeDefinition =
        themes.firstOrNull { it.id == themeId } ?: oceanBlue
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
