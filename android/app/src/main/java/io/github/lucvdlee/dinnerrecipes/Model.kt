package io.github.lucvdlee.dinnerrecipes

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/* recipes.json: exported from the data in index.html by tools/export-recipes.js.
   Format 2 (app 3.0) added brief step text, cooking orders and short names. */

const val RECIPES_FORMAT = 2
/* pictures.json format 2 (app 4.0) added tone and slot. */
const val PICTURES_FORMAT = 2

@Serializable
data class Recipes(
    val format: Int = 1,
    val sections: List<Section>,
    val stores: List<Store>,
    val items: List<Item>,
    val components: List<Component>,
    val meals: List<Meal>,
    val guess: List<Guess> = emptyList(),
) {
    val itemById by lazy { items.associateBy { it.id } }
    val componentById by lazy { components.associateBy { it.id } }
    val sectionById by lazy { sections.associateBy { it.id } }
    /** Catalog item for a name on the grocery list, in full or in short ("Bacon"). */
    val itemByName by lazy { items.associateBy { normName(it.label) } + items.associateBy { normName(it.name) } }
    /** Two names with the same key are the same thing on the list. */
    fun listKey(name: String): String = normName(name).let { itemByName[it]?.id ?: it }
    private val guessRegex by lazy { guess.mapNotNull { g -> runCatching { Regex(g.pattern) to g.section }.getOrNull() } }

    fun store(id: String): Store = stores.firstOrNull { it.id == id } ?: stores.first()

    /** Sections in the store's walking order. */
    fun sectionsFor(storeId: String): List<Section> = store(storeId).order.mapNotNull { sectionById[it] }

    /** Same guess as the website: the first matching word list wins. */
    fun guessSection(name: String): String {
        val s = name.lowercase()
        return guessRegex.firstOrNull { it.first.containsMatchIn(s) }?.second ?: "other"
    }
}

@Serializable data class Section(val id: String, val label: String)
@Serializable data class Store(val id: String, val name: String, val order: List<String>)
@Serializable data class Walmart(val buy: String? = null, val price: String? = null)
@Serializable data class Item(val id: String, val section: String, val name: String, val short: String? = null, val buy: String? = null, val walmart: Walmart? = null) {
    /** The name without the shopping detail: "Bacon" for "Bacon, regular cut". */
    val label get() = plain(short ?: name)
}

@Serializable
data class Component(
    val id: String,
    val name: String,
    val short: String,
    val kind: String,
    val minutes: Int,
    val serves: Int = 4,
    /** A warning to read before starting (html). */
    val note: String? = null,
    val uses: List<Use>,
    val choices: List<Choice> = emptyList(),
    val with: List<With> = emptyList(),
    val steps: List<Step>,
)

@Serializable data class Use(val item: String, val amount: String = "", val short: String? = null, val optional: Boolean = false, @SerialName("if") val cond: Map<String, String>? = null)
@Serializable data class Choice(val id: String, val question: String, val options: List<ChoiceOption>)
@Serializable data class ChoiceOption(val value: String, val label: String)
@Serializable data class With(val component: String, val note: String? = null, val plan: String? = null)
@Serializable data class Para(val html: String, @SerialName("if") val cond: Map<String, String>? = null)
@Serializable data class StepTimer(val seconds: Int, val label: String, val name: String? = null) {
    /** "Oven" for a running timer. */
    val shown get() = name ?: label.removeSuffix(" timer").replaceFirstChar { it.uppercase() }
}
@Serializable data class Extra(val component: String, val html: String)

@Serializable
data class Step(
    val title: String,
    val `when`: String? = null,
    @SerialName("if") val cond: Map<String, String>? = null,
    val p: List<Para>,
    /** The step in a few short sentences, without repeating the amounts in need. */
    val brief: List<Para> = emptyList(),
    /** What this step uses, shown as bullets above the step text. */
    val need: List<Para> = emptyList(),
    val tip: String? = null,
    val timer: StepTimer? = null,
    val extra: List<Extra> = emptyList(),
)

@Serializable data class StepRef(val component: String, val step: Int)
@Serializable
data class Meal(
    val id: String, val name: String, val short: String? = null, val parts: List<String>,
    /** One cooking order for the whole meal, across its parts. */
    val order: List<StepRef> = emptyList(),
) { val label get() = plain(short ?: name) }
@Serializable data class Guess(val pattern: String, val section: String)

/* prices.json: written by the scheduled price check (PRICE_CHECK.md) */

@Serializable data class Prices(val checkedAt: String? = null, val stores: Map<String, StorePrices> = emptyMap())
@Serializable data class StorePrices(val items: Map<String, PriceItem> = emptyMap(), val used: Map<String, Map<String, Double>> = emptyMap())
@Serializable data class PriceItem(val product: String? = null, val size: String? = null, val price: Double? = null, val url: String? = null, val staple: Boolean = false)

/* pictures.json: the dish drawings, and which part of a meal uses which */

@Serializable
data class Pictures(
    val format: Int = 1,
    val pictures: Map<String, List<Shape>> = emptyMap(),
    val components: Map<String, PictureRef> = emptyMap(),
    /** Saved meals that don't go by the picture of their first part. */
    val meals: Map<String, PictureRef> = emptyMap(),
    val fallback: PictureRef = PictureRef("", "#e6e3e8"),
)
/** tone: the color of a part in the app (a name in Theme.kt). slot: "bread" or "sauce"; other parts are a main or a side by their kind. */
@Serializable data class PictureRef(val picture: String, val tint: String = "", val tone: String? = null, val slot: String? = null)
/** t: "f" filled, "l" line, "d" thin detail line. d: svg path on a 200 box. c: color. */
@Serializable data class Shape(val t: String, val d: String, val c: String? = null)

val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

/** One shopping-list line: an ingredient and every picked component that uses it. */
data class ShopLine(val item: Item, val uses: List<ShopUse>, val allOptional: Boolean)
data class ShopUse(val component: Component, val amount: String, val short: String, val optional: Boolean)

/** A grocery-list document, same shape as the website's: {name, note, section, checked, createdAt, addedBy?, checkedBy?} */
data class Grocery(
    val id: String,
    val name: String,
    val note: String = "",
    val section: String = "other",
    val checked: Boolean = false,
    val createdAt: Long = 0,
    val addedBy: String? = null,
    val checkedBy: String? = null,
    /** Which planned meals put this item on the list: plan entry id to the amount text it added. */
    val plan: Map<String, String> = emptyMap(),
)

/**
 * One planned meal. The app shows them in the order they were added; day (0 = Monday ... 6 = Sunday)
 * is for the website's week. Same shape on the website.
 */
data class PlanEntry(
    val id: String,
    val day: Int,
    val name: String,
    val parts: List<String>,
    val answers: Map<String, Map<String, String>> = emptyMap(),
    val createdAt: Long = 0,
    val onList: Boolean = false,
    val addedBy: String? = null,
)
