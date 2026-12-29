package io.github.lucvdlee.dinnerrecipes

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class GroceryState(
    val items: List<Grocery> = emptyList(),
    val loaded: Boolean = false,
    val shared: Boolean = false,
    val status: String = "Loading your grocery list…",
    val canSignIn: Boolean = false,
    val signedInAs: String? = null,
    val broken: Boolean = false,
    val plan: List<PlanEntry> = emptyList(),
    val planError: String? = null,
    /** The planned meals have arrived (from the phone or the shared list). */
    val planLoaded: Boolean = false,
    /** Something to tell people about the list: offline, no access, a change that didn't save. */
    val notice: String? = null,
)

/**
 * The grocery list. Signed in with Google: the household's shared Firestore list, the same one the
 * website and Alexa use (Firestore keeps an offline copy). Otherwise: saved on this phone only.
 */
class Groceries(private val context: Context, private val prefs: Prefs) {
    private val _state = MutableStateFlow(GroceryState())
    val state: StateFlow<GroceryState> = _state.asStateFlow()

    /** First name from the Google account, stamped on shared items as addedBy / checkedBy. */
    var who: String = ""
        private set

    private val firebaseReady = FirebaseApp.getApps(context).isNotEmpty()
    private val webClientId: String? = context.resources
        .getIdentifier("default_web_client_id", "string", context.packageName)
        .takeIf { it != 0 }?.let { context.getString(it) }
    private var listener: ListenerRegistration? = null
    private var planListener: ListenerRegistration? = null

    init {
        if (firebaseReady) {
            FirebaseAuth.getInstance().addAuthStateListener { auth -> onUser(auth.currentUser) }
        } else {
            startLocal("Saved on this phone only. The shared list isn't set up in this version of the app.")
        }
    }

    private fun onUser(u: com.google.firebase.auth.FirebaseUser?) {
        who = if (u == null) "" else (u.displayName ?: "").trim().split(Regex("\\s+")).firstOrNull().orEmpty()
            .ifEmpty { (u.email ?: "").substringBefore("@") }
        if (u == null) startLocal("Saved on this phone only until you sign in.")
        else startShared(u.email ?: u.displayName ?: "you")
    }

    // ---------- Local list ----------

    private var local = false

    private fun startLocal(status: String) {
        listener?.remove(); listener = null
        planListener?.remove(); planListener = null
        local = true
        _state.value = GroceryState(readLocal(), loaded = true, shared = false, status = status,
            canSignIn = firebaseReady && webClientId != null, plan = readLocalPlan(), planLoaded = true)
    }

    private fun obj(o: Map<String, String>) = buildJsonObject { o.forEach { (k, v) -> put(k, v) } }
    private fun strMap(e: kotlinx.serialization.json.JsonElement?): Map<String, String> =
        (e as? kotlinx.serialization.json.JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }?.toMap() ?: emptyMap()

    private fun readLocalPlan(): List<PlanEntry> = runCatching {
        Json.parseToJsonElement(prefs.localPlan ?: "[]").jsonArray.map { e ->
            val o = e.jsonObject
            fun s(k: String) = (o[k] as? JsonPrimitive)?.content
            PlanEntry(s("id") ?: "", s("day")?.toIntOrNull() ?: 0, s("name") ?: "",
                o["parts"]?.jsonArray?.map { (it as JsonPrimitive).content } ?: emptyList(),
                (o["answers"] as? kotlinx.serialization.json.JsonObject)?.mapValues { strMap(it.value) } ?: emptyMap(),
                s("createdAt")?.toLongOrNull() ?: 0, s("onList")?.toBoolean() ?: false)
        }
    }.getOrDefault(emptyList())

    private fun writeLocalPlan(plan: List<PlanEntry>) {
        prefs.localPlan = kotlinx.serialization.json.JsonArray(plan.map { p ->
            buildJsonObject {
                put("id", p.id); put("day", p.day); put("name", p.name)
                put("parts", kotlinx.serialization.json.JsonArray(p.parts.map { JsonPrimitive(it) }))
                put("answers", buildJsonObject { p.answers.forEach { (k, v) -> put(k, obj(v)) } })
                put("createdAt", p.createdAt); put("onList", p.onList)
            }
        }).toString()
        _state.update { it.copy(plan = plan) }
    }

