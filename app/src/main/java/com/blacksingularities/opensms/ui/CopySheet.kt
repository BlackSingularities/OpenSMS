package com.blacksingularities.opensms.ui

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.data.Settings
import com.blacksingularities.opensms.tr
import com.blacksingularities.opensms.ui.components.ActionRow
import com.blacksingularities.opensms.ui.components.PillButton
import com.blacksingularities.opensms.ui.theme.OpenSmsTheme
import com.blacksingularities.opensms.ui.theme.Palette
import com.blacksingularities.opensms.util.Copyables

/**
 * Okno kopiowania: pełna treść do zaznaczania palcem, a pod nią kody, numery i linki
 * kopiowane jednym dotknięciem. [sender] to numer nadawcy (null, gdy nie ma czego kopiować).
 */
@Composable
fun CopySheet(
    title: String,
    texts: List<String>,
    sender: String?,
    incoming: Boolean,
    onCopied: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // Od najnowszej wiadomości – jej kod ma być na samej górze listy.
    val items = remember(texts, incoming) {
        texts.asReversed().flatMap { Copyables.find(it, withCode = incoming) }.distinctBy { it.value }
    }
    fun copy(text: String, label: String) {
        MediaActions.copy(context, text, label)
        onCopied()
        onDismiss()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Palette.PanelHigh)
                .padding(vertical = 16.dp),
        ) {
            Text(
                title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Text(
                tr(R.string.kopiuj_fragment_opis),
                color = Palette.TextDim,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 10.dp),
            )
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                SelectionContainer {
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        texts.forEach { Text(it, color = Color.White, fontSize = 17.sp, lineHeight = 24.sp) }
                    }
                }
                Column(Modifier.padding(top = 10.dp)) {
                    items.forEach { item ->
                        val label = when (item.kind) {
                            Copyables.Kind.CODE -> tr(R.string.kod)
                            Copyables.Kind.NUMBER -> tr(R.string.numer)
                            Copyables.Kind.LINK -> tr(R.string.odnosnik)
                            Copyables.Kind.EMAIL -> tr(R.string.adres_email)
                        }
                        val icon = when (item.kind) {
                            Copyables.Kind.CODE -> Icons.Rounded.Key
                            Copyables.Kind.NUMBER -> Icons.Rounded.Numbers
                            Copyables.Kind.LINK -> Icons.Rounded.Link
                            Copyables.Kind.EMAIL -> Icons.Rounded.AlternateEmail
                        }
                        ActionRow(icon, tr(R.string.kopiuj_1, item.value), label) { copy(item.value, label) }
                    }
                    if (sender != null) {
                        val label = tr(R.string.numer_nadawcy)
                        ActionRow(Icons.Rounded.Person, tr(R.string.kopiuj_1, sender), label) { copy(sender, label) }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End),
            ) {
                PillButton(tr(R.string.zamknij), primary = false, onClick = onDismiss)
                PillButton(tr(R.string.kopiuj_calosc), icon = Icons.Rounded.ContentCopy, onClick = { copy(texts.joinToString("\n\n"), tr(R.string.wiadomosc)) })
            }
        }
    }
}

/**
 * Okno kopiowania otwierane przyciskiem „Kopiuj…” w powiadomieniu – na wierzchu, bez wchodzenia
 * do rozmowy. Dostaje tylko treści, które i tak widać w powiadomieniu.
 */
class CopyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val texts = intent.getStringArrayListExtra(EXTRA_TEXTS).orEmpty()
        if (texts.isEmpty()) {
            finish()
            return
        }
        if (Settings.get(this).appLock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val sender = intent.getStringExtra(EXTRA_SENDER)
        setContent {
            OpenSmsTheme {
                CopySheet(
                    title = title,
                    texts = texts,
                    sender = sender,
                    incoming = true,
                    // Od Androida 13 system sam pokazuje potwierdzenie skopiowania.
                    onCopied = { if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, tr(R.string.skopiowano), Toast.LENGTH_SHORT).show() },
                    onDismiss = ::finish,
                )
            }
        }
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXTS = "texts"
        const val EXTRA_SENDER = "sender"
    }
}
