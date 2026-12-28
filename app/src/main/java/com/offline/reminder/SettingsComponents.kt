package com.offline.reminder

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog as Material3AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties

internal data class SettingsPalette(
    val background: Color,
    val card: Color,
    val primary: Color,
    val label: Color,
    val secondary: Color,
    val divider: Color,
    val iconBackground: Color,
    val controlSurface: Color,
    val fieldSurface: Color,
    val outline: Color,
    val onPrimaryContainer: Color,
    val disabled: Color
)

internal fun settingsPalette(dark: Boolean): SettingsPalette =
    ThemeManager.palette(dark).let { palette ->
        SettingsPalette(
            background = palette.background,
            card = palette.card,
            primary = palette.primary,
            label = palette.textPrimary,
            secondary = palette.textSecondary,
            divider = palette.divider,
            iconBackground = palette.iconBackground,
            controlSurface = palette.controlSurface,
            fieldSurface = palette.inputBackground,
            outline = palette.border,
            onPrimaryContainer = palette.onPrimaryContainer,
            disabled = palette.disabled
        )
    }

internal data class AppPopupPalette(
    val surface: Color,
    val text: Color,
    val secondary: Color,
    val accent: Color,
    val outline: Color,
    val field: Color
)

internal fun appPopupPalette(dark: Boolean): AppPopupPalette =
    ThemeManager.palette(dark).let { palette ->
        AppPopupPalette(
            surface = palette.dialogSurface,
            text = palette.textPrimary,
            secondary = palette.textSecondary,
            accent = palette.primary,
            outline = palette.border,
            field = palette.popupField
        )
    }

@Composable
internal fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color? = null,
    showCloseButton: Boolean = true
) {
    val dark = AppPreferencesState.darkMode.value
    val palette = appPopupPalette(dark)
    val theme = ThemeManager.palette(dark)
    val colorScheme = MaterialTheme.colorScheme.copy(
        primary = palette.accent,
        onPrimary = theme.onPrimary,
        primaryContainer = theme.primaryContainer,
        onPrimaryContainer = theme.onPrimaryContainer,
        surface = palette.surface,
        onSurface = palette.text,
        surfaceVariant = palette.field,
        onSurfaceVariant = palette.secondary,
        outline = palette.outline,
        outlineVariant = palette.outline.copy(alpha = 0.62f),
        error = theme.error
    )
    val titleContent = title
    val dialogTitle: (@Composable () -> Unit)? =
        if (titleContent == null || !showCloseButton) {
            titleContent
        } else {
            { AppDialogTitle(titleContent, onDismissRequest, palette) }
        }
    MaterialTheme(colorScheme = colorScheme) {
        Material3AlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = modifier.border(1.dp, palette.outline.copy(alpha = 0.7f), shape),
            properties = properties,
            icon = icon,
            title = dialogTitle,
            text = text,
            confirmButton = confirmButton,
            dismissButton = dismissButton,
            shape = shape,
            containerColor = containerColor ?: palette.surface,
            iconContentColor = palette.accent,
            titleContentColor = palette.text,
            textContentColor = palette.secondary,
            tonalElevation = 8.dp
        )
    }
}

@Composable
private fun AppDialogTitle(
    title: @Composable () -> Unit,
    onDismissRequest: () -> Unit,
    palette: AppPopupPalette
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { title() }
        IconButton(onClick = onDismissRequest, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Close dialog", tint = palette.secondary)
        }
    }
}

@Composable
internal fun AppPopupSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable () -> Unit
) {
    val dark = AppPreferencesState.darkMode.value
    val palette = appPopupPalette(dark)
    val theme = ThemeManager.palette(dark)
    val colorScheme = MaterialTheme.colorScheme.copy(
        primary = palette.accent,
        onPrimary = theme.onPrimary,
        primaryContainer = theme.primaryContainer,
        onPrimaryContainer = theme.onPrimaryContainer,
        surface = palette.surface,
        onSurface = palette.text,
        surfaceVariant = palette.field,
        onSurfaceVariant = palette.secondary,
        outline = palette.outline,
        outlineVariant = palette.outline.copy(alpha = 0.62f)
    )
    MaterialTheme(colorScheme = colorScheme) {
        androidx.compose.material3.Surface(
            modifier = modifier.border(1.dp, palette.outline.copy(alpha = 0.7f), shape),
            shape = shape,
            color = palette.surface,
            contentColor = palette.text,
            tonalElevation = 8.dp,
            content = content
        )
    }
}

