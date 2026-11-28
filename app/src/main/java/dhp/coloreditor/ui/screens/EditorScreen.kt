package dhp.coloreditor.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.HorizontalSplit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dhp.coloreditor.EditorTab
import dhp.coloreditor.EditorUiState
import dhp.coloreditor.EditorViewModel
import dhp.coloreditor.engine.ColorChannel
import dhp.coloreditor.engine.HslAdjustment
import dhp.coloreditor.engine.HueRange
import dhp.coloreditor.engine.MaskMode
import dhp.coloreditor.ui.components.ColorChannelChips
import dhp.coloreditor.ui.components.GradientSlider
import dhp.coloreditor.ui.components.HueRangeEditor
import dhp.coloreditor.ui.components.QuickMaskOverlay
import dhp.coloreditor.ui.components.SeparatorOverlay
import dhp.coloreditor.ui.components.formatSignedDegrees
import dhp.coloreditor.ui.components.formatSignedPercent
import kotlin.math.roundToInt

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.exportMessage) {
        val msg = state.exportMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearExportMessage()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Expressive Floating Top Bar
            EditorTopBar(
                state = state,
                onBack = onBack,
                onToggleEyedropper = viewModel::toggleEyedropper,
                onToggleMaskOverlay = viewModel::toggleMaskOverlay,
                onCompareChange = viewModel::setComparingOriginal,
                onResetAll = viewModel::resetAll,
                onExport = viewModel::exportToGallery
            )

            // Image Preview Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = state.previewBitmap
                if (bmp != null) {
                    val aspect = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                    val shader = remember(viewModel) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            viewModel.colorEngine.createRuntimeShader()
                        } else null
                    }
                    val displayBmp = remember(bmp, state.cpuProcessedBitmap, state.isComparingOriginal) {
                        val target = if (!state.isComparingOriginal &&
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                            state.cpuProcessedBitmap != null
                        ) {
                            state.cpuProcessedBitmap!!
                        } else {
                            bmp
                        }
                        target.asImageBitmap()
                    }

                    val pendingStroke = remember { mutableStateListOf<Offset>() }

                    Box(
                        modifier = Modifier
                            .aspectRatio(aspect)
                            .clip(RoundedCornerShape(20.dp))
                    ) {
                        Image(
                            bitmap = displayBmp,
                            contentDescription = "Edited Photo",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (!state.isComparingOriginal &&
                                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        shader != null
                                    ) {
                                        renderEffect = viewModel.colorEngine
                                            .configureShaderAndCreateEffect(
                                                shader = shader,
                                                adjustments = state.adjustments,
                                                ranges = state.ranges,
                                                maskBitmap = state.maskBitmap,
                                                canvasWidth = size.width,
                                                canvasHeight = size.height
                                            )
                                            .asComposeRenderEffect()
                                    }
                                }
                        )

                        QuickMaskOverlay(
                            maskBitmap = state.maskBitmap,
                            visible = state.showMaskOverlay && !state.isComparingOriginal
                        )

                        if (state.maskMode == MaskMode.SEPARATOR && !state.isComparingOriginal) {
                            SeparatorOverlay(
                                splitYFraction = state.separatorY,
                                inverted = state.separatorInvert,
                                onSplitYChange = { y -> viewModel.updateSeparator(y = y) }
                            )
                        }

                        // Eyedropper tap overlay
                        if (state.isEyedropperActive) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        detectTapGestures { offset ->
                                            viewModel.pickColorAt(
                                                offset.x / size.width.toFloat(),
                                                offset.y / size.height.toFloat()
                                            )
                                        }
                                    }
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = "Tap any color in the photo to target it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        } else if (state.maskMode == MaskMode.BRUSH && !state.isComparingOriginal) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(state.brushRadius, state.brushErase) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                pendingStroke.clear()
                                                pendingStroke.add(
                                                    Offset(
                                                        (start.x / size.width).coerceIn(0f, 1f),
                                                        (start.y / size.height).coerceIn(0f, 1f)
                                                    )
                                                )
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val pt = Offset(
                                                    (change.position.x / size.width).coerceIn(0f, 1f),
                                                    (change.position.y / size.height).coerceIn(0f, 1f)
                                                )
                                                pendingStroke.add(pt)
                                                if (pendingStroke.size >= 4) {
                                                    viewModel.applyBrushStroke(pendingStroke.toList())
                                                    pendingStroke.clear()
                                                    pendingStroke.add(pt)
                                                }
                                            },
                                            onDragEnd = {
                                                if (pendingStroke.isNotEmpty()) {
                                                    viewModel.applyBrushStroke(pendingStroke.toList())
                                                    pendingStroke.clear()
                                                }
                                            }
                                        )
                                    }
                            )
                        }
                    }
                }
            }

            // Bottom Control Panel (Material 3 Expressive Sheet)
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Column(modifier = Modifier.padding(top = 10.dp, bottom = 12.dp)) {
                    ColorChannelChips(
                        selectedChannel = state.selectedChannel,
                        adjustments = state.adjustments,
                        onSelectChannel = viewModel::selectChannel
                    )

                    Spacer(Modifier.height(8.dp))

                    // Expressive Pill Tab Selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        EditorTab.entries.forEach { tab ->
                            val selected = tab == state.selectedTab
                            Surface(
                                onClick = { viewModel.selectTab(tab) },
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    AnimatedContent(
                        targetState = state.selectedTab,
                        label = "tabContent",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .padding(horizontal = 18.dp)
                    ) { tab ->
                        when (tab) {
                            EditorTab.ADJUST -> AdjustTabContent(
                                channel = state.selectedChannel,
                                adjustment = state.adjustments[state.selectedChannel] ?: HslAdjustment(),
                                onUpdateHsl = viewModel::updateCurrentHsl,
                                onResetChannel = viewModel::resetCurrentChannel
                            )
                            EditorTab.RANGE -> RangeTabContent(
                                channel = state.selectedChannel,
                                range = state.ranges[state.selectedChannel]
                                    ?: HueRange.defaultFor(state.selectedChannel),
                                onRangeChange = viewModel::updateCurrentRange
                            )
                            EditorTab.MASK -> MaskTabContent(
                                state = state,
                                onSelectMode = viewModel::setMaskMode,
                                onUpdateSeparator = viewModel::updateSeparator,
                                onUpdateAuto = viewModel::updateAutoDetect,
                                onUpdateBrush = viewModel::setBrushOptions
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp)
        )
    }
}

@Composable
private fun EditorTopBar(
    state: EditorUiState,
    onBack: () -> Unit,
    onToggleEyedropper: () -> Unit,
    onToggleMaskOverlay: () -> Unit,
    onCompareChange: (Boolean) -> Unit,
    onResetAll: () -> Unit,
    onExport: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleEyedropper) {
                    Icon(
                        Icons.Rounded.Colorize,
                        contentDescription = "Pick Color",
                        tint = if (state.isEyedropperActive) {
                            MaterialTheme.colorScheme.primary
                        } else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleMaskOverlay,
                    enabled = state.maskMode != MaskMode.FULL
                ) {
                    Icon(
                        Icons.Rounded.Layers,
                        contentDescription = "Toggle Mask View",
                        tint = if (state.showMaskOverlay) {
                            Color(0xFFFF6E9C)
                        } else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onCompareChange(!state.isComparingOriginal) }) {
                    Icon(
                        Icons.Rounded.Compare,
                        contentDescription = "Before / After",
                        tint = if (state.isComparingOriginal) {
                            MaterialTheme.colorScheme.primary
                        } else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onResetAll) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reset All")
                }
            }
        }

        Button(
            onClick = onExport,
            enabled = !state.isExporting,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            if (state.isExporting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save")
            }
        }
    }
}

