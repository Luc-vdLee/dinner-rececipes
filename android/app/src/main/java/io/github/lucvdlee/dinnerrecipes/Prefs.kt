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

    var localGroceries: String?
        get() = kv.get("groceries-local-v1")
        set(v) = kv.put("groceries-local-v1", v)
}
