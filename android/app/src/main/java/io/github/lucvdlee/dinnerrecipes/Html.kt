package io.github.lucvdlee.dinnerrecipes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml

/** Recipe text is small html from index.html. Amounts (<span class="amt">) are bold, as on the website. */
@Composable
fun html(text: String): AnnotatedString {
    val k = LocalKitchen.current
    return remember(text, k) {
        AnnotatedString.fromHtml(
            text.replace(Regex("<span class=\"amt\">(.*?)</span>"), "<b>$1</b>"),
            TextLinkStyles(SpanStyle(color = k.accent)),
        )
    }
}

/** Plain text for names that may hold tags or entities like &amp;. */
fun plain(text: String): String = text.replace(Regex("<[^>]+>"), "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
