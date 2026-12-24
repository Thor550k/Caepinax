package com.caelivern.caepinax.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.icons.CartoGlyph
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.CaepinaxSurfaceDefaults
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.surface.caepinaxSurface
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope

@Composable
fun CaepinaxScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 36.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.accentHeading,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = tokens.secondaryInk
            )
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun CaepinaxSubScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clip(CaepinaxSurfaceDefaults.CardShape)
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.CenterStart
        ) {
            CartoGlyph(
                symbol = CartoSymbol.Back,
                tint = tokens.accentText,
                size = 26.dp,
                describe = true
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.accentHeading,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = tokens.secondaryInk
            )
        }
    }
}

@Composable
fun CaepinaxSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    Text(
        text = text.uppercase(),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        color = tokens.accentText,
        modifier = modifier.padding(top = 8.dp, bottom = 4.dp)
    )
}

@Composable
fun SettingsNavigationCard(
    symbol: CartoSymbol,
    title: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .caepinaxSurface()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(36.dp),
            contentAlignment = Alignment.Center
        ) {
            CartoGlyph(
                symbol = symbol,
                tint = tokens.accentGraphic,
                size = 24.dp,
                describe = false
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 8.dp)
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.primaryInk
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = tokens.secondaryInk
            )
        }
        CartoGlyph(
            symbol = CartoSymbol.ChevronRight,
            tint = tokens.secondaryInk,
            size = 20.dp,
            describe = false
        )
    }
}

@Composable
fun CaepinaxRadioCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .caepinaxSurface(active = selected)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.primaryInk
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = tokens.secondaryInk
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = tokens.accentGraphic,
                unselectedColor = tokens.secondaryInk
            )
        )
    }
}

@Composable
fun CaepinaxToggleCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .caepinaxSurface(active = checked)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.primaryInk
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = tokens.secondaryInk
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = tokens.onAccentSurface,
                checkedTrackColor = tokens.accentSurface,
                uncheckedThumbColor = tokens.secondaryInk,
                uncheckedTrackColor = tokens.trackColor
            )
        )
    }
}

@Composable
fun CaepinaxPanel(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .caepinaxSurface(active = active)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
fun CaepinaxOptionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean? = null
) {
    val tokens = LocalCaepinaxTheme.current
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { if (selected != null) this.selected = selected }
    ) {
        Text(
            text = text,
            fontWeight = if (selected == true) FontWeight.Bold else FontWeight.SemiBold,
            color = if (enabled) tokens.accentText else tokens.secondaryInk.copy(alpha = 0.5f)
        )
    }
}

@Composable
fun CaepinaxTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    limit: Int = 40,
    placeholder: String? = null
) {
    val tokens = LocalCaepinaxTheme.current
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(limit)) },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = tokens.secondaryInk) } },
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = tokens.primaryInk,
            unfocusedTextColor = tokens.primaryInk,
            focusedLabelColor = tokens.accentText,
            unfocusedLabelColor = tokens.secondaryInk,
            focusedBorderColor = tokens.accentText,
            unfocusedBorderColor = tokens.secondaryInk.copy(alpha = 0.5f),
            cursorColor = tokens.accentText
        )
    )
}

@Composable
fun CaepinaxStatusPill(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    useMapHudSurface: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    SafeFontScope {
        val visualModifier = if (useMapHudSurface) {
            Modifier.caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.PillShape)
        } else {
            Modifier.caepinaxSurface(shape = CaepinaxSurfaceDefaults.PillShape)
        }
        if (onClick != null) {
            Box(
                modifier = modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(role = Role.Button, onClick = onClick),
                contentAlignment = Alignment.CenterStart
            ) {
                StatusPillBody(
                    label = label,
                    dotColor = dotColor,
                    modifier = visualModifier.heightIn(min = 38.dp)
                )
            }
        } else {
            StatusPillBody(
                label = label,
                dotColor = dotColor,
                modifier = modifier.then(visualModifier)
            )
        }
    }
}

@Composable
private fun StatusPillBody(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = tokens.primaryInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CaepinaxSwatchPreview(
    color: Color,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.5.dp, tokens.primaryInk.copy(alpha = 0.35f), CircleShape)
    )
}

@Composable
fun CaepinaxEmptyStateCard(
    symbol: CartoSymbol,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val tokens = LocalCaepinaxTheme.current
    CaepinaxPanel(modifier = modifier) {
        CartoGlyph(
            symbol = symbol,
            tint = tokens.accentGraphic,
            size = 32.dp,
            describe = false
        )
        Text(
            text = title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = tokens.primaryInk
        )
        Text(
            text = description,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = tokens.secondaryInk
        )
        if (actionLabel != null && onAction != null) {
            CaepinaxOptionButton(text = actionLabel, onClick = onAction)
        }
    }
}
