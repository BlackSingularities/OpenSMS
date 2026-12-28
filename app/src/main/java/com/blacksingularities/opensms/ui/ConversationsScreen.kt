package com.blacksingularities.opensms.ui

import com.blacksingularities.opensms.R
import com.blacksingularities.opensms.tr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.lerp
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MarkChatRead
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blacksingularities.opensms.data.Message
import com.blacksingularities.opensms.data.SwipeAction
import com.blacksingularities.opensms.ui.components.ActionRow
import com.blacksingularities.opensms.ui.components.ActionSheet
import com.blacksingularities.opensms.ui.components.Avatar
import com.blacksingularities.opensms.ui.components.ConfirmDialog
import com.blacksingularities.opensms.ui.components.EmptyState
import com.blacksingularities.opensms.ui.components.RoundIcon
import com.blacksingularities.opensms.ui.components.TabChip
import com.blacksingularities.opensms.ui.theme.Palette
import com.blacksingularities.opensms.util.Emoticons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ConversationsScreen(vm: AppViewModel) {
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Set<Long>?>(null) }
    var confirmBlock by remember { mutableStateOf<Set<Long>?>(null) }
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val visible = vm.visibleConversations()
    var liveZoom by remember { mutableFloatStateOf(vm.settings.listZoom) }
    var zooming by remember { mutableStateOf(false) }
    var showZoom by remember { mutableStateOf(false) }
    LaunchedEffect(zooming, liveZoom) {
        if (zooming) showZoom = true else { delay(900); showZoom = false }
    }

    Box(Modifier.fillMaxSize().background(Palette.Ink).screenPadding()) {
        Column(Modifier.fillMaxSize()) {
            when {
                vm.selection.isNotEmpty() -> SelectionBar(vm, onDelete = { confirmDelete = vm.selection }, onBlock = { confirmBlock = vm.selection })
                else -> Header(vm, onMenu = { menu = true })
            }
            // Lista znika dopiero, gdy coś wpiszemy.
            if (vm.searching && vm.query.isNotBlank()) {
                SearchResults(vm)
            } else {
                val baseDensity = LocalDensity.current
                Box(
                    Modifier.fillMaxSize().pinchToZoom(
                        enabled = vm.settings.pinchZoom,
                        onStart = { zooming = true },
                        onZoom = { z -> liveZoom = (liveZoom * z).coerceIn(MIN_ZOOM, MAX_ZOOM) },
                        onEnd = {
                            zooming = false
                            if (abs(liveZoom - 1f) < 0.04f) liveZoom = 1f
                            vm.settings.listZoom = liveZoom
                        },
                    ),
                ) {
                // Powiększenie listy dwoma palcami skaluje cały interfejs wierszy.
                CompositionLocalProvider(LocalDensity provides Density(baseDensity.density * liveZoom, baseDensity.fontScale)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().filterSwipe(vm, with(baseDensity) { 72.dp.toPx() }),
                    contentPadding = PaddingValues(bottom = 110.dp),
                ) {
                    item(key = "banner") { UpdateBanner(vm, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
                    if (vm.loaded && visible.isEmpty()) {
                        item(key = "empty") {
                            when (vm.filter) {
                                Filter.ALL -> EmptyState(Icons.Rounded.Forum, tr(R.string.brak_rozmow), tr(R.string.napisz_pierwsza_wiadomosc_przyciskiem_na))
                                Filter.UNREAD -> EmptyState(Icons.Rounded.DoneAll, tr(R.string.wszystko_przeczytane), tr(R.string.nie_ma_nieprzeczytanych_wiadomosci))
                                Filter.PINNED -> EmptyState(Icons.Rounded.PushPin, tr(R.string.brak_przypietych), tr(R.string.przytrzymaj_rozmowe_i_wybierz_pinezke))
                                Filter.ARCHIVED -> EmptyState(Icons.Rounded.Inbox, tr(R.string.archiwum_jest_puste), tr(R.string.zarchiwizowane_rozmowy_znikaja_z_glownej))
                                Filter.TRASH -> EmptyState(Icons.Rounded.Delete, tr(R.string.kosz_jest_pusty), tr(R.string.usuniete_rozmowy_czekaja_tu_1, AppViewModel.TRASH_DAYS))
                            }
                        }
                    }
                    items(visible, key = { it.conv.threadId }) { item ->
                        SwipeRow(vm, item) {
                            ConversationRow(
                                vm = vm,
                                item = item,
                                selected = item.conv.threadId in vm.selection,
                                onClick = {
                                    if (vm.selection.isNotEmpty()) vm.toggleSelect(item.conv.threadId) else vm.openThread(item.conv.threadId)
                                },
                                onLongClick = { vm.toggleSelect(item.conv.threadId) },
                            )
                        }
                    }
                }
                }
                ZoomIndicator(
                    visible = showZoom,
                    zoom = liveZoom,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
                    onReset = { liveZoom = 1f; vm.settings.listZoom = 1f },
                )
                }
            }
        }

        // Nowa wiadomość – biała pigułka jak główny przycisk w OpenPDF.
        AnimatedVisibility(
            visible = vm.selection.isEmpty() && !vm.searching,
            enter = scaleIn() + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp),
        ) {
            val expanded = listState.firstVisibleItemIndex < 2
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Palette.Fg)
                    .clickable { vm.push(Screen.Compose()) }
                    .padding(horizontal = if (expanded) 20.dp else 17.dp, vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Edit, tr(R.string.nowa_wiadomosc), tint = Palette.Ink, modifier = Modifier.size(24.dp))
                AnimatedVisibility(visible = expanded) {
                    Text(tr(R.string.nowa_wiadomosc), color = Palette.Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }

    if (menu) {
        ActionSheet(title = null, onDismiss = { menu = false }) {
            ActionRow(Icons.Rounded.DoneAll, tr(R.string.oznacz_wszystkie_jako_przeczytane)) { menu = false; vm.markAllRead() }
            ActionRow(Icons.Rounded.Archive, tr(R.string.archiwum), tr(R.string.rozmowy_ukryte_z_glownej_listy)) { menu = false; vm.filter = Filter.ARCHIVED }
            ActionRow(Icons.Rounded.Delete, tr(R.string.kosz), tr(R.string.usuniete_rozmowy_1_dni_na, AppViewModel.TRASH_DAYS)) { menu = false; vm.filter = Filter.TRASH }
            if (vm.filter == Filter.TRASH && vm.conversations.any { it.trashed }) {
                ActionRow(Icons.Rounded.DeleteForever, tr(R.string.oproznij_kosz), danger = true) { menu = false; confirmEmptyTrash = true }
            }
            ActionRow(Icons.Rounded.Schedule, tr(R.string.zaplanowane_wiadomosci), plural(vm.settings.scheduled.size, tr(R.string.wiadomosc_2), tr(R.string.wiadomosci_2), tr(R.string.wiadomosci_2))) {
                menu = false; vm.push(Screen.SettingsScreen(SettingsPage.SCHEDULED))
            }
            ActionRow(Icons.Rounded.Block, tr(R.string.zablokowane), tr(R.string.numery_slowa_kluczowe_i_zatrzymane)) {
                menu = false; vm.push(Screen.SettingsScreen(SettingsPage.BLOCKED))
            }
            ActionRow(Icons.Rounded.Settings, tr(R.string.ustawienia)) { menu = false; vm.push(Screen.SettingsScreen()) }
        }
    }
    confirmDelete?.let { ids ->
        val forever = vm.filter == Filter.TRASH
        ConfirmDialog(
            title = if (ids.size == 1) tr(R.string.usunac_rozmowe) else tr(R.string.usunac_rozmowy_1, ids.size),
            text = if (forever) tr(if (ids.size == 1) R.string.usun_trwale_tej else R.string.usun_trwale_tych)
            else tr(if (ids.size == 1) R.string.rozmowa_trafi_do_kosza_na else R.string.rozmowy_trafia_do_kosza, AppViewModel.TRASH_DAYS),
            confirm = tr(R.string.usun),
            onDismiss = { confirmDelete = null },
            onConfirm = { vm.trashThreads(ids) },
        )
    }
    if (confirmEmptyTrash) {
        ConfirmDialog(
            title = tr(R.string.oproznic_kosz),
            text = tr(R.string.wszystkie_rozmowy_z_kosza_zostana),
            confirm = tr(R.string.oproznij),
            onDismiss = { confirmEmptyTrash = false },
            onConfirm = { vm.emptyTrash() },
        )
    }
    confirmBlock?.let { ids ->
        val addresses = vm.conversations.filter { it.conv.threadId in ids }.flatMap { it.conv.addresses }.distinct()
        ConfirmDialog(
            title = tr(R.string.zablokowac),
            text = tr(R.string.zablokowac_opis_1, addresses.joinToString(", ")),
            confirm = tr(R.string.zablokuj),
            onDismiss = { confirmBlock = null },
            onConfirm = { vm.blockAddresses(addresses, ids) },
        )
    }
}

@Composable
private fun Header(vm: AppViewModel, onMenu: () -> Unit) {
    // Bez tytułu: karty filtrów stoją po lewej, naprzeciwko wyszukiwania i menu.
    // Wyszukiwarka wyrasta z lupy i płynnie rozciąga się w lewo, zakrywając karty.
    val p by animateFloatAsState(if (vm.searching) 1f else 0f, tween(280, easing = FastOutSlowInEasing), label = "searchGrow")
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (p < 1f) {
                Filters(vm, Modifier.fillMaxWidth().padding(end = 52.dp).graphicsLayer { alpha = 1f - p })
            }
            SearchPill(vm, p, Modifier.width(lerp(44.dp, maxWidth, p)))
        }
        Spacer(Modifier.width(8.dp))
        RoundIcon(Icons.Rounded.MoreVert, tr(R.string.menu), dot = vm.updatePending, onClick = onMenu)
    }
}

