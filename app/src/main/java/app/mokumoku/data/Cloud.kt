package app.mokumoku.data

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import app.mokumoku.core.StartGuard
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storageMetadata
import eu.kanade.tachiyomi.BuildConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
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

    private val emulator = BuildConfig.FIREBASE_EMULATOR

    private val app: FirebaseApp? = if (StartGuard.isCloudPaused || !StartGuard.isMainProcess) {
        null
    } else {
        runCatching {
            if (emulator.isEmpty()) FirebaseApp.initializeApp(context) else FirebaseApp.initializeApp(context, demo, "demo")
        }.getOrNull()
    }
    val isAvailable = app != null

    private val auth by lazy {
        app?.let(FirebaseAuth::getInstance)?.apply { if (emulator.isNotEmpty()) useEmulator(emulator, 9099) }
    }
    private val db by lazy {
        app?.let(FirebaseFirestore::getInstance)?.apply { if (emulator.isNotEmpty()) useEmulator(emulator, 8080) }
    }
    /** Null also when the project has no bucket, as asking for a file would then throw. */
    private val storage by lazy {
        app?.takeUnless { it.options.storageBucket.isNullOrEmpty() }
            ?.let { runCatching { FirebaseStorage.getInstance(it) }.getOrNull() }
    }

    // The account exists, and is announced, a moment before it has its name. Before [_user], which reads it.
    @Volatile
    private var newName = ""

    private val _user = MutableStateFlow(auth?.currentUser?.toCloudUser())
    val user: StateFlow<CloudUser?> = _user.asStateFlow()

    /** When the account was created, in milliseconds. */
    val joinedAt: Long? get() = auth?.currentUser?.metadata?.creationTimestamp

    init {
        auth?.addAuthStateListener { _user.value = it.currentUser?.toCloudUser() }
    }

    /** A project that exists only in the emulators. */
    private val demo get() = FirebaseOptions.Builder()
        .setProjectId("demo-mokumoku")
        .setApplicationId("1:1:android:1")
        .setApiKey("demo")
        .build()

    // region Account

    /** Present only when Google sign-in is configured in the project. */
    private val webClientId: String? by lazy {
        @Suppress("DiscouragedApi")
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (id == 0) null else context.getString(id).takeIf { it.isNotBlank() }
    }
    val hasGoogle get() = isAvailable && webClientId != null

    suspend fun signUp(name: String, email: String, password: String) {
        newName = name
        val user = requireAuth().createUserWithEmailAndPassword(email, password).result().user ?: return
        // The form goes away as soon as there is an account, and must not take this with it.
        withContext(NonCancellable) {
            runCatching { user.updateProfile(userProfileChangeRequest { displayName = name }).result() }
                .onFailure { logcat(LogPriority.WARN, it) { "The account was left without its name" } }
        }
        _user.value = CloudUser(user.uid, name, user.email)
    }

    suspend fun signIn(email: String, password: String) {
        requireAuth().signInWithEmailAndPassword(email, password).result()
    }

    private val _isNamePending = MutableStateFlow(false)

    /** The account was just created with Google: the person has not chosen the name others see. */
    val isNamePending = _isNamePending.asStateFlow()

    /** From before Google answers until the name is chosen: meanwhile no profile is published. */
    @Volatile
    var holdsProfile = false
        private set

    fun nameChosen() {
        _isNamePending.value = false
        holdsProfile = false
    }

    suspend fun signInWithGoogle(activity: Context) {
        val credential = googleCredential(activity)
        // The form goes away as soon as there is an account, and must not take this with it.
        withContext(NonCancellable) {
            holdsProfile = true
            try {
                val result = requireAuth().signInWithCredential(credential).result()
                _isNamePending.value = result.additionalUserInfo?.isNewUser == true
            } finally {
                holdsProfile = _isNamePending.value
            }
        }
    }

    /** What has to be asked again before deleting the account. */
    val hasPassword get() = auth?.currentUser?.providerData.orEmpty().any { it.providerId == EmailAuthProvider.PROVIDER_ID }

    suspend fun confirmWithPassword(password: String) {
        val user = requireUser()
        user.reauthenticate(EmailAuthProvider.getCredential(user.email.orEmpty(), password)).result()
    }

    suspend fun confirmWithGoogle(activity: Context) {
        requireUser().reauthenticate(googleCredential(activity)).result()
    }

    /** Only the account itself: everything it wrote must be gone before. */
    suspend fun deleteUser() {
        requireUser().delete().result()
        signOut()
    }

    private fun requireUser() = requireAuth().currentUser ?: error("Nobody is signed in")

    private suspend fun googleCredential(activity: Context): AuthCredential {
        val option = GetSignInWithGoogleOption.Builder(webClientId ?: error("Google sign-in is not configured")).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        check(
            credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL,
        ) { "Unexpected credential" }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        return GoogleAuthProvider.getCredential(token, null)
    }

    suspend fun resetPassword(email: String) {
        requireAuth().sendPasswordResetEmail(email).result()
    }

    fun signOut() {
        newName = ""
        nameChosen()
        auth?.signOut()
    }

    private fun requireAuth() = auth ?: error("Accounts are not available in this build")

    private fun FirebaseUser.toCloudUser(): CloudUser {
        val name = displayName.orEmpty().ifEmpty { newName }
        // Google gives the full name, which nobody asked to publish: only the first one is suggested.
        val hasGoogleName = providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        return CloudUser(uid, if (hasGoogleName) name.trim().substringBefore(' ') else name, email)
    }

    // endregion

    // region Documents

    /** Queued on the device by Firestore and delivered when there is a connection, so it is never awaited. */
    fun write(path: String, data: Map<String, Any?>, merge: Boolean = false) {
        val reference = document(path) ?: return
        val task = if (merge) reference.set(data, SetOptions.merge()) else reference.set(data)
        task.addOnFailureListener { logcat(LogPriority.WARN, it) { "Could not save $path" } }
    }

    /** Waits for the answer: for what can be refused, such as a username somebody already has. */
    suspend fun writeNow(path: String, data: Map<String, Any?>, merge: Boolean = false) {
        withTimeout(TIMEOUT) {
            document(path)?.let { if (merge) it.set(data, SetOptions.merge()) else it.set(data) }?.result()
        }
    }

    fun setLiked(path: String, uid: String, liked: Boolean) {
        val change = if (liked) FieldValue.arrayUnion(uid) else FieldValue.arrayRemove(uid)
        document(path)?.update("likedBy", change)
            ?.addOnFailureListener { logcat(LogPriority.WARN, it) { "Could not like $path" } }
    }

    fun delete(path: String) {
        document(path)?.delete()?.addOnFailureListener { logcat(LogPriority.WARN, it) { "Could not delete $path" } }
    }

    suspend fun read(path: String): DocumentSnapshot? =
        withTimeout(TIMEOUT) { document(path)?.get()?.result() }?.takeIf { it.exists() }

    suspend fun query(
        collection: String,
        from: Source = Source.DEFAULT,
        block: (Query) -> Query = { it },
    ): List<DocumentSnapshot> {
        val reference = db?.collection(collection) ?: return emptyList()
        return withTimeout(TIMEOUT) { block(reference).get(from).result() }.documents
    }

    /** Every collection with this name, wherever it is. */
    suspend fun queryEverywhere(name: String, block: (Query) -> Query): List<DocumentSnapshot> {
        val group = db?.collectionGroup(name) ?: return emptyList()
        return withTimeout(TIMEOUT) { block(group).get(Source.SERVER).result() }.documents
    }

    /** Waits until everything written on this device has been delivered. */
    suspend fun flush() {
        withTimeout(TIMEOUT) { db?.waitForPendingWrites()?.result() }
    }

    /** Waits for the server, and fails when something could not be deleted. */
    suspend fun deleteNow(paths: Collection<String>) {
        val db = db ?: return
        paths.distinct().chunked(BATCH).forEach { some ->
            val batch = db.batch()
            some.forEach { batch.delete(db.document(it)) }
            withTimeout(UPLOAD_TIMEOUT) { batch.commit().result() }
        }
    }

    suspend fun count(collection: String, block: (Query) -> Query = { it }): Int? {
        val reference = db?.collection(collection) ?: return null
        return countOf(block(reference))
    }

    /** How many there are in every collection with this name, wherever it is. */
    suspend fun countEverywhere(name: String): Int? = db?.collectionGroup(name)?.let { countOf(it) }

    private suspend fun countOf(query: Query): Int =
        withTimeout(TIMEOUT) { query.count().get(AggregateSource.SERVER).result() }.count.toInt()

    /** Null also for an address that cannot exist, such as one with an empty part. */
    private fun document(path: String): DocumentReference? = try {
        db?.document(path)
    } catch (e: IllegalArgumentException) {
        logcat(LogPriority.WARN, e) { "Not an address: $path" }
        null
    }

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

    suspend fun deleteImage(url: String) {
        try {
            withTimeout(TIMEOUT) { storage?.getReferenceFromUrl(url)?.delete()?.result() }
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Could not delete an image" }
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
        const val BATCH = 200
        const val UPLOAD_TIMEOUT = 60_000L
    }
}
