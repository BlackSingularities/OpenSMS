package com.blacksingularities.opensms.ui

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.data.Backup
import com.blacksingularities.opensms.tr
import com.blacksingularities.opensms.ui.components.DarkDialog
import com.blacksingularities.opensms.ui.components.DarkField
import com.blacksingularities.opensms.ui.components.PillButton
import com.blacksingularities.opensms.ui.components.SwitchRow
import com.blacksingularities.opensms.ui.theme.Palette

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MIN_BACKUP_PASSWORD = 8

/** Co zapisać i czy zaszyfrować; [onConfirm] dostaje hasło (null – bez szyfrowania) i zgodę na MMS-y. */
@Composable
fun ExportDialog(onDismiss: () -> Unit, onConfirm: (CharArray?, Boolean) -> Unit) {
    var encrypt by remember { mutableStateOf(true) }
    var withMms by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val problem = when {
        !encrypt -> null
        password.length < MIN_BACKUP_PASSWORD -> tr(R.string.haslo_min_1, MIN_BACKUP_PASSWORD)
        password != repeat -> tr(R.string.hasla_rozne)
        else -> null
    }
    DarkDialog(
        title = tr(R.string.kopia_utworz),
        onDismiss = onDismiss,
        buttons = {
            PillButton(tr(R.string.anuluj), primary = false, onClick = onDismiss)
            PillButton(tr(R.string.dalej), enabled = problem == null, onClick = { onConfirm(if (encrypt) password.toCharArray() else null, withMms) })
        },
    ) {
        Note(tr(R.string.kopia_zakres))
        SwitchRow(Icons.Rounded.Image, tr(R.string.kopia_z_mms), tr(R.string.kopia_z_mms_opis), withMms) { withMms = it }
        SwitchRow(Icons.Rounded.Lock, tr(R.string.kopia_haslo), tr(if (encrypt) R.string.kopia_haslo_opis else R.string.kopia_bez_hasla), encrypt) { encrypt = it }
        if (encrypt) {
            DarkField(password, { password = it }, tr(R.string.haslo), Modifier.fillMaxWidth(), password = true)
            DarkField(repeat, { repeat = it }, tr(R.string.haslo_powtorz), Modifier.fillMaxWidth(), password = true)
            if (problem != null && password.isNotEmpty()) Note(problem)
        }
    }
}

/** Przywracanie: hasło (gdy plik jest zaszyfrowany) i wybór, czy brać też ustawienia. */
@Composable
fun ImportDialog(source: Uri, onDismiss: () -> Unit, onConfirm: (CharArray?, Boolean) -> Unit) {
    val context = LocalContext.current
    val encrypted by produceState<Boolean?>(null, source) {
        value = withContext(Dispatchers.IO) { runCatching { Backup.isEncrypted(context, source) }.getOrDefault(false) }
    }
    var password by remember { mutableStateOf("") }
    var withSettings by remember { mutableStateOf(true) }
    DarkDialog(
        title = tr(R.string.kopia_przywroc),
        onDismiss = onDismiss,
        buttons = {
            PillButton(tr(R.string.anuluj), primary = false, onClick = onDismiss)
            PillButton(
                tr(R.string.przywroc),
                enabled = encrypted == false || (encrypted == true && password.isNotEmpty()),
                onClick = { onConfirm(if (encrypted == true) password.toCharArray() else null, withSettings) },
            )
        },
    ) {
        Note(tr(R.string.pomija_wiadomosci_ktore_juz_sa))
        if (encrypted == true) DarkField(password, { password = it }, tr(R.string.haslo), Modifier.fillMaxWidth(), password = true)
        SwitchRow(Icons.Rounded.Settings, tr(R.string.kopia_ustawienia), tr(R.string.kopia_ustawienia_opis), withSettings) { withSettings = it }
    }
}

@Composable
private fun Note(text: String) = Text(text, color = Palette.TextDim, fontSize = 13.sp, lineHeight = 18.sp)
