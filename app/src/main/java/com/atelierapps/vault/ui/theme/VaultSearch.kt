package com.atelierapps.vault.ui.theme

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.atelierapps.vault.filter.Search

/**
 * A search bar that narrows the list on every keystroke — no Search button,
 * nothing to submit. Clear (×) appears once there's something to clear.
 */
@Composable
fun VaultSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(placeholder, color = Muted) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = Muted) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            { VaultIconButton(Icons.Outlined.Close, "Clear search", { onQueryChange("") }, tint = Muted, size = 36) }
        },
        singleLine = true,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/**
 * [items] narrowed to those whose [fields] answer [query], forgiving a typo the
 * way the main search does ([Search]), with exact matches ahead of near ones
 * and the list's own order kept within each. A blank query keeps everything.
 */
fun <T> List<T>.searchedBy(query: String, fields: (T) -> List<String>): List<T> {
    if (query.isBlank()) return this
    val scored = mapNotNull { item ->
        val s = Search.score(query, fields(item))
        if (s == Search.NONE) null else item to s
    }
    return scored.filter { it.second == Search.EXACT }.map { it.first } +
        scored.filter { it.second != Search.EXACT }.map { it.first }
}
