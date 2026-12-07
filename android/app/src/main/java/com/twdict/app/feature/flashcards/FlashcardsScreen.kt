package com.twdict.app.feature.flashcards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.twdict.app.core.db.DictionaryRepository
import com.twdict.app.core.db.ExampleSentence
import com.twdict.app.core.db.HanziCharData
import com.twdict.app.core.db.SavedWord
import com.twdict.app.core.db.UserDataRepository
import com.twdict.app.core.db.WordFolderEntity
import com.twdict.app.core.tts.TaiwanTtsEngine
import com.twdict.app.core.ui.EntryPhoneticsLine
import com.twdict.app.core.ui.PhoneticDisplayMode
import com.twdict.app.feature.detail.StrokeCanvas
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class StudyMode(val label: String) {
    FLIP_CARDS("Flip Cards"),
    QUICK_QUIZ("Quick Quiz"),
}

enum class QuizDirection(val label: String) {
    HANZI_TO_MEANING("漢字 → Meaning"),
    MEANING_TO_HANZI("Meaning → 漢字"),
    HANZI_TO_ZHUYIN("漢字 → 注音"),
}

data class QuizQuestion(
    val targetWord: SavedWord,
    val prompt: String,
    val options: List<String>,
    val correctOption: String,
    val selectedOption: String? = null,
)

data class FlashcardsUiState(
    val folders: List<WordFolderEntity> = emptyList(),
    val selectedFolderId: Long? = null,
    val studyMode: StudyMode = StudyMode.FLIP_CARDS,
    val audioOnlyMode: Boolean = false,
    val quizDirection: QuizDirection = QuizDirection.HANZI_TO_MEANING,
    val allDeckWords: List<SavedWord> = emptyList(),
    val dueWords: List<SavedWord> = emptyList(),
    val practiceAllOverride: Boolean = false,
    val currentCard: SavedWord? = null,
    val isFlipped: Boolean = false,
    val cardExample: ExampleSentence? = null,
    val cardStrokeData: HanziCharData? = null,
    val quizQuestion: QuizQuestion? = null,
    val quizCorrectCount: Int = 0,
    val quizTotalCount: Int = 0,
)

