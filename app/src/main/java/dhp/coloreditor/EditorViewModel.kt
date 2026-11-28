package dhp.coloreditor

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dhp.coloreditor.engine.ColorChannel
import dhp.coloreditor.engine.ColorEngine
import dhp.coloreditor.engine.HslAdjustment
import dhp.coloreditor.engine.HueRange
import dhp.coloreditor.engine.ImageUtils
import dhp.coloreditor.engine.MaskEngine
import dhp.coloreditor.engine.MaskMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class EditorTab(val label: String) {
    ADJUST("Adjust"),
    RANGE("Range"),
    MASK("Mask")
}

data class EditorUiState(
    val sourceUri: Uri? = null,
    val previewBitmap: Bitmap? = null,
    val cpuProcessedBitmap: Bitmap? = null,
    val selectedChannel: ColorChannel = ColorChannel.BLUES,
    val selectedTab: EditorTab = EditorTab.ADJUST,
    val adjustments: Map<ColorChannel, HslAdjustment> =
        ColorChannel.entries.associateWith { HslAdjustment() },
    val ranges: Map<ColorChannel, HueRange> =
        ColorChannel.entries.associateWith { HueRange.defaultFor(it) },
    val maskMode: MaskMode = MaskMode.FULL,
    val maskBitmap: Bitmap? = null,
    val showMaskOverlay: Boolean = false,
    val separatorY: Float = 0.48f,
    val separatorFeather: Float = 0.08f,
    val separatorInvert: Boolean = false,
    val autoTolerance: Float = 0.45f,
    val autoTopConnectedOnly: Boolean = true,
    val brushRadius: Float = 0.07f,
    val brushErase: Boolean = false,
    val isEyedropperActive: Boolean = false,
    val isComparingOriginal: Boolean = false,
    val isExporting: Boolean = false,
    val exportMessage: String? = null
)

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    val colorEngine = ColorEngine(application)
    private val maskEngine = MaskEngine()

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private var maskJob: Job? = null
    private var cpuRenderJob: Job? = null

    fun loadImage(uri: Uri) {
        viewModelScope.launch {
            val preview = ImageUtils.loadOrientedBitmap(getApplication(), uri, maxEdgePx = 1440)
            if (preview != null) {
                _uiState.update {
                    EditorUiState(
                        sourceUri = uri,
                        previewBitmap = preview
                    )
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    scheduleCpuPreviewRender()
                }
            }
        }
    }

    fun selectChannel(channel: ColorChannel) {
        _uiState.update { it.copy(selectedChannel = channel) }
        if (_uiState.value.maskMode == MaskMode.AUTO_DETECT) {
            refreshAutoMask()
        }
    }

    fun selectTab(tab: EditorTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun updateCurrentHsl(hueShift: Float? = null, saturation: Float? = null, luminance: Float? = null) {
        _uiState.update { state ->
            val ch = state.selectedChannel
            val prev = state.adjustments[ch] ?: HslAdjustment()
            val updated = prev.copy(
                hueShift = hueShift ?: prev.hueShift,
                saturation = saturation ?: prev.saturation,
                luminance = luminance ?: prev.luminance
            )
            state.copy(adjustments = state.adjustments + (ch to updated))
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            scheduleCpuPreviewRender()
        }
    }

    fun updateCurrentRange(innerHalfWidth: Float, feather: Float) {
        _uiState.update { state ->
            val ch = state.selectedChannel
            val prev = state.ranges[ch] ?: HueRange.defaultFor(ch)
            val updated = prev.copy(
                innerHalfWidth = innerHalfWidth.coerceIn(5f, 60f),
                feather = feather.coerceIn(5f, 60f)
            )
            state.copy(ranges = state.ranges + (ch to updated))
        }
        if (_uiState.value.maskMode == MaskMode.AUTO_DETECT) {
            refreshAutoMask()
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            scheduleCpuPreviewRender()
        }
    }

    fun resetCurrentChannel() {
        _uiState.update { state ->
            val ch = state.selectedChannel
            state.copy(
                adjustments = state.adjustments + (ch to HslAdjustment()),
                ranges = state.ranges + (ch to HueRange.defaultFor(ch))
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            scheduleCpuPreviewRender()
        }
    }

    fun resetAll() {
        _uiState.update { state ->
            state.copy(
                adjustments = ColorChannel.entries.associateWith { HslAdjustment() },
                ranges = ColorChannel.entries.associateWith { HueRange.defaultFor(it) },
                maskMode = MaskMode.FULL,
                maskBitmap = null,
                showMaskOverlay = false
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            scheduleCpuPreviewRender()
        }
    }

    fun setMaskMode(mode: MaskMode) {
        _uiState.update {
            it.copy(
                maskMode = mode,
                showMaskOverlay = mode != MaskMode.FULL
            )
        }
        when (mode) {
            MaskMode.FULL -> {
                _uiState.update { it.copy(maskBitmap = null) }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) scheduleCpuPreviewRender()
            }
            MaskMode.SEPARATOR -> refreshSeparatorMask()
            MaskMode.AUTO_DETECT -> refreshAutoMask()
            MaskMode.BRUSH -> {
                val bmp = _uiState.value.previewBitmap ?: return
                val existing = _uiState.value.maskBitmap
                if (existing == null) {
                    _uiState.update {
                        it.copy(maskBitmap = maskEngine.createEmptyMask(bmp.width, bmp.height, filled = false))
                    }
                }
            }
        }
    }

    fun toggleMaskOverlay() {
        _uiState.update { it.copy(showMaskOverlay = !it.showMaskOverlay) }
    }

    fun updateSeparator(y: Float? = null, feather: Float? = null, invert: Boolean? = null) {
        _uiState.update { state ->
            state.copy(
                separatorY = (y ?: state.separatorY).coerceIn(0.05f, 0.95f),
                separatorFeather = (feather ?: state.separatorFeather).coerceIn(0.005f, 0.25f),
                separatorInvert = invert ?: state.separatorInvert
            )
        }
        refreshSeparatorMask()
    }

    fun updateAutoDetect(tolerance: Float? = null, topConnectedOnly: Boolean? = null) {
        _uiState.update { state ->
            state.copy(
                autoTolerance = (tolerance ?: state.autoTolerance).coerceIn(0.1f, 1.0f),
                autoTopConnectedOnly = topConnectedOnly ?: state.autoTopConnectedOnly
            )
        }
        refreshAutoMask()
    }

    fun setBrushOptions(radius: Float? = null, erase: Boolean? = null) {
        _uiState.update { state ->
            state.copy(
                brushRadius = (radius ?: state.brushRadius).coerceIn(0.02f, 0.20f),
                brushErase = erase ?: state.brushErase
            )
        }
    }

    fun applyBrushStroke(normalizedPoints: List<Offset>) {
        val state = _uiState.value
        val currentMask = state.maskBitmap ?: return
        val updated = maskEngine.applyBrushStroke(
            mask = currentMask,
            normalizedPoints = normalizedPoints,
            normalizedRadius = state.brushRadius,
            erase = state.brushErase
        )
        _uiState.update { it.copy(maskBitmap = updated) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            scheduleCpuPreviewRender()
        }
    }

    fun toggleEyedropper() {
        _uiState.update { it.copy(isEyedropperActive = !it.isEyedropperActive) }
    }

    /**
     * Photoshop-style Targeted Adjustment Tool:
     * Samples the pixel at normalized coordinates ([nx], [ny]) and auto-selects the nearest chromatic channel.
     */
    fun pickColorAt(nx: Float, ny: Float) {
        val bmp = _uiState.value.previewBitmap ?: return
        val px = (nx * (bmp.width - 1)).toInt().coerceIn(0, bmp.width - 1)
        val py = (ny * (bmp.height - 1)).toInt().coerceIn(0, bmp.height - 1)
        val argb = bmp.getPixel(px, py)
        val hsl = FloatArray(3)
        ColorEngine.rgbToHsl(
            ((argb ushr 16) and 0xFF) / 255f,
            ((argb ushr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
            hsl
        )
        val channel = if (hsl[1] < 0.08f) ColorChannel.MASTER else ColorChannel.nearestChromatic(hsl[0])
        _uiState.update {
            it.copy(
                selectedChannel = channel,
                isEyedropperActive = false
            )
        }
        if (_uiState.value.maskMode == MaskMode.AUTO_DETECT) {
            refreshAutoMask()
        }
    }

    fun setComparingOriginal(comparing: Boolean) {
        _uiState.update { it.copy(isComparingOriginal = comparing) }
    }

    fun exportToGallery() {
        val state = _uiState.value
        val uri = state.sourceUri ?: return
        if (state.isExporting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, exportMessage = null) }
            val fullRes = ImageUtils.loadOrientedBitmap(getApplication(), uri, maxEdgePx = 4096)
            if (fullRes == null) {
                _uiState.update { it.copy(isExporting = false, exportMessage = "Could not load full-resolution photo") }
                return@launch
            }
            val processed = colorEngine.processBitmap(
                source = fullRes,
                adjustments = state.adjustments,
                ranges = state.ranges,
                maskBitmap = state.maskBitmap
            )
            if (fullRes !== processed) fullRes.recycle()

            val result = ImageUtils.saveToGallery(getApplication(), processed)
            processed.recycle()

            _uiState.update {
                it.copy(
                    isExporting = false,
                    exportMessage = result.fold(
                        onSuccess = { "Saved to Pictures/ColorStudio" },
                        onFailure = { e -> "Save failed: ${e.message}" }
                    )
                )
            }
        }
    }

    fun clearExportMessage() {
        _uiState.update { it.copy(exportMessage = null) }
    }

    private fun refreshSeparatorMask() {
        val bmp = _uiState.value.previewBitmap ?: return
        maskJob?.cancel()
        maskJob = viewModelScope.launch {
            val state = _uiState.value
            val mask = maskEngine.createSeparatorMask(
                width = bmp.width / 2,
                height = bmp.height / 2,
                splitY = state.separatorY,
                feather = state.separatorFeather,
                invert = state.separatorInvert
            )
            _uiState.update { it.copy(maskBitmap = mask) }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) scheduleCpuPreviewRender()
        }
    }

    private fun refreshAutoMask() {
        val bmp = _uiState.value.previewBitmap ?: return
        maskJob?.cancel()
        maskJob = viewModelScope.launch {
            delay(40)
            val state = _uiState.value
            val ch = state.selectedChannel
            val rng = state.ranges[ch] ?: HueRange.defaultFor(ch)
            val mask = maskEngine.autoDetectMask(
                source = bmp,
                targetChannel = ch,
                range = rng,
                tolerance = state.autoTolerance,
                topConnectedOnly = state.autoTopConnectedOnly
            )
            _uiState.update { it.copy(maskBitmap = mask) }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) scheduleCpuPreviewRender()
        }
    }

    private fun scheduleCpuPreviewRender() {
        val bmp = _uiState.value.previewBitmap ?: return
        cpuRenderJob?.cancel()
        cpuRenderJob = viewModelScope.launch {
            delay(35)
            val state = _uiState.value
            val rendered = colorEngine.processBitmap(
                source = bmp,
                adjustments = state.adjustments,
                ranges = state.ranges,
                maskBitmap = state.maskBitmap
            )
            _uiState.update { it.copy(cpuProcessedBitmap = rendered) }
        }
    }
}
