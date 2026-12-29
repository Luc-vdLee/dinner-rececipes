package io.github.lucvdlee.dinnerrecipes

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Recipes and prices come from the live website, so new recipes show up without a new app.
 * Order on start: the last downloaded copy (or the copy built into the app), then the website.
 */
open class SiteData(private val context: Context) {
    companion object {
        const val SITE = "https://luc-vdlee.github.io/dinner-rececipes/"
    }

    private fun cacheFile(name: String) = File(context.filesDir, name)

    private fun localText(name: String): String? =
        cacheFile(name).takeIf { it.exists() }?.readText()
            ?: runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull()

    open fun localRecipes(): Recipes? = localText("recipes.json")?.let { parseRecipes(it) }
        // A broken download must never stop the app: fall back to the built-in copy.
        ?: runCatching { context.assets.open("recipes.json").bufferedReader().use { parseRecipes(it.readText()) } }.getOrNull()

    open fun localPrices(): Prices? = localText("prices.json")?.let { parsePrices(it) }

    open fun localPictures(): Pictures? = localText("pictures.json")?.let { parsePictures(it) }
        ?: runCatching { context.assets.open("pictures.json").bufferedReader().use { parsePictures(it.readText()) } }.getOrNull()

    open suspend fun fetchRecipes(): Recipes? = fetch("recipes.json") { parseRecipes(it) }
    open suspend fun fetchPrices(): Prices? = fetch("prices.json") { parsePrices(it) }
    open suspend fun fetchPictures(): Pictures? = fetch("pictures.json") { parsePictures(it) }

    // An older recipes.json has no cooking orders or short steps, so the copy in the app is better.
    private fun parseRecipes(text: String): Recipes? = runCatching {
        json.decodeFromString<Recipes>(text).takeIf { it.components.isNotEmpty() && it.stores.isNotEmpty() && it.format >= RECIPES_FORMAT }
    }.getOrNull()

    private fun parsePrices(text: String): Prices? = runCatching { json.decodeFromString<Prices>(text) }.getOrNull()

    private fun parsePictures(text: String): Pictures? = runCatching { json.decodeFromString<Pictures>(text).takeIf { it.pictures.isNotEmpty() && it.format >= PICTURES_FORMAT } }.getOrNull()

    private suspend fun <T> fetch(name: String, parse: (String) -> T?): T? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL(SITE + name).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000; conn.readTimeout = 10000
            conn.useCaches = false
            conn.setRequestProperty("Cache-Control", "no-cache")
            try {
                if (conn.responseCode != 200) return@runCatching null
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val parsed = parse(text) ?: return@runCatching null
                cacheFile(name).writeText(text)
                parsed
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}
