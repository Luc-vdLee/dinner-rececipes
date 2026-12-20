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
        local = true
        _state.value = GroceryState(readLocal(), loaded = true, shared = false, status = status,
            canSignIn = firebaseReady && webClientId != null)
    }

    private fun readLocal(): List<Grocery> = runCatching {
        Json.parseToJsonElement(prefs.localGroceries ?: "[]").jsonArray.map { e ->
            val o = e.jsonObject
            fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            Grocery(s("id") ?: "", s("name") ?: "", s("note") ?: "", s("section") ?: "other",
                (o["checked"] as? JsonPrimitive)?.booleanOrNull ?: false,
                (o["createdAt"] as? JsonPrimitive)?.longOrNull ?: 0, s("addedBy"), s("checkedBy"))
        }
    }.getOrDefault(emptyList())

    private fun writeLocal(items: List<Grocery>) {
        prefs.localGroceries = kotlinx.serialization.json.JsonArray(items.map { g ->
            buildJsonObject {
                put("id", g.id); put("name", g.name); put("note", g.note); put("section", g.section)
                put("checked", g.checked); put("createdAt", g.createdAt)
            }
        }).toString()
        _state.update { it.copy(items = items) }
    }

    // ---------- Shared list ----------

    private fun startShared(email: String) {
        listener?.remove()
        local = false
        _state.value = GroceryState(loaded = false, shared = true, status = "Loading your list…", signedInAs = email)
        listener = FirebaseFirestore.getInstance().collection("groceries")
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) {
                    _state.update {
                        it.copy(loaded = true, broken = true,
                            status = if (err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                                "This account doesn't have access to the shared list. Ask whoever set up the list to add your email."
                            else "Your shared list isn't available right now. Reopen the app to try again.")
                    }
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                _state.update {
                    it.copy(items = snap.documents.map(::fromDoc), loaded = true, broken = false,
                        status = if (snap.metadata.isFromCache) "Offline. Showing the copy saved on this phone; changes sync when you're back online."
                        else "Shared with your household. Changes show up on everyone's phone.")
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
    )

    // ---------- Changes (each write stands alone: never chain shared-list writes) ----------

    private fun failed(msg: String) = _state.update { it.copy(status = msg) }

    fun add(name: String, note: String, section: String, createdAt: Long = System.currentTimeMillis()) {
        if (local) {
            val id = "g" + java.lang.Long.toString(System.currentTimeMillis(), 36) + (1000..9999).random()
            writeLocal(readLocal() + Grocery(id, name, note, section, false, createdAt))
            return
        }
        val doc = hashMapOf<String, Any>("name" to name, "note" to note, "section" to section, "checked" to false, "createdAt" to createdAt)
        if (who.isNotEmpty()) doc["addedBy"] = who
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

    /** An unchecked item with the same name, like the website's findListed. */
    fun findListed(name: String): Grocery? {
        val k = normName(name)
        return _state.value.items.firstOrNull { !it.checked && normName(it.name) == k }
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

