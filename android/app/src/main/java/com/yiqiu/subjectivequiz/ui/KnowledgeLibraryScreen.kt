@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.yiqiu.subjectivequiz.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuizRepository
import java.io.File

@Composable
internal fun KnowledgeLibraryScreen(repo: QuizRepository) {
    KnowledgeDirectory(repo)
}

@Composable
internal fun KnowledgeEntryCreateDialog(repo: QuizRepository, libraryId: String, onDismiss: () -> Unit,
    onCreated: (KnowledgeEntry) -> Unit) {
    var saved by remember { mutableStateOf<KnowledgeEntry?>(null) }
    KnowledgeEditorHost(repo, libraryId, origin = "LIBRARY:$libraryId", onDismiss = { saved?.let(onCreated); onDismiss() }, onSaved = { saved = it })
}
