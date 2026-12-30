package com.tivimax.player.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tivimax.player.data.backup.BackupCodec
import com.tivimax.player.data.backup.BackupException
import com.tivimax.player.data.backup.BackupSummary
import com.tivimax.player.ui.design.JawButtonVariant
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.util.LocalIsTvDevice
import com.tivimax.player.util.UserMessages
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val OPEN_FAILED = "Dosya açılamadı. Başka bir yerden seçmeyi dene."

private class PendingRestore(val text: String, val summary: BackupSummary)

/** TV'de dosya seçici çoğunlukla bulunmaz; orada yedek telefondan alınır ve yüklenir. */
@Composable
fun BackupSection(
    onExport: suspend () -> String,
    onPreview: suspend (String) -> Result<BackupSummary>,
    onRestore: suspend (String) -> Result<String>,
    onOpenPhoneSetup: () -> Unit
) {
    if (LocalIsTvDevice.current) {
        SettingsGroupCard(title = "Yedekleme") {
            SettingsActionRow(
                title = "Telefondan yedekle ya da geri yükle",
                subtitle = "Listelerin, profillerin ve favorilerin telefonuna kaydedilir",
                icon = Icons.Default.PhoneAndroid,
                onClick = onOpenPhoneSetup
            )
        }
    } else {
        FileBackupCard(onExport, onPreview, onRestore)
    }
}

@Composable
private fun FileBackupCard(
    onExport: suspend () -> String,
    onPreview: suspend (String) -> Result<BackupSummary>,
    onRestore: suspend (String) -> Result<String>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    var isReading by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingRestore?>(null) }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isSaving = true
        scope.launch {
            val saved = saveBackup(context, uri, onExport)
            isSaving = false
            UserMessages.show(if (saved) "Yedek kaydedildi" else "Yedek kaydedilemedi. Başka bir klasör seçmeyi dene.")
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isReading = true
        scope.launch {
            readBackup(context, uri, onPreview).fold(
                onSuccess = { pending = it },
                onFailure = { UserMessages.show((it as? BackupException)?.userMessage ?: OPEN_FAILED) }
            )
            isReading = false
        }
    }

    SettingsGroupCard(title = "Yedekleme", subtitle = "Dosyada liste bilgilerin bulunur, başkasıyla paylaşma.") {
        SettingsActionRow(
            title = "Yedekle",
            subtitle = if (isSaving) "Yedek kaydediliyor…" else "Listelerini, profillerini, favorilerini ve ayarlarını dosyaya kaydeder",
            icon = Icons.Default.Save,
            isLoading = isSaving,
            onClick = {
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
                launchPicker { saveLauncher.launch("JAW-IPTV-yedek-$day.json") }
            }
        )
        SettingsGroupDivider()
        SettingsActionRow(
            title = "Yedekten geri yükle",
            subtitle = if (isReading) "Yedek okunuyor…" else "Daha önce kaydettiğin dosyayı seç",
            icon = Icons.Default.Restore,
            isLoading = isReading,
            // Bazı dosya uygulamaları yedeğin türünü tanımaz; daraltılırsa dosya seçilemez görünür
            onClick = { launchPicker { openLauncher.launch(arrayOf("*/*")) } }
        )
    }

    pending?.let { restore ->
        RestoreDialog(
            summary = restore.summary,
            isRestoring = isRestoring,
            onDismiss = { if (!isRestoring) pending = null },
            onConfirm = {
                isRestoring = true
                scope.launch {
                    val message = onRestore(restore.text).fold(
                        onSuccess = { it },
                        onFailure = { (it as? BackupException)?.userMessage ?: "Yedek geri yüklenemedi. Tekrar dene." }
                    )
                    isRestoring = false
                    pending = null
                    UserMessages.show(message)
                }
            }
        )
    }
}

@Composable
private fun RestoreDialog(
    summary: BackupSummary,
    isRestoring: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JawColors.SurfaceElevated,
        shape = JawShapes.Large,
        title = {
            Text(
                text = "Yedekten geri yükle",
                color = JawColors.TextPrimary,
                fontSize = JawText.SectionTitle,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Yedekte ${summary.contents} var.",
                    color = JawColors.TextPrimary,
                    fontSize = JawText.Body,
                    fontWeight = FontWeight.SemiBold
                )
                if (summary.createdAtMs > 0L) {
                    val date = remember(summary.createdAtMs) {
                        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.ROOT).format(Date(summary.createdAtMs))
                    }
                    Text(
                        text = "Yedek tarihi: $date",
                        color = JawColors.TextSecondary,
                        fontSize = JawText.Secondary
                    )
                }
                Text(
                    text = "Bu cihazdaki listelerin, favorilerin ve izleme geçmişin silinmez; yedektekiler yanına eklenir. " +
                        "Ayarların yedekteki gibi olur, ebeveyn şifren değişmez.",
                    color = JawColors.TextSecondary,
                    fontSize = JawText.Secondary,
                    lineHeight = JawText.SectionTitle
                )
            }
        },
        confirmButton = {
            SettingsActionButton(
                text = "Geri yükle",
                variant = JawButtonVariant.PRIMARY,
                isLoading = isRestoring,
                onClick = onConfirm
            )
        },
        dismissButton = {
            SettingsActionButton(
                text = "Vazgeç",
                variant = JawButtonVariant.SECONDARY,
                enabled = !isRestoring,
                onClick = onDismiss
            )
        }
    )
}

private fun launchPicker(launch: () -> Unit) {
    try {
        launch()
    } catch (_: ActivityNotFoundException) {
        UserMessages.show("Bu cihazda dosya seçici yok")
    }
}

private suspend fun saveBackup(context: Context, uri: Uri, onExport: suspend () -> String): Boolean {
    var isOpened = false
    return try {
        val bytes = onExport().toByteArray(Charsets.UTF_8)
        withContext(Dispatchers.IO) {
            val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
            isOpened = true
            output.use { it.write(bytes) }
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("BackupSection", "Yedek yazılamadı (${e.javaClass.simpleName})")
        // Yarım dosya geçerli yedek sanılmasın; açılamayan dosyaya dokunulmaz, kullanıcının eski yedeği olabilir
        if (isOpened) {
            withContext(Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) } }
        }
        false
    }
}

private suspend fun readBackup(
    context: Context,
    uri: Uri,
    onPreview: suspend (String) -> Result<BackupSummary>
): Result<PendingRestore> = try {
    val text = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
        input.use { BackupCodec.readText(it) }
    }
    onPreview(text).map { PendingRestore(text, it) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("BackupSection", "Yedek okunamadı (${e.javaClass.simpleName})")
    Result.failure(e)
}
