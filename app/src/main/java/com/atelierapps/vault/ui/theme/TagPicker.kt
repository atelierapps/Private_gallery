package com.atelierapps.vault.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.atelierapps.vault.data.entity.TagEntity
import com.atelierapps.vault.session.TagPrefs

/**
 * Every tag you have, findable — in a box that cannot run out of room.
 *
 * With a few dozen tags a plain chip cloud worked. With hundreds it stopped
 * working, and the failure was quiet: you could only apply a tag you could
 * remember well enough to scroll to, so in practice one or two got used and the
 * rest were created once and never seen again. So:
 *
 *  - **One field that both finds and adds.** Typing narrows the chips to
 *    matches (prefix matches first); anything typed that isn't an existing tag
 *    is created on save, and the field says so. It used to be a "new tag" box
 *    that searched nothing, sitting under a list it couldn't filter.
 *  - **Pages you swipe between:** People (once any tag is marked as a
 *    person), Recent (what you applied lately, then the rest by use), Most
 *    used, A–Z. The tabs follow the swipe and still take a tap; the last
 *    order is remembered. People are kept off the other pages and subjects
 *    off People, so neither list is padded with the other. Search looks
 *    through both, people first.
 *  - **Counts on every chip**, so "most used" is visible rather than implied.
 *  - **What the item already has, first**, when tagging one item. Captured
 *    once when the picker opens, so chips don't jump under your finger.
 *
 * No cap, still: a cap is invisible, and with two dozen tags you simply don't
 * find the one you want. The chips scroll inside a bounded height because
 * Material's `AlertDialog` gives its body `weight(1f, fill = false)` and no
 * scroll of its own, so a tall chip area is quietly cut off at the dialog edge.
 *
 * [maxHeight] `null` means the caller is already inside a vertical scroll and
 * will do the scrolling itself; nesting two would fight for the same drag.
 * [compact] is a single sideways row for tight spots (the import bar).
 * [allowCreate] false makes the field search-only (the filter dialog).
 *
 * [text] may hold several comma-separated names; only the part after the last
 * comma is used as the search, and picking a chip clears that part.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPicker(
    tags: List<TagEntity>,
    isPicked: (String) -> Boolean,
    onToggle: (String) -> Unit,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp? = 240.dp,
    compact: Boolean = false,
    allowCreate: Boolean = true,
    /** Heading for what was already picked when the picker opened. */
    pickedLabel: String = "On this item",
    /**
     * Keep everything picked so far in one row above the pages, whatever page
     * you're on. For pickers that build a combination (an album from a person
     * plus a subject, a filter): with pages, a person picked on People was
     * otherwise out of sight the moment you swiped to the subjects.
     */
    showPicked: Boolean = false,
) {
    val context = LocalContext.current
    var order by remember { mutableStateOf(TagPrefs.order(context)) }
    val recentIds = remember { TagPrefs.recentIds(context) }
    // Keyed on emptiness so it is taken once the tags have actually loaded,
    // and never again after that.
    val initiallyPicked = remember(tags.isEmpty()) {
        tags.filter { isPicked(it.name) }.mapTo(HashSet()) { it.id }
    }
    // Remembered unconditionally: a remember inside a branch is only safe while
    // the branch never flips, and that is not a property worth relying on.
    val hScroll = rememberScrollState()

    val token = text.substringAfterLast(',').trim()
    val searching = token.isNotEmpty()
    val exact = searching && tags.any { it.name.equals(token, ignoreCase = true) }

    // Picking a chip while searching consumes what was typed, so the field is
    // ready for the next one instead of holding a now-redundant search.
    val toggle: (String) -> Unit = { name ->
        onToggle(name)
        if (searching) {
            val head = text.substringBeforeLast(',', missingDelimiterValue = "")
            onTextChange(if (head.isBlank()) "" else "$head, ")
        }
    }

    // The pages you swipe between: People first when there are any, then the
    // three orders over everything that isn't a person. Two lists of the same
    // tags would make each page longer for nothing; a person in "A–Z" is just
    // in the way of the subjects you were looking for.
    val people = remember(tags) { tags.filter { it.isPerson } }
    val subjects = remember(tags) { tags.filterNot { it.isPerson } }
    val pages: List<PickerPage> = remember(people.isNotEmpty()) {
        buildList {
            if (people.isNotEmpty()) add(PickerPage(PEOPLE_LABEL, people = true, order = TagPrefs.Order.MOST_USED))
            TagPrefs.Order.entries.forEach { add(PickerPage(it.label, people = false, order = it)) }
        }
    }

    // Search cuts across pages: you're looking for a name, not browsing an order.
    val searchHits: List<Pair<String?, List<TagEntity>>> = remember(tags, order, token) {
        if (!searching) {
            emptyList()
        } else {
            val ranked = { list: List<TagEntity> ->
                val matches = arrangeTags(list, order, recentIds).filter { it.name.contains(token, ignoreCase = true) }
                val (prefix, rest) = matches.partition { it.name.startsWith(token, ignoreCase = true) }
                prefix + rest
            }
            val p = ranked(people)
            val t = ranked(subjects)
            buildList {
                if (p.isNotEmpty()) add((if (t.isEmpty()) null else PEOPLE_LABEL) to p)
                if (t.isNotEmpty()) add((if (p.isEmpty()) null else "Tags") to t)
            }
        }
    }

    // The field and its hint, shared by both layouts. Above the list in the
    // full picker, so it stays in view however far the chips scroll; below the
    // single row in the compact one, where the row is short anyway.
    val field: @Composable () -> Unit = {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = {
                Text(
                    when {
                        !allowCreate -> "Search tags"
                        tags.isEmpty() -> "New tags, comma-separated"
                        else -> "Find or add tags"
                    },
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        if (allowCreate && searching && !exact) {
            Text(
                "“$token” — new tag",
                color = Muted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    Column(modifier.fillMaxWidth()) {
        if (compact) {
            val flat = if (searching) {
                searchHits.flatMap { it.second }
            } else {
                val (first, rest) = arrangeTags(tags, order, recentIds).partition { it.id in initiallyPicked }
                first + rest
            }
            if (flat.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(hScroll),
                ) {
                    flat.forEach { tag -> TagChip(tag, isPicked(tag.name)) { toggle(tag.name) } }
                }
            }
            field()
        } else if (tags.isNotEmpty()) {
            // Recreated when the People page comes or goes, so page indexes
            // never point at the wrong list. Starts on the order last used.
            key(pages.size) {
                val start = pages.indexOfFirst { !it.people && it.order == order }.coerceAtLeast(0)
                val pager = rememberPagerState(initialPage = start) { pages.size }
                val scope = rememberCoroutineScope()
                LaunchedEffect(pager.settledPage) {
                    val page = pages.getOrNull(pager.settledPage) ?: return@LaunchedEffect
                    if (!page.people && page.order != order) {
                        order = page.order
                        TagPrefs.setOrder(context, page.order)
                    }
                }
                if (!searching) {
                    PageTabs(pages, pager.targetPage) { i -> scope.launch { pager.animateScrollToPage(i) } }
                }
                if (showPicked) {
                    // People first, as everywhere; tap one to drop it.
                    val now = tags.filter { isPicked(it.name) }.sortedByDescending { it.isPerson }
                    if (now.isNotEmpty()) {
                        ChipGroups(
                            groups = listOf(pickedLabel to now),
                            maxHeight = null,
                            isPicked = isPicked,
                            onToggle = toggle,
                            empty = null,
                        )
                    }
                }
                field()
                if (searching) {
                    ChipGroups(
                        groups = searchHits,
                        maxHeight = maxHeight,
                        isPicked = isPicked,
                        onToggle = toggle,
                        empty = if (!allowCreate) "No tag matches “$token”" else null,
                    )
                } else {
                    // Swipe sideways between People and the three orders; the
                    // tabs above follow, and still take a tap.
                    HorizontalPager(
                        state = pager,
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth(),
                    ) { i ->
                        val page = pages[i]
                        // With the summary row on, picks live there; listing them
                        // again at the top of each page would only repeat them.
                        val firstGroup = if (showPicked) emptySet() else initiallyPicked
                        val groups = remember(page, tags, firstGroup, pickedLabel) {
                            pageGroups(if (page.people) people else subjects, page.order, recentIds, firstGroup, pickedLabel)
                        }
                        ChipGroups(
                            groups = groups,
                            maxHeight = maxHeight,
                            isPicked = isPicked,
                            onToggle = toggle,
                            empty = if (page.people) "No people yet" else "No tags here",
                        )
                    }
                }
            }
        } else {
            field()
        }
    }
}

private const val PEOPLE_LABEL = "People"

/** One swipeable page of the picker. */
private data class PickerPage(val label: String, val people: Boolean, val order: TagPrefs.Order)

/** What's on one page: the item's own tags first, then the rest in [order]. */
private fun pageGroups(
    tags: List<TagEntity>,
    order: TagPrefs.Order,
    recentIds: List<String>,
    initiallyPicked: Set<String>,
    pickedLabel: String,
): List<Pair<String?, List<TagEntity>>> {
    val first = tags.filter { it.id in initiallyPicked }
    val others = tags.filter { it.id !in initiallyPicked }
    val out = mutableListOf<Pair<String?, List<TagEntity>>>()
    if (first.isNotEmpty()) out += pickedLabel to arrangeTags(first, order, recentIds)
    if (order == TagPrefs.Order.RECENT) {
        val recentSet = recentIds.toSet()
        val recent = arrangeTags(others.filter { it.id in recentSet }, order, recentIds)
        val rest = arrangeTags(others.filter { it.id !in recentSet }, TagPrefs.Order.MOST_USED, recentIds)
        if (recent.isNotEmpty()) out += "Recently used" to recent
        if (rest.isNotEmpty()) out += (if (out.isEmpty()) null else "All tags") to rest
    } else if (others.isNotEmpty()) {
        out += (if (out.isEmpty()) null else "All") to arrangeTags(others, order, recentIds)
    }
    return out
}

/**
 * Labelled chip groups in a bounded, scrolling column ([maxHeight] null: the
 * caller scrolls). Each pager page gets its own scroll position.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroups(
    groups: List<Pair<String?, List<TagEntity>>>,
    maxHeight: Dp?,
    isPicked: (String) -> Boolean,
    onToggle: (String) -> Unit,
    empty: String?,
) {
    val scroll = rememberScrollState()
    val bounds =
        if (maxHeight == null) Modifier
        else Modifier.heightIn(max = maxHeight).verticalScroll(scroll)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).then(bounds)) {
        groups.forEach { (label, list) ->
            if (label != null) {
                Text(
                    label.uppercase(),
                    color = Muted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                list.forEach { tag -> TagChip(tag, isPicked(tag.name)) { onToggle(tag.name) } }
            }
        }
        if (groups.all { it.second.isEmpty() } && empty != null) {
            Text(empty, color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

/**
 * The page names as one segmented control, kept in step with the swipe: the
 * page you're on sits on a raised segment, and a tap still jumps straight
 * there.
 */
@Composable
private fun PageTabs(pages: List<PickerPage>, current: Int, onPick: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Surface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        pages.forEachIndexed { i, page ->
            val on = i == current
            Text(
                page.label,
                color = if (on) Brass else Muted,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) Hairline else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab, onClick = { onPick(i) })
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun TagChip(tag: TagEntity, on: Boolean, onClick: () -> Unit) {
    // People go by their name; "#" is for subjects.
    VaultChip(label = (if (tag.isPerson) "" else "#") + tag.name, selected = on, onClick = onClick, count = tag.useCount)
}

/**
 * The one ordering rule, shared with the share sheet's quick tags so the two
 * never disagree. `useCount` is the live member count when the list came from
 * [com.atelierapps.vault.data.db.TagDao.observeAll].
 */
fun arrangeTags(tags: List<TagEntity>, order: TagPrefs.Order, recentIds: List<String>): List<TagEntity> {
    val byUse = compareByDescending<TagEntity> { it.useCount }.thenBy { it.name.lowercase() }
    return when (order) {
        TagPrefs.Order.MOST_USED -> tags.sortedWith(byUse)
        TagPrefs.Order.NAME -> tags.sortedBy { it.name.lowercase() }
        TagPrefs.Order.RECENT -> {
            val rank = recentIds.withIndex().associate { (i, id) -> id to i }
            tags.sortedWith(compareBy<TagEntity> { rank[it.id] ?: Int.MAX_VALUE }.then(byUse))
        }
    }
}
