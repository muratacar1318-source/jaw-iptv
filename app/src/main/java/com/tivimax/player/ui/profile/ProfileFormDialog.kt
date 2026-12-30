package com.tivimax.player.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tivimax.player.data.profile.Profile
import com.tivimax.player.data.profile.ProfileRepository
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.requestFocusSafely
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.*
import kotlinx.coroutines.delay

/**
 * G-076: Profil ekle / düzenle diyaloğu. Ad (en fazla 20 karakter, boş olamaz), 6 renkten biri ve "Çocuk profili" anahtarı.
 * [profile] null ise yeni profil oluşturulur.
 */
@Composable
fun ProfileFormDialog(
    profile: Profile?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorIndex: Int, isKids: Boolean) -> Unit
) {
    var name by remember { mutableStateOf(profile?.name ?: "") }
    var colorIndex by remember { mutableStateOf(profile?.colorIndex ?: 0) }
    var isKids by remember { mutableStateOf(profile?.isKids ?: false) }
    val isMain = profile?.id == com.tivimax.player.data.profile.MAIN_PROFILE_ID
    val keyboardController = LocalSoftwareKeyboardController.current
    val nameFocusRequester = remember { FocusRequester() }
    val canSave = ProfileRepository.cleanName(name) != null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) {
            for (attempt in 0 until 2) {
                withFrameNanos { }
                delay(60)
                if (nameFocusRequester.requestFocusSafely()) break
            }
        }
        Surface(
            shape = JawShapes.Large,
            color = JawColors.SurfaceElevated,
            border = BorderStroke(0.75.dp, JawColors.Border),
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.92f)
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = if (profile == null) "Profil ekle" else "Profili düzenle",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.SectionTitle,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    keyboardOptions = tvKeyboardOptions(
                        KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done)
                    ),
                    keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() }),
                    value = name,
                    onValueChange = { name = it.take(ProfileRepository.MAX_NAME_LENGTH) },
                    label = { Text("Profil adı") },
                    supportingText = {
                        Text(if (canSave) "${name.trim().length}/${ProfileRepository.MAX_NAME_LENGTH}" else "Ad boş olamaz")
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JawColors.Accent,
                        unfocusedBorderColor = JawColors.Border,
                        focusedLabelColor = JawColors.Accent,
                        unfocusedLabelColor = JawColors.TextSecondary,
                        focusedContainerColor = JawColors.Surface,
                        unfocusedContainerColor = JawColors.Surface,
                        focusedTextColor = JawColors.TextPrimary,
                        unfocusedTextColor = JawColors.TextPrimary,
                        focusedSupportingTextColor = JawColors.TextSecondary,
                        unfocusedSupportingTextColor = JawColors.TextSecondary
                    ),
                    shape = JawShapes.Medium,
                    modifier = Modifier
                        .tvOpenKeyboardOnOk()
                        .focusRequester(nameFocusRequester)
                        .fillMaxWidth()
                )

                Text(
                    text = "Renk",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ProfileColors.forEachIndexed { index, color ->
                        val selected = index == colorIndex
                        var focused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .size(JawSizes.MinTouch)
                                .dpadFocusable(
                                    shape = CircleShape,
                                    focusedBorderColor = JawColors.FocusBorder,
                                    onClick = { colorIndex = index },
                                    onFocusStateChange = { focused = it }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = color,
                                border = if (selected) BorderStroke(2.dp, JawColors.TextPrimary) else null,
                                modifier = Modifier.size(if (selected) 36.dp else 30.dp)
                            ) {}
                        }
                    }
                }

                if (!isMain) {
                    JawSwitchRow(
                        title = "Çocuk profili",
                        description = "+18 içerikler bu profilde hiç görünmez",
                        checked = isKids,
                        onCheckedChange = { isKids = it }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    JawButton(text = "Vazgeç", onClick = onDismiss, variant = JawButtonVariant.SECONDARY)
                    JawButton(
                        text = "Kaydet",
                        enabled = canSave,
                        onClick = {
                            keyboardController?.hide()
                            onSave(name, colorIndex, isKids)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
