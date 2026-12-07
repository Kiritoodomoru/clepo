package com.twdict.app.feature.ocr

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.twdict.app.core.db.DictionaryEntry
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.UserDataRepository
import com.twdict.app.core.db.WordFolderEntity
import com.twdict.app.core.phonetics.PinyinFormatter
import com.twdict.app.core.tts.TaiwanTtsEngine
import com.twdict.app.core.ui.WordLookupBottomSheet
import com.twdict.app.feature.reader.SegmentedToken
import com.twdict.app.feature.reader.TextSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

private val PlecoReticleGreen = Color(0xFF00E600)
private const val LIVE_RETICLE_CENTER_X = 0.5f
private const val LIVE_RETICLE_CENTER_Y = 0.36f

data class OcrUiState(
    // Live Pleco-style OCR state
    val liveDetectedText: String? = null,
    val liveEntry: DictionaryEntry? = null,
    val isLivePaused: Boolean = false,
    val spanLines: Boolean = false,
    // Still-photo (Gallery) OCR state
    val bitmap: Bitmap? = null,
    val boxes: List<OcrTextBox> = emptyList(),
    val selectedBoxIndex: Int? = null,
    val segmentedWords: List<SegmentedToken> = emptyList(),
    val isScanning: Boolean = false,
    val errorMessage: String? = null,
    // Bottom sheet lookup state
    val lookupToken: String? = null,
    val lookupEntries: List<DictionaryEntry> = emptyList(),
    val folders: List<WordFolderEntity> = emptyList(),
    val savedHeadwords: Set<String> = emptySet(),
)