class FlashcardsViewModel(
    private val dictionaryRepository: DictionaryRepository,
    private val userDataRepository: UserDataRepository,
) : ViewModel() {

    private val _selectedFolderId = MutableStateFlow<Long?>(null)
    private val _studyMode = MutableStateFlow(StudyMode.FLIP_CARDS)
    private val _audioOnlyMode = MutableStateFlow(false)
    private val _quizDirection = MutableStateFlow(QuizDirection.HANZI_TO_MEANING)
    private val _practiceAllOverride = MutableStateFlow(false)
    private val _practiceIndex = MutableStateFlow(0)
    private val _isFlipped = MutableStateFlow(false)
    private val _cardExample = MutableStateFlow<ExampleSentence?>(null)
    private val _cardStrokeData = MutableStateFlow<HanziCharData?>(null)
    private val _quizQuestion = MutableStateFlow<QuizQuestion?>(null)
    private val _quizScore = MutableStateFlow(0 to 0)

    private val deckFlow = combine(
        userDataRepository.folders,
        userDataRepository.allSavedWords,
        _selectedFolderId,
        _practiceAllOverride,
        _practiceIndex,
    ) { folders, allWords, folderId, practiceAll, pIdx ->
        val deck = if (folderId == null) allWords else allWords.filter { it.folderId == folderId }
        val now = System.currentTimeMillis()
        val due = deck.filter { it.isDue(now) }
        val current = if (practiceAll) {
            deck.getOrNull(pIdx % deck.size.coerceAtLeast(1))
        } else {
            due.firstOrNull()
        }
        Triple(folders, deck, Triple(due, current, practiceAll))
    }

    private val modeFlow = combine(
        _studyMode,
        _audioOnlyMode,
        _quizDirection,
        _isFlipped,
    ) { mode, audioOnly, quizDir, flipped ->
        listOf(mode, audioOnly, quizDir, flipped)
    }

    val uiState: StateFlow<FlashcardsUiState> = combine(
        deckFlow,
        modeFlow,
        _cardExample,
        _cardStrokeData,
        combine(_quizQuestion, _quizScore) { q, s -> q to s },
    ) { (folders, deck, dueBundle), modeList, example, stroke, (quizQ, score) ->
        val (due, current, practiceAll) = dueBundle
        FlashcardsUiState(
            folders = folders,
            selectedFolderId = _selectedFolderId.value,
            studyMode = modeList[0] as StudyMode,
            audioOnlyMode = modeList[1] as Boolean,
            quizDirection = modeList[2] as QuizDirection,
            allDeckWords = deck,
            dueWords = due,
            practiceAllOverride = practiceAll,
            currentCard = current,
            isFlipped = modeList[3] as Boolean,
            cardExample = example,
            cardStrokeData = stroke,
            quizQuestion = quizQ,
            quizCorrectCount = score.first,
            quizTotalCount = score.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FlashcardsUiState(),
    )

    fun selectFolder(folderId: Long?) {
        _selectedFolderId.value = folderId
        _practiceAllOverride.value = false
        _practiceIndex.value = 0
        _isFlipped.value = false
        _quizQuestion.value = null
    }

    fun selectStudyMode(mode: StudyMode) {
        _studyMode.value = mode
        _isFlipped.value = false
        if (mode == StudyMode.QUICK_QUIZ) {
            generateNextQuizQuestion()
        }
    }

    fun toggleAudioOnlyMode() {
        _audioOnlyMode.value = !_audioOnlyMode.value
    }

    fun selectQuizDirection(direction: QuizDirection) {
        _quizDirection.value = direction
        generateNextQuizQuestion()
    }

    fun enablePracticeAll() {
        _practiceAllOverride.value = true
        _practiceIndex.value = 0
        _isFlipped.value = false
    }

    fun flipCard() {
        _isFlipped.value = !_isFlipped.value
    }

    fun loadCardExtras(word: SavedWord) {
        viewModelScope.launch {
            _cardExample.value = dictionaryRepository.getExampleSentences(word.headword, limit = 1).firstOrNull()
            val firstChar = word.headword.firstOrNull()?.toString()
            _cardStrokeData.value = if (firstChar != null) {
                dictionaryRepository.getCharacterStrokes(firstChar)
            } else {
                null
            }
        }
    }

    fun rateCard(word: SavedWord, rating: Sm2Rating) {
        val now = System.currentTimeMillis()
        val result = Sm2Scheduler.schedule(
            easeFactor = word.easeFactor,
            intervalDays = word.intervalDays,
            repetitions = word.repetitions,
            rating = rating,
            nowMs = now,
        )
        _isFlipped.value = false
        _cardExample.value = null
        _cardStrokeData.value = null

        viewModelScope.launch {
            userDataRepository.updateReviewSchedule(
                word = word,
                easeFactor = result.easeFactor,
                intervalDays = result.intervalDays,
                repetitions = result.repetitions,
                nextReviewAt = result.nextReviewAt,
                reviewedAt = now,
            )
            if (_practiceAllOverride.value) {
                _practiceIndex.value += 1
            }
        }
    }

    fun generateNextQuizQuestion() {
        viewModelScope.launch {
            val deck = uiState.value.allDeckWords
            if (deck.isEmpty()) {
                _quizQuestion.value = null
                return@launch
            }
            val target = deck.random()
            val distractors = dictionaryRepository.getRandomDistractors(target.headword, count = 3)
            val dir = _quizDirection.value

            val prompt: String
            val correct: String
            val wrongOptions: List<String>

            when (dir) {
                QuizDirection.HANZI_TO_MEANING -> {
                    prompt = target.headword
                    correct = target.definitions.firstOrNull() ?: target.headword
                    wrongOptions = distractors.map { it.definitions.firstOrNull() ?: it.headword }
                }
                QuizDirection.MEANING_TO_HANZI -> {
                    prompt = target.definitions.take(2).joinToString("; ")
                    correct = target.headword
                    wrongOptions = distractors.map { it.headword }
                }
                QuizDirection.HANZI_TO_ZHUYIN -> {
                    prompt = target.headword
                    correct = target.zhuyin
                    wrongOptions = distractors.map { it.zhuyin }
                }
            }

            val options = (listOf(correct) + wrongOptions).distinct().shuffled()
            _quizQuestion.value = QuizQuestion(
                targetWord = target,
                prompt = prompt,
                options = options,
                correctOption = correct,
            )
        }
    }

    fun answerQuiz(option: String) {
        val q = _quizQuestion.value ?: return
        if (q.selectedOption != null) return
        val isCorrect = option == q.correctOption
        val (prevCorrect, prevTotal) = _quizScore.value
        _quizScore.value = (prevCorrect + if (isCorrect) 1 else 0) to (prevTotal + 1)
        _quizQuestion.value = q.copy(selectedOption = option)
    }

    class Factory(
        private val dictionaryRepository: DictionaryRepository,
        private val userDataRepository: UserDataRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FlashcardsViewModel(dictionaryRepository, userDataRepository) as T
        }
    }
}

