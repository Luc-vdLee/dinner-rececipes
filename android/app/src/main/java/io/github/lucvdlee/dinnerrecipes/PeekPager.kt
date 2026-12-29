package io.github.lucvdlee.dinnerrecipes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val PEEK = 64.dp

/** The strip a page shows while it is still the next one. */
data class Peek(val tone: Tone, val text: String, val side: String = "", val label: String, val divider: Boolean)

/**
 * Pages that fill the screen, one above the other. The top of the next page stays in view as a strip in its own
 * color, which says what it is and can be tapped. Swiping up opens it: the strip fades and the page moves into place.
 */
@Composable
fun PeekPager(state: PagerState, key: (Int) -> Any, peek: (Int) -> Peek, modifier: Modifier = Modifier, page: @Composable (Int) -> Unit) {
    val k = LocalKitchen.current
    val scope = rememberCoroutineScope()
    VerticalPager(state, modifier, contentPadding = PaddingValues(bottom = PEEK), key = { if (it < state.pageCount) key(it) else it }) { i ->
        if (i >= state.pageCount) return@VerticalPager
        val p = peek(i)
        // 1 while this is the next page, 0 once it fills the screen.
        fun late() = ((i - state.currentPage) - state.currentPageOffsetFraction).coerceIn(0f, 1f)
        val strip by remember(i, state) { derivedStateOf { late() > .02f } }
        val next by remember(i, state) { derivedStateOf { late() > .5f } }
        // Nothing comes after the last page, so it also fills the strip's place.
        val extra = if (i == state.pageCount - 1) PEEK else 0.dp
        Band(p.tone, Modifier.layout { m, c ->
            val h = c.maxHeight + extra.roundToPx()
            val placed = m.measure(c.copy(minHeight = h, maxHeight = h))
            layout(placed.width, c.maxHeight) { placed.place(0, 0) }
        }.fillMaxWidth().clipToBounds()) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = late() * PEEK.toPx() }.then(if (next) Modifier.clearAndSetSemantics { } else Modifier)) { page(i) }
            if (strip) Row(Modifier.fillMaxWidth().height(PEEK).graphicsLayer { alpha = late() }.background(p.tone.bg)
                .clickable(role = Role.Button) { scope.launch { state.animateScrollToPage(i) } }.semantics { contentDescription = p.label }
                .padding(horizontal = 20.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(p.text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (p.side.isNotEmpty()) Text(p.side, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                Icon(Ic.down, null, Modifier.size(24.dp))
            }
            if (strip && p.divider) Box(Modifier.fillMaxWidth().height(3.dp).graphicsLayer { alpha = late() }.background(k.bg))
        }
    }
}