@Composable
private fun SearchPill(vm: AppViewModel, p: Float, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(vm.searching) { if (vm.searching) runCatching { focus.requestFocus() } }
    Row(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(Palette.PanelHigh)
            .then(if (vm.searching) Modifier else Modifier.clickable { vm.openSearch() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).then(if (vm.searching) Modifier.clickable { vm.closeSearch() } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (vm.searching) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.Search,
                if (vm.searching) tr(R.string.zamknij_wyszukiwanie) else tr(R.string.szukaj),
                tint = Palette.Fg,
                modifier = Modifier.size(22.dp),
            )
        }
        if (p > 0f) {
            Box(Modifier.weight(1f).graphicsLayer { alpha = p }) {
                if (vm.query.isEmpty()) Text(tr(R.string.szukaj_w_wiadomosciach_i_kontaktach), color = Palette.TextFaint, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicTextField(
                    value = vm.query,
                    onValueChange = { vm.updateQuery(it) },
                    singleLine = true,
                    enabled = vm.searching,
                    textStyle = TextStyle(color = Palette.Fg, fontSize = 15.sp),
                    cursorBrush = SolidColor(Palette.Fg),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (vm.query.isNotEmpty()) {
                Box(Modifier.size(44.dp).clickable { vm.updateQuery("") }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, tr(R.string.wyczysc), tint = Palette.Fg, modifier = Modifier.size(20.dp))
                }
            } else {
                Spacer(Modifier.width(16.dp))
            }
        }
    }
}

/** Zakładki w kolejności, w jakiej widać je w pasku filtrów. */
private fun visibleFilters(vm: AppViewModel): List<Filter> {
    val live = vm.conversations.filter { !it.trashed }
    return buildList {
        add(Filter.ALL)
        add(Filter.UNREAD)
        if (live.any { it.pinned } || vm.filter == Filter.PINNED) add(Filter.PINNED)
        if (live.any { it.archived } || vm.filter == Filter.ARCHIVED) add(Filter.ARCHIVED)
        if (live.size < vm.conversations.size || vm.filter == Filter.TRASH) add(Filter.TRASH)
    }
}

/**
 * Przesunięcie palcem w lewo/prawo po pustym miejscu listy zmienia zakładkę.
 * Wiersze rozmów mają własny gest (SwipeRow) i konsumują ruch, więc tu dociera
 * tylko przeciągnięcie zaczęte poza nimi – pod wiadomościami albo na pustej liście.
 */
private fun Modifier.filterSwipe(vm: AppViewModel, thresholdPx: Float): Modifier = pointerInput(Unit) {
    var total = 0f
    detectHorizontalDragGestures(
        onDragStart = { total = 0f },
        onDragCancel = { total = 0f },
        onDragEnd = {
            if (vm.selection.isEmpty() && abs(total) > thresholdPx) {
                val tabs = visibleFilters(vm)
                val i = tabs.indexOf(vm.filter).coerceAtLeast(0)
                val next = if (total < 0) i + 1 else i - 1
                tabs.getOrNull(next)?.let { vm.filter = it }
            }
            total = 0f
        },
    ) { change, dx ->
        total += dx
        change.consume()
    }
}

@Composable
private fun Filters(vm: AppViewModel, modifier: Modifier = Modifier) {
    val live = vm.conversations.filter { !it.trashed }
    val unreadThreads = live.count { it.conv.unread > 0 }
    val pinned = live.count { it.pinned }
    val archived = live.count { it.archived }
    val trashed = vm.conversations.size - live.size
    // Cyferka na zakładce zawsze znaczy „tyle rozmów z nieprzeczytanymi”, nigdy samą liczbę rozmów.
    val archivedUnread = live.count { it.archived && it.conv.unread > 0 }
    val trashedUnread = vm.conversations.count { it.trashed && it.conv.unread > 0 }
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabChip(Icons.Rounded.Forum, Filter.ALL.label, vm.filter == Filter.ALL) { vm.filter = Filter.ALL }
        TabChip(Icons.Rounded.MarkChatUnread, Filter.UNREAD.label, vm.filter == Filter.UNREAD, count = unreadThreads) { vm.filter = Filter.UNREAD }
        if (pinned > 0 || vm.filter == Filter.PINNED) TabChip(Icons.Rounded.PushPin, Filter.PINNED.label, vm.filter == Filter.PINNED) { vm.filter = Filter.PINNED }
        if (archived > 0 || vm.filter == Filter.ARCHIVED) TabChip(Icons.Rounded.Archive, Filter.ARCHIVED.label, vm.filter == Filter.ARCHIVED, count = archivedUnread) { vm.filter = Filter.ARCHIVED }
        if (trashed > 0 || vm.filter == Filter.TRASH) TabChip(Icons.Rounded.Delete, Filter.TRASH.label, vm.filter == Filter.TRASH, count = trashedUnread) { vm.filter = Filter.TRASH }
    }
}

@Composable
private fun SelectionBar(vm: AppViewModel, onDelete: () -> Unit, onBlock: () -> Unit) {
    val ids = vm.selection
    val selected = vm.conversations.filter { it.conv.threadId in ids }
    val allArchived = selected.isNotEmpty() && selected.all { it.archived }
    val anyUnread = selected.any { it.conv.unread > 0 }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.Rounded.Close, tr(R.string.anuluj_zaznaczenie), onClick = { vm.selection = emptySet() })
        Text(ids.size.toString(), fontSize = 22.sp, fontWeight = FontWeight.Black, color = Palette.Fg, modifier = Modifier.padding(start = 14.dp).weight(1f))
        if (vm.filter == Filter.TRASH) {
            RoundIcon(Icons.Rounded.RestoreFromTrash, tr(R.string.przywroc), flat = true, onClick = { vm.restoreThreads(ids) })
            RoundIcon(Icons.Rounded.DeleteForever, tr(R.string.usun_na_zawsze), flat = true, tint = Palette.Record, onClick = onDelete)
            return@Row
        }
        RoundIcon(Icons.Rounded.PushPin, tr(R.string.przypnij), flat = true, onClick = { vm.pinSelected() })
        RoundIcon(if (anyUnread) Icons.Rounded.MarkChatRead else Icons.Rounded.MarkChatUnread, if (anyUnread) tr(R.string.przeczytane) else tr(R.string.nieprzeczytane), flat = true, onClick = { vm.markRead(ids, anyUnread) })
        RoundIcon(if (allArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, if (allArchived) tr(R.string.przywroc) else tr(R.string.archiwizuj), flat = true, onClick = { vm.archive(ids, !allArchived) })
        RoundIcon(Icons.Rounded.Block, tr(R.string.zablokuj), flat = true, onClick = onBlock)
        RoundIcon(Icons.Rounded.Delete, tr(R.string.usun), flat = true, tint = Palette.Record, onClick = {
            if (vm.settings.confirmDelete) onDelete() else vm.trashThreads(ids)
        })
    }
}

