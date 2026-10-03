package dev.jodie.frogcasino.ui.screens

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jodie.frogcasino.repository.SpinResult
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TwirlScreen(
    repository: TwirlRepository,
    modifier: Modifier = Modifier,
    autoSpinToken: Int = 0,
    onNavigateToTodos: () -> Unit = {}
) {
    val frogpoints by repository.frogpoints.collectAsState()
    val recentSpins by repository.recentSpins.collectAsState()

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var isSpinning by remember { mutableStateOf(false) }
    val rotationAngle = remember { Animatable(0f) }
    var lastSpinResult by remember { mutableStateOf<SpinResult?>(null) }
    var showEditPointsDialog by remember { mutableStateOf(false) }
    var lastHandledToken by rememberSaveable { mutableIntStateOf(0) }

    val segmentValues = TwirlRepository.SEGMENT_VALUES
    val segmentColors = listOf(
        TwirlSegment1,
        TwirlSegment2,
        TwirlSegment4,
        TwirlSegment8,
        TwirlSegment16,
        TwirlSegment100
    )

    fun startSpin() {
        if (isSpinning) return
        isSpinning = true
        lastSpinResult = null

        scope.launch {
            val targetSegment = Random.nextInt(segmentValues.size)
            // Pointer is at the top (-90 degrees / 270 degrees)
            // Segment i is centered at i * 60 + 30 degrees
            // When wheel rotates by angle A, segment i is at (i * 60 + 30 + A) % 360
            // We want (targetSegment * 60 + 30 + A) % 360 = 270
            // So A = 270 - (targetSegment * 60 + 30) = 240 - targetSegment * 60
            val targetBaseAngle = 240f - (targetSegment * 60f)
            val fullRotations = (5..8).random() * 360f
            val currentRot = rotationAngle.value
            val currentNormalized = ((currentRot % 360f) + 360f) % 360f
            var delta = targetBaseAngle - currentNormalized
            if (delta < 0) delta += 360f
            val finalTargetAngle = currentRot + fullRotations + delta

            rotationAngle.animateTo(
                targetValue = finalTargetAngle,
                animationSpec = tween(
                    durationMillis = 3500,
                    easing = FastOutSlowInEasing
                )
            )

            val result = repository.executeSpin(targetSegment)
            lastSpinResult = result
            isSpinning = false
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    LaunchedEffect(autoSpinToken) {
        if (autoSpinToken > 0 && autoSpinToken != lastHandledToken) {
            lastHandledToken = autoSpinToken
            delay(300)
            startSpin()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Twirl", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { repository.loadTotal() }) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reload Total")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Frogpoints Counter Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "🐸",
                                fontSize = 32.sp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "$frogpoints",
                                fontSize = 44.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = { showEditPointsDialog = true },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit points",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = "TOTAL FROGPOINTS",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Backing file: frogpoints.md",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            // Wheel & Pointer Container
            item {
                Box(
                    modifier = Modifier
                        .size(280.dp)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Wheel Canvas
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .clickable(enabled = !isSpinning) {
                                startSpin()
                            }
                    ) {
                        val canvasSize = size.minDimension
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = canvasSize / 2f

                        rotate(rotationAngle.value, pivot = center) {
                            for (i in segmentValues.indices) {
                                val startAngle = i * 60f
                                drawArc(
                                    color = segmentColors[i],
                                    startAngle = startAngle,
                                    sweepAngle = 60f,
                                    useCenter = true,
                                    size = Size(canvasSize, canvasSize),
                                    topLeft = Offset(center.x - radius, center.y - radius)
                                )
                            }

                            // Draw segment numbers
                            val paint = Paint().apply {
                                color = android.graphics.Color.BLACK
                                textSize = 42f
                                textAlign = Paint.Align.CENTER
                                isFakeBoldText = true
                                isAntiAlias = true
                            }

                            for (i in segmentValues.indices) {
                                val midAngle = Math.toRadians((i * 60f + 30f).toDouble())
                                val textRadius = radius * 0.65f
                                val textX = (center.x + textRadius * cos(midAngle)).toFloat()
                                val textY = (center.y + textRadius * sin(midAngle)).toFloat() + 14f

                                drawContext.canvas.nativeCanvas.drawText(
                                    segmentValues[i].toString(),
                                    textX,
                                    textY,
                                    paint
                                )
                            }

                            // Outer border ring
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.2f),
                                radius = radius,
                                center = center,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 6f)
                            )
                        }

                        // Center Hub
                        drawCircle(
                            color = Color(0xFF2E7D32),
                            radius = 28f,
                            center = center
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 8f,
                            center = center
                        )
                    }

                    // Pointer at the top
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .size(32.dp, 28.dp)
                    ) {
                        val path = Path().apply {
                            moveTo(size.width / 2f, size.height) // tip pointing down
                            lineTo(0f, 0f)
                            lineTo(size.width, 0f)
                            close()
                        }
                        drawPath(path, color = Color(0xFFD32F2F))
                        drawPath(
                            path,
                            color = Color.White,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }

            // Spin Result Banner
            lastSpinResult?.let { result ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "🎉", fontSize = 28.sp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Won +${result.pointsWon} frogpoints!",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "New total: ${result.newTotal} points",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            FilledTonalButton(
                                onClick = onNavigateToTodos,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Back to Todos")
                            }
                        }
                    }
                }
            }

            // Spin Button
            item {
                Button(
                    onClick = { startSpin() },
                    enabled = !isSpinning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(imageVector = Icons.Default.Casino, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSpinning) "SPINNING..." else "SPIN WHEEL",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Recent Spins History
            if (recentSpins.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    ) {
                        Text(
                            text = "Recent Spins",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                items(recentSpins) { spin ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(segmentColors[spin.segmentIndex])
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "+${spin.pointsWon} frogpoints",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "Total: ${spin.newTotal}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Edit Frogpoints Dialog
    if (showEditPointsDialog) {
        var input by remember { mutableStateOf(frogpoints.toString()) }
        AlertDialog(
            onDismissRequest = { showEditPointsDialog = false },
            title = { Text("Edit Frogpoints Total") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Frogpoints") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = input.toLongOrNull() ?: 0L
                        repository.setPoints(parsed)
                        showEditPointsDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditPointsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
