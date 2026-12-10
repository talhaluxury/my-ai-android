package com.myai.core.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp

/** The user's message: a soft tinted bubble, right aligned, as wide as its text up to 560dp. */
@Composable
fun UserBubble(text: String, modifier: Modifier = Modifier) {
    val x = MaterialTheme.myAi
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = x.userBubble,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
            modifier = Modifier.widthIn(max = 560.dp),
        ) {
            Text(
                text,
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                color = x.onUserBubble,
            )
        }
    }
}

/** Small 40dp icon button used in the message action row (copy, read aloud, regenerate). */
@Composable
fun MessageAction(icon: ImageVector, description: String, onClick: () -> Unit, active: Boolean = false) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(
            icon,
            contentDescription = description,
            modifier = Modifier.size(19.dp),
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Thumbnail-less chip for a picked image, with a remove button. */
@Composable
fun AttachmentChip(label: String, onRemove: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Rounded.Close, "Remove $label", Modifier.size(16.dp))
        }
    }
}

/**
 * Message input. Rounded container, auto-growing field (max 6 lines), optional attach and mic
 * buttons, and a single round button that is Send when idle and Stop while generating.
 */
@Composable
fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    isGenerating: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "Message MY AI",
    attachments: List<Pair<String, String>> = emptyList(),
    onRemoveAttachment: (String) -> Unit = {},
    onAttach: (() -> Unit)? = null,
    onMic: (() -> Unit)? = null,
    listening: Boolean = false,
    /** attachment id -> stored file path; when present the chip shows a picture preview. */
    attachmentPaths: Map<String, String> = emptyMap(),
    /** True when the attach button is shown but the chat's model cannot read pictures (tap explains why). */
    attachDimmed: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val canSend = value.isNotBlank() || attachments.isNotEmpty()
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = c.surfaceContainerHigh) {
        Column {
            if (attachments.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, top = 10.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    attachments.forEach { (id, label) ->
                        val path = attachmentPaths[id]
                        if (path != null) {
                            Box {
                                AttachmentThumbnail(path, 64.dp)
                                IconButton(
                                    onClick = { onRemoveAttachment(id) },
                                    modifier = Modifier.align(Alignment.TopEnd).size(28.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close, "Remove $label",
                                        Modifier.size(18.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.85f)).padding(2.dp),
                                    )
                                }
                            }
                        } else {
                            AttachmentChip(label) { onRemoveAttachment(id) }
                        }
                    }
                }
            }
            Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                if (onAttach != null) {
                    IconButton(onClick = onAttach, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.AddPhotoAlternate, "Attach image",
                            tint = if (attachDimmed) c.outline else c.onSurfaceVariant,
                        )
                    }
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.weight(1f).padding(horizontal = if (onAttach == null) 14.dp else 4.dp, vertical = 12.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface, textDirection = TextDirection.Content),
                    cursorBrush = SolidColor(c.primary),
                    maxLines = 6,
                    decorationBox = { inner ->
                        Box(Modifier.heightIn(min = 24.dp), contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
                            inner()
                        }
                    },
                )
                if (onMic != null) {
                    val pulse = rememberInfiniteTransition(label = "mic")
                    val a by pulse.animateFloat(
                        1f, if (listening) 0.45f else 1f,
                        infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "micAlpha",
                    )
                    IconButton(onClick = onMic, modifier = Modifier.size(48.dp).alpha(if (listening) a else 1f)) {
                        Icon(
                            Icons.Rounded.Mic,
                            if (listening) "Stop voice input" else "Voice input",
                            tint = if (listening) c.error else c.onSurfaceVariant,
                        )
                    }
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        onClick = if (isGenerating) onStop else onSend,
                        enabled = isGenerating || canSend,
                        shape = CircleShape,
                        color = if (isGenerating || canSend) c.primary else c.surfaceContainerHighest,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (isGenerating) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                                if (isGenerating) "Stop" else "Send",
                                Modifier.size(22.dp),
                                tint = if (isGenerating || canSend) c.onPrimary else c.outline,
                            )
                        }
                    }
                }
            }
        }
    }
}
