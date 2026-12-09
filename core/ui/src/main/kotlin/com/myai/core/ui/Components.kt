package com.myai.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The MY AI mark: a rounded tile with a gradient and a spark. Pure vector, no image asset. */
@Composable
fun MyAiLogo(size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(c.primary, c.primary.copy(alpha = 0.65f)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.onPrimary, modifier = Modifier.size(size * 0.55f))
    }
}

/** Where answers are computed. Derived from the model's source, never a hidden global switch. */
enum class AiMode { OFFLINE, ONLINE }

private data class ModeStyle(val label: String, val icon: ImageVector, val fg: Color, val bg: Color)

@Composable
private fun modeStyle(mode: AiMode): ModeStyle {
    val x = MaterialTheme.myAi
    return when (mode) {
        AiMode.OFFLINE -> ModeStyle("On device", Icons.Rounded.PhoneAndroid, x.offline, x.offlineContainer)
        AiMode.ONLINE -> ModeStyle("Your server", Icons.Rounded.Cloud, x.online, x.onlineContainer)
    }
}

/** Small read-only pill showing the current mode. Pass [onClick] to make it open a picker. */
@Composable
fun ModeChip(mode: AiMode, modifier: Modifier = Modifier, label: String? = null, onClick: (() -> Unit)? = null) {
    val s = modeStyle(mode)
    val base = modifier.clip(CircleShape).background(s.bg)
    Row(
        (if (onClick != null) base.clickable(onClick = onClick) else base)
            .heightIn(min = 28.dp)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(s.icon, null, tint = s.fg, modifier = Modifier.size(14.dp))
        Text(label ?: s.label, style = MaterialTheme.typography.labelMedium, color = s.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Two-option segmented control for the offline/online choice. Used in the model picker, the Models
 * screen and Settings. [onlineHint] is shown under the control when online is selected or unavailable.
 */
@Composable
fun ModeSelector(
    selected: AiMode,
    onSelect: (AiMode) -> Unit,
    modifier: Modifier = Modifier,
    onlineEnabled: Boolean = true,
    onlineHint: String? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ModeSegment(AiMode.OFFLINE, selected == AiMode.OFFLINE, true, { onSelect(AiMode.OFFLINE) }, Modifier.weight(1f))
            ModeSegment(AiMode.ONLINE, selected == AiMode.ONLINE, onlineEnabled, { onSelect(AiMode.ONLINE) }, Modifier.weight(1f))
        }
        if (onlineHint != null) {
            Text(onlineHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ModeSegment(mode: AiMode, isSelected: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val s = modeStyle(mode)
    val bg = if (isSelected) MaterialTheme.colorScheme.surfaceContainerLowest else Color.Transparent
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        isSelected -> s.fg
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(11.dp),
        color = bg,
        shadowElevation = if (isSelected) 1.dp else 0.dp,
        modifier = modifier
            .heightIn(min = 44.dp)
            .semantics { role = Role.Tab; selected = isSelected },
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(s.icon, null, tint = fg, modifier = Modifier.size(18.dp))
            Text(s.label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
        }
    }
}

// ---------- Settings building blocks ----------

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Rounded card that groups related rows. Put [SettingsDivider] between rows. */
@Composable
fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Column(content = content) }
}

@Composable
fun SettingsDivider() = HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun SettingsSwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SettingsSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps)
    }
}

/** Single-choice pills, e.g. theme or language. Each pill is at least 40dp high. */
@Composable
fun <T> ChoicePills(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Surface(
                onClick = { onSelect(value) },
                shape = CircleShape,
                color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.heightIn(min = 40.dp).semantics { role = Role.RadioButton; this.selected = on },
            ) {
                Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