@Composable
fun FlashcardsScreen(
    viewModel: FlashcardsViewModel,
    ttsEngine: TaiwanTtsEngine,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ttsReady by ttsEngine.isReady.collectAsStateWithLifecycle()

    LaunchedEffect(state.currentCard?.id) {
        state.currentCard?.let { card ->
            viewModel.loadCardExtras(card)
            if (state.audioOnlyMode && ttsReady) {
                ttsEngine.speak(card.headword)
            }
        }
    }

    LaunchedEffect(state.studyMode, state.allDeckWords.size) {
        if (state.studyMode == StudyMode.QUICK_QUIZ && state.quizQuestion == null && state.allDeckWords.isNotEmpty()) {
            viewModel.generateNextQuizQuestion()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header: Deck selector & Mode switcher
        Surface(tonalElevation = 2.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Flashcards",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${state.dueWords.size} due · ${state.allDeckWords.size} total",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // Deck folder chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.selectedFolderId == null,
                        onClick = { viewModel.selectFolder(null) },
                        label = { Text("All Decks") },
                    )
                    state.folders.forEach { folder ->
                        FilterChip(
                            selected = state.selectedFolderId == folder.id,
                            onClick = { viewModel.selectFolder(folder.id) },
                            label = { Text(folder.name) },
                        )
                    }
                }

                // Flip Cards vs Quick Quiz
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    StudyMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = StudyMode.entries.size),
                            selected = state.studyMode == mode,
                            onClick = { viewModel.selectStudyMode(mode) },
                        ) {
                            Text(mode.label)
                        }
                    }
                }
            }
        }

        if (state.allDeckWords.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "This deck is empty.\nSave words from Search, Reader, or OCR to start reviewing with SM-2 flashcards and Quick Quiz.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            return
        }

        when (state.studyMode) {
            StudyMode.FLIP_CARDS -> FlipCardsBody(
                state = state,
                ttsReady = ttsReady,
                onSpeak = { ttsEngine.speak(it) },
                onToggleAudioOnly = viewModel::toggleAudioOnlyMode,
                onFlip = viewModel::flipCard,
                onRate = viewModel::rateCard,
                onPracticeAll = viewModel::enablePracticeAll,
            )

            StudyMode.QUICK_QUIZ -> QuickQuizBody(
                state = state,
                ttsReady = ttsReady,
                onSpeak = { ttsEngine.speak(it) },
                onSelectDirection = viewModel::selectQuizDirection,
                onAnswer = viewModel::answerQuiz,
                onNext = viewModel::generateNextQuizQuestion,
            )
        }
    }
}

