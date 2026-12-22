package app.mokumoku.data

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storageMetadata
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Firebase, when this build carries its configuration. Without it every call is a quiet no-op and the
 * app works only with what is on the device.
 */
class Cloud(private val context: Application) {

    private val app: FirebaseApp? = runCatching { FirebaseApp.initializeApp(context) }.getOrNull()
    val isAvailable = app != null

    private val auth by lazy { app?.let(FirebaseAuth::getInstance) }
    private val db by lazy { app?.let(FirebaseFirestore::getInstance) }
    private val storage by lazy { app?.let { runCatching { FirebaseStorage.getInstance(it) }.getOrNull() } }

    private val _user = MutableStateFlow(auth?.currentUser?.toCloudUser())
    val user: StateFlow<CloudUser?> = _user.asStateFlow()

    init {
        auth?.addAuthStateListener { _user.value = it.currentUser?.toCloudUser() }
    }

    // region Account

    /** Present only when Google sign-in is configured in the project. */
    private val webClientId: String? by lazy {
        @Suppress("DiscouragedApi")
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (id == 0) null else context.getString(id).takeIf { it.isNotBlank() }
    }
    val hasGoogle get() = isAvailable && webClientId != null

    suspend fun signUp(name: String, email: String, password: String) {
        val user = requireAuth().createUserWithEmailAndPassword(email, password).result().user ?: return
        user.updateProfile(userProfileChangeRequest { displayName = name }).result()
        _user.value = CloudUser(user.uid, name, user.email)
    }

    suspend fun signIn(email: String, password: String) {
        requireAuth().signInWithEmailAndPassword(email, password).result()
    }

    suspend fun signInWithGoogle(activity: Context) {
        val option = GetSignInWithGoogleOption.Builder(webClientId ?: error("Google sign-in is not configured")).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        check(
            credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
        ) { "Unexpected credential" }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        requireAuth().signInWithCredential(GoogleAuthProvider.getCredential(token, null)).result()
    }

    suspend fun resetPassword(email: String) {
        requireAuth().sendPasswordResetEmail(email).result()
    }

    fun signOut() {
        auth?.signOut()
    }

    private fun requireAuth() = auth ?: error("Accounts are not available in this build")

    private fun FirebaseUser.toCloudUser() = CloudUser(uid, displayName.orEmpty(), email)

    // endregion

    // region Documents

    /** Queued on the device by Firestore and delivered when there is a connection, so it is never awaited. */
    fun write(path: String, data: Map<String, Any?>, merge: Boolean = false) {
        val reference = document(path) ?: return
        val task = if (merge) reference.set(data, SetOptions.merge()) else reference.set(data)
        task.addOnFailureListener { logcat(LogPriority.WARN, it) { "Could not save $path" } }
    }

    fun delete(path: String) {
        document(path)?.delete()?.addOnFailureListener { logcat(LogPriority.WARN, it) { "Could not delete $path" } }
    }

    suspend fun read(path: String): DocumentSnapshot? =
        withTimeout(TIMEOUT) { document(path)?.get()?.result() }?.takeIf { it.exists() }

    suspend fun query(collection: String, block: (Query) -> Query = { it }): List<DocumentSnapshot> {
        val reference = db?.collection(collection) ?: return emptyList()
        return withTimeout(TIMEOUT) { block(reference).get().result() }.documents
    }

    private fun document(path: String): DocumentReference? = db?.document(path)

    // endregion

    /** Public address of the uploaded image, or null when Storage is not active: the local file is used then. */
    suspend fun upload(path: String, file: File): String? {
        val reference = storage?.reference?.child(path) ?: return null
        return try {
            withTimeout(UPLOAD_TIMEOUT) {
                reference.putFile(Uri.fromFile(file), storageMetadata { contentType = "image/jpeg" }).result()
                reference.downloadUrl.result().toString()
            }
        } catch (e: Exception) {
            logcat(LogPriority.INFO, e) { "Storage not available, the image stays on the device" }
            null
        }
    }

    private suspend fun <T> Task<T>.result(): T = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            val error = task.exception
            when {
                error != null -> continuation.resumeWithException(error)
                task.isCanceled -> continuation.cancel()
                else -> continuation.resume(task.result)
            }
        }
    }

    private companion object {
        const val TIMEOUT = 15_000L
        const val UPLOAD_TIMEOUT = 60_000L
    }
}