class OcrViewModel(
    private val dictionaryRepository: DictionaryRepository,
    private val userDataRepository: UserDataRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(OcrUiState())
    private var lastLiveQuery: String? = null

    val uiState: StateFlow<OcrUiState> = combine(
        _state,
        userDataRepository.folders,
        userDataRepository.savedHeadwords,
    ) { base, folders, savedSet ->
        base.copy(folders = folders, savedHeadwords = savedSet)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OcrUiState(),
    )

    fun onLiveRoiRecognized(rawText: String?) {
        if (_state.value.isLivePaused) return
        val cleaned = rawText?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (cleaned == lastLiveQuery && _state.value.liveDetectedText != null) return
        lastLiveQuery = cleaned

        viewModelScope.launch {
            val matched = findBestLiveMatch(cleaned)
            val displayHanzi = matched?.headword ?: cleaned.take(1)
            _state.value = _state.value.copy(
                liveDetectedText = displayHanzi,
                liveEntry = matched,
            )
        }
    }

    private suspend fun findBestLiveMatch(text: String): DictionaryEntry? {
        val maxLen = minOf(text.length, 4)
        for (len in maxLen downTo 1) {
            val candidate = text.substring(0, len)
            val hits = dictionaryRepository.getEntriesByHeadword(candidate)
            if (hits.isNotEmpty()) {
                return hits.first()
            }
        }
        return null
    }

    fun toggleLivePause() {
        val nextPaused = !_state.value.isLivePaused
        if (!nextPaused) {
            lastLiveQuery = null
        }
        _state.value = _state.value.copy(isLivePaused = nextPaused)
    }

    fun toggleSpanLines() {
        lastLiveQuery = null
        _state.value = _state.value.copy(spanLines = !_state.value.spanLines)
    }

    fun scanBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                bitmap = bitmap,
                boxes = emptyList(),
                selectedBoxIndex = null,
                segmentedWords = emptyList(),
                isScanning = true,
                errorMessage = null,
            )
            runCatching {
                val boxes = OfflineChineseOcr.recognizeBitmap(bitmap)
                val fullText = boxes.joinToString("\n") { it.text }
                val tokens = TextSegmenter.segment(fullText, dictionaryRepository).filter { it.isCjk }
                boxes to tokens
            }.onSuccess { (boxes, tokens) ->
                _state.value = _state.value.copy(
                    boxes = boxes,
                    segmentedWords = tokens,
                    isScanning = false,
                    errorMessage = if (boxes.isEmpty()) "No Traditional Chinese text detected in this image." else null,
                )
            }.onFailure { exc ->
                _state.value = _state.value.copy(
                    isScanning = false,
                    errorMessage = "OCR failed: ${exc.message ?: exc.javaClass.simpleName}",
                )
            }
        }
    }

    fun onBoxTapped(index: Int) {
        val box = _state.value.boxes.getOrNull(index) ?: return
        _state.value = _state.value.copy(selectedBoxIndex = index)
        viewModelScope.launch {
            val tokens = TextSegmenter.segment(box.text, dictionaryRepository).filter { it.isCjk }
            _state.value = _state.value.copy(segmentedWords = tokens)
            val firstWord = tokens.firstOrNull { it.entry != null } ?: tokens.firstOrNull()
            if (firstWord != null) {
                lookupWord(firstWord.text)
            }
        }
    }

    fun lookupWord(word: String) {
        viewModelScope.launch {
            val entries = dictionaryRepository.getEntriesByHeadword(word)
            _state.value = _state.value.copy(
                lookupToken = word,
                lookupEntries = entries,
            )
        }
    }

    fun dismissLookup() {
        _state.value = _state.value.copy(lookupToken = null, lookupEntries = emptyList())
    }

    fun clearScan() {
        _state.value = _state.value.copy(
            bitmap = null,
            boxes = emptyList(),
            selectedBoxIndex = null,
            segmentedWords = emptyList(),
            errorMessage = null,
        )
    }

    fun saveEntryToFolder(entry: DictionaryEntry, folderId: Long) {
        viewModelScope.launch {
            userDataRepository.saveEntry(entry, folderId = folderId)
        }
    }

    class Factory(
        private val dictionaryRepository: DictionaryRepository,
        private val userDataRepository: UserDataRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OcrViewModel(dictionaryRepository, userDataRepository) as T
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OcrScreen(
    viewModel: OcrViewModel,
    ttsEngine: TaiwanTtsEngine,
    onOpenFullDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    // Automatically request camera permission when opening the OCR tab so live OCR starts right away
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.Main) {
                val bmp = OfflineChineseOcr.decodeBitmapFromUri(context, uri)
                if (bmp != null) {
                    viewModel.scanBitmap(bmp)
                }
            }
        }
    }

    if (state.bitmap != null) {
        // Still-photo Gallery OCR mode
        GalleryPhotoOcrView(
            state = state,
            onBackToLive = viewModel::clearScan,
            onPickAnother = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onBoxTapped = viewModel::onBoxTapped,
            onWordTapped = viewModel::lookupWord,
            modifier = modifier,
        )
    } else if (!hasCameraPermission) {
        // Permission prompt fallback
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = PlecoReticleGreen,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "Allow Camera access for live Pleco-style OCR — point at any Traditional Chinese text to see live Hanzi, Pinyin, and definitions.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.9f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Enable Camera")
                    }
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    ) {
                        Text("Pick Photo", color = Color.White)
                    }
                }
            }
        }
    } else {
        // Full-bleed Pleco-style Live Camera OCR
        PlecoLiveOcrView(
            state = state,
            ttsEngine = ttsEngine,
            onLiveRoiRecognized = viewModel::onLiveRoiRecognized,
            onTogglePause = viewModel::toggleLivePause,
            onToggleSpanLines = viewModel::toggleSpanLines,
            onOpenGallery = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onOpenLiveEntryLookup = { headword -> viewModel.lookupWord(headword) },
            modifier = modifier,
        )
    }

    val lookupTok = state.lookupToken
    if (lookupTok != null) {
        WordLookupBottomSheet(
            tokenText = lookupTok,
            entries = state.lookupEntries,
            folders = state.folders,
            savedHeadwords = state.savedHeadwords,
            ttsEngine = ttsEngine,
            onSaveToFolder = viewModel::saveEntryToFolder,
            onOpenFullDetail = onOpenFullDetail,
            onDismiss = viewModel::dismissLookup,
        )
    }
}

