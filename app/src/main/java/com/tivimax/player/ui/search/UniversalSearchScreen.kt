@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.tivimax.player.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.tivimax.player.util.UserMessages
import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.model.LiveStream
import com.tivimax.player.data.model.SeriesStream
import com.tivimax.player.data.model.VodStream
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.Screen
import com.tivimax.player.ui.SearchFilter
import com.tivimax.player.ui.components.AsyncShimmerImage
import com.tivimax.player.ui.components.MediaPosterCard
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.*
import com.tivimax.player.ui.vm.ProgramResult
import com.tivimax.player.ui.vm.toEpgProgram
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

@Composable
fun UniversalSearchScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val searchQuery by viewModel.universalSearchQuery.collectAsState()
    val activeFilter by viewModel.universalSearchFilter.collectAsState()
    val isSearching by viewModel.isUniversalSearching.collectAsState()
    val liveResults by viewModel.universalLiveResults.collectAsState()
    val vodResults by viewModel.universalVodResults.collectAsState()
    val seriesResults by viewModel.universalSeriesResults.collectAsState()
    val allProgramResults by viewModel.universalProgramResults.collectAsState()
    val hasGuide by viewModel.programDiscovery.hasGuide.collectAsState()
    val programReminders by viewModel.programReminders.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()

    // Ekran açık kalınca "Şimdi" yazısı ilerler, biten program listeden düşer
    val nowMs by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000L)
            value = System.currentTimeMillis()
        }
    }
    val programResults = remember(allProgramResults, nowMs, hasGuide) {
        if (hasGuide == false) emptyList() else allProgramResults.filter { it.program.endMs > nowMs }
    }
    val reminderKeys: Set<String> = remember(programReminders) { programReminders.mapTo(HashSet()) { it.key } }
    LaunchedEffect(hasGuide, activeFilter) {
        // Rehbersiz listeye geçilince "Programlar" süzgeci kalkar; seçili kalırsa arama hep boş görünür
        if (hasGuide == false && activeFilter == SearchFilter.PROGRAMS) viewModel.setUniversalSearchFilter(SearchFilter.ALL)
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val firstResultFocusRequester = remember { FocusRequester() }
    var openedResultKey by rememberSaveable { mutableStateOf<String?>(null) }
    val openedResultFocusRequester = remember { FocusRequester() }
    var isSearchFocused by remember { mutableStateOf(false) }

    val isTv = LocalIsTvDevice.current
    val isWideScreen = isWideLayout()

    val onBack: () -> Unit = {
        if (!viewModel.navigateBack()) {
            viewModel.navigateTo(Screen.Home, false)
        }
    }

    BackHandler { onBack() }

    // G-080: Sesli arama. Cihazda konuşma tanıma yoksa düğme hiç gösterilmez.
    val context = LocalContext.current
    val speechIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ne izlemek istersin?")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
    }
    val canVoiceSearch = remember {
        runCatching { speechIntent.resolveActivity(context.packageManager) != null }.getOrDefault(false)
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
        if (!spoken.isNullOrBlank()) {
            viewModel.setUniversalSearchQuery(spoken)
            viewModel.saveRecentSearch(spoken)
        }
    }
    // Cihazın konuşma penceresi yoksa (birçok TV kutusunda yok) uygulama kendi dinler
    val speechRecognizer = remember {
        runCatching {
            if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
        }.getOrNull()
    }
    var isListening by remember { mutableStateOf(false) }
    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                isListening = false
                Log.w("UniversalSearch", "Speech recognizer error $error")
                UserMessages.show("Seni duyamadım, tekrar dener misin?")
            }
            override fun onResults(results: Bundle?) {
                isListening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!spoken.isNullOrBlank()) {
                    viewModel.setUniversalSearchQuery(spoken)
                    viewModel.saveRecentSearch(spoken)
                }
            }
        })
        onDispose { runCatching { speechRecognizer?.destroy() } }
    }
    val listenInApp: () -> Unit = {
        val recognizer = speechRecognizer
        if (recognizer == null) {
            UserMessages.show("Bu cihazda sesli arama kullanılamıyor")
        } else {
            runCatching {
                recognizer.cancel()
                recognizer.startListening(Intent(speechIntent).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName))
                isListening = true
                UserMessages.show("Dinliyorum, konuşabilirsin")
            }.onFailure {
                isListening = false
                UserMessages.show("Bu cihazda sesli arama kullanılamıyor")
            }
        }
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listenInApp() else UserMessages.show("Sesli arama için mikrofon izni gerekiyor")
    }
    val startInAppVoiceSearch: () -> Unit = {
        if (speechRecognizer == null) {
            UserMessages.show("Bu cihazda sesli arama kullanılamıyor")
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            listenInApp()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val startVoiceSearch: () -> Unit = {
        if (canVoiceSearch) {
            try {
                voiceLauncher.launch(speechIntent)
            } catch (e: ActivityNotFoundException) {
                Log.w("UniversalSearch", "Voice search unavailable (${e.javaClass.simpleName})")
                startInAppVoiceSearch()
            }
        } else {
            startInAppVoiceSearch()
        }
    }
    // TV'de mikrofon düğmesi hep görünür; desteklenmiyorsa basınca bunu söyler
    val showVoiceButton = isTv || canVoiceSearch || speechRecognizer != null

    LaunchedEffect(Unit) {
        // Telefonda sonuçtan dönünce klavye sonuçların üstüne açılmasın
        if (!isTv && searchQuery.isNotEmpty()) return@LaunchedEffect
        // TV'de odak açılan sonuca döner; sonuç artık yoksa arama kutusuna gider
        if (openedResultKey != null) {
            repeat(20) {
                withFrameNanos { }
                if (openedResultFocusRequester.requestFocusSafely()) {
                    openedResultKey = null
                    return@LaunchedEffect
                }
            }
            openedResultKey = null
        }
        delay(200)
        searchFocusRequester.requestFocusSafely()
    }

    // TV'de basılan düğme ekrandan kalkacaksa odak önce arama kutusuna geçer, boşta kalmaz
    val focusSearchOnTv = { if (isTv) searchFocusRequester.requestFocusSafely() }

    val totalCount = liveResults.size + programResults.size + vodResults.size + seriesResults.size

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JawColors.Surface.copy(alpha = 0.96f))
                    .statusBarsPadding()
            ) {
                // Üst Bar: Geri + Tam Genişlik Arama Çubuğu
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JawIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Geri",
                        onClick = onBack
                    )

                    Surface(
                        shape = JawShapes.Medium,
                        color = if (isSearchFocused) JawColors.SurfaceElevated else JawColors.SurfaceVariant.copy(alpha = 0.72f),
                        border = BorderStroke(
                            width = if (isSearchFocused) 1.5.dp else 0.75.dp,
                            color = if (isSearchFocused) JawColors.FocusBorder else JawColors.Border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Ara",
                                tint = if (isSearchFocused) JawColors.Accent else JawColors.TextMuted,
                                modifier = Modifier.size(19.dp)
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = if (hasGuide == true) "Kanal, program, film veya dizi ara…" else "Kanal, film veya dizi ara…",
                                        color = JawColors.TextMuted,
                                        fontSize = JawText.Body,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { viewModel.setUniversalSearchQuery(it) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = JawColors.TextPrimary,
                                        fontSize = JawText.Body
                                    ),
                                    cursorBrush = SolidColor(JawColors.Accent),
                                    keyboardOptions = tvKeyboardOptions(KeyboardOptions(imeAction = ImeAction.Search)),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            keyboardController?.hide()
                                            viewModel.saveRecentSearch(searchQuery)
                                            if (totalCount > 0) {
                                                if (!firstResultFocusRequester.requestFocusSafely()) {
                                                    focusManager.moveFocus(FocusDirection.Down)
                                                }
                                            }
                                        }
                                    ),
                                    modifier = Modifier
                                        .tvOpenKeyboardOnOk()
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                        .onFocusChanged { isSearchFocused = it.isFocused }
                                )
                            }

                            if (searchQuery.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .dpadFocusable(
                                            shape = JawShapes.Pill,
                                            focusedBorderColor = JawColors.FocusBorder,
                                            onClick = {
                                                focusSearchOnTv()
                                                viewModel.setUniversalSearchQuery("")
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Temizle",
                                        tint = JawColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (showVoiceButton) {
                        JawIconButton(
                            icon = Icons.Default.Mic,
                            contentDescription = if (isListening) "Dinliyorum" else "Sesli ara",
                            onClick = startVoiceSearch
                        )
                    }
                }

                // Minimal Yatay Filtre Hapları (Tümü, Canlı, Programlar, Filmler, Diziler)
                if (searchQuery.trim().length >= 2) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        item(key = "filter_all") {
                            SearchFilterChip(
                                label = "Tümü",
                                count = totalCount,
                                isSelected = activeFilter == SearchFilter.ALL,
                                onClick = { viewModel.setUniversalSearchFilter(SearchFilter.ALL) }
                            )
                        }
                        item(key = "filter_live") {
                            SearchFilterChip(
                                label = "Canlı",
                                count = liveResults.size,
                                isSelected = activeFilter == SearchFilter.LIVE,
                                onClick = { viewModel.setUniversalSearchFilter(SearchFilter.LIVE) }
                            )
                        }
                        if (hasGuide == true) {
                            item(key = "filter_programs") {
                                SearchFilterChip(
                                    label = "Programlar",
                                    count = programResults.size,
                                    isSelected = activeFilter == SearchFilter.PROGRAMS,
                                    onClick = { viewModel.setUniversalSearchFilter(SearchFilter.PROGRAMS) }
                                )
                            }
                        }
                        item(key = "filter_movies") {
                            SearchFilterChip(
                                label = "Filmler",
                                count = vodResults.size,
                                isSelected = activeFilter == SearchFilter.MOVIES,
                                onClick = { viewModel.setUniversalSearchFilter(SearchFilter.MOVIES) }
                            )
                        }
                        item(key = "filter_series") {
                            SearchFilterChip(
                                label = "Diziler",
                                count = seriesResults.size,
                                isSelected = activeFilter == SearchFilter.SERIES,
                                onClick = { viewModel.setUniversalSearchFilter(SearchFilter.SERIES) }
                            )
                        }
                    }
                }

                // Yükleme Çubuğu veya İnce Ayırıcı
                if (isSearching) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = JawColors.Accent,
                        trackColor = Color.Transparent
                    )
                } else {
                    HorizontalDivider(
                        color = JawColors.Hairline,
                        thickness = 0.5.dp
                    )
                }
            }
        },
        modifier = modifier
            .fillMaxSize()
            .jawBackdrop()
            // G-080: Kumandanın mikrofon / arama tuşu bu ekranda sesli aramayı açar.
            .onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                val isVoiceKey = code == AndroidKeyEvent.KEYCODE_SEARCH || code == AndroidKeyEvent.KEYCODE_VOICE_ASSIST
                if (!showVoiceButton || !isVoiceKey) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                    startVoiceSearch()
                }
                true
            }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                // Klavye sonuçların üstünü örtmesin; TV'de klavye ayrı pencerede açılabildiği için yer ayrılmaz
                .then(if (isTv) Modifier else Modifier.imePadding())
        ) {
            when {
                // Durum 1: Arama kutusu boş -> Sakin boş durum + Son aramalar çipleri
                searchQuery.isEmpty() -> {
                    EmptyAndRecentState(
                        recentSearches = recentSearches,
                        onSearchClick = {
                            focusSearchOnTv()
                            viewModel.setUniversalSearchQuery(it)
                            viewModel.saveRecentSearch(it)
                        },
                        onRemoveClick = {
                            focusSearchOnTv()
                            viewModel.removeRecentSearch(it)
                        },
                        onClearAll = {
                            focusSearchOnTv()
                            viewModel.clearRecentSearches()
                        }
                    )
                }

                // Durum 2: Boşluklar sayılmadan 2 harften kısa (arama da böyle sayar)
                searchQuery.trim().length < 2 -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "En az 2 harf yaz",
                            color = JawColors.TextMuted,
                            fontSize = JawText.Body
                        )
                    }
                }

                // Durum 3: Sonuç yok
                totalCount == 0 && !isSearching -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        JawEmptyState(
                            icon = Icons.Default.SearchOff,
                            title = if (activeFilter == SearchFilter.ALL) "\"${searchQuery.trim()}\" için sonuç yok" else "Bu türde sonuç yok",
                            message = if (activeFilter == SearchFilter.ALL) "Başka bir kelime dene." else "Diğer türler için Tümü'ne bak."
                        )
                    }
                }

                // Durum 4: Sonuçlar
                else -> {
                    SearchResultsContent(
                        activeFilter = activeFilter,
                        isWideScreen = isWideScreen,
                        liveResults = liveResults,
                        vodResults = vodResults,
                        seriesResults = seriesResults,
                        programResults = programResults,
                        nowMs = nowMs,
                        reminderKeys = reminderKeys,
                        firstResultFocusRequester = firstResultFocusRequester,
                        openedResultModifier = { key ->
                            if (isTv && key == openedResultKey) Modifier.focusRequester(openedResultFocusRequester) else Modifier
                        },
                        onChannelClick = { channel ->
                            viewModel.saveRecentSearch(searchQuery)
                            openedResultKey = "live_${channel.streamId}"
                            viewModel.playLiveChannel(channel)
                        },
                        onVodClick = { vod ->
                            viewModel.saveRecentSearch(searchQuery)
                            openedResultKey = "vod_${vod.streamId}"
                            viewModel.loadVodDetail(vod)
                        },
                        onSeriesClick = { series ->
                            viewModel.saveRecentSearch(searchQuery)
                            openedResultKey = "series_${series.seriesId}"
                            viewModel.loadSeriesDetail(series)
                        },
                        onProgramClick = { result ->
                            viewModel.saveRecentSearch(searchQuery)
                            if (result.program.startMs <= System.currentTimeMillis()) {
                                openedResultKey = "program_${result.program.id}"
                                viewModel.playLiveChannel(result.channel)
                            } else {
                                // Hatırlatma aynı kanalın başka kalitesine kurulmuş olabilir; o kaldırılır
                                val channel = result.remindedChannel(reminderKeys) ?: result.channel
                                viewModel.toggleProgramReminder(channel, result.program.toEpgProgram(System.currentTimeMillis()))
                            }
                        },
                        onSeeAllPrograms = {
                            focusSearchOnTv()
                            viewModel.setUniversalSearchFilter(SearchFilter.PROGRAMS)
                        },
                        onSeeAllLive = {
                            viewModel.saveRecentSearch(searchQuery)
                            viewModel.searchAcrossAllLive(searchQuery)
                            viewModel.navigateTo(Screen.Home, false)
                        },
                        onSeeAllVod = {
                            viewModel.saveRecentSearch(searchQuery)
                            viewModel.searchAcrossAllVod(searchQuery)
                            viewModel.navigateTo(Screen.Home, false)
                        },
                        onSeeAllSeries = {
                            viewModel.saveRecentSearch(searchQuery)
                            viewModel.searchAcrossAllSeries(searchQuery)
                            viewModel.navigateTo(Screen.Home, false)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchFilterChip(
    label: String,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Surface(
        shape = JawShapes.Pill,
        color = when {
            isSelected -> JawColors.Accent
            isFocused -> JawColors.SurfaceElevated
            else -> JawColors.SurfaceVariant.copy(alpha = 0.72f)
        },
        modifier = Modifier.dpadFocusable(
            shape = JawShapes.Pill,
            focusedBorderColor = JawColors.FocusBorder,
            isAccentFilled = isSelected,
            onClick = onClick,
            onFocusStateChange = { isFocused = it }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                color = if (isSelected) JawColors.OnAccent else JawColors.TextPrimary,
                fontSize = JawText.Secondary,
                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium
            )
            if (count > 0) {
                Text(
                    text = "$count",
                    color = if (isSelected) JawColors.OnAccent.copy(alpha = 0.78f) else JawColors.TextMuted,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun EmptyAndRecentState(
    recentSearches: List<String>,
    onSearchClick: (String) -> Unit,
    onRemoveClick: (String) -> Unit,
    onClearAll: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (recentSearches.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Son aramalar",
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    JawButton(
                        text = "Temizle",
                        variant = JawButtonVariant.TEXT,
                        onClick = onClearAll
                    )
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(recentSearches, key = { idx, q -> "recent_${q}_$idx" }) { _, query ->
                        RecentSearchChip(
                            query = query,
                            onClick = { onSearchClick(query) },
                            onRemove = { onRemoveClick(query) }
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = JawColors.TextMuted,
                    modifier = Modifier.size(38.dp)
                )
                Text(
                    text = "Kanal, film veya dizi ara",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.BodyProminent,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun RecentSearchChip(
    query: String,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    var pillFocused by remember { mutableStateOf(false) }
    var removeFocused by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = JawShapes.Pill,
            color = if (pillFocused) JawColors.SurfaceElevated else JawColors.Surface,
            border = if (!pillFocused) BorderStroke(0.75.dp, JawColors.Border) else null,
            modifier = Modifier.dpadFocusable(
                shape = JawShapes.Pill,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onClick,
                onFocusStateChange = { pillFocused = it }
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = if (pillFocused) JawColors.Accent else JawColors.TextMuted,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = query,
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            shape = JawShapes.Pill,
            color = if (removeFocused) JawColors.SurfaceElevated else Color.Transparent,
            modifier = Modifier
                .size(30.dp)
                .dpadFocusable(
                    shape = JawShapes.Pill,
                    focusedBorderColor = JawColors.FocusBorder,
                    onClick = onRemove,
                    onFocusStateChange = { removeFocused = it }
                )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Sil",
                    tint = JawColors.TextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchResultsContent(
    activeFilter: SearchFilter,
    isWideScreen: Boolean,
    liveResults: List<LiveStream>,
    vodResults: List<VodStream>,
    seriesResults: List<SeriesStream>,
    programResults: List<ProgramResult>,
    nowMs: Long,
    reminderKeys: Set<String>,
    firstResultFocusRequester: FocusRequester,
    openedResultModifier: (String) -> Modifier,
    onChannelClick: (LiveStream) -> Unit,
    onVodClick: (VodStream) -> Unit,
    onSeriesClick: (SeriesStream) -> Unit,
    onProgramClick: (ProgramResult) -> Unit,
    onSeeAllPrograms: () -> Unit,
    onSeeAllLive: () -> Unit,
    onSeeAllVod: () -> Unit,
    onSeeAllSeries: () -> Unit
) {
    val gridColumns = if (isWideScreen) GridCells.Adaptive(minSize = 130.dp) else GridCells.Fixed(3)
    val gridSpacing = if (isWideScreen) 12.dp else 10.dp

    when (activeFilter) {
        SearchFilter.ALL -> {
            val firstInLive = liveResults.isNotEmpty()
            val firstInVod = !firstInLive && vodResults.isNotEmpty()
            val firstInSeries = !firstInLive && !firstInVod && seriesResults.isNotEmpty()
            val firstInPrograms = !firstInLive && !firstInVod && !firstInSeries
            val previewLive = remember(liveResults) { liveResults.take(6) }
            val previewPrograms = remember(programResults) { programResults.take(4) }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (previewLive.isNotEmpty()) {
                    item(key = "search_header_live") {
                        SectionHeader(
                            title = "Canlı",
                            count = liveResults.size,
                            onSeeAllClick = onSeeAllLive
                        )
                    }
                    itemsIndexed(previewLive, key = { idx, item -> "search_live_${item.streamId}_$idx" }) { idx, channel ->
                        UniversalSearchChannelRow(
                            channel = channel,
                            showDivider = idx < previewLive.lastIndex,
                            onClick = { onChannelClick(channel) },
                            modifier = openedResultModifier("live_${channel.streamId}")
                                .then(if (firstInLive && idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                        )
                    }
                }

                if (vodResults.isNotEmpty()) {
                    item(key = "search_section_vod") {
                        SectionHeader(
                            title = "Filmler",
                            count = vodResults.size,
                            onSeeAllClick = onSeeAllVod
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer()
                        ) {
                            itemsIndexed(vodResults, key = { idx, item -> "search_vod_${item.streamId}_$idx" }) { idx, vod ->
                                Box(
                                    modifier = Modifier
                                        .width(if (isWideScreen) 126.dp else 108.dp)
                                        .then(if (firstInVod && idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                                        .then(openedResultModifier("vod_${vod.streamId}"))
                                ) {
                                    MediaPosterCard(
                                        imageUrl = vod.streamIcon,
                                        title = vod.name,
                                        subtitle = "Film",
                                        rating = vod.rating,
                                        onClick = { onVodClick(vod) }
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }

                if (seriesResults.isNotEmpty()) {
                    item(key = "search_section_series") {
                        SectionHeader(
                            title = "Diziler",
                            count = seriesResults.size,
                            onSeeAllClick = onSeeAllSeries
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer()
                        ) {
                            itemsIndexed(seriesResults, key = { idx, item -> "search_series_${item.seriesId}_$idx" }) { idx, series ->
                                val releaseYear = series.releaseDate?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
                                Box(
                                    modifier = Modifier
                                        .width(if (isWideScreen) 126.dp else 108.dp)
                                        .then(if (firstInSeries && idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                                        .then(openedResultModifier("series_${series.seriesId}"))
                                ) {
                                    MediaPosterCard(
                                        imageUrl = series.cover,
                                        title = series.name,
                                        subtitle = if (releaseYear != null) "$releaseYear • Dizi" else "Dizi",
                                        rating = series.rating,
                                        onClick = { onSeriesClick(series) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (previewPrograms.isNotEmpty()) {
                    item(key = "search_header_programs") {
                        SectionHeader(
                            title = "Programlar",
                            count = programResults.size,
                            onSeeAllClick = onSeeAllPrograms
                        )
                    }
                    itemsIndexed(previewPrograms, key = { _, item -> "search_program_${item.program.id}" }) { idx, result ->
                        ProgramResultRow(
                            result = result,
                            nowMs = nowMs,
                            hasReminder = result.remindedChannel(reminderKeys) != null,
                            showDivider = idx < previewPrograms.lastIndex,
                            onClick = { onProgramClick(result) },
                            modifier = openedResultModifier("program_${result.program.id}")
                                .then(if (firstInPrograms && idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                        )
                    }
                }
            }
        }

        SearchFilter.PROGRAMS -> {
            LazyColumn(
                contentPadding = PaddingValues(vertical = 6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(programResults, key = { _, item -> "search_program_tab_${item.program.id}" }) { idx, result ->
                    ProgramResultRow(
                        result = result,
                        nowMs = nowMs,
                        hasReminder = result.remindedChannel(reminderKeys) != null,
                        showDivider = idx < programResults.lastIndex,
                        onClick = { onProgramClick(result) },
                        modifier = openedResultModifier("program_${result.program.id}")
                            .then(if (idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                    )
                }
            }
        }

        SearchFilter.LIVE -> {
            LazyColumn(
                contentPadding = PaddingValues(vertical = 6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(liveResults, key = { idx, item -> "search_live_tab_${item.streamId}_$idx" }) { idx, channel ->
                    UniversalSearchChannelRow(
                        channel = channel,
                        showDivider = idx < liveResults.lastIndex,
                        onClick = { onChannelClick(channel) },
                        modifier = openedResultModifier("live_${channel.streamId}")
                            .then(if (idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                    )
                }
            }
        }

        SearchFilter.MOVIES -> {
            LazyVerticalGrid(
                columns = gridColumns,
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                verticalArrangement = Arrangement.spacedBy(gridSpacing),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(vodResults, key = { idx, item -> "search_vod_tab_${item.streamId}_$idx" }) { idx, vod ->
                    Box(
                        modifier = openedResultModifier("vod_${vod.streamId}")
                            .then(if (idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                    ) {
                        MediaPosterCard(
                            imageUrl = vod.streamIcon,
                            title = vod.name,
                            subtitle = "Film",
                            rating = vod.rating,
                            onClick = { onVodClick(vod) }
                        )
                    }
                }
            }
        }

        SearchFilter.SERIES -> {
            LazyVerticalGrid(
                columns = gridColumns,
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                verticalArrangement = Arrangement.spacedBy(gridSpacing),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(seriesResults, key = { idx, item -> "search_series_tab_${item.seriesId}_$idx" }) { idx, series ->
                    val releaseYear = series.releaseDate?.trim()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
                    Box(
                        modifier = openedResultModifier("series_${series.seriesId}")
                            .then(if (idx == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
                    ) {
                        MediaPosterCard(
                            imageUrl = series.cover,
                            title = series.name,
                            subtitle = if (releaseYear != null) "$releaseYear • Dizi" else "Dizi",
                            rating = series.rating,
                            onClick = { onSeriesClick(series) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    onSeeAllClick: () -> Unit
) {
    var seeAllFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                color = JawColors.TextPrimary,
                fontSize = JawText.BodyProminent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "$count",
                color = JawColors.TextMuted,
                fontSize = JawText.Secondary,
                fontWeight = FontWeight.Medium
            )
        }

        Surface(
            shape = JawShapes.Small,
            color = if (seeAllFocused) JawColors.SurfaceElevated else Color.Transparent,
            modifier = Modifier.dpadFocusable(
                shape = JawShapes.Small,
                focusedBorderColor = JawColors.FocusBorder,
                onClick = onSeeAllClick,
                onFocusStateChange = { seeAllFocused = it }
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Tümünü gör",
                    color = if (seeAllFocused) JawColors.Accent else JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                    contentDescription = null,
                    tint = if (seeAllFocused) JawColors.Accent else JawColors.TextMuted,
                    modifier = Modifier.size(10.dp)
                )
            }
        }
    }
}

/**
 * İnce çizgi ayırıcılı canlı kanal satırı (çerçevesiz, tek odak hedefli).
 */
@Composable
private fun UniversalSearchChannelRow(
    channel: LiveStream,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = JawShapes.Small,
            color = if (isFocused) JawColors.SurfaceElevated else Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .dpadFocusable(
                    shape = JawShapes.Small,
                    focusedBorderColor = JawColors.FocusBorder,
                    onClick = onClick,
                    onFocusStateChange = { isFocused = it }
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(JawShapes.Small)
                        .background(JawColors.SurfaceVariant)
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncShimmerImage(
                        model = channel.streamIcon,
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        placeholderIcon = Icons.Default.Tv,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (channel.num > 0) {
                            Text(
                                text = "${channel.num}",
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        Text(
                            text = channel.name,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Body,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val program = channel.currentProgram?.trim()?.takeIf { it.isNotBlank() }
                    if (program != null) {
                        Text(
                            text = program,
                            color = JawColors.TextSecondary,
                            fontSize = JawText.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Oynat",
                    tint = if (isFocused) JawColors.Accent else JawColors.TextMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 66.dp, end = 16.dp),
                color = JawColors.Hairline,
                thickness = 0.5.dp
            )
        }
    }
}
