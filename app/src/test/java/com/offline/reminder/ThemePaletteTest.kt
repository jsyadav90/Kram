package com.offline.reminder

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemePaletteTest {
    @Test
    fun semanticRolesSharePaletteColors() {
        ThemeRegistry.themes.forEach { theme ->
            listOf(theme.light, theme.dark).forEach { palette ->
                assertEquals(palette.surface, palette.card)
                assertEquals(palette.surface, palette.elevatedSurface)
                assertEquals(palette.surface, palette.dialogSurface)
                assertEquals(palette.surface, palette.popupSurface)
                assertEquals(palette.surface, palette.navigationSurface)
                assertEquals(palette.inputBackground, palette.controlSurface)
                assertEquals(palette.inputBackground, palette.popupField)
                assertEquals(palette.primaryContainer, palette.iconBackground)
                assertEquals(palette.primaryContainer, palette.selectedBackground)
                assertEquals(palette.primary, palette.selectedBorder)
                assertEquals(palette.secondary, palette.tertiary)
                assertEquals(palette.primary, palette.success)
                assertEquals(palette.primary, palette.navigationSelected)
                assertEquals(palette.textSecondary, palette.navigationUnselected)
            }
        }
    }

    @Test
    fun emeraldMintUsesRefinedBrandAndHeaderColors() {
        val palette = ThemeRegistry.find("emerald_mint")

        assertEquals(Color(0xFF12954F), palette.light.secondary)
        assertEquals(Color(0xFF075F31), palette.light.headerContent)
        assertEquals(Color(0xFF4EA980), palette.dark.secondary)
        assertEquals(Color(0xFFF0F4F1), palette.dark.headerContent)
        assertEquals(Color(0xFF2D3B36), palette.dark.surface)
        assertEquals(
            listOf(palette.light.primary, palette.light.primaryContainer, palette.light.background),
            palette.previewColors
        )
    }

    @Test
    fun oceanBlueIsRegisteredWithItsLightAndDarkPalettes() {
        val theme = ThemeRegistry.find("ocean_blue")

        assertEquals("Ocean Blue", theme.displayName)
        assertEquals(Color(0xFF286B86), theme.light.primary)
        assertEquals(Color(0xFF17495A), theme.light.headerContent)
        assertEquals(Color(0xFF83CDE0), theme.dark.primary)
        assertEquals(Color(0xFFEDF4F6), theme.dark.headerContent)
        assertEquals(Color(0xFF2D4049), theme.dark.surface)
        assertEquals(Color(0xFF293D46), theme.dark.inputBackground)
        assertEquals(Color(0xFF293D46), theme.dark.surfaceVariant)
    }

    @Test
    fun skyTealIsRegisteredWithItsLightAndDarkPalettes() {
        val theme = ThemeRegistry.find("sky_teal")

        assertEquals("Sky Teal", theme.displayName)
        assertEquals(Color(0xFF147F7B), theme.light.primary)
        assertEquals(Color(0xFF145B58), theme.light.headerContent)
        assertEquals(Color(0xFF78CFC3), theme.dark.primary)
        assertEquals(Color(0xFFEFF5F2), theme.dark.headerContent)
        assertEquals(Color(0xFF327A6D), theme.dark.headerEnd)
        assertEquals(Color(0xFF243632), theme.dark.surface)
        assertEquals(Color(0xFF2B403B), theme.dark.inputBackground)
        assertEquals(Color(0xFF2B403B), theme.dark.surfaceVariant)
    }

    @Test
    fun oceanBlueIsTheDefaultForNewOrInvalidThemeSelections() {
        assertEquals("ocean_blue", ThemeRegistry.DEFAULT_THEME_ID)
        assertEquals("Ocean Blue", ThemeRegistry.find(null).displayName)
        assertEquals("Ocean Blue", ThemeRegistry.find("unknown_theme").displayName)
    }
}
