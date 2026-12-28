package com.blacksingularities.opensms.ui.components

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr

import androidx.compose.foundation.layout.heightIn
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.blacksingularities.opensms.ui.theme.Palette

/** Okrągły przycisk z ikoną (jak w OpenPDF): ciemne koło, aktywny – białe z czarną ikoną. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RoundIcon(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    /** Kropka „jest coś nowego” – bez liczby, bo cyferki znaczą tylko nieprzeczytane. */
    dot: Boolean = false,
    size: Dp = 44.dp,
    flat: Boolean = false,
    tint: Color? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(
        when {
            active -> Palette.Fg
            flat -> Color.Transparent
            else -> Palette.PanelHigh
        },
        tween(160),
        label = "roundBg",
    )
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(bg)
                .combinedClickable(
                    enabled = enabled,
                    role = Role.Button,
                    onLongClick = onLongClick?.let { f -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); f() } },
                    onClick = onClick,
                )
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                null,
                tint = when {
                    !enabled -> Palette.TextFaint
                    active -> Palette.Ink
                    tint != null -> tint
                    else -> Palette.Fg
                },
                modifier = Modifier.size(size * 0.5f),
            )
        }
        if (dot) {
            Box(Modifier.align(Alignment.Center).size(size * 0.5f)) {
                Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Palette.Accent))
            }
        }
    }
}

/**
 * Plakietka licznika w kolorze akcentu. Ma zerowy rozmiar w układzie – rysuje się wycentrowana
 * na rogu rodzica, więc nigdy nie poszerza przycisku. [ring] to obwódka w kolorze tła pod spodem.
 */
@Composable
fun CountBadge(text: String, ring: Color, modifier: Modifier = Modifier, fill: Color = Palette.Accent, ink: Color = Palette.Ink) {
    Text(
        text,
        color = ink,
        fontSize = 9.sp,
        lineHeight = 9.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier
            .layout { measurable, _ ->
                val p = measurable.measure(Constraints())
                layout(0, 0) { p.place(-p.width / 2 + 2.dp.roundToPx(), -p.height / 2) }
            }
            .border(1.5.dp, ring, RoundedCornerShape(50))
            .padding(1.5.dp)
            .clip(RoundedCornerShape(50))
            .background(fill)
            .widthIn(min = 13.dp)
            .padding(horizontal = 3.5.dp, vertical = 2.dp),
        textAlign = TextAlign.Center,
    )
}

@Composable
fun Group(
    title: String?,
    collapsible: Boolean = false,
    initiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember(title) { mutableStateOf(initiallyExpanded) }
    Column {
        if (title != null) Row(
            Modifier
                .fillMaxWidth()
                .then(if (collapsible) Modifier.clickable { expanded = !expanded } else Modifier)
                .padding(start = 14.dp, end = 14.dp, bottom = 6.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title.uppercase(),
                color = Palette.Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                modifier = Modifier.weight(1f),
            )
            if (collapsible) {
                Icon(
                    Icons.Rounded.ExpandMore,
                    if (expanded) tr(R.string.zwin_sekcje_1, title) else tr(R.string.rozwin_sekcje_1, title),
                    tint = Palette.Accent,
                    modifier = Modifier.size(18.dp).rotate(if (expanded) 0f else -90f),
                )
            }
        }
        AnimatedVisibility(visible = !collapsible || expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Palette.Fg.copy(alpha = 0.06f))
                    .padding(vertical = 6.dp),
                content = content,
            )
        }
    }
}

@Composable
fun RowIcon(icon: ImageVector, tint: Color = Palette.Accent) {
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SwitchRow(icon: ImageVector, title: String, subtitle: String?, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled) { onChange(!value) }
            .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 15.sp, color = if (enabled) Palette.Fg else Palette.TextFaint)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = Palette.TextDim, lineHeight = 16.sp, modifier = Modifier.padding(top = 1.dp))
        }
        Switch(
            checked = value,
            onCheckedChange = onChange,
            enabled = enabled,
            modifier = Modifier.scale(0.82f),
            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.Ink),
        )
    }
}

/** Wybór w jednej linii z przełącznikiem segmentowym po prawej. */
@Composable
fun <T> CompactChoice(
    rowIcon: ImageVector,
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    short: (T) -> String = label,
    hint: String? = null,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(rowIcon)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, fontSize = 15.sp, color = Palette.Fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Wybrana wartość jest widoczna w przełączniku obok – pod tytułem tylko ewentualna podpowiedź.
                if (hint != null) Text(
                    hint,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = Palette.TextDim,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Segmenty dzielą szerokość po równo – przy długich nazwach i wąskim ekranie nic nie wychodzi poza kartę.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 44.dp, top = 10.dp)
                .clip(RoundedCornerShape(50))
                .background(Palette.Fg.copy(alpha = 0.06f))
                .padding(2.dp),
        ) {
            options.forEach { o ->
                val sel = o == selected
                val bg by animateColorAsState(if (sel) Palette.Fg else Color.Transparent, label = "segment")
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(bg)
                        .clickable { onSelect(o) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        short(o),
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) Palette.Ink else Palette.TextDim,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Wiersz-akcja: ikona, tytuł, opis; dotknięcie wykonuje akcję. */
@Composable
fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon, if (danger) Palette.Record else Palette.Accent)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                title,
                fontSize = 15.sp,
                color = when {
                    !enabled -> Palette.TextFaint
                    danger -> Palette.Record
                    else -> Palette.Fg
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = Palette.TextDim, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
fun InfoRow(icon: ImageVector, title: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RowIcon(icon)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 11.sp, color = Palette.TextDim)
            Text(value.ifBlank { "—" }, fontSize = 14.sp, color = Palette.Fg)
        }
    }
}

