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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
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
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    convertLabel: String,
    convertIcon: ImageVector,
    editLabel: String,
    deleteLabel: String,
    onEdit: () -> Unit,
    onAction: (ItemAction) -> Unit,
) {
    ReorderButton(Icons.Default.KeyboardArrowUp, "Move Up", canMoveUp) { onAction(ItemAction.Move(MoveDirection.UP)) }
    ReorderButton(Icons.Default.KeyboardArrowDown, "Move Down", canMoveDown) { onAction(ItemAction.Move(MoveDirection.DOWN)) }

    Box {
        var menuExpanded by remember { mutableStateOf(false) }

        @Composable
        fun MenuItem(
            label: String,
            icon: ImageVector,
            tint: Color = LocalContentColor.current,
            onClick: () -> Unit,
        ) = DropdownMenuItem(
            text = { Text(label, color = tint) },
            onClick = {
                menuExpanded = false
                onClick()
            },
            leadingIcon = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp)) }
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
            MenuItem(convertLabel, convertIcon) { onAction(ItemAction.Convert) }
            MenuItem(editLabel, Icons.Default.Edit, onClick = onEdit)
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

private val INDENT_PER_COLUMN = 6.dp
private val MAX_INDENT = 96.dp
private const val TAB_COLUMNS = 4

private fun indentWidth(indent: String): Dp =
    (INDENT_PER_COLUMN * indent.sumOf { if (it == '\t') TAB_COLUMNS else 1 }).coerceAtMost(MAX_INDENT)

@Composable
fun TodoCard(
    priority: Priority,
    item: TodoItem.Checkbox,
    isHighlighted: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onCheckedChange: (Boolean) -> Unit,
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
                // Sub-tasks are indented in the file; show them stepped in the same way.
                Spacer(modifier = Modifier.width(indentWidth(item.indent)))
                Checkbox(
                    checked = item.checked,
                    onCheckedChange = onCheckedChange,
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
                        .clickable { onCheckedChange(!item.checked) },
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                ItemControls(
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    convertLabel = "Convert to Note",
                    convertIcon = Icons.AutoMirrored.Filled.StickyNote2,
                    editLabel = "Edit Task",
                    deleteLabel = "Delete",
                    onEdit = onEdit,
                    onAction = onAction,
                )
            }
        }
    }
}

@Composable
fun NoteCard(
    item: TodoItem.Note,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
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
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    convertLabel = "Convert to Task",
                    convertIcon = Icons.Default.CheckBox,
                    editLabel = "Edit Note",
                    deleteLabel = "Delete Note",
                    onEdit = onEdit,
                    onAction = onAction,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onEdit)
            )
        }
    }
}