@Composable
private fun FlipCardsBody(
    state: FlashcardsUiState,
    ttsReady: Boolean,
    onSpeak: (String) -> Unit,
    onToggleAudioOnly: () -> Unit,
    onFlip: () -> Unit,
    onRate: (SavedWord, Sm2Rating) -> Unit,
    onPracticeAll: () -> Unit,
) {
    val card = state.currentCard
    if (card == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "All caught up for now!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "You have reviewed every due card in this deck.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onPracticeAll) {
                    Text("Practice All Cards Anyway")
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = state.audioOnlyMode,
                onClick = onToggleAudioOnly,
                leadingIcon = { Icon(Icons.Default.Headphones, contentDescription = null) },
                label = { Text("Audio-Only Front") },
            )
            Text(
                text = "Interval: ${card.intervalDays}d · Reps: ${card.repetitions}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onFlip),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.audioOnlyMode && !state.isFlipped) {
                    IconButton(
                        onClick = { onSpeak(card.headword) },
                        enabled = ttsReady,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Listen",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = "Tap speaker to listen, then tap card to reveal",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        text = card.headword,
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(
                        onClick = { onSpeak(card.headword) },
                        enabled = ttsReady,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Speak zh-TW",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (!state.isFlipped) {
                    Text(
                        text = "Tap card to reveal answer",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline,
                    )
                } else {
                    EntryPhoneticsLine(
                        zhuyin = card.zhuyin,
                        pinyinNumbered = card.pinyinNumbered,
                        mode = PhoneticDisplayMode.BOTH,
                        toneColorsEnabled = true,
                        style = MaterialTheme.typography.titleLarge,
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        card.definitions.take(4).forEachIndexed { idx, def ->
                            Text(
                                text = "${idx + 1}. $def",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }

                    state.cardExample?.let { ex ->
                        Surface(
                            tonalElevation = 1.dp,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(ex.cmnText, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    ex.engText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    state.cardStrokeData?.let { strokes ->
                        StrokeCanvas(charData = strokes)
                    }
                }
            }
        }

        if (state.isFlipped) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Sm2Rating.entries.forEach { rating ->
                    val preview = Sm2Scheduler.formatIntervalPreview(
                        Sm2Scheduler.schedule(
                            easeFactor = card.easeFactor,
                            intervalDays = card.intervalDays,
                            repetitions = card.repetitions,
                            rating = rating,
                        ),
                    )
                    FilledTonalButton(
                        onClick = { onRate(card, rating) },
                        modifier = Modifier.weight(1f),
                        colors = if (rating == Sm2Rating.AGAIN) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors()
                        },
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(rating.label, style = MaterialTheme.typography.labelMedium)
                            Text(preview, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        } else {
            Button(
                onClick = onFlip,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Show Answer")
            }
        }
    }
}

@Composable
private fun QuickQuizBody(
    state: FlashcardsUiState,
    ttsReady: Boolean,
    onSpeak: (String) -> Unit,
    onSelectDirection: (QuizDirection) -> Unit,
    onAnswer: (String) -> Unit,
    onNext: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QuizDirection.entries.forEach { dir ->
                FilterChip(
                    selected = state.quizDirection == dir,
                    onClick = { onSelectDirection(dir) },
                    label = { Text(dir.label) },
                )
            }
        }

        if (state.quizTotalCount > 0) {
            Text(
                text = "Score: ${state.quizCorrectCount} / ${state.quizTotalCount}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        val q = state.quizQuestion ?: return

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = q.prompt,
                    style = if (state.quizDirection == QuizDirection.MEANING_TO_HANZI) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.displayMedium
                    },
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                if (state.quizDirection != QuizDirection.MEANING_TO_HANZI && ttsReady) {
                    Spacer(modifier = Modifier.height(6.dp))
                    IconButton(onClick = { onSpeak(q.targetWord.headword) }) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Speak zh-TW",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        q.options.forEach { option ->
            val answered = q.selectedOption != null
            val isCorrectOption = option == q.correctOption
            val isUserWrongChoice = q.selectedOption == option && !isCorrectOption

            val containerColor = when {
                answered && isCorrectOption -> MaterialTheme.colorScheme.primaryContainer
                answered && isUserWrongChoice -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surface
            }

            OutlinedButton(
                onClick = { onAnswer(option) },
                colors = ButtonDefaults.outlinedButtonColors(containerColor = containerColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = option,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }

        if (q.selectedOption != null) {
            Button(
                onClick = onNext,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Next Question")
            }
        }
    }
}
