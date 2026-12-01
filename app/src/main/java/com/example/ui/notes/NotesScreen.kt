package com.example.ui.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.notes.NoteTag
import com.example.data.notes.SandboxNote
import com.example.ui.components.CyberPanelCard
import com.example.ui.components.DiagnosticErrorCard
import com.example.ui.components.StatusPill
import com.example.ui.components.StatusTone
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorContainer
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun NotesScreen(
    viewModel: NotesViewModel,
    modifier: Modifier = Modifier,
) {
    val streamState by viewModel.streamState.collectAsStateWithLifecycle()
    val actionState by viewModel.actionState.collectAsStateWithLifecycle()

    var editorVisible by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<SandboxNote?>(null) }
    var notePendingDelete by remember { mutableStateOf<SandboxNote?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Cloud Storage Sync Telemetry Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "FIRESTORE LIVE SYNC",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                val noteCount = (streamState as? NotesStreamState.Success)?.notes?.size
                StatusPill(
                    label = when (streamState) {
                        is NotesStreamState.Loading -> "SYNCING…"
                        is NotesStreamState.Error -> "STREAM ERROR"
                        is NotesStreamState.Success -> "${noteCount ?: 0} DOCS"
                    },
                    tone = when (streamState) {
                        is NotesStreamState.Loading -> StatusTone.WARNING
                        is NotesStreamState.Error -> StatusTone.ERROR
                        is NotesStreamState.Success -> StatusTone.HEALTHY
                    },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search Field
            OutlinedTextField(
                value = actionState.searchQuery,
                onValueChange = { viewModel.updateSearchQuery(it) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.notes_search_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Search notes",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (actionState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("notes_search_input"),
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Tag Filter Row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                item {
                    FilterChip(
                        selected = actionState.selectedTagFilter == null,
                        onClick = { viewModel.selectTagFilter(null) },
                        label = { Text("ALL", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = actionState.selectedTagFilter == null,
                            borderColor = MaterialTheme.colorScheme.outline,
                            selectedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag("tag_filter_all"),
                    )
                }
                items(NoteTag.entries) { tag ->
                    val selected = actionState.selectedTagFilter == tag
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.selectTagFilter(if (selected) null else tag) },
                        label = { Text(tag.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outline,
                            selectedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag("tag_filter_${tag.name.lowercase()}"),
                    )
                }
            }

            // Action-level error banner
            if (actionState.actionError != null) {
                Spacer(modifier = Modifier.height(8.dp))
                DiagnosticErrorCard(
                    error = actionState.actionError!!,
                    onDismiss = { viewModel.dismissError() },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Notes Stream Content
            when (val state = streamState) {
                is NotesStreamState.Loading -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Connecting to Cloud Firestore…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                is NotesStreamState.Error -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        DiagnosticErrorCard(error = state.diagnostic)
                    }
                }

                is NotesStreamState.Success -> {
                    val query = actionState.searchQuery.trim().lowercase()
                    val filteredNotes = remember(state.notes, query, actionState.selectedTagFilter) {
                        state.notes.filter { note ->
                            val matchesTag = actionState.selectedTagFilter == null ||
                                note.resolvedTag == actionState.selectedTagFilter
                            val matchesQuery = query.isEmpty() ||
                                note.title.lowercase().contains(query) ||
                                note.content.lowercase().contains(query) ||
                                note.tag.lowercase().contains(query)
                            matchesTag && matchesQuery
                        }
                    }

                    if (filteredNotes.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CyberPanelCard(
                                accentBorder = true,
                                modifier = Modifier.widthIn(max = 460.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.EditNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Text(
                                        text = if (state.notes.isEmpty()) {
                                            stringResource(R.string.notes_empty_title)
                                        } else {
                                            "No Matching Notes"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = if (state.notes.isEmpty()) {
                                        stringResource(R.string.notes_empty_subtitle)
                                    } else {
                                        "Try clearing your search text or selecting ALL tags."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(filteredNotes, key = { it.id }) { note ->
                                SandboxNoteCard(
                                    note = note,
                                    onClick = {
                                        editingNote = note
                                        editorVisible = true
                                    },
                                    onTogglePin = { viewModel.togglePin(note) },
                                    onDeleteClick = { notePendingDelete = note },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Primary Creation FAB
        FloatingActionButton(
            onClick = {
                editingNote = null
                editorVisible = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_note_fab"),
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = stringResource(R.string.notes_new_note),
            )
        }
    }

    if (editorVisible) {
        NoteEditorDialog(
            initialNote = editingNote,
            isSaving = actionState.isSaving,
            onDismiss = {
                if (!actionState.isSaving) {
                    editorVisible = false
                    editingNote = null
                }
            },
            onSave = { title, content, tag, pinned ->
                viewModel.saveNote(
                    existingNoteId = editingNote?.id,
                    title = title,
                    content = content,
                    tag = tag,
                    pinned = pinned,
                    onComplete = {
                        editorVisible = false
                        editingNote = null
                    },
                )
            },
        )
    }

    notePendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { notePendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete Cloud Note?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "This permanently removes \"${pending.title}\" from Cloud Firestore.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            dismissButton = {
                TextButton(onClick = { notePendingDelete = null }) {
                    Text(stringResource(R.string.notes_cancel))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteNote(pending.id)
                        notePendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusErrorContainer,
                        contentColor = StatusError,
                    ),
                    border = BorderStroke(1.dp, StatusError.copy(alpha = 0.6f)),
                    modifier = Modifier.testTag("confirm_delete_note_button"),
                ) {
                    Text(stringResource(R.string.notes_delete))
                }
            },
        )
    }
}

@Composable
private fun SandboxNoteCard(
    note: SandboxNote,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val formatter = remember { SimpleDateFormat("MMM d • HH:mm", Locale.US) }
    val displayTs = note.updatedAt ?: note.createdAt ?: Timestamp.now()
    val timestampLabel = remember(displayTs) { formatter.format(displayTs.toDate()) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("note_card_${note.id}"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (note.pinned) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusPill(
                        label = note.resolvedTag.label,
                        tone = when (note.resolvedTag) {
                            NoteTag.BUG -> StatusTone.ERROR
                            NoteTag.INFRA -> StatusTone.HEALTHY
                            NoteTag.TEST -> StatusTone.WARNING
                            NoteTag.DEV -> StatusTone.NEUTRAL
                        },
                    )
                    Text(
                        text = timestampLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("pin_note_button_${note.id}"),
                    ) {
                        Icon(
                            imageVector = if (note.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (note.pinned) {
                                stringResource(R.string.notes_unpin)
                            } else {
                                stringResource(R.string.notes_pin)
                            },
                            tint = if (note.pinned) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_note_button_${note.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.notes_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = note.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (note.content.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun NoteEditorDialog(
    initialNote: SandboxNote?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String, tag: NoteTag, pinned: Boolean) -> Unit,
) {
    var title by remember(initialNote) { mutableStateOf(initialNote?.title.orEmpty()) }
    var content by remember(initialNote) { mutableStateOf(initialNote?.content.orEmpty()) }
    var selectedTag by remember(initialNote) {
        mutableStateOf(initialNote?.resolvedTag ?: NoteTag.DEV)
    }
    var pinned by remember(initialNote) { mutableStateOf(initialNote?.pinned ?: false) }

    val titleValid = title.trim().isNotEmpty() && title.trim().length <= SandboxNote.MAX_TITLE_LENGTH
    val contentValid = content.length <= SandboxNote.MAX_CONTENT_LENGTH

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (initialNote == null) {
                    stringResource(R.string.notes_new_note)
                } else {
                    stringResource(R.string.notes_edit_note)
                },
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= SandboxNote.MAX_TITLE_LENGTH) title = it },
                    label = { Text(stringResource(R.string.notes_title_label)) },
                    supportingText = {
                        Text(
                            text = "${title.trim().length}/${SandboxNote.MAX_TITLE_LENGTH}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    singleLine = true,
                    isError = title.isNotEmpty() && !titleValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_title_input"),
                )

                OutlinedTextField(
                    value = content,
                    onValueChange = { if (it.length <= SandboxNote.MAX_CONTENT_LENGTH) content = it },
                    label = { Text(stringResource(R.string.notes_content_label)) },
                    supportingText = {
                        Text(
                            text = "${content.length}/${SandboxNote.MAX_CONTENT_LENGTH}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    minLines = 4,
                    maxLines = 8,
                    isError = !contentValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_content_input"),
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "CATEGORY TAG",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        NoteTag.entries.forEach { tag ->
                            val selected = selectedTag == tag
                            FilterChip(
                                selected = selected,
                                onClick = { selectedTag = tag },
                                label = { Text(tag.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = MaterialTheme.colorScheme.outline,
                                    selectedBorderColor = MaterialTheme.colorScheme.primary,
                                ),
                                modifier = Modifier.testTag("editor_tag_${tag.name.lowercase()}"),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Pin to top",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = pinned,
                        onCheckedChange = { pinned = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag("note_pin_switch"),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("cancel_note_button"),
            ) {
                Text(stringResource(R.string.notes_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, content, selectedTag, pinned) },
                enabled = titleValid && contentValid && !isSaving,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("save_note_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(R.string.notes_save))
            }
        },
    )
}
