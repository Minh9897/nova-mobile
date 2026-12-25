package com.nova.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.mobile.AppViewModel
import com.nova.mobile.LibraryItem
import com.nova.mobile.data.RecipeGroup
import com.nova.mobile.data.RecipeGroups
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeSimilarity
import kotlinx.coroutines.launch

internal sealed interface GroupDialog {
    data class Pick(val anchor: Recipe) : GroupDialog
    data class Compare(val left: Recipe, val right: Recipe, val suggestion: Boolean = false) : GroupDialog
    data class Dissolve(val group: RecipeGroup) : GroupDialog
}

internal sealed interface LibraryRow {
    val key: String
    data class Header(val primary: Recipe, val count: Int) : LibraryRow {
        override val key get() = "group:${primary.id}"
    }
    data class Entry(val item: LibraryItem) : LibraryRow {
        override val key get() = item.recipe.id
    }
}

// A filter must never hide a matching recipe inside a collapsed, non-matching primary.
internal fun libraryRows(items: List<LibraryItem>, groups: RecipeGroups, expanded: Set<String>): List<LibraryRow> {
    val visible = items.associateBy { it.recipe.id }
    val seen = mutableSetOf<String>()
    return buildList {
        for (item in items) {
            val group = groups.byRecipe[item.recipe.id]
            if (group == null || group.primary.id !in visible) {
                add(LibraryRow.Entry(item))
                continue
            }
            if (!seen.add(group.primary.id)) continue
            val count = group.members.count { it.id in visible }
            if (count == 1) {
                add(LibraryRow.Entry(item))
            } else {
                add(LibraryRow.Header(group.primary, count))
                if (group.primary.id in expanded) {
                    for (member in group.members) visible[member.id]?.let { add(LibraryRow.Entry(it)) }
                }
            }
        }
    }
}

@Composable
internal fun GroupHeader(header: LibraryRow.Header, expanded: Boolean, toggle: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Collapse" else "Expand", onClick = toggle)
            .padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
            Text(header.primary.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${header.count} recipes", style = MaterialTheme.typography.labelLarge)
        }
    }
    HorizontalDivider()
}

internal fun matchLabel(primary: Recipe, member: Recipe): String {
    if (primary.id == member.id) return "Primary"
    return when (val score = RecipeSimilarity.score(primary, member)) {
        100 -> "Identical"
        in RecipeSimilarity.SUGGEST..99 -> "$score% similar"
        else -> "Manually grouped"
    }
}

@Composable
internal fun GroupMenu(vm: AppViewModel, recipe: Recipe, groups: RecipeGroups, close: () -> Unit, show: (GroupDialog) -> Unit) {
    val group = groups.byRecipe[recipe.id]
    if (group != null) {
        val primary = group.primary
        DropdownMenuItem(text = { Text("Compare settings") }, onClick = {
            close()
            show(GroupDialog.Compare(primary, if (primary.id == recipe.id) group.members[1] else recipe))
        })
        if (primary.id != recipe.id) {
            DropdownMenuItem(text = { Text("Set as primary") }, onClick = {
                close()
                vm.groupRecipes(recipe.id, group.members.mapTo(mutableSetOf()) { it.id })
            })
        }
        DropdownMenuItem(text = { Text("Decouple") }, onClick = {
            close()
            vm.keepSeparate(listOf(recipe.id))
        })
        DropdownMenuItem(text = { Text("Ungroup all") }, onClick = { close(); show(GroupDialog.Dissolve(group)) })
    } else if (recipe.id in groups.separate) {
        DropdownMenuItem(text = { Text("Allow auto-grouping") }, onClick = { close(); vm.resetGrouping(recipe.id) })
    }
    DropdownMenuItem(text = { Text("Group with…") }, onClick = { close(); show(GroupDialog.Pick(group?.primary ?: recipe)) })
    HorizontalDivider()
}

@Composable
internal fun GroupActions(vm: AppViewModel, dialog: GroupDialog, groups: RecipeGroups, items: List<LibraryItem>, close: () -> Unit) {
    when (dialog) {
        is GroupDialog.Dissolve -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Ungroup all ${dialog.group.members.size} recipes?") },
            text = { Text("All members, including any hidden by filters, will stay separate until you group them again. No recipes or slots will be removed.") },
            confirmButton = { Button(onClick = {
                vm.keepSeparate(dialog.group.members.map { it.id })
                close()
            }) { Text("Ungroup") } },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        )
        is GroupDialog.Pick -> GroupPicker(vm, dialog.anchor, groups, items, close)
        is GroupDialog.Compare -> CompareSettings(vm, dialog, groups, items, close)
    }
}

private fun RecipeGroups.memberIds(recipe: Recipe): Set<String> =
    byRecipe[recipe.id]?.members?.mapTo(mutableSetOf()) { it.id } ?: setOf(recipe.id)

