package com.example.data.notes

import android.content.Context
import android.os.SystemClock
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class NotesRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    // Convenience constructor resolving the provisioned named database ID
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id),
        ),
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    private fun userNotesCollection(uid: String) =
        db.collection("users").document(uid).collection("notes")

    fun observeNotes(userId: String): Flow<List<SandboxNote>> = flow {
        require(userId.isNotBlank()) { "Authenticated userId must not be blank." }
        val path = "users/$userId/notes"
        emitAll(
            userNotesCollection(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SandboxNote::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedWith(
                        compareByDescending<SandboxNote> { it.pinned }
                            .thenByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) },
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                },
        )
    }

    suspend fun createNote(
        title: String,
        content: String,
        tag: NoteTag,
        pinned: Boolean = false,
    ): Result<String> {
        val trimmedTitle = title.trim()
        val trimmedContent = content.trimEnd()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/notes"
        return try {
            val uid = requireUserId()
            require(trimmedTitle.isNotEmpty() && trimmedTitle.length <= SandboxNote.MAX_TITLE_LENGTH) {
                "Title must be between 1 and ${SandboxNote.MAX_TITLE_LENGTH} characters."
            }
            require(trimmedContent.length <= SandboxNote.MAX_CONTENT_LENGTH) {
                "Note content cannot exceed ${SandboxNote.MAX_CONTENT_LENGTH} characters."
            }
            val docRef = userNotesCollection(uid).document()
            docPath = docRef.path
            // Never include "id" in payload map when @DocumentId is used on SandboxNote.
            val payload = mapOf(
                "userId" to uid,
                "title" to trimmedTitle,
                "content" to trimmedContent,
                "tag" to tag.name,
                "pinned" to pinned,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateNote(
        noteId: String,
        title: String,
        content: String,
        tag: NoteTag,
        pinned: Boolean,
    ): Result<Unit> {
        val trimmedTitle = title.trim()
        val trimmedContent = content.trimEnd()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/notes/$noteId"
        return try {
            val uid = requireUserId()
            require(noteId.isNotBlank()) { "Note ID must not be blank for update." }
            require(trimmedTitle.isNotEmpty() && trimmedTitle.length <= SandboxNote.MAX_TITLE_LENGTH) {
                "Title must be between 1 and ${SandboxNote.MAX_TITLE_LENGTH} characters."
            }
            require(trimmedContent.length <= SandboxNote.MAX_CONTENT_LENGTH) {
                "Note content cannot exceed ${SandboxNote.MAX_CONTENT_LENGTH} characters."
            }
            val docRef = userNotesCollection(uid).document(noteId)
            docPath = docRef.path
            // Partial update preserves immutable userId and createdAt fields.
            docRef.update(
                mapOf(
                    "title" to trimmedTitle,
                    "content" to trimmedContent,
                    "tag" to tag.name,
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun togglePin(noteId: String, pinned: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/notes/$noteId"
        return try {
            val uid = requireUserId()
            require(noteId.isNotBlank()) { "Note ID must not be blank for pin update." }
            val docRef = userNotesCollection(uid).document(noteId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteNote(noteId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/notes/$noteId"
        return try {
            val uid = requireUserId()
            require(noteId.isNotBlank()) { "Note ID must not be blank for delete." }
            val docRef = userNotesCollection(uid).document(noteId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Live server round-trip probe for Diagnostics screen.
     */
    suspend fun pingFirestoreServer(): Result<Long> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/notes"
        return try {
            val uid = requireUserId()
            path = "users/$uid/notes"
            val startMs = SystemClock.elapsedRealtime()
            userNotesCollection(uid).limit(1).get(Source.SERVER).await()
            val elapsedMs = SystemClock.elapsedRealtime() - startMs
            Result.success(elapsedMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }
}
