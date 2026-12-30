package com.tivimax.player.ui.settings

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.tivimax.player.util.UserMessages
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.model.XtreamUserInfo
import com.tivimax.player.data.preferences.ControlsTimeout
import com.tivimax.player.data.preferences.UserPreferences
import com.tivimax.player.data.repository.clearOldTempFiles
import com.tivimax.player.player.AspectRatioMode
import com.tivimax.player.player.VideoQuality
import com.tivimax.player.theme.AppThemes
import com.tivimax.player.theme.JawPalette
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.ParentalPin
import com.tivimax.player.ui.components.CategoryManagementDialog
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.ui.design.isWideLayout
import com.tivimax.player.ui.design.jawBackdrop
import com.tivimax.player.ui.transfer.PhoneSetupDialog
import com.tivimax.player.util.CrashLogger
import com.tivimax.player.util.DeviceMode
import com.tivimax.player.util.LocalIsTvDevice
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bölüm sırası telefon, tablet ve TV'de aynıdır; [REMOTE] yalnız TV'de görünür. */
enum class SettingsSection(val title: String, val icon: ImageVector, val subtitle: String) {
    PLAYLISTS("Listelerim", Icons.AutoMirrored.Filled.PlaylistPlay, "Güncelleme, listeler ve kategoriler"),
    ACCOUNT("Hesabım", Icons.Default.AccountCircle, "Abonelik ve içerik özeti"),
    PROFILES("Profiller", Icons.Default.Group, "Kişiye özel favori ve izleme geçmişi"),
    PLAYER("Oynatıcı", Icons.Default.Tune, "Dil, altyazı ve görüntü"),
    APPEARANCE("Görünüm", Icons.Default.Palette, "Tema, ekran düzeni ve cihaz türü"),
    REMOTE("Kumanda ve ses", Icons.Default.SettingsRemote, "Tuş sesi ve tuşların yaptığı işler"),
    PARENTAL("Ebeveyn kilidi", Icons.Default.Security, "Yetişkin içerik koruması"),
    BACKUP_APP("Uygulama ve destek", Icons.Default.SystemUpdate, "Yeni sürüm, yedekleme ve sorun bildirme")
}

private val ListSections = listOf(SettingsSection.PLAYLISTS, SettingsSection.ACCOUNT, SettingsSection.PROFILES)
private val WatchSections = listOf(SettingsSection.PLAYER, SettingsSection.APPEARANCE, SettingsSection.PARENTAL)
private val AppSections = listOf(SettingsSection.BACKUP_APP)

/** Sol menüdeki başlıklar; telefondaki gruplarla aynıdır, [SettingsSection.REMOTE] yalnız TV'de eklenir. */
private fun railGroups(isTv: Boolean): List<Pair<String, List<SettingsSection>>> = listOf(
    "Liste ve hesap" to ListSections,
    "İzleme" to if (isTv) WatchSections + SettingsSection.REMOTE else WatchSections,
    "Uygulama" to AppSections
).map { (title, sections) -> title to sections.sortedBy { it.ordinal } }

/** Bölüm adlarında hızlı gezerken aradan geçilen bölümler boşuna çizilmesin. */
private const val SECTION_PREVIEW_DELAY_MS = 180L

private enum class PlayerDialogType {
    AUDIO_LANG,
    SUBTITLE_LANG,
    STREAM_FORMAT,
    LIVE_BUFFER,
    VOD_BUFFER,
    DECODER_MODE,
    VIDEO_QUALITY,
    ASPECT_RATIO,
    CONTROLS_TIMEOUT
}

private data class ThemeOption(
    val key: String,
    val label: String,
    val palette: JawPalette
)

private val JawThemeOptions = listOf(
    ThemeOption("MIDNIGHT", "Standart", AppThemes.ClassicBlue),
    ThemeOption("AMOLED", "Saf siyah (AMOLED)", AppThemes.AmoledBlack)
)

private fun themeDisplayLabel(themeKey: String): String {
    if (themeKey.equals("CLASSIC_BLUE", ignoreCase = true)) return "Standart"
    return JawThemeOptions.firstOrNull { it.key.equals(themeKey, ignoreCase = true) }?.label ?: "Standart"
}

private fun deviceModeDisplayTitle(mode: DeviceMode): String = when (mode) {
    DeviceMode.PHONE -> "Telefon"
    DeviceMode.TABLET -> "Tablet"
    DeviceMode.TV -> "Televizyon"
}

private fun deviceModeDisplayDescription(mode: DeviceMode): String = when (mode) {
    DeviceMode.PHONE -> "Dikey düzen; video açılınca yatay tam ekran"
    DeviceMode.TABLET -> "Geniş ekran iki sütunlu düzen"
    DeviceMode.TV -> "Kumanda odaklı tam ekran yatay düzen"
}

