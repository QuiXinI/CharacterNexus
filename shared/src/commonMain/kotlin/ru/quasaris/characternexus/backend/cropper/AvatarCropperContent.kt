package ru.quasaris.characternexus.backend.cropper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.launch
import ru.quasaris.characternexus.backend.AppScaleProvider
import ru.quasaris.characternexus.backend.LocalAppScale
import ru.quasaris.characternexus.ui.PredictiveBackBox

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvatarCropperContent(
    imageBitmap: ImageBitmap,
    onCrop: (ImageBitmap) -> Unit,
    onDismiss: () -> Unit,
) {
    val hazeState: HazeState? = null
    val forceBlurEnabled = false
    val scope = rememberCoroutineScope()
    val imageCropper = rememberImageCropper()
    
    val state = imageCropper.cropState ?: return
    val useHaze = (hazeState != null) && forceBlurEnabled
    var isCropping by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {}
    }

    AppScaleProvider(LocalAppScale.current) {
        PredictiveBackBox(
            onBack = onDismiss,
            modifier = Modifier.fillMaxSize()
        ) { _ ->
            var containerSize by remember { mutableStateOf(IntSize.Zero) }
            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { containerSize = it }
                    .focusRequester(focusRequester)
                    .focusable()
                    .cropperInteractions(state)
                    .onKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            when (keyEvent.key) {
                                Key.PageUp -> {
                                    state.zoomBy(1.15f)
                                    true
                                }
                                Key.PageDown -> {
                                    state.zoomBy(0.85f)
                                    true
                                }
                                Key.Equals, Key.Plus, Key.NumPadEquals, Key.NumPadAdd -> {
                                    state.zoomBy(1.15f)
                                    true
                                }
                                Key.Minus, Key.NumPadSubtract -> {
                                    state.zoomBy(0.85f)
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    }
                    .background(if (useHaze) Color.Black.copy(alpha = 0.0f) else Color.Black)
                    .run {
                        if (useHaze && hazeState != null) {
                            this.hazeEffect(state = hazeState) {
                                style = HazeStyle(
                                    blurRadius = 24.dp,
                                    tints = listOf(HazeTint(Color.Black.copy(alpha = 0.0f)))
                                )
                                inputScale = HazeInputScale.Fixed(0.6f)
                            }
                        } else this
                    }
            ) {
                val maxWidth = with(density) { containerSize.width.toDp() }
                val maxHeight = with(density) { containerSize.height.toDp() }
                val isWide = maxWidth > maxHeight
                val sidePanelWidth = 140.dp.coerceAtLeast(maxWidth * 0.08f)

                // Bottom Layer: Full-screen Image, Crop Circle, interactions, and full-screen dark overlay
                ImageCropperPreview(
                    image = imageBitmap,
                    state = state,
                    modifier = Modifier.fillMaxSize()
                )

                // Top Layer: UI Controls Overlay
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Color.Transparent.copy(alpha = 0.0f),
                    topBar = {
                        CenterAlignedTopAppBar(
                            title = { Text("Кадрирование", style = MaterialTheme.typography.titleMedium, color = Color.White) },
                            navigationIcon = {
                                IconButton(onClick = onDismiss) {
                                    Icon(Icons.Default.Close, contentDescription = "Отмена", tint = Color.White)
                                }
                            },
                            actions = {
                                TextButton(
                                    enabled = !isCropping,
                                    onClick = {
                                        if (isCropping) return@TextButton
                                        isCropping = true
                                        scope.launch {
                                            try {
                                                val result = imageCropper.cropImage(imageBitmap)
                                                if (result is ImageCropResult.Success) {
                                                    onCrop(result.bitmap)
                                                }
                                            } finally {
                                                isCropping = false
                                            }
                                        }
                                    }
                                ) {
                                    Text("Готово", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = Color.Transparent.copy(alpha = 0.0f),
                                titleContentColor = Color.White,
                                navigationIconContentColor = Color.White,
                                actionIconContentColor = Color.White
                            )
                        )
                    }
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                    ) {
                        if (isWide) {
                            // DESKTOP / WIDE MODE:
                            // Left Panel: Vertical Zoom Slider Column (stretching vertically, ~8% of screen width, min 140dp)
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .width(sidePanelWidth)
                                    .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                                shape = RoundedCornerShape(20.dp),
                                color = Color.Black.copy(alpha = 0.4f)
                            ) {
                                DesktopVerticalZoomSlider(
                                    zoom = state.zoom,
                                    minZoom = state.minZoom,
                                    maxZoom = state.maxZoom,
                                    onZoomChange = { state.setZoom(it) },
                                    modifier = Modifier.fillMaxHeight()
                                )
                            }

                            // Right Panel: Vertical Action Buttons Column (stretching vertically, 4 buttons filling height)
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .width(sidePanelWidth)
                                    .padding(end = 16.dp, top = 8.dp, bottom = 8.dp),
                                shape = RoundedCornerShape(20.dp),
                                color = Color.Black.copy(alpha = 0.4f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CropperButtonItem(
                                        onClick = { state.rotateCCW() },
                                        icon = Icons.AutoMirrored.Filled.RotateLeft,
                                        contentDescription = "Влево",
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    CropperButtonItem(
                                        onClick = { state.rotateCW() },
                                        icon = Icons.AutoMirrored.Filled.RotateRight,
                                        contentDescription = "Вправо",
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    CropperButtonItem(
                                        onClick = { state.flipVertical() },
                                        icon = Icons.Default.Flip,
                                        contentDescription = "Отразить Г",
                                        rotation = 90f,
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                    CropperButtonItem(
                                        onClick = { state.flipHorizontal() },
                                        icon = Icons.Default.Flip,
                                        contentDescription = "Отразить В",
                                        modifier = Modifier.weight(1f).fillMaxWidth()
                                    )
                                }
                            }
                        } else {
                            // MOBILE / TALL MODE:
                            // Bottom Panel: Horizontal Slider + Horizontal Row of 4 buttons (filling width with weight)
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                shape = RoundedCornerShape(20.dp),
                                color = Color.Black.copy(alpha = 0.4f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    HorizontalZoomSlider(
                                        zoom = state.zoom,
                                        minZoom = state.minZoom,
                                        maxZoom = state.maxZoom,
                                        onZoomChange = { state.setZoom(it) },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(56.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CropperButtonItem(
                                            onClick = { state.rotateCCW() },
                                            icon = Icons.AutoMirrored.Filled.RotateLeft,
                                            contentDescription = "Влево",
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                        )
                                        CropperButtonItem(
                                            onClick = { state.rotateCW() },
                                            icon = Icons.AutoMirrored.Filled.RotateRight,
                                            contentDescription = "Вправо",
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                        )
                                        CropperButtonItem(
                                            onClick = { state.flipVertical() },
                                            icon = Icons.Default.Flip,
                                            contentDescription = "Отразить Г",
                                            rotation = 90f,
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                        )
                                        CropperButtonItem(
                                            onClick = { state.flipHorizontal() },
                                            icon = Icons.Default.Flip,
                                            contentDescription = "Отразить В",
                                            modifier = Modifier.weight(1f).fillMaxHeight()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopVerticalZoomSlider(
    zoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .padding(vertical = 12.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "${(zoom * 100).toInt()}%",
            style = MaterialTheme.typography.titleSmall,
            color = Color.White
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            VerticalSlider(
                value = zoom,
                onValueChange = onZoomChange,
                valueRange = minZoom..maxZoom,
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
            )
        }

        Text(
            text = "Обрезка",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.8f)
        )
    }
}

@Composable
fun VerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    activeTrackColor: Color = MaterialTheme.colorScheme.primary,
    inactiveTrackColor: Color = Color.White.copy(alpha = 0.3f),
    thumbColor: Color = Color.White
) {
    val coercedValue = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = if (valueRange.endInclusive == valueRange.start) {
        0f
    } else {
        (coercedValue - valueRange.start) / (valueRange.endInclusive - valueRange.start)
    }

    Box(
        modifier = modifier
            .pointerInput(valueRange) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val y = change.position.y.coerceIn(0f, size.height.toFloat())
                    val newFraction = 1f - (y / size.height.toFloat())
                    val newValue = valueRange.start + newFraction * (valueRange.endInclusive - valueRange.start)
                    onValueChange(newValue.coerceIn(valueRange.start, valueRange.endInclusive))
                }
            }
            .pointerInput(valueRange) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull() ?: continue
                        if (pointer.pressed) {
                            val y = pointer.position.y.coerceIn(0f, size.height.toFloat())
                            val newFraction = 1f - (y / size.height.toFloat())
                            val newValue = valueRange.start + newFraction * (valueRange.endInclusive - valueRange.start)
                            onValueChange(newValue.coerceIn(valueRange.start, valueRange.endInclusive))
                            pointer.consume()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxHeight()
                .width(6.dp)
        ) {
            val trackWidth = size.width
            val trackHeight = size.height

            // Inactive track
            drawRoundRect(
                color = inactiveTrackColor,
                topLeft = Offset(0f, 0f),
                size = Size(trackWidth, trackHeight),
                cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
            )

            // Active track (from thumb position to bottom)
            val thumbCenterY = trackHeight * (1f - fraction)
            drawRoundRect(
                color = activeTrackColor,
                topLeft = Offset(0f, thumbCenterY),
                size = Size(trackWidth, trackHeight - thumbCenterY),
                cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
            )
        }

        // Thumb
        var trackHeight by remember { mutableFloatStateOf(0f) }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .onSizeChanged { trackHeight = it.height.toFloat() }
        ) {
            val thumbY = if (trackHeight > 0f) trackHeight * (1f - fraction) else 0f
            val thumbSize = 22.dp

            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .offset(y = with(LocalDensity.current) { (thumbY - thumbSize.toPx() / 2f).toDp() })
                    .background(thumbColor, shape = RoundedCornerShape(50))
            )
        }
    }
}

@Composable
fun HorizontalZoomSlider(
    zoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Обрезка",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.8f)
        )
        Slider(
            value = zoom,
            onValueChange = onZoomChange,
            valueRange = minZoom..maxZoom,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
            )
        )
        Text(
            text = "${(zoom * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.width(48.dp)
        )
    }
}

@Composable
fun CropperButtonItem(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    rotation: Float = 0f
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.2f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = contentDescription,
                modifier = Modifier
                    .size(28.dp)
                    .run { if (rotation != 0f) this.rotate(rotation) else this },
                tint = Color.White
            )
        }
    }
}