@Composable
internal fun SettingsPageContent(
    dark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier.background(settingsPalette(dark).background),
        content = content
    )
}

@Composable
internal fun SettingsScreenHeader(
    title: String,
    subtitle: String,
    dark: Boolean,
    onBack: () -> Unit,
    trailingIcon: ImageVector,
    showSleepMark: Boolean = false,
    showLockMark: Boolean = false,
    onTrailingIconClick: (() -> Unit)? = null
) {
    val palette = settingsPalette(dark)
    val theme = ThemeManager.palette(dark)
    Row(
        Modifier.fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(theme.headerStart, theme.headerMiddle, theme.headerEnd)))
            .padding(start = 16.dp, end = 14.dp, top = 14.dp),
        verticalAlignment = Alignment.Top
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.padding(top = 4.dp)
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (dark) palette.iconBackground else theme.primaryContainer)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = palette.onPrimaryContainer,
                modifier = Modifier.size(24.dp)
            )
        }
        Column(
            Modifier.weight(1f).padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                title,
                color = palette.label,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                color = palette.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.SansSerif,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            Modifier.padding(top = 3.dp).size(44.dp),
            contentAlignment = Alignment.Center
        ) {
            if (onTrailingIconClick != null) {
                IconButton(
                    onClick = onTrailingIconClick,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        trailingIcon,
                        contentDescription = title,
                        tint = theme.headerContent,
                        modifier = Modifier.size(30.dp)
                    )
                }
            } else {
                Icon(trailingIcon, contentDescription = title, tint = theme.headerContent, modifier = Modifier.size(38.dp))
            }
            if (showSleepMark) {
                Text(
                    "Zz",
                    Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-3).dp),
                    color = theme.headerContent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (showLockMark) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = theme.headerContent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun SettingsIconTile(
    icon: ImageVector,
    background: Color,
    tint: Color,
    size: Dp = 38.dp,
    iconSize: Dp = 24.dp,
    cornerRadius: Dp = 13.dp
) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(cornerRadius)).background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
internal fun SettingsSingleLineText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color,
    fontSize: TextUnit,
    minFontSize: TextUnit = 10.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    fontFamily: FontFamily = FontFamily.SansSerif
) {
    var renderedFontSize by remember(text, fontSize) { mutableStateOf(fontSize) }
    var lastMeasuredWidth by remember(text, fontSize) { mutableIntStateOf(0) }
    Text(
        text,
        modifier = modifier,
        color = color,
        fontSize = renderedFontSize,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        onTextLayout = { layout ->
            val measuredWidth = layout.size.width
            if (measuredWidth != lastMeasuredWidth) {
                lastMeasuredWidth = measuredWidth
                renderedFontSize = fontSize
            } else if (layout.didOverflowWidth && renderedFontSize > minFontSize) {
                renderedFontSize = (renderedFontSize.value - 1f)
                    .coerceAtLeast(minFontSize.value)
                    .sp
            }
        }
    )
}

@Composable
internal fun SettingsInfoButton(
    title: String,
    description: String,
    dark: Boolean,
    tint: Color,
    buttonSize: Dp = 34.dp,
    iconSize: Dp = 24.dp,
    closeLabel: String = "Close"
) {
    var showInfo by remember { mutableStateOf(false) }
    Box(
        Modifier.size(buttonSize)
            .clickable(role = Role.Button) { showInfo = true }
            .semantics { contentDescription = "$title information" },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Default.Info,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
    if (showInfo) {
        AppAlertDialog(
            onDismissRequest = { showInfo = false },
            containerColor = settingsPalette(dark).card,
            title = { Text(title) },
            text = { Text(description) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(closeLabel) }
            }
        )
    }
}

