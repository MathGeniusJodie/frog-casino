package dev.jodie.frogcasino.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.storage.StorageBackend
import dev.jodie.frogcasino.storage.StorageManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    storageManager: StorageManager,
    onStorageChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentBackend by storageManager.currentBackend.collectAsState()
    var customPathInput by remember { mutableStateOf(storageManager.getCustomPath() ?: "") }
    var snackbarMessage by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // SAF folder picker launcher
    val openDocumentTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            storageManager.setSafUri(uri)
            onStorageChanged()
            snackbarMessage = "Folder selected: ${uri.lastPathSegment}"
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Storage Backend Info
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "FILE STORAGE BACKING",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = currentBackend.getDisplayName(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Storage type: ${storageManager.getStorageType().uppercase()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Storage Options
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Choose Storage Location",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Select your synced vault directory (e.g. RemoteVault or ✅ Toodle folder) to sync markdown files in real time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Button 1: SAF Picker
                        Button(
                            onClick = { openDocumentTreeLauncher.launch(null) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pick Folder via Android SAF")
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        // Custom Path Input
                        Text(
                            text = "Or Enter Direct File Path:",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = customPathInput,
                                onValueChange = { customPathInput = it },
                                placeholder = { Text("/sdcard/Documents/RemoteVault/✅ Toodle") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (customPathInput.isNotBlank()) {
                                        storageManager.setCustomPath(customPathInput.trim())
                                        onStorageChanged()
                                        snackbarMessage = "Custom path saved"
                                    }
                                },
                                enabled = customPathInput.isNotBlank()
                            ) {
                                Text("Set")
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                        // Reset to App Internal Storage
                        OutlinedButton(
                            onClick = {
                                storageManager.resetToInternal()
                                onStorageChanged()
                                snackbarMessage = "Reset to internal app storage"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Use Internal App Storage")
                        }
                    }
                }
            }

            // File Backing Status Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "BACKING FILES STATUS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Priority.entries.forEach { priority ->
                            FileStatusRow(
                                fileName = priority.fileName,
                                exists = currentBackend.exists(priority.fileName),
                                label = "${priority.emoji} ${priority.displayName} todos"
                            )
                        }

                        FileStatusRow(
                            fileName = "toodle_done/",
                            exists = currentBackend.exists("toodle_done") || currentBackend.listFiles("toodle_done").isNotEmpty(),
                            label = "Completed archive folder"
                        )

                        FileStatusRow(
                            fileName = "frogpoints.md",
                            exists = currentBackend.exists("frogpoints.md") || currentBackend.exists("../frogpoints.md"),
                            label = "Prize wheel total points"
                        )
                    }
                }
            }

            // Sample Data & Utilities
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Actions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        Button(
                            onClick = {
                                createSampleFiles(currentBackend)
                                onStorageChanged()
                                snackbarMessage = "Sample files created!"
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Initialize Sample Files")
                        }

                        OutlinedButton(
                            onClick = {
                                onStorageChanged()
                                snackbarMessage = "Reloaded all files from disk"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Reload All Files")
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            snackbarMessage = null
        }
    }
}

@Composable
fun FileStatusRow(
    fileName: String,
    exists: Boolean,
    label: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = fileName,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (exists) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Found",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Synced",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Not found",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Missing",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    fontSize = 12.sp
                )
            }
        }
    }
}

fun createSampleFiles(backend: StorageBackend) {
    if (!backend.exists("toodle_urgent.md")) {
        backend.writeText(
            "toodle_urgent.md",
            "- [ ] test frog casino on android\n- [ ] stretch\n- [ ] backup work computer\n"
        )
    }
    if (!backend.exists("toodle_frog.md")) {
        backend.writeText(
            "toodle_frog.md",
            "- [ ] deep work session\n- [ ] write song lyrics\n"
        )
    }
    if (!backend.exists("toodle_normal.md")) {
        backend.writeText(
            "toodle_normal.md",
            "- [ ] water plants\n- [ ] grocery shopping\n- [ ] clean desk\n"
        )
    }
    if (!backend.exists("toodle_snail.md")) {
        backend.writeText(
            "toodle_snail.md",
            "- [ ] reorganize bookshelf\n- [ ] sort old bookmarks\n"
        )
    }
    if (!backend.exists("frogpoints.md")) {
        backend.writeText("frogpoints.md", "42\n")
    }
}
