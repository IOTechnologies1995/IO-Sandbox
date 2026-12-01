package com.example.data.notes

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NoteTag(val label: String) {
    DEV("DEV"),
    INFRA("INFRA"),
    BUG("BUG"),
    TEST("TEST");

    companion object {
        fun fromRaw(raw: String): NoteTag =
            entries.firstOrNull { it.name == raw } ?: DEV
    }
}

@Keep
@IgnoreExtraProperties
data class SandboxNote(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val content: String = "",
    val tag: String = NoteTag.DEV.name,
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val resolvedTag: NoteTag
        get() = NoteTag.fromRaw(tag)

    companion object {
        const val MAX_TITLE_LENGTH = 120
        const val MAX_CONTENT_LENGTH = 10_000
    }
}
