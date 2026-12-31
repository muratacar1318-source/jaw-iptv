package com.tivimax.player.ui.login

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tivimax.player.BuildConfig
import com.tivimax.player.data.config.AppConfig
import com.tivimax.player.data.network.UrlParts
import com.tivimax.player.ui.MainViewModel
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.*
import com.tivimax.player.ui.transfer.PhoneSetupDialog
import com.tivimax.player.util.LocalIsTvDevice
import kotlinx.coroutines.delay

@Composable
fun LoginScreen(viewModel: MainViewModel) {
    // Şifre ve liste adresleri (içinde şifre olabilir) bilerek kaydedilmez
    var playlistName by rememberSaveable { mutableStateOf("Ana liste") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isCustomServer by rememberSaveable { mutableStateOf(false) }
    var customServerUrl by rememberSaveable { mutableStateOf("") }
    var isSecure by rememberSaveable { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    // G-082: Giriş türü: kullanıcı adı/şifre (Xtream) ya da liste adresi (M3U)
    var isM3u by rememberSaveable { mutableStateOf(false) }
    var m3uUrl by remember { mutableStateOf("") }
    var epgUrl by remember { mutableStateOf("") }
    var showPhoneSetup by remember { mutableStateOf(false) }

    val effectiveServerUrl = remember(customServerUrl, isCustomServer, isSecure) {
        if (isCustomServer && customServerUrl.isNotBlank()) {
            UrlParts.withSecurity(customServerUrl, isSecure)
        } else {
            AppConfig.jawServerUrl(isSecure)
        }
    }
    val selectSecurity: (Boolean) -> Unit = { secure ->
        isSecure = secure
        // Kutudaki adres seçimle çelişmesin
        if (UrlParts.secureChoiceIn(customServerUrl) != null) {
            customServerUrl = UrlParts.withSecurity(customServerUrl, secure)
        }
    }

    val isLoading by viewModel.loginLoading.collectAsState()
    val errorMessage by viewModel.loginError.collectAsState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val firstFieldFocusRequester = remember { FocusRequester() }

    val isTv = LocalIsTvDevice.current
    val isWideScreen = isWideLayout()

    LaunchedEffect(Unit) {
        for (attempt in 0 until 2) {
            withFrameNanos { }
            delay(60)
            if (firstFieldFocusRequester.requestFocusSafely()) break
        }
    }

    if (showPhoneSetup) {
        PhoneSetupDialog(
            controller = viewModel.phoneSetup,
            onDismiss = { showPhoneSetup = false },
            onFinished = { showPhoneSetup = false },
            canExport = false
        )
    }

    val canSubmit = !isLoading &&
        playlistName.isNotBlank() &&
        if (isM3u) {
            m3uUrl.isNotBlank()
        } else {
            username.isNotBlank() &&
                password.isNotBlank() &&
                (!isCustomServer || customServerUrl.isNotBlank())
        }

    val submitLogin: () -> Unit = {
        keyboardController?.hide()
        if (canSubmit && isM3u) {
            viewModel.loginM3u(
                playlistName = playlistName.trim(),
                m3uUrl = m3uUrl.trim(),
                epgUrl = epgUrl.trim()
            )
        } else if (canSubmit) {
            viewModel.login(
                user = username.trim(),
                pass = password.trim(),
                serverUrl = effectiveServerUrl,
                playlistName = playlistName.trim()
            )
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = JawColors.FocusBorder,
        unfocusedBorderColor = JawColors.Border,
        focusedLabelColor = JawColors.Accent,
        unfocusedLabelColor = JawColors.TextSecondary,
        focusedContainerColor = JawColors.SurfaceElevated,
        unfocusedContainerColor = JawColors.Surface,
        focusedTextColor = JawColors.TextPrimary,
        unfocusedTextColor = JawColors.TextPrimary
    )

    val formContent: @Composable ColumnScope.() -> Unit = {
        // Minimal Geometrik JAW Amblemi
        Surface(
            shape = JawShapes.Medium,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier.size(52.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = null,
                    tint = JawColors.Accent,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = AppConfig.APP_NAME,
            fontSize = JawText.ScreenTitle,
            fontWeight = FontWeight.Bold,
            color = JawColors.TextPrimary,
            letterSpacing = 0.3.sp
        )

        Text(
            text = "Oynatma listesiyle giriş yap",
            fontSize = JawText.Secondary,
            color = JawColors.TextSecondary,
            modifier = Modifier.padding(top = 4.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Kumandayla harf harf yazmak zor: TV'de ilk seçenek telefondan girmek
        if (isTv) {
            JawButton(
                text = "Telefonla gir",
                icon = Icons.Default.PhoneAndroid,
                // Bağlanırken de odaklı kalır; pencere kapanınca kumanda odağı kaybolmaz
                onClick = { if (!isLoading) showPhoneSetup = true },
                modifier = Modifier
                    .focusRequester(firstFieldFocusRequester)
                    .fillMaxWidth()
            )
            Text(
                text = "Karekodu okut, bilgileri telefonundan yaz. Ya da aşağıdan kumandayla gir.",
                fontSize = JawText.Secondary,
                color = JawColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, bottom = 18.dp)
            )
        }

        OutlinedTextField(
            value = playlistName,
            onValueChange = { playlistName = it },
            label = { Text("Liste adı") },
            placeholder = { Text("Ana liste") },
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    tint = JawColors.TextSecondary
                )
            },
            colors = fieldColors,
            shape = JawShapes.Medium,
            modifier = Modifier
                .tvOpenKeyboardOnOk()
                .then(if (isTv) Modifier else Modifier.focusRequester(firstFieldFocusRequester))
                .fillMaxWidth(),
            keyboardOptions = tvKeyboardOptions(
                KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                )
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            )
        )

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Giriş türü",
                color = JawColors.TextSecondary,
                fontSize = JawText.Caption,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                JawChoiceChip(
                    label = "Kullanıcı adı",
                    selected = !isM3u,
                    onClick = { isM3u = false },
                    modifier = Modifier.weight(1f)
                )
                JawChoiceChip(
                    label = "Liste adresi (M3U)",
                    selected = isM3u,
                    onClick = { isM3u = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (isM3u) {
            OutlinedTextField(
                value = m3uUrl,
                onValueChange = { m3uUrl = it },
                label = { Text("Liste adresi") },
                placeholder = { Text("Sağlayıcından aldığın liste adresi") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        tint = JawColors.TextSecondary
                    )
                },
                colors = fieldColors,
                shape = JawShapes.Medium,
                modifier = Modifier
                    .tvOpenKeyboardOnOk()
                    .fillMaxWidth(),
                keyboardOptions = tvKeyboardOptions(
                    KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next
                    )
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = epgUrl,
                onValueChange = { epgUrl = it },
                label = { Text("Program rehberi adresi (isteğe bağlı)") },
                placeholder = { Text("Boş bırakılabilir") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = JawColors.TextSecondary
                    )
                },
                colors = fieldColors,
                shape = JawShapes.Medium,
                modifier = Modifier
                    .tvOpenKeyboardOnOk()
                    .fillMaxWidth(),
                keyboardOptions = tvKeyboardOptions(
                    KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    )
                ),
                keyboardActions = KeyboardActions(
                    onDone = { submitLogin() }
                )
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Sunucu",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JawChoiceChip(
                        label = "JAW sunucusu",
                        selected = !isCustomServer,
                        onClick = { isCustomServer = false },
                        modifier = Modifier.weight(1f)
                    )
                    JawChoiceChip(
                        label = "Başka sunucu",
                        selected = isCustomServer,
                        onClick = { isCustomServer = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            AnimatedVisibility(visible = isCustomServer) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedTextField(
                        value = customServerUrl,
                        onValueChange = { address ->
                            customServerUrl = address
                            // Adresin başında http/https yazıyorsa seçim ona uyar
                            UrlParts.secureChoiceIn(address)?.let { isSecure = it }
                        },
                        label = { Text("Sunucu adresi") },
                        placeholder = { Text("Sağlayıcından aldığın adres") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Dns,
                                contentDescription = null,
                                tint = JawColors.TextSecondary
                            )
                        },
                        colors = fieldColors,
                        shape = JawShapes.Medium,
                        modifier = Modifier
                            .tvOpenKeyboardOnOk()
                            .fillMaxWidth(),
                        keyboardOptions = tvKeyboardOptions(
                            KeyboardOptions(
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next
                            )
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Bağlantı",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Caption,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JawChoiceChip(
                        label = "Normal bağlantı",
                        selected = !isSecure,
                        onClick = { selectSecurity(false) },
                        modifier = Modifier.weight(1f)
                    )
                    JawChoiceChip(
                        label = "Güvenli bağlantı",
                        selected = isSecure,
                        onClick = { selectSecurity(true) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Kullanıcı adı") },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = JawColors.TextSecondary
                    )
                },
                colors = fieldColors,
                shape = JawShapes.Medium,
                modifier = Modifier
                    .tvOpenKeyboardOnOk()
                    .fillMaxWidth(),
                keyboardOptions = tvKeyboardOptions(
                    KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next
                    )
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Şifre") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = JawColors.TextSecondary
                        )
                    },
                    // Kumanda alanın içindeki düğmeye giremez; TV'de düğme alanın yanındadır
                    trailingIcon = if (isTv) null else {
                        {
                            Box(
                                modifier = Modifier
                                    .size(JawSizes.MinTouch)
                                    .dpadFocusable(
                                        shape = JawShapes.Pill,
                                        focusedBorderColor = JawColors.FocusBorder,
                                        onClick = { passwordVisible = !passwordVisible }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster",
                                    tint = JawColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    colors = fieldColors,
                    shape = JawShapes.Medium,
                    modifier = Modifier
                        .tvOpenKeyboardOnOk(exitRight = true)
                        .weight(1f),
                    keyboardOptions = tvKeyboardOptions(
                        KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        )
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { submitLogin() }
                    )
                )
                if (isTv) {
                    JawIconButton(
                        icon = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (passwordVisible) "Şifreyi gizle" else "Şifreyi göster",
                        onClick = { passwordVisible = !passwordVisible },
                        // Alanın üstündeki etiket payı kadar aşağıda: kutuyla ortalanır
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Hata düğmenin hemen üstünde: form kaydırılmış olsa da görünür
        AnimatedVisibility(visible = errorMessage != null) {
            errorMessage?.let { error ->
                Surface(
                    color = JawColors.Danger.copy(alpha = 0.14f),
                    border = BorderStroke(0.75.dp, JawColors.Danger.copy(alpha = 0.4f)),
                    shape = JawShapes.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = JawColors.Danger,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = error,
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Secondary
                        )
                    }
                }
            }
        }

        Surface(
            shape = JawShapes.Medium,
            color = if (canSubmit) JawColors.Accent else JawColors.SurfaceVariant,
            contentColor = if (canSubmit) JawColors.OnAccent else JawColors.TextMuted,
            border = if (!canSubmit) BorderStroke(0.75.dp, JawColors.Border) else null,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isWideScreen) 48.dp else 50.dp)
                .then(
                    // Kontrol sürerken de odaklı kalır; giriş başarısızsa kumanda odağı kaybolmaz
                    if (canSubmit || isLoading) {
                        Modifier.dpadFocusable(
                            shape = JawShapes.Medium,
                            focusedBorderColor = JawColors.FocusBorder,
                            isAccentFilled = canSubmit,
                            onClick = submitLogin
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = JawColors.OnAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Kontrol ediliyor…",
                        fontSize = JawText.BodyProminent,
                        fontWeight = FontWeight.Bold,
                        color = JawColors.OnAccent
                    )
                } else {
                    Text(
                        text = "Giriş yap",
                        fontSize = JawText.BodyProminent,
                        fontWeight = FontWeight.Bold,
                        color = if (canSubmit) JawColors.OnAccent else JawColors.TextMuted
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = if (canSubmit) JawColors.OnAccent else JawColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Demo girişi yalnızca geliştirici derlemesinde görünür (G-049)
        if (BuildConfig.DEBUG) {
            Spacer(modifier = Modifier.height(10.dp))
            JawButton(
                text = "Hemen dene (canlı demo)",
                variant = JawButtonVariant.SECONDARY,
                icon = Icons.Default.PlayCircleOutline,
                onClick = { viewModel.loginDemo() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .jawBackdrop()
            .statusBarsPadding()
            .navigationBarsPadding()
            // Klavye alanların üstünü örtmesin; TV'de klavye ayrı pencerede açılabildiği için yer ayrılmaz
            .then(if (isTv) Modifier else Modifier.imePadding()),
        contentAlignment = Alignment.Center
    ) {
        if (isWideScreen) {
            Surface(
                shape = JawShapes.Large,
                color = JawColors.Surface,
                border = BorderStroke(0.75.dp, JawColors.Border),
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 28.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    content = formContent
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                content = formContent
            )
        }
    }
}
