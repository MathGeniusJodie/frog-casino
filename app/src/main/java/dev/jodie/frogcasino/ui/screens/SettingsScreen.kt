package dev.jodie.frogcasino.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.PointsLocation
import dev.jodie.frogcasino.repository.PointsState
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.storage.StorageConfig
import dev.jodie.frogcasino.ui.FrogCasinoViewModel

private enum class FileStatus(val label: String) {
    FOUND("Found"),
    FOUND_IN_PARENT("In parent folder"),
    MISSING("Missing"),
    UNKNOWN("Unknown"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: FrogCasinoViewModel,
    modifier: Modifier = Modifier
) {
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val rootFiles by viewModel.rootFiles.collectAsStateWithLifecycle()
    val points by viewModel.points.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var customPathInput by remember {
        mutableStateOf((storage.config as? StorageConfig.CustomPath)?.path.orEmpty())
    }

    val openDocumentTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) viewModel.useSafFolder(uri)
    }

    // Before Android 11 a direct path needs the classic storage permission.
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.useCustomPath(customPathInput.trim())
        } else {
            viewModel.notify("Storage permission is needed to use a direct file path")
        }
    }

    fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        val appSettings = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.fromParts("package", context.packageName, null)
        )
        try {
            context.startActivity(appSettings)
        } catch (e: ActivityNotFoundException) {
            // Some devices only offer the list of all apps.
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
        viewModel.notify("Allow access to all files, then tap Set again")
    }

    fun fileStatus(name: String): FileStatus = when (rootFiles?.contains(name)) {
        true -> FileStatus.FOUND
        false -> FileStatus.MISSING
        null -> FileStatus.UNKNOWN
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) }
            )
        }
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
                        SectionLabel("FILE STORAGE BACKING")
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = storage.backend.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Storage type: " + when (storage.config) {
                                StorageConfig.Internal -> "internal app storage"
                                is StorageConfig.Saf -> "picked folder"
                                is StorageConfig.CustomPath -> "direct file path"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Storage Options
            item {
                SettingsCard {
                    Text(
                        text = "Choose Storage Location",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Select your synced vault directory (e.g. RemoteVault or ✅ Toodle folder). " +
                                "Files are re-read whenever you return to the app and before every change.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = { openDocumentTreeLauncher.launch(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pick Folder")
                    }
                    Text(
                        text = "A picked folder can't reach frogpoints.md in its parent folder. " +
                                "If your points live one level up, use a direct file path instead.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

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
                                if (viewModel.hasAllFilesAccess()) {
                                    viewModel.useCustomPath(customPathInput.trim())
                                } else {
                                    requestAllFilesAccess()
                                }
                            },
                            enabled = customPathInput.isNotBlank()
                        ) {
                            Text("Set")
                        }
                    }
                    Text(
                        text = "Needs permission to access all files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    OutlinedButton(
                        onClick = { viewModel.useInternalStorage() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Use Internal App Storage")
                    }
                }
            }

            // File Backing Status Card
            item {
                SettingsCard(spacing = 0.dp) {
                    SectionLabel("BACKING FILES STATUS")
                    Spacer(modifier = Modifier.height(12.dp))

                    if (rootFiles == null) {
                        Text(
                            text = "The storage location couldn't be listed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Priority.entries.forEach { priority ->
                        FileStatusRow(
                            fileName = priority.fileName,
                            status = fileStatus(priority.fileName),
                            label = "${priority.emoji} ${priority.displayName} todos"
                        )
                    }

                    FileStatusRow(
                        fileName = "${DoneArchive.DIRECTORY}/",
                        status = fileStatus(DoneArchive.DIRECTORY),
                        label = "Completed archive folder"
                    )

                    val pointsInParent = (points as? PointsState.Loaded)?.location == PointsLocation.PARENT ||
                            (points as? PointsState.Unreadable)?.location == PointsLocation.PARENT
                    FileStatusRow(
                        fileName = TwirlRepository.FILE_NAME,
                        status = if (pointsInParent) FileStatus.FOUND_IN_PARENT else fileStatus(TwirlRepository.FILE_NAME),
                        label = "Prize wheel total points"
                    )
                }
            }

            // Sample Data & Utilities
            item {
                SettingsCard(spacing = 8.dp) {
                    Text(
                        text = "Actions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Button(
                        onClick = { viewModel.createSampleFiles() },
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
                            viewModel.reloadAll()
                            viewModel.notify("Reloaded all files from disk")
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

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SettingsCard(
    spacing: androidx.compose.ui.unit.Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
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
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content
        )
    }
}

@Composable
private fun FileStatusRow(
    fileName: String,
    status: FileStatus,
    label: String
) {
    val isPresent = status == FileStatus.FOUND || status == FileStatus.FOUND_IN_PARENT
    val tint = if (isPresent) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }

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
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (isPresent) Icons.Default.CheckCircle else Icons.Default.Info,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = status.label,
                color = tint,
                fontSize = 12.sp
            )
        }
    }
}