@Composable
private fun SettingsRootGroup(
    title: String,
    sections: List<SettingsSection>,
    summaryOf: (SettingsSection) -> String,
    onOpen: (SettingsSection) -> Unit
) {
    SettingsGroupCard(title = title) {
        sections.forEachIndexed { index, section ->
            if (index > 0) SettingsGroupDivider()
            SettingsCategoryListItem(
                title = section.title,
                subtitle = section.subtitle,
                icon = section.icon,
                valueSummary = summaryOf(section),
                inGroup = true,
                onClick = { onOpen(section) }
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val userInfo by viewModel.userInfo.collectAsState()
    val activePlaylist by viewModel.activePlaylist.collectAsState()
    val targetSectionStr by viewModel.targetSettingsSection.collectAsState()
    val speedTestResult by viewModel.speedTestResult.collectAsState()
    val isTestingSpeed by viewModel.isTestingSpeed.collectAsState()

    val defaultAspectRatio by viewModel.preferences.aspectRatioFlow.collectAsState(initial = "FIT")
    val autoPipEnabled by viewModel.autoPipEnabled.collectAsState()
    val autoFrameRate by viewModel.autoFrameRate.collectAsState()
    val autoStartLastChannel by viewModel.autoStartLastChannel.collectAsState()
    val vodBufferSeconds by viewModel.vodBufferSeconds.collectAsState()
    val liveBufferSeconds by viewModel.liveBufferSeconds.collectAsState()
    val decoderMode by viewModel.decoderMode.collectAsState()
    val streamFormat by viewModel.streamFormat.collectAsState()
    val subtitleSize by viewModel.subtitleSize.collectAsState()
    val subtitleColor by viewModel.subtitleColor.collectAsState()
    val storedParentalPin by viewModel.parentalPin.collectAsState()
    val appTheme by viewModel.appTheme.collectAsState()
    val activeProfileForSummary by viewModel.activeProfile.collectAsState()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isTv = LocalIsTvDevice.current
    var selectedSection by rememberSaveable { mutableStateOf(SettingsSection.PLAYLISTS) }
    var activeSubPage by rememberSaveable { mutableStateOf<SettingsSection?>(null) }

    LaunchedEffect(targetSectionStr) {
        if (targetSectionStr == "PLAYLISTS") {
            selectedSection = SettingsSection.PLAYLISTS
            activeSubPage = SettingsSection.PLAYLISTS
            viewModel.targetSettingsSection.value = null
        } else if (targetSectionStr == "ROOT") {
            activeSubPage = null
            viewModel.targetSettingsSection.value = null
        }
    }

    var showCategoryDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }
    var currentPinInput by remember { mutableStateOf("") }
    var repeatPinInput by remember { mutableStateOf("") }
    var pinDialogError by remember { mutableStateOf<String?>(null) }
    var pinSuccessMessage by remember { mutableStateOf<String?>(null) }

    val isWideScreen = isWideLayout()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .jawBackdrop()
    ) {
        if (isWideScreen) {
            // ==========================================
            // YATAY / ANDROID TV DÜZENİ (260dp SAKİN SOL RAY + SAĞ İÇERİK)
            // ==========================================
            val contentScrollState = rememberScrollState()
            LaunchedEffect(selectedSection) {
                contentScrollState.scrollTo(0)
            }

            // TV: solda gezerken durulan bölüm sağda açılır; OK ya da Sağ bölümün içine girer,
            // Sol ya da Geri aynı bölümün adına döner, bir Geri daha ana menüyü açar.
            val sectionRequesters = remember { SettingsSection.entries.associateWith { FocusRequester() } }
            val contentRequester = remember { FocusRequester() }
            val contentHasFocus = remember { mutableStateOf(false) }
            val enterContentJob = remember { mutableStateOf<Job?>(null) }
            var focusedSection by remember { mutableStateOf<SettingsSection?>(null) }

            LaunchedEffect(focusedSection) {
                val section = focusedSection ?: return@LaunchedEffect
                delay(SECTION_PREVIEW_DELAY_MS)
                selectedSection = section
            }
            fun enterContent(section: SettingsSection) {
                selectedSection = section
                enterContentJob.value?.cancel()
                enterContentJob.value = scope.launch {
                    repeat(2) { withFrameNanos { } } // Önce yeni bölüm çizilsin
                    repeat(30) {
                        if (contentHasFocus.value) return@launch
                        contentRequester.requestFocusSafely()
                        withFrameNanos { }
                    }
                }
            }
            BackHandler(enabled = isTv && contentHasFocus.value) {
                sectionRequesters.getValue(selectedSection).requestFocusSafely()
            }

            Row(modifier = Modifier.fillMaxSize()) {
                // SOL RAY (TV'de 288dp, tablette 260dp; sakin yüzey + ince sağ ayırıcı)
                Column(
                    modifier = Modifier
                        .width(if (isTv) 288.dp else 260.dp)
                        .fillMaxHeight()
                        .then(
                            if (isTv) {
                                Modifier
                                    .onFocusChanged { if (!it.hasFocus) focusedSection = null }
                                    .onPreviewKeyEvent { event ->
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            Key.DirectionRight -> {
                                                if (event.nativeKeyEvent.repeatCount == 0) enterContent(focusedSection ?: selectedSection)
                                                true
                                            }
                                            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.Back -> {
                                                enterContentJob.value?.cancel()
                                                false
                                            }
                                            else -> false
                                        }
                                    }
                                    .focusProperties {
                                        onEnter = { sectionRequesters.getValue(selectedSection).requestFocusSafely() }
                                    }
                                    .focusGroup()
                            } else Modifier
                        )
                        .background(JawColors.Surface.copy(alpha = 0.86f))
                        .padding(horizontal = 12.dp, vertical = 18.dp)
                ) {
                    Text(
                        text = "Ayarlar",
                        color = JawColors.TextPrimary,
                        fontSize = JawText.ScreenTitle,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val railSummaryOf: (SettingsSection) -> String = { section ->
                            when (section) {
                                SettingsSection.PROFILES -> activeProfileForSummary.name
                                SettingsSection.PARENTAL -> if (storedParentalPin.isNotEmpty()) "Açık" else "Kapalı"
                                SettingsSection.BACKUP_APP -> com.tivimax.player.BuildConfig.VERSION_NAME
                                else -> ""
                            }
                        }
                        railGroups(isTv).forEach { (groupTitle, sections) ->
                            Text(
                                text = groupTitle,
                                color = JawColors.TextMuted,
                                fontSize = JawText.Caption,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 2.dp)
                            )
                            sections.forEach { section ->
                                SettingsRailItem(
                                    title = section.title,
                                    icon = section.icon,
                                    selected = selectedSection == section,
                                    valueSummary = railSummaryOf(section),
                                    onClick = { if (isTv) enterContent(section) else selectedSection = section },
                                    modifier = if (isTv) {
                                        Modifier
                                            .focusRequester(sectionRequesters.getValue(section))
                                            .onFocusChanged { if (it.isFocused) focusedSection = section }
                                    } else Modifier
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .fillMaxHeight()
                        .background(JawColors.Hairline)
                )

                // SAĞ İÇERİK PANELİ
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .then(
                                if (isTv) {
                                    Modifier
                                        .onFocusChanged { contentHasFocus.value = it.hasFocus }
                                        .focusRequester(contentRequester)
                                        .focusProperties {
                                            onExit = {
                                                if (requestedFocusDirection == FocusDirection.Left) {
                                                    sectionRequesters.getValue(selectedSection).requestFocusSafely()
                                                }
                                            }
                                        }
                                        .focusGroup()
                                } else Modifier
                            )
                            .widthIn(max = 780.dp)
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .verticalScroll(contentScrollState)
                            .padding(horizontal = 24.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        SettingsSectionHeader(
                            title = selectedSection.title,
                            description = selectedSection.subtitle,
                            icon = selectedSection.icon
                        )

                        RenderSelectedSection(
                            section = selectedSection,
                            viewModel = viewModel,
                            userInfo = userInfo,
                            decoderMode = decoderMode,
                            streamFormat = streamFormat,
                            defaultAspectRatio = defaultAspectRatio,
                            autoPipEnabled = autoPipEnabled,
                            autoFrameRate = autoFrameRate,
                            autoStartLastChannel = autoStartLastChannel,
                            liveBufferSeconds = liveBufferSeconds,
                            vodBufferSeconds = vodBufferSeconds,
                            subtitleSize = subtitleSize,
                            subtitleColor = subtitleColor,
                            storedParentalPin = storedParentalPin,
                            speedTestResult = speedTestResult,
                            isTestingSpeed = isTestingSpeed,
                            pinSuccessMessage = pinSuccessMessage,
                            context = context,
                            onOpenCategoryDialog = { showCategoryDialog = true },
                            onOpenPinDialog = { showPinDialog = true }
                        )

                        Spacer(modifier = Modifier.height(72.dp))
                    }
                }
            }
        } else {
            // ==========================================
            // DİKEY TELEFON DÜZENİ (GRUPLANMIŞ LİSTE <-> TAM EKRAN ALT SAYFA)
            // ==========================================
            BackHandler(enabled = activeSubPage != null) {
                activeSubPage = null
            }

            AnimatedContent(
                targetState = activeSubPage,
                transitionSpec = {
                    if (targetState != null) {
                        (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                            (slideOutHorizontally { -it / 6 } + fadeOut())
                    } else {
                        (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                            (slideOutHorizontally { it / 6 } + fadeOut())
                    }
                },
                label = "settingsPortraitTransition"
            ) { currentPage ->
                if (currentPage == null) {
                    val activeThemeLabel = remember(appTheme) { themeDisplayLabel(appTheme) }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Text(
                            text = "Ayarlar",
                            color = JawColors.TextPrimary,
                            fontSize = JawText.ScreenTitle,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        val summaryOf: (SettingsSection) -> String = { section ->
                            when (section) {
                                SettingsSection.PLAYLISTS -> activePlaylist?.name.orEmpty()
                                SettingsSection.ACCOUNT -> userInfo?.username.orEmpty()
                                SettingsSection.PROFILES -> activeProfileForSummary.name
                                SettingsSection.APPEARANCE -> activeThemeLabel
                                SettingsSection.PARENTAL -> if (storedParentalPin.isNotEmpty()) "Açık" else "Kapalı"
                                SettingsSection.BACKUP_APP -> com.tivimax.player.BuildConfig.VERSION_NAME
                                else -> ""
                            }
                        }
                        val openSection: (SettingsSection) -> Unit = { activeSubPage = it }
                        SettingsRootGroup("Liste ve hesap", ListSections, summaryOf, openSection)
                        SettingsRootGroup("İzleme", WatchSections, summaryOf, openSection)
                        SettingsRootGroup("Uygulama", AppSections, summaryOf, openSection)

                        Spacer(modifier = Modifier.height(88.dp))
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SettingsMobileTopBar(
                            title = currentPage.title,
                            onBack = { activeSubPage = null }
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            RenderSelectedSection(
                                section = currentPage,
                                viewModel = viewModel,
                                userInfo = userInfo,
                                decoderMode = decoderMode,
                                streamFormat = streamFormat,
                                defaultAspectRatio = defaultAspectRatio,
                                autoPipEnabled = autoPipEnabled,
                                autoFrameRate = autoFrameRate,
                                autoStartLastChannel = autoStartLastChannel,
                                liveBufferSeconds = liveBufferSeconds,
                                vodBufferSeconds = vodBufferSeconds,
                                subtitleSize = subtitleSize,
                                subtitleColor = subtitleColor,
                                storedParentalPin = storedParentalPin,
                                speedTestResult = speedTestResult,
                                isTestingSpeed = isTestingSpeed,
                                pinSuccessMessage = pinSuccessMessage,
                                context = context,
                                onOpenCategoryDialog = { showCategoryDialog = true },
                                onOpenPinDialog = { showPinDialog = true }
                            )

                            Spacer(modifier = Modifier.height(88.dp))
                        }
                    }
                }
            }
        }
    }

    // KATEGORİ YÖNETİM DİYALOĞU
    if (showCategoryDialog) {
        CategoryManagementDialog(
            viewModel = viewModel,
            onDismiss = { showCategoryDialog = false }
        )
    }

    // PIN DEĞİŞTİRME / BELİRLEME DİYALOĞU
    if (showPinDialog) {
        val pinSet = storedParentalPin.isNotEmpty()
        val firstPinFocusRequester = remember { FocusRequester() }
        val newPinFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (firstPinFocusRequester.requestFocusSafely()) break
            }
        }
        val closeDialog = {
            showPinDialog = false
            newPinInput = ""
            currentPinInput = ""
            repeatPinInput = ""
            pinDialogError = null
        }
        val submitPin: () -> Unit = {
            val currentWrong = pinSet && !ParentalPin.canUnlock(storedParentalPin, currentPinInput)
            val hata = if (currentWrong) {
                "Mevcut şifre yanlış"
            } else {
                ParentalPin.validateNewPin(newPinInput, repeatPinInput)
            }
            if (hata != null) {
                pinDialogError = hata
                if (currentWrong) {
                    currentPinInput = ""
                } else if (newPinInput.length == 4 && repeatPinInput.length == 4) {
                    // Eksik yazılan silinmez; tutmayan şifreler gizli göründüğü için baştan yazılır
                    newPinInput = ""
                    repeatPinInput = ""
                }
                val target = if (pinSet && !currentWrong) newPinFocusRequester else firstPinFocusRequester
                target.requestFocusSafely()
            } else {
                val yeniPin = newPinInput
                scope.launch {
                    viewModel.preferences.setParentalPin(yeniPin)
                    pinSuccessMessage = if (pinSet) "Şifre güncellendi." else "Şifre belirlendi."
                    closeDialog()
                }
            }
        }
        AlertDialog(
            onDismissRequest = closeDialog,
            containerColor = JawColors.SurfaceElevated,
            shape = JawShapes.Large,
            title = {
                Text(
                    text = if (pinSet) "Ebeveyn şifresini değiştir" else "Ebeveyn şifresi belirle",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (pinSet) {
                            "Mevcut şifreni ve yeni 4 haneli şifreni gir."
                        } else {
                            "+18 içerikler için 4 haneli şifre belirle."
                        },
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary
                    )
                    if (pinSet) {
                        PinDialogField(
                            value = currentPinInput,
                            label = "Mevcut şifre",
                            isError = pinDialogError != null,
                            modifier = Modifier.focusRequester(firstPinFocusRequester)
                        ) {
                            currentPinInput = it
                            pinDialogError = null
                        }
                    }
                    PinDialogField(
                        value = newPinInput,
                        label = if (pinSet) "Yeni şifre" else "Şifre",
                        isError = pinDialogError != null,
                        modifier = Modifier.focusRequester(if (pinSet) newPinFocusRequester else firstPinFocusRequester)
                    ) {
                        newPinInput = it
                        pinDialogError = null
                    }
                    PinDialogField(
                        value = repeatPinInput,
                        label = "Şifre tekrar",
                        isError = pinDialogError != null,
                        imeAction = ImeAction.Done,
                        onDone = submitPin
                    ) {
                        repeatPinInput = it
                        pinDialogError = null
                    }
                    pinDialogError?.let { msg ->
                        Text(
                            text = msg,
                            color = JawColors.Danger,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                SettingsActionButton(
                    text = "Kaydet",
                    variant = JawButtonVariant.PRIMARY,
                    onClick = submitPin
                )
            },
            dismissButton = {
                SettingsActionButton(
                    text = "İptal",
                    variant = JawButtonVariant.SECONDARY,
                    onClick = closeDialog
                )
            }
        )
    }
}

@Composable
private fun PinDialogField(
    value: String,
    label: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 4 && it.all { ch -> ch in '0'..'9' }) onChange(it) },
        label = { Text(label) },
        placeholder = { Text("••••") },
        isError = isError,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = tvKeyboardOptions(KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = imeAction)),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        shape = JawShapes.Medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = JawColors.Accent,
            unfocusedBorderColor = JawColors.Border,
            errorBorderColor = JawColors.Danger,
            focusedLabelColor = JawColors.Accent,
            unfocusedLabelColor = JawColors.TextSecondary,
            focusedContainerColor = JawColors.Surface,
            unfocusedContainerColor = JawColors.Surface,
            focusedTextColor = JawColors.TextPrimary,
            unfocusedTextColor = JawColors.TextPrimary
        ),
        modifier = modifier
            .tvOpenKeyboardOnOk()
            .fillMaxWidth()
    )
}

