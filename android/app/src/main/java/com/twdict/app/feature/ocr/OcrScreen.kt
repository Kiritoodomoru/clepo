package com.twdict.app.feature.ocr

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.twdict.app.core.tts.TaiwanTtsEngine
import com.twdict.app.core.ui.WordLookupBottomSheet
import com.twdict.app.feature.reader.SegmentedToken
import com.twdict.app.feature.reader.TextSegmenter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class OcrUiState(
    val bitmap: Bitmap? = null,
    val boxes: List<OcrTextBox> = emptyList(),
    val selectedBoxIndex: Int? = null,
    val segmentedWords: List<SegmentedToken> = emptyList(),
    val isScanning: Boolean = false,
    val errorMessage: String? = null,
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
            // Immediately open lookup sheet for the first recognized word in the tapped box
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

    var showLiveCamera by remember { mutableStateOf(false) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            showLiveCamera = true
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            showLiveCamera = false
            viewModel.clearScan()
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                val bmp = OfflineChineseOcr.decodeBitmapFromUri(context, uri)
                if (bmp != null) {
                    viewModel.scanBitmap(bmp)
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Surface(tonalElevation = 2.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = "Offline Chinese OCR",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            if (hasCameraPermission) {
                                viewModel.clearScan()
                                showLiveCamera = true
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Camera")
                    }
                    FilledTonalButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery")
                    }
                }
            }
        }

        if (showLiveCamera && hasCameraPermission) {
            LiveCameraCapturePane(
                onBitmapCaptured = { bmp ->
                    showLiveCamera = false
                    viewModel.scanBitmap(bmp)
                },
                onCancel = { showLiveCamera = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        } else if (state.bitmap == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Point your camera at a Taiwan menu, street sign, or book—or pick a screenshot from Gallery.\n\n100% on-device ML Kit Chinese OCR (works in Airplane Mode).",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val bmp = state.bitmap!!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Captured/Picked Image with Tappable Bounding Boxes Overlay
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
                                        viewModel.onBoxTapped(hitIdx)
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
                            text = "Tap a bounding box or word below to look up:",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        OutlinedButton(onClick = viewModel::clearScan) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Reset")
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
                                modifier = Modifier.clickable { viewModel.lookupWord(tok.text) },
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
private fun LiveCameraCapturePane(
    onBitmapCaptured: (Bitmap) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val imageCapture = remember { ImageCapture.Builder().build() }
    var captureError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener(
                        {
                            runCatching {
                                val cameraProvider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                cameraProvider.unbindAll()
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    imageCapture,
                                )
                            }.onFailure { exc ->
                                captureError = "Camera unavailable: ${exc.message}"
                            }
                        },
                        ContextCompat.getMainExecutor(ctx),
                    )
                    previewView
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        captureError?.let { err ->
            Text(
                text = err,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    imageCapture.takePicture(
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                try {
                                    val rawBmp = image.toBitmap()
                                    val rotated = OfflineChineseOcr.rotateBitmap(rawBmp, image.imageInfo.rotationDegrees)
                                    onBitmapCaptured(rotated)
                                } catch (t: Throwable) {
                                    captureError = "Failed to decode frame: ${t.message}"
                                } finally {
                                    image.close()
                                }
                            }

                            override fun onError(exception: ImageCaptureException) {
                                captureError = "Capture error: ${exception.message}"
                            }
                        },
                    )
                },
                modifier = Modifier.weight(2f),
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Capture & Scan")
            }
        }
    }
}
