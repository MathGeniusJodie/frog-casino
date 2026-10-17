package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.ui.ItemAction
import dev.jodie.frogcasino.ui.theme.color

// Four of these sit side by side on every row, so each is as big as leaves the text room.
private val CONTROL_SIZE = 36.dp

@Composable
private fun ItemControls(
    priority: Priority,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    convertLabel: String,
    convertIcon: ImageVector,
    editLabel: String,
    deleteLabel: String,
    onEdit: () -> Unit,
    onAction: (ItemAction) -> Unit,
) {
    ControlButton(Icons.Default.KeyboardArrowUp, "Move Up", canMoveUp) { onAction(ItemAction.Move(MoveDirection.UP)) }
    ControlButton(Icons.Default.KeyboardArrowDown, "Move Down", canMoveDown) { onAction(ItemAction.Move(MoveDirection.DOWN)) }
    ControlButton(Icons.Default.DeleteOutline, deleteLabel) { onAction(ItemAction.Delete) }

    Box {
        var menuExpanded by remember { mutableStateOf(false) }

        @Composable
        fun MenuItem(label: String, icon: ImageVector, onClick: () -> Unit) = DropdownMenuItem(
            text = { Text(label) },
            onClick = {
                menuExpanded = false
                onClick()
            },
            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
        )

        IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.size(CONTROL_SIZE)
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                for (other in Priority.entries) {
                    if (other == priority) continue
                    IconButton(
                        onClick = {
                            menuExpanded = false
                            onAction(ItemAction.ChangePriority(other))
                        },
                        modifier = Modifier.semantics { contentDescription = "Move to ${other.displayName}" }
                    ) {
                        Text(other.emoji, fontSize = 20.sp)
                    }
                }
            }
            HorizontalDivider()
            MenuItem(convertLabel, convertIcon) { onAction(ItemAction.Convert) }
            MenuItem(editLabel, Icons.Default.Edit, onClick = onEdit)
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(CONTROL_SIZE)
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

@Composable
fun TodoCard(
    priority: Priority,
    item: TodoItem.Checkbox,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onAction: (ItemAction) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(modifier = Modifier.width((INDENT_PER_COLUMN * item.depth).coerceAtMost(MAX_INDENT)))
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
            priority = priority,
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

@Composable
fun NoteCard(
    priority: Priority,
    item: TodoItem.Note,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onAction: (ItemAction) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            // The same end padding as a todo's, so the controls of both line up.
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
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
