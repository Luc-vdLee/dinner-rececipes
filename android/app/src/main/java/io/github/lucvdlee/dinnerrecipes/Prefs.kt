package io.github.lucvdlee.dinnerrecipes

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Simple string storage: SharedPreferences on the phone, a map in screen tests. */
interface KV {
    fun get(key: String): String?
    fun put(key: String, value: String?)
    fun all(): Map<String, String>
    fun replaceAll(values: Map<String, String>)
}

class SharedKV(context: Context, name: String) : KV {
    private val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    override fun get(key: String): String? = sp.getString(key, null)
    override fun put(key: String, value: String?) = sp.edit().putString(key, value).apply()
    override fun all() = sp.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
    override fun replaceAll(values: Map<String, String>) = sp.edit().clear().apply { values.forEach { (k, v) -> putString(k, v) } }.apply()
}

class MemoryKV : KV {
    private val m = HashMap<String, String>()
    override fun get(key: String) = m[key]
    override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
    override fun all() = m.toMap()
    override fun replaceAll(values: Map<String, String>) { m.clear(); m.putAll(values) }
}

/** Per-device settings and check marks, like the website's localStorage. */
class Prefs(private val kv: KV) {
    constructor(context: Context) : this(SharedKV(context, "dinner"))
    private val answersSer = MapSerializer(String.serializer(), MapSerializer(String.serializer(), String.serializer()))
    private val listSer = ListSerializer(String.serializer())
    private val checksSer = MapSerializer(String.serializer(), Boolean.serializer())

    var store: String
        get() = kv.get("store") ?: "walmart"
        set(v) = kv.put("store", v)

    var view: String
        get() = kv.get("meal-view") ?: "shop"
        set(v) = kv.put("meal-view", v)

    var tab: String
        get() = kv.get("top-view") ?: "meals"
        set(v) = kv.put("top-view", v)

    var parts: List<String>?
        get() = kv.get("meal-parts")?.let { runCatching { json.decodeFromString(listSer, it) }.getOrNull() }
        set(v) = kv.put("meal-parts", json.encodeToString(listSer, v ?: emptyList()))

    var answers: Answers
        get() = kv.get("meal-choices")?.let { runCatching { json.decodeFromString(answersSer, it) }.getOrNull() } ?: emptyMap()
        set(v) = kv.put("meal-choices", json.encodeToString(answersSer, v))

    fun checks(key: String): Map<String, Boolean> =
        kv.get(key)?.let { runCatching { json.decodeFromString(checksSer, it) }.getOrNull() } ?: emptyMap()

    fun setChecks(key: String, v: Map<String, Boolean>) = kv.put(key, json.encodeToString(checksSer, v))

    // ---------- Settings tab ----------

    var theme: String
        get() = kv.get("theme") ?: "system"
        set(v) = kv.put("theme", v)

    var textScale: Float
        get() = kv.get("text-scale")?.toFloatOrNull() ?: 1f
        set(v) = kv.put("text-scale", v.toString())

    // ---------- Store mode ----------

    var storeModeOn: Boolean
        get() = kv.get("store-mode-on") != "false"
        set(v) = kv.put("store-mode-on", v.toString())

    /** "open": only checks while the app is open. "always": also asks with the app closed. */
    var storeModeWhen: String
        get() = kv.get("store-mode-when") ?: "open"
        set(v) = kv.put("store-mode-when", v)

    var enterMeters: Int
        get() = kv.get("store-enter-m")?.toIntOrNull() ?: 150
        set(v) = kv.put("store-enter-m", v.toString())

    var exitMeters: Int
        get() = kv.get("store-exit-m")?.toIntOrNull() ?: 400
        set(v) = kv.put("store-exit-m", v.toString())

    /** The saved stores; null until the first launch fills in the preloaded ones. */
    var savedStores: List<SavedStore>?
        get() = kv.get("saved-stores")?.let { runCatching { json.decodeFromString(ListSerializer(SavedStore.serializer()), it) }.getOrNull() }
        set(v) = kv.put("saved-stores", json.encodeToString(ListSerializer(SavedStore.serializer()), v ?: emptyList()))

    /** Saved store id while store mode is on. */
    var storeModeActive: String?
        get() = kv.get("store-mode-active")
        set(v) = kv.put("store-mode-active", v)

    /** Stores where "Not now" was tapped this visit; cleared once you've left. */
    var declined: List<String>
        get() = kv.get("store-declined")?.let { runCatching { json.decodeFromString(listSer, it) }.getOrNull() } ?: emptyList()
        set(v) = kv.put("store-declined", json.encodeToString(listSer, v))

    /** When the phone was first seen outside the exit distance (0 = not outside). */
    var outsideSince: Long
        get() = kv.get("store-outside-since")?.toLongOrNull() ?: 0L
        set(v) = kv.put("store-outside-since", v.toString())

    var askedLocation: Boolean
        get() = kv.get("asked-location") == "true"
        set(v) = kv.put("asked-location", v.toString())

    var localPlan: String?
        get() = kv.get("plan-local-v1")
        set(v) = kv.put("plan-local-v1", v)

    var localGroceries: String?
        get() = kv.get("groceries-local-v1")
        set(v) = kv.put("groceries-local-v1", v)
}
