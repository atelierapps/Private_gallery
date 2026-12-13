package com.atelierapps.vault.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.atelierapps.vault.ui.image.VaultMediaKey
import com.atelierapps.vault.ui.theme.Bg
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.atelierapps.vault.ui.theme.VaultChip
import com.atelierapps.vault.ui.theme.VaultActionChip
import com.atelierapps.vault.ui.theme.searchedBy
import com.atelierapps.vault.ui.theme.VaultSearchField
import com.atelierapps.vault.ui.theme.Brass
import com.atelierapps.vault.ui.theme.Danger
import com.atelierapps.vault.ui.theme.Ink
import com.atelierapps.vault.ui.theme.Muted
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import com.atelierapps.vault.ui.theme.VaultIconButton
import androidx.compose.material.icons.outlined.MoreVert
import com.atelierapps.vault.ui.theme.ScreenHeader
import com.atelierapps.vault.ui.theme.BrassInk
import com.atelierapps.vault.ui.theme.SurfaceHigh
import com.atelierapps.vault.ui.theme.itemCount
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Add

@Composable
fun AlbumsScreen(
    vm: AlbumsViewModel,
    onOpen: (id: String, name: String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val albums by vm.albums.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<AlbumCard?>(null) }
    var deleting by remember { mutableStateOf<AlbumCard?>(null) }
    var filling by remember { mutableStateOf<AlbumCard?>(null) }
    val tags by vm.tags.collectAsState()
    val library by vm.library.collectAsState()

    // Found as you type: by name, or by the tags an album follows, so
    // "alice" finds the albums built from her. Two quick filters and an order.
    var query by remember { mutableStateOf("") }
    var followingOnly by remember { mutableStateOf(false) }
    var emptyOnly by remember { mutableStateOf(false) }
    var order by remember { mutableStateOf(AlbumOrder.NEWEST) }
    val followingCount = albums.count { it.album.tagRule != null }
    val emptyCount = albums.count { it.count == 0 }
    val shown = albums
        .filter { (!followingOnly || it.album.tagRule != null) && (!emptyOnly || it.count == 0) }
        .let { list ->
            when (order) {
                AlbumOrder.NEWEST -> list
                AlbumOrder.NAME -> list.sortedBy { it.album.name.lowercase() }
                AlbumOrder.SIZE -> list.sortedByDescending { it.count }
            }
        }
        .searchedBy(query) { card ->
            listOf(card.album.name) + AlbumTagRule.decode(card.album.tagRule, tags)?.names.orEmpty()
        }

    Box(modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Albums", onClose)

            if (albums.isNotEmpty()) {
                VaultSearchField(query, { query = it }, placeholder = "Search albums")
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VaultChip(
                        label = "Following tags",
                        selected = followingOnly,
                        onClick = { followingOnly = !followingOnly },
                        count = followingCount,
                    )
                    VaultChip(
                        label = "Empty",
                        selected = emptyOnly,
                        onClick = { emptyOnly = !emptyOnly },
                        count = emptyCount,
                    )
                    // One chip that steps through the orders.
                    VaultActionChip(
                        order.label,
                        onClick = { order = AlbumOrder.entries[(order.ordinal + 1) % AlbumOrder.entries.size] },
                        active = order != AlbumOrder.NEWEST,
                    )
                }
            }

            if (albums.isNotEmpty() && shown.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        if (query.isNotBlank()) "Nothing matches “${query.trim()}”" else "No albums here",
                        color = Muted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    )
                }
            } else if (albums.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "No albums yet\nTap + to make one",
                        color = Muted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(shown, key = { it.album.id }) { card ->
                        AlbumTile(
                            card = card,
                            onOpen = { onOpen(card.album.id, card.album.name) },
                            onRename = { renaming = card },
                            onFill = { filling = card },
                            onDelete = { deleting = card },
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreate = true },
            containerColor = Brass,
            contentColor = BrassInk,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) { Icon(Icons.Outlined.Add, contentDescription = "New album") }
    }

    if (showCreate) {
        AlbumFromTagsDialog(
            title = "New album",
            askName = true,
            albumId = null,
            tags = tags,
            library = library,
            onConfirm = { name, ids, tagNames, all -> vm.create(name, ids, tagNames, all); showCreate = false },
            onDismiss = { showCreate = false },
        )
    }
    filling?.let { card ->
        AlbumFromTagsDialog(
            title = "Add to “${card.album.name}”",
            askName = false,
            albumId = card.album.id,
            tags = tags,
            library = library,
            onConfirm = { _, ids, tagNames, all -> vm.addToAlbum(card.album.id, ids, tagNames, all); filling = null },
            onDismiss = { filling = null },
        )
    }
    renaming?.let { card ->
        NameDialog(
            title = "Rename album",
            initial = card.album.name,
            confirmLabel = "Save",
            onConfirm = { vm.rename(card.album.id, it); renaming = null },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { card ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${card.album.name}”?") },
            text = { Text("Its ${itemCount(card.count)} stay in the library.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(card.album.id); deleting = null }) {
                    Text("Delete", color = Danger)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AlbumTile(
    card: AlbumCard,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onFill: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.clickable(onClick = onOpen)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                .background(SurfaceHigh),
        ) {
            if (card.coverId != null) {
                AsyncImage(
                    model = VaultMediaKey(card.coverId, full = false),
                    contentDescription = card.album.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Empty", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(card.album.name, color = Ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(itemCount(card.count), color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            Box {
                VaultIconButton(Icons.Outlined.MoreVert, "More", { menu = true }, size = 36)
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Add from tags…") }, onClick = { menu = false; onFill() })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Album name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }) { Text(confirmLabel, color = Brass) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The album list's orders, stepped through by one chip. */
private enum class AlbumOrder(val label: String) {
    NEWEST("Newest"),
    NAME("A–Z"),
    SIZE("Most items"),
}
