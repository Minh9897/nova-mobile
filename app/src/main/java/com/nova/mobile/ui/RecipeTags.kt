package com.nova.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.mobile.recipe.Recipe

internal fun Recipe.matchesFilters(query: String, favoritesOnly: Boolean, selected: List<String>, matchAll: Boolean): Boolean {
    if (favoritesOnly && !favorite) return false
    fun hasTag(tag: String) = tags.any { it.trim().equals(tag, ignoreCase = true) }
    if (selected.isNotEmpty() && !(if (matchAll) selected.all(::hasTag) else selected.any(::hasTag))) return false
    return query.isBlank() || title.contains(query, true) || exportName.contains(query, true) ||
        description.contains(query, true) || tags.any { it.contains(query, true) } ||
        film?.contains(query, true) == true || lutLabel(this).contains(query, true)
}

internal fun tagChoices(tags: Sequence<String>): List<String> = tags.map { it.trim() }
    .filter { it.isNotEmpty() }.toSortedSet(String.CASE_INSENSITIVE_ORDER).toList()

internal fun addTags(selected: List<String>, input: String, known: List<String>): List<String> {
    // An existing tag can itself contain a comma. Only split free-form input.
    val text = input.trim()
    val entries = if (known.any { it.equals(text, true) }) listOf(text) else text.split(',')
    return buildList {
        addAll(selected)
        for (entry in entries) {
            val tag = entry.trim()
            if (tag.isNotEmpty() && none { it.equals(tag, true) }) {
                add(known.firstOrNull { it.equals(tag, true) } ?: tag)
            }
        }
    }
}

internal fun matchLabel(matchAll: Boolean) = if (matchAll) "All (AND)" else "Any (OR)"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecipeTagEditor(tags: List<String>, available: List<String>, onChange: (List<String>) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Tags", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = { editing = true }) { Text(if (tags.isEmpty()) "Add tags" else "Edit tags") }
    }
    if (tags.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tags.forEach { tag ->
                InputChip(selected = true, onClick = { onChange(tags - tag) },
                    label = { Text(tag, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = { Icon(Icons.Default.Close, "Remove $tag") })
            }
        }
    }
    if (editing) {
        TagDialog(available, tags, onDismiss = { editing = false }) { selection, _ ->
            editing = false
            if (selection != tags) onChange(selection)
        }
    }
}

@Composable
internal fun TagDialog(
    available: List<String>,
    selected: List<String>,
    matchAll: Boolean? = null,
    onDismiss: () -> Unit,
    onApply: (List<String>, Boolean) -> Unit,
) {
    val filtering = matchAll != null
    var all by rememberSaveable { mutableStateOf(matchAll ?: false) }
    var draft by rememberSaveable { mutableStateOf(selected) }
    var query by rememberSaveable { mutableStateOf("") }
    val choices = remember(available, draft) { tagChoices(draft.asSequence() + available.asSequence()) }
    val visible = remember(choices, query) {
        if (query.isBlank()) choices else choices.filter { it.contains(query.trim(), true) }
    }
    fun add() {
        draft = addTags(draft, query, choices)
        query = ""
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (filtering) "Filter by tags" else "Recipe tags") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (filtering) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        repeat(2) { index ->
                            val match = index == 1
                            SegmentedButton(selected = all == match, onClick = { all = match },
                                shape = SegmentedButtonDefaults.itemShape(index, 2)) { Text(matchLabel(match)) }
                        }
                    }
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (filtering) "Search tags" else "Find or add tags") },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            if (filtering) TextButton(onClick = { query = "" }) { Text("Clear") }
                            else TextButton(onClick = ::add, enabled = query.isNotBlank()) { Text("Add") }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = if (filtering) ImeAction.Done else ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { add() }),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${draft.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    TextButton(enabled = draft.isNotEmpty(), onClick = { draft = emptyList(); query = "" }) { Text("Clear all") }
                }
                if (visible.isEmpty()) {
                    Text(when {
                        filtering -> "No matching tags"
                        query.isBlank() -> "Type a tag and tap Add. Separate multiple tags with commas."
                        else -> "Tap Add to create a tag."
                    })
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(visible, key = { it }) { tag ->
                            val checked = tag in draft
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { enabled ->
                                draft = if (enabled) draft + tag else draft - tag
                                if (!filtering) query = ""
                            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null)
                                Text(tag, Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val pending = !filtering && query.isNotBlank()
            Button(onClick = { onApply(if (pending) addTags(draft, query, choices) else draft, all) }) {
                Text(if (pending) "Add & apply" else "Apply")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
