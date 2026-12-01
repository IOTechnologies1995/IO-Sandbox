package com.example.ui.notes

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.DiagnosticError
import com.example.core.DiagnosticErrorMapper
import com.example.data.notes.NoteTag
import com.example.data.notes.NotesRepository
import com.example.data.notes.SandboxNote
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "NotesViewModel"

sealed interface NotesStreamState {
    data object Loading : NotesStreamState
    data class Success(val notes: List<SandboxNote>) : NotesStreamState
    data class Error(val diagnostic: DiagnosticError) : NotesStreamState
}

data class NotesActionState(
    val isSaving: Boolean = false,
    val selectedTagFilter: NoteTag? = null,
    val searchQuery: String = "",
    val actionError: DiagnosticError? = null,
    val statusBanner: String? = null,
)

class NotesViewModel(
    private val repository: NotesRepository,
    private val currentUserId: String,
    val databaseId: String,
) : ViewModel() {

    // Two-tier Flow error handling: unwrap CancellationException -> FirebaseFirestoreException
    val streamState: StateFlow<NotesStreamState> = repository.observeNotes(currentUserId)
        .map<List<SandboxNote>, NotesStreamState> { NotesStreamState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing Firestore notes", rootError)
            emit(NotesStreamState.Error(DiagnosticErrorMapper.fromFirestoreError(rootError)))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = NotesStreamState.Loading,
        )

    private val _actionState = MutableStateFlow(NotesActionState())
    val actionState: StateFlow<NotesActionState> = _actionState.asStateFlow()

    fun updateSearchQuery(query: String) {
        _actionState.update { it.copy(searchQuery = query) }
    }

    fun selectTagFilter(tag: NoteTag?) {
        _actionState.update { it.copy(selectedTagFilter = tag) }
    }

    fun dismissError() {
        _actionState.update { it.copy(actionError = null) }
    }

    fun saveNote(
        existingNoteId: String?,
        title: String,
        content: String,
        tag: NoteTag,
        pinned: Boolean,
        onComplete: () -> Unit,
    ) {
        viewModelScope.launch {
            _actionState.update { it.copy(isSaving = true, actionError = null, statusBanner = null) }
            val result = if (existingNoteId.isNullOrBlank()) {
                repository.createNote(title, content, tag, pinned).map { Unit }
            } else {
                repository.updateNote(existingNoteId, title, content, tag, pinned)
            }
            result.fold(
                onSuccess = {
                    _actionState.update {
                        it.copy(
                            isSaving = false,
                            statusBanner = if (existingNoteId.isNullOrBlank()) {
                                "Created note in Cloud Firestore"
                            } else {
                                "Updated note in Cloud Firestore"
                            },
                        )
                    }
                    onComplete()
                },
                onFailure = { err ->
                    _actionState.update {
                        it.copy(
                            isSaving = false,
                            actionError = DiagnosticErrorMapper.fromFirestoreError(err),
                        )
                    }
                },
            )
        }
    }

    fun togglePin(note: SandboxNote) {
        if (note.id.isBlank()) return
        viewModelScope.launch {
            _actionState.update { it.copy(actionError = null) }
            repository.togglePin(note.id, !note.pinned).onFailure { err ->
                _actionState.update {
                    it.copy(actionError = DiagnosticErrorMapper.fromFirestoreError(err))
                }
            }
        }
    }

    fun deleteNote(noteId: String) {
        if (noteId.isBlank()) return
        viewModelScope.launch {
            _actionState.update { it.copy(actionError = null) }
            repository.deleteNote(noteId).fold(
                onSuccess = {
                    _actionState.update { it.copy(statusBanner = "Deleted note from Cloud Firestore") }
                },
                onFailure = { err ->
                    _actionState.update {
                        it.copy(actionError = DiagnosticErrorMapper.fromFirestoreError(err))
                    }
                },
            )
        }
    }
}
