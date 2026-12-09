package com.myai.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * One selectable model. Shared by the in-chat picker and the Models screen so both look identical.
 * [details] is a short "size · quantisation" style line; [trailing] is for screen-specific actions
 * such as delete.
 */
@Composable
fun ModelCard(
    name: String,
    details: String,
    mode: AiMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supportsImages: Boolean = false,
    badge: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics { role = Role.RadioButton; this.selected = selected },
        shape = MaterialTheme.shapes.large,
        color = if (selected) c.primaryContainer.copy(alpha = 0.55f) else c.surfaceContainerLow,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) c.primary else c.outlineVariant),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ModeChip(mode)
                    if (supportsImages) Tag("Images")
                    if (badge != null) Tag(badge, highlight = true)
                }
            }
            Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) c.primary else c.outline,
                modifier = Modifier.padding(horizontal = 8.dp).size(22.dp),
            )
            trailing?.invoke()
        }
    }
}

@Composable
fun Tag(text: String, highlight: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Text(
        text,
        Modifier
            .clip(CircleShape)
            .background(if (highlight) c.primaryContainer else c.surfaceContainerHighest)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        style = MaterialTheme.typography.labelMedium,
        color = if (highlight) c.onPrimaryContainer else c.onSurfaceVariant,
    )
}