    private fun readLocal(): List<Grocery> = runCatching {
        Json.parseToJsonElement(prefs.localGroceries ?: "[]").jsonArray.map { e ->
            val o = e.jsonObject
            fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            Grocery(s("id") ?: "", s("name") ?: "", s("note") ?: "", s("section") ?: "other",
                (o["checked"] as? JsonPrimitive)?.booleanOrNull ?: false,
                (o["createdAt"] as? JsonPrimitive)?.longOrNull ?: 0, s("addedBy"), s("checkedBy"), strMap(o["plan"]))
        }
    }.getOrDefault(emptyList())

    private fun writeLocal(items: List<Grocery>) {
        prefs.localGroceries = kotlinx.serialization.json.JsonArray(items.map { g ->
            buildJsonObject {
                put("id", g.id); put("name", g.name); put("note", g.note); put("section", g.section)
                put("checked", g.checked); put("createdAt", g.createdAt)
                if (g.plan.isNotEmpty()) put("plan", obj(g.plan))
            }
        }).toString()
        _state.update { it.copy(items = items) }
    }

    // ---------- Shared list ----------

    private fun startShared(email: String) {
        listener?.remove()
        planListener?.remove()
        local = false
        planListener = FirebaseFirestore.getInstance().collection("plan").addSnapshotListener { snap, err ->
            if (err != null) {
                _state.update {
                    it.copy(planLoaded = true, planError = if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                        "This account doesn't have access to the shared meals." else "The shared meals aren't available right now. Reopen the app to try again.")
                }
                return@addSnapshotListener
            }
            if (snap != null) _state.update { it.copy(plan = snap.documents.map(::planFromDoc), planError = null, planLoaded = true) }
        }
        _state.value = GroceryState(loaded = false, shared = true, status = "Loading your list…", signedInAs = email)
        listener = FirebaseFirestore.getInstance().collection("groceries")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) {
                    _state.update {
                        val text = if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                            "This account doesn't have access to the shared list. Ask whoever set up the list to add your email."
                        else "Your shared list isn't available right now. Reopen the app to try again."
                        it.copy(loaded = true, broken = true, status = text, notice = text)
                    }
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                val offline = snap.metadata.isFromCache
                _state.update {
                    it.copy(items = snap.documents.map(::fromDoc), loaded = true, broken = false,
                        status = if (offline) "Offline. Changes sync when you're back online." else "Shared with your household. Changes show up on everyone's phone.",
                        notice = if (offline) "Offline. Changes sync when you're back online." else null)
                }
            }
    }

    private fun fromDoc(d: DocumentSnapshot) = Grocery(
        id = d.id,
        name = d.getString("name") ?: "",
        note = d.getString("note") ?: "",
        section = d.getString("section") ?: "other",
        checked = d.getBoolean("checked") ?: false,
        createdAt = (d.get("createdAt") as? Number)?.toLong() ?: 0,
        addedBy = d.getString("addedBy"),
        checkedBy = d.getString("checkedBy"),
        plan = (d.get("plan") as? Map<*, *>)?.mapNotNull { (k, v) -> if (k is String && v != null) k to v.toString() else null }?.toMap() ?: emptyMap(),
    )

    @Suppress("UNCHECKED_CAST")
    private fun planFromDoc(d: DocumentSnapshot) = PlanEntry(
        id = d.id,
        day = (d.get("day") as? Number)?.toInt() ?: 0,
        name = d.getString("name") ?: "",
        parts = (d.get("parts") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
        answers = (d.get("answers") as? Map<*, *>)?.mapNotNull { (k, v) ->
            if (k !is String || v !is Map<*, *>) null
            else k to v.mapNotNull { (a, b) -> if (a is String && b is String) a to b else null }.toMap()
        }?.toMap() ?: emptyMap(),
        createdAt = (d.get("createdAt") as? Number)?.toLong() ?: 0,
        onList = d.getBoolean("onList") ?: false,
        addedBy = d.getString("addedBy"),
    )

    // ---------- Changes (each write stands alone: never chain shared-list writes) ----------

    private fun failed(msg: String) = _state.update { it.copy(status = msg, notice = msg) }

    private fun newId(p: String) = p + java.lang.Long.toString(System.currentTimeMillis(), 36) + (1000..9999).random()

    fun add(name: String, note: String, section: String, createdAt: Long = System.currentTimeMillis(), plan: Map<String, String> = emptyMap()) {
        if (local) {
            writeLocal(readLocal() + Grocery(newId("g"), name, note, section, false, createdAt, plan = plan))
            return
        }
        val doc = hashMapOf<String, Any>("name" to name, "note" to note, "section" to section, "checked" to false, "createdAt" to createdAt)
        if (who.isNotEmpty()) doc["addedBy"] = who
        if (plan.isNotEmpty()) doc["plan"] = plan
        FirebaseFirestore.getInstance().collection("groceries").add(doc)
            .addOnFailureListener { failed("An item didn't save. Check your connection and try again.") }
    }

    fun setChecked(g: Grocery, checked: Boolean) {
        if (local) { writeLocal(readLocal().map { if (it.id == g.id) it.copy(checked = checked) else it }); return }
        val patch = hashMapOf<String, Any>("checked" to checked)
        if (who.isNotEmpty() || !g.checkedBy.isNullOrEmpty()) patch["checkedBy"] = if (checked) who else ""
        FirebaseFirestore.getInstance().collection("groceries").document(g.id).update(patch)
            .addOnFailureListener { failed("That change didn't save. Check your connection and try again.") }
    }

    fun setNote(g: Grocery, note: String) {
        if (local) { writeLocal(readLocal().map { if (it.id == g.id) it.copy(note = note) else it }); return }
        FirebaseFirestore.getInstance().collection("groceries").document(g.id).update("note", note)
            .addOnFailureListener { failed("That change didn't save. Check your connection and try again.") }
    }

    fun remove(ids: Collection<String>) {
        if (ids.isEmpty()) return
        if (local) { writeLocal(readLocal().filter { it.id !in ids }); return }
        val col = FirebaseFirestore.getInstance().collection("groceries")
        ids.forEach { id ->
            col.document(id).delete().addOnFailureListener { failed("Some items couldn't be removed. Check your connection and try again.") }
        }
    }

    /** Changes to an item someone made by hand. */
    fun setDetails(g: Grocery, note: String, section: String) {
        if (local) { writeLocal(readLocal().map { if (it.id == g.id) it.copy(note = note, section = section) else it }); return }
        FirebaseFirestore.getInstance().collection("groceries").document(g.id).update(mapOf("note" to note, "section" to section))
            .addOnFailureListener { failed("That change didn't save. Check your connection and try again.") }
    }

    /** Puts items back the way they were (Undo). */
    fun restore(items: List<Grocery>) {
        if (items.isEmpty()) return
        if (local) { val ids = items.map { it.id }.toSet(); writeLocal(readLocal().filter { it.id !in ids } + items); return }
        val col = FirebaseFirestore.getInstance().collection("groceries")
        items.forEach { g ->
            val doc = hashMapOf<String, Any>("name" to g.name, "note" to g.note, "section" to g.section, "checked" to g.checked, "createdAt" to g.createdAt)
            g.addedBy?.let { doc["addedBy"] = it }; g.checkedBy?.let { doc["checkedBy"] = it }
            if (g.plan.isNotEmpty()) doc["plan"] = g.plan
            col.document(g.id).set(doc).addOnFailureListener { failed("Couldn't put an item back. Check your connection and try again.") }
        }
    }

    /** Merged amounts into an item already on the list, remembering which planned meals they came from. */
    fun mergeInto(g: Grocery, note: String, plan: Map<String, String>) {
        if (local) { writeLocal(readLocal().map { if (it.id == g.id) it.copy(note = note, plan = it.plan + plan) else it }); return }
        val patch = hashMapOf<String, Any>("note" to note)
        plan.forEach { (k, v) -> patch["plan.$k"] = v }
        FirebaseFirestore.getInstance().collection("groceries").document(g.id).update(patch)
            .addOnFailureListener { failed("That change didn't save. Check your connection and try again.") }
    }

    /**
     * A planned meal was removed: take its ingredients off the list. Checked items stay (already bought);
     * an item another planned meal also needs only loses this meal's amount.
     */
    fun unlinkPlan(planId: String) = _state.value.items.filter { !it.checked && it.plan.containsKey(planId) }.forEach { unlink(it, planId) }

    /** One item a planned meal doesn't need any more. */
    fun unlink(g: Grocery, planId: String) {
        if (g.plan.size == 1) { remove(listOf(g.id)); return }
        val rest = g.plan - planId
        val note = removeFragment(g.note, g.plan.getValue(planId), rest.values)
        if (local) writeLocal(readLocal().map { if (it.id == g.id) it.copy(note = note, plan = rest) else it })
        else FirebaseFirestore.getInstance().collection("groceries").document(g.id)
            .update(mapOf("note" to note, "plan.$planId" to FieldValue.delete()))
            .addOnFailureListener { failed("That change didn't save. Check your connection and try again.") }
    }

    /** A planned meal needs another amount of an item than before. */
    fun setAmount(g: Grocery, planId: String, amount: String) {
        val old = g.plan[planId] ?: return
        if (old != amount) mergeInto(g, mergeNote(removeFragment(g.note, old, (g.plan - planId).values), amount), mapOf(planId to amount))
    }

    // ---------- Meal plan ----------

    fun newPlanId(): String = if (local) newId("p") else FirebaseFirestore.getInstance().collection("plan").document().id

    /** Adds a planned meal under its id, or puts one back (Undo). */
    fun savePlan(e: PlanEntry) {
        if (local) { writeLocalPlan(readLocalPlan().filter { it.id != e.id } + e); return }
        val doc = hashMapOf<String, Any>("day" to e.day, "name" to e.name, "parts" to e.parts, "answers" to e.answers, "createdAt" to e.createdAt, "onList" to e.onList)
        (e.addedBy ?: who).takeIf { it.isNotEmpty() }?.let { doc["addedBy"] = it }
        FirebaseFirestore.getInstance().collection("plan").document(e.id).set(doc)
            .addOnFailureListener { failed("That meal didn't save. Check your connection and try again.") }
    }

    fun setOnList(ids: Collection<String>) {
        if (ids.isEmpty()) return
        if (local) { writeLocalPlan(readLocalPlan().map { if (it.id in ids) it.copy(onList = true) else it }); return }
        val col = FirebaseFirestore.getInstance().collection("plan")
        ids.forEach { col.document(it).update("onList", true) }
    }

    /** Removes planned meals; withGroceries also takes their ingredients off the list. */
    fun removePlan(ids: Collection<String>, withGroceries: Boolean) {
        if (withGroceries) ids.forEach { unlinkPlan(it) }
        if (local) { writeLocalPlan(readLocalPlan().filter { it.id !in ids }); return }
        val col = FirebaseFirestore.getInstance().collection("plan")
        ids.forEach { col.document(it).delete().addOnFailureListener { failed("Couldn't remove that meal. Check your connection and try again.") } }
    }

    /** An unchecked item with the same name, like the website's findListed. key tells which names are the same thing. */
    fun findListed(name: String, key: (String) -> String = ::normName): Grocery? {
        val k = key(name)
        return _state.value.items.firstOrNull { !it.checked && key(it.name) == k }
    }

    // ---------- Google sign-in ----------

    suspend fun signIn(activity: Activity) {
        val clientId = webClientId ?: return
        try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(false)
                .build()
            val result = CredentialManager.create(activity)
                .getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
            val cred = result.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
            } else failed("Sign-in didn't finish. Try again.")
        } catch (e: GetCredentialCancellationException) {
            // Closed the account picker: nothing to say.
        } catch (e: NoCredentialException) {
            failed("No Google account on this phone. Add one in Settings, then try again.")
        } catch (e: Exception) {
            failed("Sign-in didn't finish. Try again. (${e.javaClass.simpleName})")
        }
    }

    fun signOut() {
        if (firebaseReady) FirebaseAuth.getInstance().signOut()
    }
}