/** Przycisk-pigułka: biały (główny) albo półprzezroczysty. */
@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Palette.Fg.copy(alpha = 0.08f)
        danger -> Palette.Record
        primary -> Palette.Accent
        else -> Palette.Fg.copy(alpha = 0.1f)
    }
    val fg = when {
        !enabled -> Palette.TextFaint
        danger -> Color.White
        primary -> Palette.Ink
        else -> Palette.Fg
    }
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

/** Ciemne okno dialogowe w stylu aplikacji. */
@Composable
fun DarkDialog(
    title: String,
    onDismiss: () -> Unit,
    buttons: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(20.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Palette.PanelHigh)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.Fg)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                buttons()
            }
        }
    }
}

/** Potwierdzenie z jednym przyciskiem akcji. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    danger: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    DarkDialog(
        title = title,
        onDismiss = onDismiss,
        buttons = {
            PillButton(tr(R.string.anuluj), primary = false, onClick = onDismiss)
            PillButton(confirm, danger = danger, onClick = { onDismiss(); onConfirm() })
        },
    ) {
        Text(text, color = Palette.TextDim, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/** Arkusz z akcjami (lista wierszy) – jak menu kontekstowe w OpenPDF. */
@Composable
fun ActionSheet(title: String?, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Palette.PanelHigh)
                .padding(vertical = 10.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (title != null) {
                Text(
                    title,
                    fontSize = 13.sp,
                    color = Palette.TextDim,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            content()
        }
    }
}

@Composable
fun DarkField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    number: Boolean = false,
    password: Boolean = false,
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        keyboardOptions = if (password) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions(keyboardType = if (number) KeyboardType.Phone else KeyboardType.Text),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Palette.Fg,
            unfocusedBorderColor = Palette.Fg.copy(alpha = 0.25f),
            focusedLabelColor = Palette.Fg,
            unfocusedLabelColor = Palette.TextDim,
            cursorColor = Palette.Fg,
            focusedTextColor = Palette.Fg,
            unfocusedTextColor = Palette.Fg,
        ),
    )
}

/** Zakładka-chip (filtry listy rozmów); licznik to plakietka w kolorze akcentu na rogu ikony, nie zmienia rozmiaru chipa. */
@Composable
fun TabChip(icon: ImageVector?, label: String, selected: Boolean, modifier: Modifier = Modifier, count: Int = 0, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Palette.Fg else Palette.PanelHigh, tween(160), label = "tabBg")
    val fg = if (selected) Palette.Ink else Palette.Fg
    val badge = if (count > 0) (if (count > 99) "99+" else count.toString()) else null
    // Plakietka leży nad pigułką, poza jej przycięciem – inaczej obwódka cyferek była ucinana na krawędzi.
    Box(modifier) {
        Row(
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(50))
                .background(bg)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, label, tint = fg, modifier = Modifier.size(18.dp))
                if (selected) Spacer(Modifier.width(6.dp))
            }
            // Nieaktywne zakładki z ikoną pokazują tylko ikonę; nazwa tylko przy otwartej.
            if (icon == null || selected) Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        if (icon != null && badge != null) {
            Box(Modifier.padding(start = 12.dp, top = 8.dp).size(18.dp)) {
                // Na otwartej (białej) zakładce akcent zlałby się z tłem – plakietka jest wtedy odwrócona.
                if (selected) CountBadge(badge, ring = bg, modifier = Modifier.align(Alignment.TopEnd), fill = Palette.Ink, ink = Palette.Accent)
                else CountBadge(badge, ring = bg, modifier = Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

/** Awatar: zdjęcie kontaktu, inicjały albo ikona grupy. */
@Composable
fun Avatar(
    name: String,
    photo: Uri?,
    size: Dp = 48.dp,
    group: Boolean = false,
    colored: Boolean = true,
    selected: Boolean = false,
) {
    val bitmap: Bitmap? = photo?.let { rememberBitmap(it, 256) }
    val color = if (colored) Palette.AvatarColors[(name.hashCode() and 0x7fffffff) % Palette.AvatarColors.size] else Palette.PanelHigher
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (selected) Palette.Fg else color),
        contentAlignment = Alignment.Center,
    ) {
        when {
            selected -> Icon(Icons.Rounded.Check, null, tint = Palette.Ink, modifier = Modifier.size(size * 0.5f))
            bitmap != null -> Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            group -> Icon(Icons.Rounded.Groups, null, tint = if (colored) Color.White else Palette.Fg, modifier = Modifier.size(size * 0.5f))
            else -> {
                val initials = initials(name)
                Text(initials, color = if (colored) Color.White else Palette.Fg, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
            }
        }
    }
}

private fun initials(name: String): String {
    val words = name.trim().split(' ', '-').filter { it.isNotEmpty() && it[0].isLetter() }
    return when {
        words.isEmpty() -> if (name.any { it.isDigit() }) "#" else name.take(1).uppercase()
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

/** Pusty stan listy: ikona i dwa zdania. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(Palette.PanelHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Palette.Fg, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, color = Palette.Fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(text, color = Palette.TextDim, fontSize = 13.sp, lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))