@Composable
private fun PlecoLiveOcrView(
    state: OcrUiState,
    ttsEngine: TaiwanTtsEngine,
    onLiveRoiRecognized: (String?) -> Unit,
    onTogglePause: () -> Unit,
    onToggleSpanLines: () -> Unit,
    onOpenGallery: () -> Unit,
    onOpenLiveEntryLookup: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var torchEnabled by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val latestPaused by rememberUpdatedState(state.isLivePaused)
    val latestSpanLines by rememberUpdatedState(state.spanLines)
    val latestCallback by rememberUpdatedState(onLiveRoiRecognized)

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val isAnalyzing = remember { AtomicBoolean(false) }
    val lastAnalyzeMs = remember { AtomicLong(0L) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            analysisExecutor.shutdown()
        }
    }

    fun triggerFocusOnReticle() {
        val cam = cameraRef ?: return
        val pv = previewViewRef ?: return
        if (pv.width <= 0 || pv.height <= 0) return
        val point = pv.meteringPointFactory.createPoint(
            pv.width * LIVE_RETICLE_CENTER_X,
            pv.height * LIVE_RETICLE_CENTER_Y,
        )
        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val fullWidthPx = with(density) { maxWidth.toPx() }
        val fullHeightPx = with(density) { maxHeight.toPx() }
        val reticleWidthDp = if (state.spanLines) 196.dp else 88.dp
        val reticleHeightDp = if (state.spanLines) 76.dp else 64.dp
        val reticleWidthPx = with(density) { reticleWidthDp.toPx() }
        val reticleHeightPx = with(density) { reticleHeightDp.toPx() }

        // 1. Live CameraX Preview + continuous ROI ImageAnalysis
        AndroidView(
            factory = { ctx ->
                val pv = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
                previewViewRef = pv

                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                cameraProviderFuture.addListener(
                    {
                        runCatching {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = pv.surfaceProvider
                            }
                            val imageAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()

                            imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                try {
                                    val now = System.currentTimeMillis()
                                    if (latestPaused ||
                                        now - lastAnalyzeMs.get() < 260L ||
                                        !isAnalyzing.compareAndSet(false, true)
                                    ) {
                                        return@setAnalyzer
                                    }
                                    lastAnalyzeMs.set(now)
                                    try {
                                        val rawBitmap = imageProxy.toBitmap()
                                        val rotated = OfflineChineseOcr.rotateBitmap(
                                            rawBitmap,
                                            imageProxy.imageInfo.rotationDegrees,
                                        )
                                        if (rotated !== rawBitmap && !rawBitmap.isRecycled) {
                                            rawBitmap.recycle()
                                        }
                                        val span = latestSpanLines
                                        val widthRatio = if (span) 0.56f else 0.28f
                                        val heightRatio = if (span) 0.14f else 0.11f
                                        val detected = runBlocking {
                                            OfflineChineseOcr.recognizeRoi(
                                                frameBitmap = rotated,
                                                centerXRatio = LIVE_RETICLE_CENTER_X,
                                                centerYRatio = LIVE_RETICLE_CENTER_Y,
                                                widthRatio = widthRatio,
                                                heightRatio = heightRatio,
                                                spanLines = span,
                                            )
                                        }
                                        if (!rotated.isRecycled) {
                                            rotated.recycle()
                                        }
                                        latestCallback(detected)
                                    } finally {
                                        isAnalyzing.set(false)
                                    }
                                } catch (_: Throwable) {
                                    isAnalyzing.set(false)
                                } finally {
                                    imageProxy.close()
                                }
                            }

                            cameraProvider.unbindAll()
                            cameraRef = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                imageAnalysis,
                            )
                        }.onFailure { exc ->
                            cameraError = "Camera unavailable: ${exc.message}"
                        }
                    },
                    ContextCompat.getMainExecutor(ctx),
                )
                pv
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val cam = cameraRef ?: return@detectTapGestures
                        val pv = previewViewRef ?: return@detectTapGestures
                        val point = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(point)
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()
                        cam.cameraControl.startFocusAndMetering(action)
                    }
                },
        )

        // 2. Green Pleco Targeting Reticle + Corner Handles + Center '+' Crosshair
        val reticleCenterX = fullWidthPx * LIVE_RETICLE_CENTER_X
        val reticleCenterY = fullHeightPx * LIVE_RETICLE_CENTER_Y
        val reticleLeft = reticleCenterX - reticleWidthPx / 2f
        val reticleTop = reticleCenterY - reticleHeightPx / 2f

        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.5.dp.toPx()
            val dotRadius = 5.5.dp.toPx()
            val crossHalf = 10.dp.toPx()

            // Green targeting box
            drawRect(
                color = PlecoReticleGreen,
                topLeft = Offset(reticleLeft, reticleTop),
                size = Size(reticleWidthPx, reticleHeightPx),
                style = Stroke(width = strokePx),
            )

            // 4 green corner handle dots
            val corners = listOf(
                Offset(reticleLeft, reticleTop),
                Offset(reticleLeft + reticleWidthPx, reticleTop),
                Offset(reticleLeft, reticleTop + reticleHeightPx),
                Offset(reticleLeft + reticleWidthPx, reticleTop + reticleHeightPx),
            )
            corners.forEach { corner ->
                drawCircle(
                    color = PlecoReticleGreen,
                    radius = dotRadius,
                    center = corner,
                )
            }

            // Center green '+' crosshair
            drawLine(
                color = PlecoReticleGreen,
                start = Offset(reticleCenterX - crossHalf, reticleCenterY),
                end = Offset(reticleCenterX + crossHalf, reticleCenterY),
                strokeWidth = strokePx,
            )
            drawLine(
                color = PlecoReticleGreen,
                start = Offset(reticleCenterX, reticleCenterY - crossHalf),
                end = Offset(reticleCenterX, reticleCenterY + crossHalf),
                strokeWidth = strokePx,
            )
        }

        // 3. Live Recognized Hanzi Pill Directly Above the Green Reticle (just like Pleco)
        val detectedBadge = state.liveDetectedText
        if (!detectedBadge.isNullOrEmpty()) {
            val badgeTopDp = with(density) { (reticleTop - 42.dp.toPx()).coerceAtLeast(56.dp.toPx()).toDp() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = badgeTopDp)
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = detectedBadge,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }

        // 4. Top Translucent Bar (Clepo + Torch + Gallery Photo)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.52f))
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Clepo",
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        val next = !torchEnabled
                        torchEnabled = next
                        cameraRef?.cameraControl?.enableTorch(next)
                    },
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "Toggle Flash",
                        tint = if (torchEnabled) PlecoReticleGreen else Color.White,
                    )
                }
                IconButton(onClick = onOpenGallery) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Pick Photo from Gallery",
                        tint = Color.White,
                    )
                }
            }
        }

        // 5. Bottom Translucent Live Definition Panel + Pleco Action Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
        ) {
            cameraError?.let { err ->
                Text(
                    text = err,
                    color = Color(0xFFFF8A80),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            // Semi-transparent Definition Panel (Hanzi + Pinyin/Zhuyin + Definition)
            val entry = state.liveEntry
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.74f))
                    .clickable(enabled = entry != null || state.liveDetectedText != null) {
                        val target = entry?.headword ?: state.liveDetectedText
                        if (!target.isNullOrBlank()) {
                            onOpenLiveEntryLookup(target)
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (entry != null) {
                    val pinyinMarked = remember(entry.pinyinNumbered) {
                        PinyinFormatter.parseNumbered(entry.pinyinNumbered).joinToString(" ") { it.text }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.headword,
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (entry.isMoedictOverride) {
                            Text(
                                text = "TW",
                                color = PlecoReticleGreen,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        IconButton(
                            onClick = { ttsEngine.speak(entry.headword) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Pronounce",
                                tint = Color.White,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Text(
                        text = buildString {
                            append(pinyinMarked)
                            if (entry.zhuyin.isNotBlank()) {
                                append("  ·  ")
                                append(entry.zhuyin)
                            }
                        },
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = entry.definitions.joinToString("; "),
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (!state.liveDetectedText.isNullOrBlank()) {
                    Text(
                        text = state.liveDetectedText,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "No exact dictionary entry found — tap to search.",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp,
                    )
                } else {
                    Text(
                        text = "Point the green box at Traditional Chinese text",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Hanzi, Pinyin, 注音, and definitions appear live right here.",
                        color = Color.White.copy(alpha = 0.56f),
                        fontSize = 13.sp,
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

            // Bottom Pleco-style Control Bar: focus | pause | span lines
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlecoControlButton(
                    icon = Icons.Default.CenterFocusStrong,
                    label = "focus",
                    active = false,
                    onClick = { triggerFocusOnReticle() },
                )
                PlecoControlButton(
                    icon = if (state.isLivePaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    label = if (state.isLivePaused) "resume" else "pause",
                    active = state.isLivePaused,
                    onClick = onTogglePause,
                )
                PlecoControlButton(
                    icon = Icons.AutoMirrored.Filled.WrapText,
                    label = "span lines",
                    active = state.spanLines,
                    onClick = onToggleSpanLines,
                )
            }
        }
    }
}

@Composable
private fun PlecoControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (active) PlecoReticleGreen else Color.White
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(28.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 13.sp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GalleryPhotoOcrView(
    state: OcrUiState,
    onBackToLive: () -> Unit,
    onPickAnother: () -> Unit,
    onBoxTapped: (Int) -> Unit,
    onWordTapped: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bmp = state.bitmap ?: return
    Column(modifier = modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBackToLive) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Live OCR")
                }
                Text(
                    text = "Photo OCR",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onPickAnother) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Pick another photo")
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val aspect = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2.0f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect),
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Scanned image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )

                val boxColor = MaterialTheme.colorScheme.primary
                val selectedBoxColor = Color(0xFFFF6D00)

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(state.boxes, bmp) {
                            detectTapGestures { tapOffset ->
                                val fitScale = minOf(
                                    size.width / bmp.width.toFloat(),
                                    size.height / bmp.height.toFloat(),
                                )
                                val dx = (size.width - bmp.width * fitScale) / 2f
                                val dy = (size.height - bmp.height * fitScale) / 2f
                                val imgX = (tapOffset.x - dx) / fitScale
                                val imgY = (tapOffset.y - dy) / fitScale

                                val hitIdx = state.boxes.indexOfFirst { box ->
                                    imgX >= box.bounds.left - 16 &&
                                        imgX <= box.bounds.right + 16 &&
                                        imgY >= box.bounds.top - 16 &&
                                        imgY <= box.bounds.bottom + 16
                                }
                                if (hitIdx >= 0) {
                                    onBoxTapped(hitIdx)
                                }
                            }
                        },
                ) {
                    val fitScale = minOf(
                        size.width / bmp.width.toFloat(),
                        size.height / bmp.height.toFloat(),
                    )
                    val dx = (size.width - bmp.width * fitScale) / 2f
                    val dy = (size.height - bmp.height * fitScale) / 2f

                    state.boxes.forEachIndexed { idx, box ->
                        val isSelected = idx == state.selectedBoxIndex
                        val strokeCol = if (isSelected) selectedBoxColor else boxColor
                        val topLeft = Offset(
                            x = dx + box.bounds.left * fitScale,
                            y = dy + box.bounds.top * fitScale,
                        )
                        val rectSize = Size(
                            width = box.bounds.width() * fitScale,
                            height = box.bounds.height() * fitScale,
                        )
                        drawRect(
                            color = strokeCol.copy(alpha = 0.16f),
                            topLeft = topLeft,
                            size = rectSize,
                        )
                        drawRect(
                            color = strokeCol,
                            topLeft = topLeft,
                            size = rectSize,
                            style = Stroke(width = if (isSelected) 5f else 3f),
                        )
                    }
                }

                if (state.isScanning) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            state.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (state.segmentedWords.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Tap a box or word to look up:",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedButton(onClick = onBackToLive) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Live OCR")
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.segmentedWords.forEach { tok ->
                        Surface(
                            color = if (tok.entry != null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.clickable { onWordTapped(tok.text) },
                        ) {
                            Text(
                                text = tok.text,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
