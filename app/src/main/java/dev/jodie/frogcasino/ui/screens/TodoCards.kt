package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.ui.ItemAction
import dev.jodie.frogcasino.ui.theme.color

/** Reorder buttons and the overflow menu shared by todo and note cards. */
@Composable
private fun ItemControls(
    priority: Priority,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    convertLabel: String,
    convertIcon: ImageVector,
    deleteLabel: String,
    onAction: (ItemAction) -> Unit,
    onEdit: (() -> Unit)? = null,
) {
    ReorderButton(Icons.Default.KeyboardArrowUp, "Move Up", canMoveUp) { onAction(ItemAction.Move(MoveDirection.UP)) }
    ReorderButton(Icons.Default.KeyboardArrowDown, "Move Down", canMoveDown) { onAction(ItemAction.Move(MoveDirection.DOWN)) }

    Box {
        var menuExpanded by remember { mutableStateOf(false) }

        @Composable
        fun MenuItem(
            label: String,
            icon: ImageVector?,
            enabled: Boolean = true,
            tint: Color = LocalContentColor.current,
            onClick: () -> Unit,
        ) = DropdownMenuItem(
            text = { Text(label, color = tint) },
            onClick = {
                menuExpanded = false
                onClick()
            },
            leadingIcon = icon?.let {
                { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp)) }
            },
            enabled = enabled
        )

        IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "More actions",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            MenuItem("Move to Top", Icons.Default.VerticalAlignTop, enabled = canMoveUp) {
                onAction(ItemAction.Move(MoveDirection.TOP))
            }
            MenuItem("Move to Bottom", Icons.Default.VerticalAlignBottom, enabled = canMoveDown) {
                onAction(ItemAction.Move(MoveDirection.BOTTOM))
            }
            HorizontalDivider()
            Text(
                text = "MOVE TO PRIORITY",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
            Priority.entries.forEach { target ->
                MenuItem("${target.emoji}  ${target.displayName}", icon = null, enabled = target != priority) {
                    onAction(ItemAction.MoveTo(target))
                }
            }
            HorizontalDivider()
            MenuItem(convertLabel, convertIcon) { onAction(ItemAction.Convert) }
            if (onEdit != null) {
                MenuItem("Edit Task", Icons.Default.Edit, onClick = onEdit)
            }
            MenuItem(deleteLabel, Icons.Default.DeleteOutline, tint = MaterialTheme.colorScheme.error) {
                onAction(ItemAction.Delete)
            }
        }
    }
}

@Composable
private fun ReorderButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(28.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.25f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun TodoCard(
    priority: Priority,
    item: TodoItem.Checkbox,
    isHighlighted: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onAction: (ItemAction) -> Unit,
) {
    val containerColor = if (isHighlighted) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    val borderModifier = if (isHighlighted) {
        Modifier.border(2.dp, priority.color, RoundedCornerShape(12.dp))
    } else {
        Modifier
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(borderModifier),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHighlighted) 3.dp else 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isHighlighted) {
                Surface(
                    color = priority.color,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "🎲 FOCUSED TASK",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = item.checked,
                    onCheckedChange = { onToggle() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = priority.color
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (item.checked) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onToggle() },
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                ItemControls(
                    priority = priority,
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    convertLabel = "Convert to Note",
                    convertIcon = Icons.AutoMirrored.Filled.StickyNote2,
                    deleteLabel = "Delete",
                    onAction = onAction,
                    onEdit = onEdit,
                )
            }
        }
    }
}

/**
 * [draft] is the unsaved edit, if any. It is owned by the caller so it survives this card
 * leaving the screen.
 */
@Composable
fun NoteCard(
    priority: Priority,
    item: TodoItem.Note,
    draft: String?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDraftChange: (String?) -> Unit,
    onSave: () -> Unit,
    onAction: (ItemAction) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.StickyNote2,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "NOTE / TEXT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.weight(1f))

                ItemControls(
                    priority = priority,
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    convertLabel = "Convert to Task",
                    convertIcon = Icons.Default.CheckBox,
                    deleteLabel = "Delete Note",
                    onAction = onAction,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            OutlinedTextField(
                value = draft ?: item.text,
                onValueChange = { onDraftChange(it.takeIf { text -> text != item.text }) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Note content / markdown...") },
                minLines = 2,
                maxLines = 10,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                    focusedBorderColor = priority.color
                ),
                textStyle = MaterialTheme.typography.bodyMedium
            )

            if (draft != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Unsaved changes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onDraftChange(null) }) {
                        Text("Revert")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = onSave) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }
        }
    }
}