@Composable
internal fun SettingsInlineLabel(
    label: String,
    description: String?,
    dark: Boolean,
    color: Color,
    tint: Color,
    modifier: Modifier,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    infoButtonSize: Dp = 34.dp,
    infoIconSize: Dp = 24.dp,
    infoCloseLabel: String = "Close"
) {
    val inlineContent = if (description == null) {
        emptyMap()
    } else {
        mapOf(
            "settings-info" to InlineTextContent(
                Placeholder(
                    width = infoButtonSize.value.sp,
                    height = infoButtonSize.value.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                SettingsInfoButton(
                    title = label,
                    description = description,
                    dark = dark,
                    tint = tint,
                    buttonSize = infoButtonSize,
                    iconSize = infoIconSize,
                    closeLabel = infoCloseLabel
                )
            }
        )
    }
    val displayLabel = buildAnnotatedString {
        append(label)
        if (description != null) {
            append(" ")
            appendInlineContent("settings-info", "information")
        }
    }

    Text(
        displayLabel,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        fontFamily = FontFamily.SansSerif,
        inlineContent = inlineContent,
        maxLines = Int.MAX_VALUE,
        softWrap = true,
        overflow = TextOverflow.Clip
    )
}

@Composable
internal fun SettingsPreferenceRow(
    icon: ImageVector,
    label: String,
    iconBackground: Color,
    iconTint: Color,
    labelColor: Color,
    dividerColor: Color,
    dark: Boolean = false,
    infoDescription: String? = null,
    rowMinHeight: Dp = 60.dp,
    rowVerticalPadding: Dp = 0.dp,
    iconSize: Dp = 38.dp,
    iconCornerRadius: Dp = 13.dp,
    leadingSpacing: Dp = 12.dp,
    labelFontSize: TextUnit = 16.sp,
    labelModifier: Modifier = Modifier,
    infoButtonSize: Dp = 34.dp,
    infoIconSize: Dp = 24.dp,
    infoCloseLabel: String = "Close",
    showDivider: Boolean = true,
    control: @Composable RowScope.() -> Unit
) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = rowMinHeight).padding(vertical = rowVerticalPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconTile(icon, iconBackground, iconTint, size = iconSize, cornerRadius = iconCornerRadius)
            Spacer(Modifier.width(leadingSpacing))
            SettingsInlineLabel(
                label = label,
                description = infoDescription,
                dark = dark,
                color = labelColor,
                tint = iconTint,
                modifier = Modifier.weight(1f).then(labelModifier),
                fontSize = labelFontSize,
                fontWeight = FontWeight.SemiBold,
                infoButtonSize = infoButtonSize,
                infoIconSize = infoIconSize,
                infoCloseLabel = infoCloseLabel
            )
            Spacer(Modifier.width(4.dp))
            control()
        }
        if (showDivider) {
            HorizontalDivider(
                Modifier,
                color = dividerColor,
                thickness = 1.dp
            )
        }
    }
}

@Composable
internal fun SettingsDropdown(
    selected: String,
    options: List<String>,
    dark: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier,
    height: Dp = 40.dp,
    cornerRadius: Dp = 11.dp,
    horizontalPadding: Dp = 12.dp,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    arrowSize: Dp = 24.dp,
    enabled: Boolean = true,
    fieldBackground: Color? = null
) {
    var expanded by remember { mutableStateOf(false) }
    val palette = settingsPalette(dark)
    val popupPalette = appPopupPalette(dark)
    BoxWithConstraints(modifier) {
        Row(
            Modifier.fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(cornerRadius))
                .background(fieldBackground ?: palette.controlSurface)
                .border(1.dp, palette.outline, RoundedCornerShape(cornerRadius))
                .clickable(enabled = enabled) { expanded = true }
                .padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsSingleLineText(
                selected,
                Modifier.weight(1f),
                color = ThemeManager.palette(dark).textPrimary,
                fontSize = fontSize,
                fontWeight = fontWeight,
                fontFamily = FontFamily.SansSerif
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = "Choose $selected",
                tint = ThemeManager.palette(dark).textPrimary,
                modifier = Modifier.size(arrowSize)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(maxWidth).background(popupPalette.surface),
            containerColor = popupPalette.surface
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option, color = popupPalette.text) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
internal fun settingsSwitchColors(
    primary: Color = ThemeManager.palette().primary,
    unchecked: Color = ThemeManager.palette().disabled
): SwitchColors {
    val palette = ThemeManager.palette()
    return SwitchDefaults.colors(
        checkedTrackColor = primary,
        checkedThumbColor = palette.onPrimary,
        checkedBorderColor = primary,
        uncheckedTrackColor = unchecked,
        uncheckedBorderColor = unchecked,
        uncheckedThumbColor = palette.surface
    )
}