@OptIn(coil.annotation.ExperimentalCoilApi::class)
@Composable
private fun RenderSelectedSection(
    section: SettingsSection,
    viewModel: MainViewModel,
    userInfo: XtreamUserInfo?,
    decoderMode: String,
    streamFormat: String,
    defaultAspectRatio: String,
    autoPipEnabled: Boolean,
    autoFrameRate: Boolean,
    autoStartLastChannel: Boolean,
    liveBufferSeconds: Int,
    vodBufferSeconds: Int,
    subtitleSize: String,
    subtitleColor: String,
    storedParentalPin: String,
    speedTestResult: String?,
    isTestingSpeed: Boolean,
    pinSuccessMessage: String?,
    context: Context,
    onOpenCategoryDialog: () -> Unit,
    onOpenPinDialog: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val isTv = LocalIsTvDevice.current

    when (section) {
        // ==========================================
        // 0. LİSTELERİM
        // ==========================================
        SettingsSection.PLAYLISTS -> {
            SettingsPlaylistsSection(viewModel = viewModel, onOpenCategoryDialog = onOpenCategoryDialog)
        }

        // ==========================================
        // PROFİLLER (G-076)
        // ==========================================
        SettingsSection.PROFILES -> {
            SettingsProfilesSection(viewModel = viewModel)
        }

        // Yalnız TV'de görünür
        SettingsSection.REMOTE -> {
            val remoteMap by viewModel.tvRemoteMap.collectAsState()
            val keySound by viewModel.keySound.collectAsState()
            SettingsRemoteSection(
                remoteMap = remoteMap,
                onChange = { viewModel.setTvRemoteMap(it) },
                keySound = keySound,
                onKeySoundChange = { mode -> scope.launch { viewModel.preferences.setKeySound(mode) } }
            )
        }

        // ==========================================
        // 1. HESABIM
        // ==========================================
        SettingsSection.ACCOUNT -> {
            val contentCounts by viewModel.accountContentCounts.collectAsState()
            val isRefreshing by viewModel.accountRefreshing.collectAsState()
            val activePlaylist by viewModel.activePlaylist.collectAsState()

            LaunchedEffect(Unit) {
                viewModel.loadAccountContentCounts()
                viewModel.refreshAccountInfo(silent = true)
            }

            SettingsAccountSection(
                userInfo = userInfo,
                contentCounts = contentCounts,
                isRefreshing = isRefreshing,
                onRefreshClick = {
                    viewModel.refreshAccountInfo(silent = false) { _, msg ->
                        UserMessages.show(msg)
                    }
                },
                activePlaylistName = activePlaylist?.name ?: "Ana liste",
                isM3uPlaylist = activePlaylist?.isM3u == true // G-082
            )
        }

        // ==========================================
        // 2. OYNATICI
        // ==========================================
        SettingsSection.PLAYER -> {
            val defaultAudioLang by viewModel.defaultAudioLang.collectAsState()
            val defaultSubtitleLang by viewModel.defaultSubtitleLang.collectAsState()
            val controlsTimeout by viewModel.controlsTimeout.collectAsState()
            val autoNextEpisode by viewModel.autoNextEpisode.collectAsState()
            val videoQuality by viewModel.videoQuality.collectAsState()
            var openDialog by remember { mutableStateOf<PlayerDialogType?>(null) }

            val audioOptions = remember {
                listOf(
                    SettingsChoiceItem("tr", "Türkçe"),
                    SettingsChoiceItem("en", "İngilizce"),
                    SettingsChoiceItem("de", "Almanca"),
                    SettingsChoiceItem("fr", "Fransızca"),
                    SettingsChoiceItem("auto", "Orijinal")
                )
            }
            val subtitleOptions = remember {
                listOf(
                    SettingsChoiceItem("none", "Kapalı"),
                    SettingsChoiceItem("tr", "Türkçe"),
                    SettingsChoiceItem("en", "İngilizce"),
                    SettingsChoiceItem("de", "Almanca"),
                    SettingsChoiceItem("fr", "Fransızca"),
                    SettingsChoiceItem("auto", "Otomatik")
                )
            }
            val streamFormatOptions = remember {
                listOf(
                    SettingsChoiceItem("TS", "Standart (önerilen)", "En kararlı canlı yayın akışı"),
                    SettingsChoiceItem("HLS", "Düşük gecikme", "Yayın geride kalıyorsa dene")
                )
            }
            val liveBufferOptions = remember {
                listOf(
                    SettingsChoiceItem(2, "2 sn", "Hızlı kanal açılışı"),
                    SettingsChoiceItem(5, "5 sn (önerilen)", "Dengeli açılış ve akıcılık"),
                    SettingsChoiceItem(10, "10 sn", "Zayıf bağlantıda en az takılma")
                )
            }
            val vodBufferOptions = remember {
                listOf(
                    SettingsChoiceItem(30, "30 sn"),
                    SettingsChoiceItem(60, "60 sn"),
                    SettingsChoiceItem(90, "90 sn"),
                    SettingsChoiceItem(120, "120 sn"),
                    SettingsChoiceItem(180, "180 sn (önerilen)")
                )
            }
            val decoderOptions = remember {
                listOf(
                    SettingsChoiceItem("HARDWARE", "Hızlı (önerilen)", "Daha akıcı görüntü ve düşük güç"),
                    SettingsChoiceItem("SOFTWARE", "Uyumlu", "Siyah ekran veya takılmada dene")
                )
            }
            val aspectRatioOptions = remember {
                listOf(
                    SettingsChoiceItem("FIT", "Orijinal", "Oranı bozmadan sığdırır"),
                    SettingsChoiceItem("FILL", "Doldur", "Tüm ekranı kaplar"),
                    SettingsChoiceItem("ZOOM", "Yakınlaştır", "Kenar boşluklarını kırpar"),
                    SettingsChoiceItem("16:9", "16:9", "Geniş ekran oranına sabitler")
                )
            }

            when (openDialog) {
                PlayerDialogType.AUDIO_LANG -> {
                    SettingsSelectionDialog(
                        title = "Tercih edilen ses dili",
                        options = audioOptions,
                        selectedValue = defaultAudioLang,
                        onSelect = { code ->
                            scope.launch { viewModel.preferences.setDefaultAudioLang(code) }
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.SUBTITLE_LANG -> {
                    SettingsSelectionDialog(
                        title = "Tercih edilen altyazı dili",
                        options = subtitleOptions,
                        selectedValue = defaultSubtitleLang,
                        onSelect = { code ->
                            scope.launch { viewModel.preferences.setDefaultSubtitleLang(code) }
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.STREAM_FORMAT -> {
                    SettingsSelectionDialog(
                        title = "Canlı yayın biçimi",
                        subtitle = "Sonraki açtığın kanalda geçerli olur.",
                        options = streamFormatOptions,
                        selectedValue = streamFormat,
                        onSelect = { fmt ->
                            viewModel.setStreamFormat(fmt)
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.LIVE_BUFFER -> {
                    SettingsSelectionDialog(
                        title = "Canlı yayın ön yükleme",
                        options = liveBufferOptions,
                        selectedValue = liveBufferSeconds,
                        onSelect = { secs ->
                            viewModel.setLiveBufferSeconds(secs)
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.VOD_BUFFER -> {
                    SettingsSelectionDialog(
                        title = "Film ve dizi ön yükleme",
                        options = vodBufferOptions,
                        selectedValue = vodBufferSeconds,
                        onSelect = { secs ->
                            viewModel.setVodBufferSeconds(secs)
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.VIDEO_QUALITY -> {
                    SettingsSelectionDialog(
                        title = "Görüntü kalitesi",
                        subtitle = "Birden çok kalitesi olan yayınlarda geçerlidir.",
                        options = remember {
                            VideoQuality.entries.map { SettingsChoiceItem(it, it.label, it.description) }
                        },
                        selectedValue = videoQuality,
                        onSelect = { viewModel.setVideoQuality(it) },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.DECODER_MODE -> {
                    SettingsSelectionDialog(
                        title = "Görüntü işleme",
                        options = decoderOptions,
                        selectedValue = decoderMode,
                        onSelect = { mode ->
                            viewModel.setDecoderMode(mode)
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.ASPECT_RATIO -> {
                    SettingsSelectionDialog(
                        title = "Görüntü boyutu",
                        options = aspectRatioOptions,
                        selectedValue = defaultAspectRatio,
                        onSelect = { mode ->
                            scope.launch {
                                viewModel.preferences.setAspectRatio(mode)
                                val enumMode = when (mode) {
                                    "FILL" -> AspectRatioMode.FILL
                                    "ZOOM" -> AspectRatioMode.ZOOM
                                    "16:9" -> AspectRatioMode.RATIO_16_9
                                    else -> AspectRatioMode.FIT
                                }
                                viewModel.playerManager.setAspectRatio(enumMode)
                            }
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                PlayerDialogType.CONTROLS_TIMEOUT -> {
                    SettingsSelectionDialog(
                        title = "Düğmelerin ekranda kalması",
                        subtitle = "Dokunmayınca oynatıcı düğmeleri ne kadar sonra gizlensin?",
                        options = remember {
                            ControlsTimeout.entries.map { SettingsChoiceItem(it, it.label, it.description) }
                        },
                        selectedValue = controlsTimeout,
                        onSelect = { timeout ->
                            scope.launch { viewModel.preferences.setControlsTimeout(timeout) }
                        },
                        onDismiss = { openDialog = null }
                    )
                }
                null -> Unit
            }

            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                SettingsGroupCard(title = "Dil tercihleri") {
                    SettingsValueRow(
                        title = "Ses dili",
                        subtitle = "Çok dilli yayınlarda öncelikli dil",
                        valueText = audioOptions.firstOrNull { it.value == defaultAudioLang }?.label ?: "Türkçe",
                        icon = Icons.Default.VolumeUp,
                        onClick = { openDialog = PlayerDialogType.AUDIO_LANG }
                    )
                    SettingsGroupDivider()
                    SettingsValueRow(
                        title = "Altyazı dili",
                        subtitle = "Otomatik açılacak altyazı dili",
                        valueText = subtitleOptions.firstOrNull { it.value == defaultSubtitleLang }?.label ?: "Türkçe",
                        icon = Icons.Default.ClosedCaption,
                        onClick = { openDialog = PlayerDialogType.SUBTITLE_LANG }
                    )
                }

                SettingsSubtitleCard(
                    subtitleSize = subtitleSize,
                    subtitleColor = subtitleColor,
                    onSizeChange = { viewModel.setSubtitleSize(it) },
                    onColorChange = { scope.launch { viewModel.preferences.setSubtitleColor(it) } }
                )

                SettingsGroupCard(title = "Görüntü ve açılış") {
                    SettingsValueRow(
                        title = "Görüntü boyutu",
                        subtitle = "Videonun ekrana yerleşme biçimi",
                        valueText = aspectRatioOptions.firstOrNull { it.value == defaultAspectRatio }?.label ?: "Orijinal",
                        icon = Icons.Default.AspectRatio,
                        onClick = { openDialog = PlayerDialogType.ASPECT_RATIO }
                    )
                    SettingsGroupDivider()
                    if (!isTv) {
                        SettingsToggleRow(
                            title = "Küçük pencerede devam et",
                            subtitle = "Çıkınca canlı yayın küçük pencerede sürer",
                            checked = autoPipEnabled,
                            icon = Icons.Default.PictureInPictureAlt,
                            onCheckedChange = { enabled -> viewModel.setAutoPip(enabled) }
                        )
                        SettingsGroupDivider()
                    }
                    SettingsToggleRow(
                        title = "Son kanalla açıl",
                        subtitle = "Açılışta son izlenen kanalı başlatır",
                        checked = autoStartLastChannel,
                        icon = Icons.Default.PlayCircleOutline,
                        onCheckedChange = { enabled ->
                            scope.launch { viewModel.preferences.setAutoStartLastChannel(enabled) }
                        }
                    )
                }

                SettingsGroupCard(title = "İzlerken") {
                    SettingsToggleRow(
                        title = "Sonraki bölüme geç",
                        subtitle = "Dizide bölüm bitince sıradaki kendiliğinden açılır",
                        checked = autoNextEpisode,
                        icon = Icons.Default.SkipNext,
                        onCheckedChange = { enabled ->
                            scope.launch { viewModel.preferences.setAutoNextEpisode(enabled) }
                        }
                    )
                    SettingsGroupDivider()
                    SettingsValueRow(
                        title = "Düğmelerin ekranda kalması",
                        subtitle = "Oynatıcı düğmelerinin gizlenme süresi",
                        valueText = controlsTimeout.label.substringBefore(" ("),
                        icon = Icons.Default.Timer,
                        onClick = { openDialog = PlayerDialogType.CONTROLS_TIMEOUT }
                    )
                }

                SettingsGroupCard(title = "Yayın takılıyorsa") {
                    SettingsActionRow(
                        title = "Bağlantı testi",
                        subtitle = if (isTestingSpeed) "Bağlantı hızın ölçülüyor, yaklaşık 10 sn sürer" else "İnternet hızını ve yayın sunucusunu ölçer, en çok 60 MB indirir",
                        icon = Icons.Default.NetworkCheck,
                        isLoading = isTestingSpeed,
                        onClick = { viewModel.runSpeedTest() }
                    )
                    speedTestResult?.let { result ->
                        Text(
                            text = result,
                            color = JawColors.Accent,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .background(JawColors.SurfaceVariant, JawShapes.Small)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                    SettingsGroupDivider()
                    SettingsValueRow(
                        title = "Canlı yayın ön yükleme",
                        subtitle = "Zayıf bağlantıda takılmayı azaltır",
                        valueText = "$liveBufferSeconds sn",
                        icon = Icons.Default.Speed,
                        onClick = { openDialog = PlayerDialogType.LIVE_BUFFER }
                    )
                    SettingsGroupDivider()
                    SettingsValueRow(
                        title = "Görüntü kalitesi",
                        subtitle = "Düşük kalite daha az takılır ve daha az internet harcar",
                        valueText = videoQuality.shortLabel,
                        icon = Icons.Default.Hd,
                        onClick = { openDialog = PlayerDialogType.VIDEO_QUALITY }
                    )
                    SettingsGroupDivider()
                    SettingsValueRow(
                        title = "Görüntü işleme",
                        subtitle = "Siyah ekranda uyumlu seç",
                        valueText = if (decoderMode == "SOFTWARE") "Uyumlu" else "Hızlı",
                        icon = Icons.Default.HighQuality,
                        onClick = { openDialog = PlayerDialogType.DECODER_MODE }
                    )
                    SettingsGroupDivider()
                    val lightMode by viewModel.lightMode.collectAsState()
                    SettingsToggleRow(
                        title = "Hafif kip",
                        subtitle = "Zayıf cihazlar için animasyonları ve ek özellikleri kapatır",
                        checked = lightMode,
                        icon = Icons.Default.BatterySaver,
                        onCheckedChange = { enabled ->
                            scope.launch { viewModel.preferences.setLightMode(enabled) }
                        }
                    )
                }

                var showAdvanced by rememberSaveable { mutableStateOf(false) }
                SettingsGroupCard(title = "Gelişmiş") {
                    SettingsActionRow(
                        title = if (showAdvanced) "Gelişmiş ayarları gizle" else "Gelişmiş ayarları göster",
                        subtitle = "Yayın biçimi, film ön yükleme ve kare hızı",
                        icon = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        onClick = { showAdvanced = !showAdvanced }
                    )
                    if (showAdvanced) {
                        SettingsGroupDivider()
                        SettingsValueRow(
                            title = "Canlı yayın biçimi",
                            subtitle = "Yayın geride kalıyorsa değiştir",
                            valueText = if (streamFormat == "HLS") "Düşük gecikme" else "Standart",
                            icon = Icons.Default.LiveTv,
                            onClick = { openDialog = PlayerDialogType.STREAM_FORMAT }
                        )
                        SettingsGroupDivider()
                        SettingsValueRow(
                            title = "Film ve dizi ön yükleme",
                            subtitle = "Önceden indirilen süre",
                            valueText = "$vodBufferSeconds sn",
                            icon = Icons.Default.Movie,
                            onClick = { openDialog = PlayerDialogType.VOD_BUFFER }
                        )
                        SettingsGroupDivider()
                        SettingsToggleRow(
                            title = "Kare hızı eşleme",
                            subtitle = "Ekran yenilemesini yayına uyarlar",
                            checked = autoFrameRate,
                            icon = Icons.Default.DisplaySettings,
                            onCheckedChange = { enabled ->
                                scope.launch { viewModel.preferences.setAutoFrameRate(enabled) }
                            }
                        )
                    }
                }
            }
        }

        // ==========================================
        // 3. GÖRÜNÜM
        // ==========================================
        SettingsSection.APPEARANCE -> {
            val liveLayoutMode by viewModel.liveLayoutMode.collectAsState()
            val appTheme by viewModel.appTheme.collectAsState()

            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                SettingsGroupCard(title = "Tema") {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    ) {
                        val columns = if (maxWidth >= 520.dp) 4 else 2
                        val rows = remember(columns) { JawThemeOptions.chunked(columns) }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rows.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowItems.forEach { option ->
                                        val isSelected = AppThemes.forName(appTheme).id == option.key
                                        SettingsThemePreviewCard(
                                            label = option.label,
                                            palette = option.palette,
                                            selected = isSelected,
                                            onClick = {
                                                scope.launch { viewModel.preferences.setAppTheme(option.key) }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(columns - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                if (isTv) {
                    val tvCatalogLayout by viewModel.tvCatalogLayout.collectAsState()
                    SettingsGroupCard(title = "Film ve dizi düzeni") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SettingsOptionCard(
                                title = "Gruplar",
                                description = "Solda kategoriler, sağda afişler",
                                icon = Icons.AutoMirrored.Filled.ViewList,
                                selected = tvCatalogLayout == UserPreferences.TV_CATALOG_GROUPS,
                                compactVertical = true,
                                onClick = { viewModel.setTvCatalogLayout(UserPreferences.TV_CATALOG_GROUPS) },
                                modifier = Modifier.weight(1f)
                            )
                            SettingsOptionCard(
                                title = "Raflar",
                                description = "Her kategori yatay bir satır",
                                icon = Icons.Default.ViewCarousel,
                                selected = tvCatalogLayout == UserPreferences.TV_CATALOG_SHELVES,
                                compactVertical = true,
                                onClick = { viewModel.setTvCatalogLayout(UserPreferences.TV_CATALOG_SHELVES) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Canlı TV raf/liste seçimi telefon ve tablete aittir; TV'de rehber açılır
                if (!isTv) {
                    SettingsGroupCard(title = "Ekran düzeni") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Canlı TV görünümü",
                                color = JawColors.TextPrimary,
                                fontSize = JawText.Body,
                                fontWeight = FontWeight.Medium
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SettingsOptionCard(
                                    title = "Raflar",
                                    description = "Kategorilere göre yatay satırlar",
                                    icon = Icons.Default.ViewCarousel,
                                    selected = liveLayoutMode == UserPreferences.LIVE_LAYOUT_SHELF,
                                    compactVertical = true,
                                    onClick = {
                                        scope.launch {
                                            viewModel.setLiveLayoutMode(UserPreferences.LIVE_LAYOUT_SHELF)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                SettingsOptionCard(
                                    title = "Liste",
                                    description = "Kategoriler üstte, kanallar altta",
                                    icon = Icons.AutoMirrored.Filled.ViewList,
                                    selected = liveLayoutMode == UserPreferences.LIVE_LAYOUT_CLASSIC,
                                    compactVertical = true,
                                    onClick = {
                                        scope.launch {
                                            viewModel.setLiveLayoutMode(UserPreferences.LIVE_LAYOUT_CLASSIC)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                val sortCategoriesByName by viewModel.sortCategoriesByName.collectAsState()
                val hideNewCategories by viewModel.preferences.hideNewCategoriesFlow.collectAsState(initial = false)
                val newCategoryCount = viewModel.newCategories.collectAsState().value.size
                val showNewContent by viewModel.preferences.showNewContentFlow.collectAsState(initial = true)
                SettingsGroupCard(title = "İçerik") {
                    SettingsToggleRow(
                        title = "Kategorileri ada göre sırala",
                        subtitle = "Kapalıyken listenin kendi sırası kullanılır",
                        checked = sortCategoriesByName,
                        icon = Icons.Default.SortByAlpha,
                        onCheckedChange = { enabled ->
                            scope.launch { viewModel.preferences.setSortCategoriesByName(enabled) }
                        }
                    )
                    SettingsGroupDivider()
                    SettingsToggleRow(
                        title = "Yeni gelen kategorileri gizle",
                        subtitle = "Gizlenenler kategori yönetiminde en üstte durur",
                        checked = hideNewCategories,
                        icon = Icons.Default.VisibilityOff,
                        onCheckedChange = { enabled ->
                            scope.launch { viewModel.preferences.setHideNewCategories(enabled) }
                        }
                    )
                    SettingsGroupDivider()
                    SettingsValueRow(
                        title = "Kategori yönetimi",
                        subtitle = "Gizle, sabitle ya da adını değiştir",
                        valueText = if (newCategoryCount > 0) "$newCategoryCount yeni" else "",
                        icon = Icons.Default.Folder,
                        onClick = onOpenCategoryDialog
                    )
                    SettingsGroupDivider()
                    SettingsToggleRow(
                        title = "Yeni eklenenleri göster",
                        subtitle = "Listeye film ya da dizi gelince küçük bir kart açılır",
                        checked = showNewContent,
                        icon = Icons.Default.AutoAwesome,
                        onCheckedChange = { enabled -> viewModel.newContent.setEnabled(enabled) }
                    )
                }

                val activeDeviceMode by viewModel.deviceMode.collectAsState()
                var showDeviceDialog by remember { mutableStateOf(false) }
                if (showDeviceDialog) {
                    SettingsSelectionDialog(
                        title = "Cihaz türü",
                        subtitle = "Ekran düzeni seçtiğin cihaza göre değişir.",
                        options = remember {
                            DeviceMode.entries.map {
                                SettingsChoiceItem(it, deviceModeDisplayTitle(it), deviceModeDisplayDescription(it))
                            }
                        },
                        selectedValue = activeDeviceMode,
                        onSelect = { mode ->
                            viewModel.setDeviceMode(mode)
                            UserMessages.show("Cihaz türü: ${deviceModeDisplayTitle(mode)}")
                        },
                        onDismiss = { showDeviceDialog = false }
                    )
                }
                SettingsGroupCard(title = "Cihaz") {
                    SettingsValueRow(
                        title = "Cihaz türü",
                        subtitle = "Telefon, tablet veya televizyon düzeni",
                        valueText = deviceModeDisplayTitle(activeDeviceMode),
                        icon = Icons.Default.Tv,
                        onClick = { showDeviceDialog = true }
                    )
                }
            }
        }

        // ==========================================
        // 5. EBEVEYN KİLİDİ
        // ==========================================
        SettingsSection.PARENTAL -> {
            val pinSet = storedParentalPin.isNotEmpty()

            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                SettingsGroupCard(title = "Şifre koruması") {
                    SettingsInfoRow(
                        label = "Kilit durumu",
                        value = if (pinSet) "Şifre belirlendi" else "Şifre belirlenmedi",
                        valueColor = if (pinSet) JawColors.Success else JawColors.TextMuted
                    )
                    if (pinSuccessMessage != null) {
                        Text(
                            text = pinSuccessMessage,
                            color = JawColors.Success,
                            fontSize = JawText.Caption,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                    SettingsGroupDivider()
                    SettingsActionRow(
                        title = if (pinSet) "Şifreyi değiştir" else "Şifre belirle",
                        subtitle = "Yetişkin kategorileri 4 haneli şifreyle açılır",
                        icon = Icons.Default.Lock,
                        accentColor = JawColors.Success,
                        onClick = onOpenPinDialog
                    )
                }
            }
        }

        // ==========================================
        // 6. UYGULAMA VE DESTEK
        // ==========================================
        SettingsSection.BACKUP_APP -> {
            val isCheckingUpdate by viewModel.autoUpdateManager.isChecking.collectAsState()
            var crashCount by remember { mutableIntStateOf(0) }
            var isClearingCache by remember { mutableStateOf(false) }
            var showPhoneSetup by remember { mutableStateOf(false) }

            if (showPhoneSetup) {
                PhoneSetupDialog(
                    controller = viewModel.phoneSetup,
                    onDismiss = { showPhoneSetup = false },
                    onFinished = { showPhoneSetup = false }
                )
            }

            LaunchedEffect(Unit) {
                crashCount = withContext(Dispatchers.IO) {
                    CrashLogger.listReports(context).size
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                SettingsGroupCard(title = "Uygulama sürümü") {
                    SettingsInfoRow(
                        label = "Sürüm",
                        value = "${AppConfig.APP_NAME} ${com.tivimax.player.BuildConfig.VERSION_NAME}",
                        valueColor = JawColors.Accent
                    )

                    SettingsGroupDivider()
                    SettingsActionRow(
                        title = "Yeni sürümü kontrol et",
                        subtitle = if (isCheckingUpdate) "Yeni sürüm denetleniyor…" else "Uygulamanın en son sürümünü arar",
                        icon = Icons.Default.SystemUpdate,
                        isLoading = isCheckingUpdate,
                        onClick = { viewModel.checkForUpdates(isManual = true) }
                    )
                }

                BackupSection(
                    onExport = { viewModel.backupManager.export() },
                    onPreview = { viewModel.backupManager.preview(it) },
                    onRestore = { viewModel.restoreBackup(it) },
                    onOpenPhoneSetup = { showPhoneSetup = true }
                )

                SettingsGroupCard(title = "Bakım") {
                    SettingsActionRow(
                        title = "Önbelleği temizle",
                        subtitle = if (isClearingCache) "Önbellek temizleniyor…" else "Logolar ve görseller yenilenir, listelerin silinmez",
                        icon = Icons.Default.CleaningServices,
                        isLoading = isClearingCache,
                        onClick = {
                            if (isClearingCache) return@SettingsActionRow
                            isClearingCache = true
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        // Süren liste ya da rehber indirmesi bozulmasın: buralarda yalnız eski artıklar silinir
                                        val tempDirs = setOf("sync", "epg", "m3u")
                                        context.cacheDir.listFiles()?.forEach { child ->
                                            if (child.name in tempDirs) clearOldTempFiles(child) else child.deleteRecursively()
                                        }
                                    }
                                    runCatching {
                                        coil.Coil.imageLoader(context).diskCache?.clear()
                                    }
                                }
                                runCatching {
                                    coil.Coil.imageLoader(context).memoryCache?.clear()
                                }
                                isClearingCache = false
                                UserMessages.show("Önbellek temizlendi")
                            }
                        }
                    )
                }

                SettingsGroupCard(title = "Destek") {
                    // G-051/G-062: "Sorun bildir" her zaman görünür; "Kayıtları sil" yalnızca kayıt varken görünür.
                    SettingsActionRow(
                        title = "Sorun bildir",
                        subtitle = if (crashCount > 0) "Son çökmeler: $crashCount kayıt" else "Hata raporunu paylaş",
                        icon = Icons.Default.BugReport,
                        onClick = {
                            scope.launch {
                                val reportText = withContext(Dispatchers.IO) {
                                    CrashLogger.buildShareText(context)
                                }
                                try {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "${AppConfig.APP_NAME} hata raporu")
                                        putExtra(Intent.EXTRA_TEXT, reportText)
                                    }
                                    val chooser = Intent.createChooser(send, "Hata raporunu gönder").apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(chooser)
                                } catch (e: Exception) {
                                    Log.w("SettingsScreen", "Hata raporu paylaşılamadı: ${e.javaClass.simpleName}")
                                    UserMessages.show("Bu cihazda paylaşım uygulaması yok")
                                }
                            }
                        }
                    )

                    if (crashCount > 0) {
                        SettingsGroupDivider()
                        SettingsActionRow(
                            title = "Kayıtları sil",
                            subtitle = "Biriken çökme kayıtlarını temizler",
                            icon = Icons.Default.DeleteOutline,
                            accentColor = JawColors.Danger,
                            onClick = {
                                scope.launch {
                                    crashCount = withContext(Dispatchers.IO) {
                                        CrashLogger.clear(context)
                                        CrashLogger.listReports(context).size
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