@Composable
private fun SearchResults(vm: AppViewModel) {
    val q = vm.query.trim()
    val convMatches = if (q.isEmpty()) emptyList() else vm.conversations.filter { c ->
        c.title.contains(q, ignoreCase = true) || c.conv.addresses.any { it.filter(Char::isDigit).contains(q.filter(Char::isDigit).ifEmpty { "\u0000" }) }
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 40.dp)) {
        if (q.length >= 2 && convMatches.isEmpty() && vm.searchResults.isEmpty()) {
            item { EmptyState(Icons.Rounded.SearchOff, tr(R.string.nic_nie_znaleziono), tr(R.string.sprobuj_innego_slowa_albo_fragmentu)) }
        }
        if (convMatches.isNotEmpty()) {
            item { SectionLabel(tr(R.string.rozmowy)) }
            items(convMatches, key = { "c" + it.conv.threadId }) { item ->
                ConversationRow(vm, item, selected = false, onClick = { vm.openThread(item.conv.threadId) }, onLongClick = {})
            }
        }
        if (vm.searchResults.isNotEmpty()) {
            item { SectionLabel(tr(R.string.wiadomosci_1, vm.searchResults.size)) }
            items(vm.searchResults, key = { "m" + it.key }) { m -> SearchHit(vm, m, q) }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        color = Palette.Accent,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun SearchHit(vm: AppViewModel, m: Message, q: String) {
    val title = vm.titleFor(m.threadId).ifEmpty { m.address }
    Row(
        Modifier.fillMaxWidth().clickable { vm.openThread(m.threadId, highlight = q, focus = m) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(title, null, size = 40.dp, colored = vm.settings.colorAvatars)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row {
                Text(title, color = Palette.Fg, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(formatListTime(m.date, false), color = Palette.TextFaint, fontSize = 12.sp)
            }
            Text(highlight(snippetAround(maybeEmoji(vm, m.body), q), q), color = Palette.TextDim, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
        }
    }
}

/** Podgląd na liście pokazuje emotikony jako emoji, gdy zamiana jest włączona w ustawieniach. */
private fun maybeEmoji(vm: AppViewModel, text: String): String =
    if (vm.settings.emoticons) Emoticons.apply(text) else text

private fun snippetAround(text: String, q: String): String {
    val i = text.indexOf(q, ignoreCase = true)
    if (i < 40) return text
    return "…" + text.substring(i - 30)
}

fun highlight(text: String, q: String) = buildAnnotatedString {
    if (q.isBlank()) {
        append(text); return@buildAnnotatedString
    }
    var start = 0
    while (true) {
        val i = text.indexOf(q, start, ignoreCase = true)
        if (i < 0) {
            append(text.substring(start)); break
        }
        append(text.substring(start, i))
        withStyle(SpanStyle(color = Palette.Ink, background = Palette.Fg, fontWeight = FontWeight.Bold)) { append(text.substring(i, i + q.length)) }
        start = i + q.length
    }
}

/** Przesunięcie rozmowy w lewo / w prawo wykonuje akcję z ustawień. */
@Composable
private fun SwipeRow(vm: AppViewModel, item: ConversationItem, content: @Composable () -> Unit) {
    val left = vm.settings.swipeLeft
    val right = vm.settings.swipeRight
    if (left == SwipeAction.NONE && right == SwipeAction.NONE) {
        content(); return
    }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    var armed by remember { mutableStateOf(false) }
    val action = when {
        offset.value > 0 -> right
        offset.value < 0 -> left
        else -> SwipeAction.NONE
    }
    Box(Modifier.fillMaxWidth()) {
        if (action != SwipeAction.NONE) {
            Row(
                Modifier
                    .matchParentSize()
                    .background(if (action == SwipeAction.DELETE) Palette.Record else if (armed) Palette.Fg else Palette.PanelHigher)
                    .padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (offset.value > 0) Arrangement.Start else Arrangement.End,
            ) {
                val tint = if (action == SwipeAction.DELETE) Color.White else if (armed) Palette.Ink else Palette.Fg
                Icon(swipeIcon(action, item), null, tint = tint)
                Spacer(Modifier.width(8.dp))
                Text(swipeLabel(action, item), color = tint, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(Palette.Ink)
                .pointerInput(item.conv.threadId, left, right) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val done = abs(offset.value) >= threshold
                            val a = if (offset.value > 0) right else left
                            scope.launch { offset.animateTo(0f) }
                            armed = false
                            if (done) runSwipe(vm, a, item)
                        },
                        onDragCancel = {
                            armed = false
                            scope.launch { offset.animateTo(0f) }
                        },
                    ) { change, dx ->
                        val next = offset.value + dx
                        val allowed = (next > 0 && right != SwipeAction.NONE) || (next < 0 && left != SwipeAction.NONE)
                        // Konsumujemy zawsze – poziomy ruch po wierszu nie może przełączać zakładek.
                        change.consume()
                        if (!allowed && next != 0f) return@detectHorizontalDragGestures
                        scope.launch { offset.snapTo(next) }
                        val nowArmed = abs(next) >= threshold
                        if (nowArmed != armed) {
                            armed = nowArmed
                            if (nowArmed && vm.settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                },
        ) { content() }
    }
}

private fun swipeIcon(a: SwipeAction, item: ConversationItem): ImageVector = when (a) {
    SwipeAction.ARCHIVE -> if (item.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive
    SwipeAction.READ -> if (item.conv.unread > 0) Icons.Rounded.MarkChatRead else Icons.Rounded.MarkChatUnread
    SwipeAction.PIN -> Icons.Rounded.PushPin
    SwipeAction.DELETE -> Icons.Rounded.Delete
    SwipeAction.NONE -> Icons.Rounded.Close
}

private fun swipeLabel(a: SwipeAction, item: ConversationItem): String = when (a) {
    SwipeAction.ARCHIVE -> if (item.archived) tr(R.string.przywroc) else tr(R.string.archiwizuj)
    SwipeAction.READ -> if (item.conv.unread > 0) tr(R.string.przeczytane) else tr(R.string.nieprzeczytane)
    SwipeAction.PIN -> if (item.pinned) tr(R.string.odepnij) else tr(R.string.przypnij)
    SwipeAction.DELETE -> tr(R.string.usun)
    SwipeAction.NONE -> ""
}

private fun runSwipe(vm: AppViewModel, a: SwipeAction, item: ConversationItem) {
    val ids = setOf(item.conv.threadId)
    when (a) {
        SwipeAction.ARCHIVE -> vm.archive(ids, !item.archived)
        SwipeAction.READ -> vm.markRead(ids, item.conv.unread > 0)
        SwipeAction.PIN -> {
            vm.selection = ids; vm.pinSelected()
        }
        SwipeAction.DELETE -> vm.trashThreads(ids)
        SwipeAction.NONE -> Unit
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationRow(
    vm: AppViewModel,
    item: ConversationItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val c = item.conv
    val unread = c.unread > 0
    val draft = vm.settings.drafts[c.threadId]
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) Palette.PanelHigh else Color.Transparent)
            .combinedClickable(
                onClickLabel = tr(R.string.otworz_rozmowe),
                onLongClickLabel = tr(R.string.zaznacz),
                onClick = onClick,
                onLongClick = {
                    if (vm.settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            )
            // Czytnik ekranu: gesty przesunięcia są niedostępne, więc te same akcje są w menu „Działania”.
            .semantics {
                this.selected = selected
                if (unread) stateDescription = tr(R.string.nieprzeczytane_1, c.unread)
                customActions = listOf(SwipeAction.ARCHIVE, SwipeAction.READ, SwipeAction.PIN, SwipeAction.DELETE).map { a ->
                    CustomAccessibilityAction(swipeLabel(a, item)) { runSwipe(vm, a, item); true }
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(item.title, item.photo, size = 52.dp, group = c.addresses.size > 1, colored = vm.settings.colorAvatars, selected = selected)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Nazwa i znaczniki zajmują całą wolną szerokość, dzięki czemu data trafia na prawą krawędź.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.title,
                        color = Palette.Fg,
                        fontSize = 16.sp,
                        fontWeight = if (unread) FontWeight.Black else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.muted) Icon(Icons.Rounded.NotificationsOff, tr(R.string.wyciszona), tint = Palette.TextFaint, modifier = Modifier.padding(start = 5.dp).size(14.dp))
                    if (item.pinned) Icon(Icons.Rounded.PushPin, tr(R.string.przypieta), tint = Palette.TextDim, modifier = Modifier.padding(start = 5.dp).size(14.dp))
                }
                Text(
                    formatListTime(c.date, vm.settings.relativeTimes),
                    color = if (unread) Palette.Fg else Palette.TextFaint,
                    fontSize = 12.sp,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val text = buildAnnotatedString {
                    if (!draft.isNullOrBlank()) {
                        withStyle(SpanStyle(color = Palette.Accent, fontWeight = FontWeight.Bold)) { append(tr(R.string.szkic)) }
                        append(draft)
                    } else {
                        append(c.snippet.replace('\n', ' '))
                    }
                }
                if (c.error) Icon(Icons.Rounded.Error, tr(R.string.blad_wysylania), tint = Palette.Record, modifier = Modifier.padding(end = 4.dp).size(15.dp))
                Text(
                    text,
                    color = if (unread) Palette.Fg else Palette.TextDim,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (unread) {
                    Text(
                        if (c.unread > 99) "99+" else c.unread.toString(),
                        color = Palette.Ink,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Palette.Fg)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