@Composable
private fun AdjustTabContent(
    channel: ColorChannel,
    adjustment: HslAdjustment,
    onUpdateHsl: (hue: Float?, sat: Float?, lum: Float?) -> Unit,
    onResetChannel: () -> Unit
) {
    val hueSpectrum = listOf(
        Color.Cyan, Color.Blue, Color.Magenta, Color.Red, Color.Yellow, Color.Green, Color.Cyan
    )
    val channelAccent = if (channel == ColorChannel.MASTER) Color(0xFF7C4DFF) else channel.swatchColor

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GradientSlider(
            label = "Density / Saturation",
            value = adjustment.saturation,
            valueRange = -1f..1f,
            gradientColors = listOf(Color(0xFF555555), Color(0xFF888888), channelAccent),
            valueFormatter = ::formatSignedPercent,
            onValueChange = { onUpdateHsl(null, it, null) }
        )

        GradientSlider(
            label = "Hue Shift",
            value = adjustment.hueShift,
            valueRange = -180f..180f,
            gradientColors = hueSpectrum,
            valueFormatter = ::formatSignedDegrees,
            onValueChange = { onUpdateHsl(it, null, null) }
        )

        GradientSlider(
            label = "Luminance",
            value = adjustment.luminance,
            valueRange = -1f..1f,
            gradientColors = listOf(Color(0xFF141414), Color(0xFF7D7D7D), Color(0xFFF5F5F5)),
            valueFormatter = ::formatSignedPercent,
            onValueChange = { onUpdateHsl(null, null, it) }
        )

        if (!adjustment.isIdentity) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onResetChannel) {
                    Text("Reset ${channel.label}")
                }
            }
        }
    }
}