@Composable
private fun GroupPicker(vm: AppViewModel, anchor: Recipe, groups: RecipeGroups, items: List<LibraryItem>, close: () -> Unit) {
    val members = remember(groups, anchor) { groups.memberIds(anchor) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var query by remember { mutableStateOf("") }
    val candidates = remember(items, members, query) {
        items.filter { it.recipe.id !in members && it.recipe.matchesFilters(query.trim(), false, emptyList(), false) }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Group with ${anchor.title}", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Selected recipes move out of their current groups. Each stays independently editable.")
                OutlinedTextField(query, { query = it }, label = { Text("Find recipes") }, singleLine = true)
                if (candidates.isEmpty()) Text("No other matching recipes.")
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(candidates, key = { it.recipe.id }) { item ->
                        val recipe = item.recipe
                        val checked = recipe.id in selected
                        Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                            selected = if (it) selected + recipe.id else selected - recipe.id
                        }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, onCheckedChange = null)
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(recipe.title)
                                val current = groups.byRecipe[recipe.id]
                                Text(if (current == null) recipe.exportName else "In ${current.primary.title}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(enabled = selected.isNotEmpty(), onClick = {
            vm.groupRecipes(anchor.id, members + selected)
            close()
        }) { Text("Group (${selected.size})") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
private fun CompareSettings(vm: AppViewModel, dialog: GroupDialog.Compare, groups: RecipeGroups, items: List<LibraryItem>, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var left by remember { mutableStateOf(dialog.left) }
    var right by remember { mutableStateOf(dialog.right) }
    var confirm by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    val differences = remember(left, right) { RecipeSimilarity.differences(left, right) }
    val score = remember(left, right) { RecipeSimilarity.score(left, right) }
    val mergeable = score >= RecipeSimilarity.SUGGEST
    val members = groups.byRecipe[left.id]?.members.orEmpty()
    if (confirm) {
        val slots = items.firstOrNull { it.recipe.id == right.id }?.slots.orEmpty()
        AlertDialog(
            onDismissRequest = { if (!merging) confirm = false },
            title = { Text(if (score == 100) "Merge identical recipes?" else "Merge similar recipes?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Keep ${left.title} (${left.exportName}) and its settings and details.")
                    if (score != 100) Text("${right.title} is $score% similar. Its different settings will be discarded.")
                    Text("Delete ${right.title} (${right.exportName}) from this phone, including its settings, description, tags and favorite status.")
                    if (slots.isNotEmpty()) Text("Move ${slots.joinToString { "R$it" }} to ${left.title}. A different camera name needs a new export.")
                    Text("Card files and LUTs won’t change. This can’t be undone.")
                }
            },
            confirmButton = { Button(enabled = !merging, onClick = {
                merging = true
                scope.launch {
                    if (vm.mergeRecipes(left, right)) close() else {
                        changed = true
                        confirm = false
                        merging = false
                    }
                }
            }) { Text("Merge") } },
            dismissButton = { TextButton(enabled = !merging, onClick = { confirm = false }) { Text("Cancel") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Compare settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (dialog.suggestion) {
                    Text("${left.title} → ${right.title}", style = MaterialTheme.typography.titleMedium)
                    val count = groups.memberIds(left).size + groups.memberIds(right).size
                    Text("${matchLabel(left, right)}. Group all $count recipes under ${left.title}? This includes existing group members.")
                } else {
                    RecipeChoice("First", left, members, right) { left = it }
                    RecipeChoice("Second", right, members, left) { right = it }
                }
                if (differences.isEmpty()) Text("Identical image settings. Names and library details may differ.")
                for (diff in differences) {
                    HorizontalDivider()
                    Text(diff.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text("${diff.left} → ${diff.right}")
                }
                if (changed) Text("A recipe changed. Close and compare again before merging.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (dialog.suggestion) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        vm.groupRecipes(left.id, groups.memberIds(left) + groups.memberIds(right))
                        close()
                    }) { Text("Group together") }
                    if (mergeable && !changed) {
                        Button(onClick = { confirm = true }) { Text("Merge…") }
                    }
                }
            } else if (mergeable && !changed) {
                Button(onClick = { confirm = true }) { Text("Merge…") }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Close") } },
    )
}

@Composable
private fun RecipeChoice(label: String, recipe: Recipe, members: List<Recipe>, other: Recipe, choose: (Recipe) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        if (members.size <= 2) {
            Text("$label: ${recipe.title}", style = MaterialTheme.typography.titleMedium)
        } else {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text("$label: ${recipe.title}", Modifier.weight(1f))
                Icon(Icons.Default.KeyboardArrowDown, null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                members.filter { it.id != other.id }.forEach { member ->
                    DropdownMenuItem(text = { Text(member.title) }, onClick = { expanded = false; choose(member) })
                }
            }
        }
    }
}