@Composable
private fun RangeTabContent(
    channel: ColorChannel,
    range: HueRange,
    onRangeChange: (Float, Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        HueRangeEditor(
            channel = channel,
            range = range,
            onRangeChange = onRangeChange
        )
    }
}

@Composable
private fun MaskTabContent(
    state: EditorUiState,
    onSelectMode: (MaskMode) -> Unit,
    onUpdateSeparator: (y: Float?, feather: Float?, invert: Boolean?) -> Unit,
    onUpdateAuto: (tolerance: Float?, topConnectedOnly: Boolean?) -> Unit,
    onUpdateBrush: (radius: Float?, erase: Boolean?) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val icons = mapOf(
                MaskMode.FULL to Icons.Rounded.Fullscreen,
                MaskMode.SEPARATOR to Icons.Rounded.HorizontalSplit,
                MaskMode.AUTO_DETECT to Icons.Rounded.AutoAwesome,
                MaskMode.BRUSH to Icons.Rounded.Brush
            )
            MaskMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.maskMode == mode,
                    onClick = { onSelectMode(mode) },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(
                            imageVector = icons[mode]!!,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (state.maskMode) {
            MaskMode.FULL -> {
                Text(
                    text = "Adjustments apply to the entire photo based on your selected color channel & hue range.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            MaskMode.SEPARATOR -> {
                GradientSlider(
                    label = "Edge Softness (Feather)",
                    value = state.separatorFeather,
                    valueRange = 0.005f..0.25f,
                    gradientColors = listOf(Color(0xFF424457), Color(0xFFFFD54F)),
                    valueFormatter = { "${(it * 100f).roundToInt()}%" },
                    onValueChange = { onUpdateSeparator(null, it, null) }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.separatorInvert) "Editing Below Line" else "Editing Above Line",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Button(
                        onClick = { onUpdateSeparator(null, null, !state.separatorInvert) },
                        shape = CircleShape
                    ) {
                        Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Flip Side")
                    }
                }
            }
            MaskMode.AUTO_DETECT -> {
                GradientSlider(
                    label = "Detection Tolerance",
                    value = state.autoTolerance,
                    valueRange = 0.1f..1.0f,
                    gradientColors = listOf(Color(0xFF424457), MaterialTheme.colorScheme.primary),
                    valueFormatter = { "${(it * 100f).roundToInt()}%" },
                    onValueChange = { onUpdateAuto(it, null) }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sky Isolation (Top-Connected)", style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "Excludes matching colors at the bottom (e.g. water or clothes)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.autoTopConnectedOnly,
                        onCheckedChange = { onUpdateAuto(null, it) }
                    )
                }
            }
            MaskMode.BRUSH -> {
                GradientSlider(
                    label = "Brush Size",
                    value = state.brushRadius,
                    valueRange = 0.02f..0.20f,
                    gradientColors = listOf(Color(0xFF424457), Color(0xFFFF6E9C)),
                    valueFormatter = { "${(it * 100f).roundToInt()}%" },
                    onValueChange = { onUpdateBrush(it, null) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = !state.brushErase,
                        onClick = { onUpdateBrush(null, false) },
                        label = { Text("Paint (Include)") }
                    )
                    FilterChip(
                        selected = state.brushErase,
                        onClick = { onUpdateBrush(null, true) },
                        label = { Text("Erase (Protect)") }
                    )
                }
            }
        }
    }
}
