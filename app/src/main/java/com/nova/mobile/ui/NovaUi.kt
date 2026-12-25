@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nova.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.mobile.AppViewModel
import com.nova.mobile.BuildConfig
import com.nova.mobile.PackState
import com.nova.mobile.Screen
import com.nova.mobile.SlotUi
import com.nova.mobile.card.CardFolder
import com.nova.mobile.card.CardOpResult
import com.nova.mobile.card.CardSlotScan
import com.nova.mobile.card.ExportPreflight
import com.nova.mobile.card.ExportReport
import com.nova.mobile.data.DeletePlan
import com.nova.mobile.data.LutAssetEntity
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeResolution
import com.nova.mobile.recipe.colorBands
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = androidx.compose.material3.lightColorScheme(
            primary = Color(0xFF215649),
            secondary = Color(0xFF46655F),
            secondaryContainer = Color(0xFFD8EAE4),
            onSecondaryContainer = Color(0xFF162C2B),
            background = Color(0xFFF5F7F6),
            surface = Color.White,
            surfaceContainerHighest = Color.White,
            surfaceContainerHigh = Color.White,
            onSurface = Color(0xFF162C2B),
            onSurfaceVariant = Color(0xFF46605A),
            outlineVariant = Color(0xFFD4DEDA),
        ),
        content = content,
    )
}

@Composable
fun NovaApp(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    val screen by vm.screen.collectAsState()
    val snapshot by vm.snapshot.collectAsState()
    val editorRecipe by vm.editorRecipe.collectAsState()
    val editorDirty by vm.editorDirty.collectAsState()
    val editorResolution by vm.editorResolution.collectAsState()
    val previewBitmap by vm.previewBitmap.collectAsState()
    val previewWarnings by vm.previewWarnings.collectAsState()
    val isRendering by vm.isRendering.collectAsState()
    val isLoadingPhoto by vm.isLoadingPhoto.collectAsState()
    val photoLabel by vm.photoLabel.collectAsState()
    val photoMessage by vm.photoMessage.collectAsState()
    val editorMessage by vm.editorMessage.collectAsState()
    val importError by vm.importErrorDialog.collectAsState()
    val lutMessage by vm.lutMessage.collectAsState()
    val showOnboarding by vm.showOnboarding.collectAsState()
    val packState by vm.packState.collectAsState()
    val lutAssets by vm.lutAssets.collectAsState()
    val cardFolders by vm.cardFolders.collectAsState()
    val cardScan by vm.cardScan.collectAsState()
    val cardMessage by vm.cardMessage.collectAsState()
    val isSyncingCard by vm.isSyncingCard.collectAsState()

    val libraryState = rememberSaveableStateHolder()
    var showGallery by rememberSaveable { mutableStateOf(false) }
    val tags = remember(snapshot.library) {
        tagChoices(snapshot.library.asSequence().flatMap { it.recipe.tags })
    }
    var showExitDialog by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun saveAndReturn() {
        if (saving) return
        saving = true
        showExitDialog = false
        scope.launch {
            try {
                if (vm.saveEditor()) vm.cancelEditor()
            } finally {
                saving = false
            }
        }
    }

    fun requestLeaveEditor() {
        if (saving) return
        if (editorDirty) showExitDialog = true else vm.cancelEditor()
    }

    BackHandler(enabled = screen != Screen.LIBRARY) {
        when (screen) {
            Screen.EDITOR -> requestLeaveEditor()
            Screen.SLOTS, Screen.ABOUT, Screen.LUTS -> vm.screen.value = Screen.LIBRARY
            Screen.LIBRARY -> Unit
        }
    }

    Scaffold(
        topBar = {
            if (screen != Screen.LIBRARY || !showGallery) TopAppBar(
                title = {
                    val title = when (screen) {
                        Screen.LIBRARY -> "NOVA Recipes"
                        Screen.LUTS -> "Custom LUTs"
                        Screen.SLOTS -> "Camera slots"
                        Screen.ABOUT -> "About NOVA"
                        Screen.EDITOR -> editorRecipe?.title?.takeIf { it.isNotBlank() } ?: "New recipe"
                    }
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    if (screen != Screen.LIBRARY) {
                        IconButton(onClick = {
                            if (screen == Screen.EDITOR) requestLeaveEditor() else vm.openLibrary()
                        }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    }
                },
                actions = {
                    if (screen == Screen.LIBRARY) {
                        TextButton(onClick = vm::openLuts) { Text("LUTs") }
                        TextButton(onClick = vm::openSlots) { Text("Slots") }
                        IconButton(onClick = vm::openAbout) { Icon(Icons.Default.Info, "About and LUT pack") }
                    } else if (screen == Screen.EDITOR) {
                        Button(onClick = ::saveAndReturn, enabled = !saving, modifier = Modifier.padding(end = 12.dp)) {
                            Text("Save")
                        }
                    }
                },
            )
        }
    ) { padding ->
        Surface(modifier = Modifier.fillMaxSize().padding(padding), color = MaterialTheme.colorScheme.background) {
            when (screen) {
                Screen.LIBRARY -> libraryState.SaveableStateProvider("library") {
                    LibraryScreen(
                        vm = vm,
                        items = snapshot.library,
                        tags = tags,
                        showGallery = showGallery,
                        onGalleryChange = { showGallery = it },
                        slots = snapshot.slots,
                        showOnboarding = showOnboarding,
                    )
                }
                Screen.EDITOR -> EditorScreen(
                    vm = vm,
                    recipe = editorRecipe,
                    availableTags = tags,
                    resolution = editorResolution,
                    previewBitmap = previewBitmap,
                    previewWarnings = previewWarnings,
                    isRendering = isRendering,
                    isLoadingPhoto = isLoadingPhoto,
                    photoLabel = photoLabel,
                    photoMessage = photoMessage,
                    message = editorMessage,
                    lutAssets = lutAssets,
                    packState = packState,
                    assignedSlots = snapshot.slots.filter { it.recipe?.id == editorRecipe?.id }.map { it.slot },
                    hasCardFolder = cardFolders.containsKey(CardFolder.NOVAREC),
                )
                Screen.SLOTS -> SlotsScreen(
                    vm = vm,
                    slots = snapshot.slots,
                    recipes = snapshot.library.map { it.recipe },
                    cardFolders = cardFolders,
                    cardScan = cardScan,
                    cardMessage = cardMessage,
                    isSyncingCard = isSyncingCard,
                )
                Screen.LUTS -> CustomLutsScreen(vm, lutAssets, snapshot.library, isSyncingCard)
                Screen.ABOUT -> AboutScreen(vm = vm, packState = packState)
            }
        }
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Unsaved edits") },
            text = { Text("Save changes to this recipe, discard them, or keep editing?") },
            confirmButton = {
                Button(onClick = ::saveAndReturn) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showExitDialog = false
                        vm.discardEditor()
                    }) { Text("Discard") }
                    TextButton(onClick = { showExitDialog = false }) { Text("Keep editing") }
                }
            }
        )
    }

    if (importError != null) {
        AlertDialog(
            onDismissRequest = vm::clearImportError,
            title = { Text("Invalid .NVR") },
            text = { Text(importError!!) },
            confirmButton = { TextButton(onClick = vm::clearImportError) { Text("OK") } },
        )
    }
    if (lutMessage != null) {
        AlertDialog(
            onDismissRequest = vm::clearLutMessage,
            title = { Text("Custom LUTs") },
            text = { Text(lutMessage!!) },
            confirmButton = { TextButton(onClick = vm::clearLutMessage) { Text("OK") } },
        )
    }
}

@Composable
private fun SelectionDialog(
    title: String,
    options: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    searchable: Boolean = true,
) {
    var query by remember { mutableStateOf("") }
    val filtered = if (!searchable || query.isBlank()) options else options.filter { it.first.contains(query, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (searchable && options.size > 8) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (filtered.isEmpty()) {
                    Text("No matching entries", modifier = Modifier.padding(12.dp))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(filtered.size) { idx ->
                            val (label, action) = filtered[idx]
                            TextButton(
                                onClick = { action(); onDismiss() },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(label, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun LibraryScreen(
    vm: AppViewModel,
    items: List<com.nova.mobile.LibraryItem>,
    tags: List<String>,
    showGallery: Boolean,
    onGalleryChange: (Boolean) -> Unit,
    slots: List<SlotUi>,
    showOnboarding: Boolean,
) {
    val scope = rememberCoroutineScope()
    val previewRecipe by vm.libraryPreviewRecipe.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var selectedTags by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var matchAll by rememberSaveable { mutableStateOf(false) }
    var showTagDialog by rememberSaveable { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var deletePlan by remember { mutableStateOf<DeletePlan?>(null) }

    val nvrPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { vm.importNvrFromUri(uri) }
    }
    val lutPicker = rememberLutPicker(vm)
    val importingLut by vm.importingLut.collectAsState()

    val filtered = remember(items, query, favoritesOnly, selectedTags, matchAll) {
        if (query.isBlank() && !favoritesOnly && selectedTags.isEmpty()) items
        else items.filter { it.recipe.matchesFilters(query.trim(), favoritesOnly, selectedTags, matchAll) }
    }
    if (showGallery) {
        RecipeGallery(
            vm = vm,
            items = filtered,
            onClose = { onGalleryChange(false) },
            onRecipeDetails = { recipe -> vm.openRecipe(recipe.id) },
        )
        return
    }
    val grouped by vm.groupedView.collectAsState()
    val groups = if (grouped) vm.groups.collectAsState().value else null
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var groupDialog by remember { mutableStateOf<GroupDialog?>(null) }
    val rows = remember(filtered, groups, expanded) {
        groups?.let { libraryRows(filtered, it, expanded.toSet()) }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), state = listState) {
        item {
            if (showOnboarding) {
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recipes stay on this phone. Use Slots to copy up to eight to your camera’s SD card.",
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = vm::dismissOnboarding) { Text("Got it") }
                }
            }
            Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { vm.dismissOnboarding(); vm.openNewRecipe() }, modifier = Modifier.weight(1f)) {
                    Text("New recipe")
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { showImport = true }, modifier = Modifier.fillMaxWidth()) { Text("Import") }
                    DropdownMenu(expanded = showImport, onDismissRequest = { showImport = false }) {
                        DropdownMenuItem(text = { Text("Recipe (.NVR)") }, onClick = {
                            showImport = false
                            vm.dismissOnboarding()
                            nvrPicker.launch(arrayOf("*/*"))
                        })
                        DropdownMenuItem(text = { Text("LUT (.cube / .CUB)") }, enabled = !importingLut, onClick = {
                            showImport = false
                            vm.dismissOnboarding()
                            lutPicker.launch(arrayOf("*/*"))
                        })
                    }
                }
            }
            if (items.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                        SegmentedButton(selected = !grouped, onClick = { vm.setGroupedView(false) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2), icon = {}) { Text("Flat") }
                        SegmentedButton(selected = grouped, onClick = { vm.setGroupedView(true) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2), icon = {}) { Text("Grouped") }
                    }
                    TextButton(onClick = { onGalleryChange(true) }, enabled = filtered.isNotEmpty()) {
                        Text("Recipe gallery")
                    }
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    label = { Text("Search recipes, tags, films or LUTs") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (tags.isNotEmpty() || selectedTags.isNotEmpty()) {
                    OutlinedButton(onClick = { showTagDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(when (selectedTags.size) {
                            0 -> "All tags"
                            1 -> "Tag: ${selectedTags.first()}"
                            else -> "${matchLabel(matchAll)}: ${selectedTags.joinToString(" · ")}"
                        }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.toggleable(favoritesOnly, role = Role.Checkbox) { favoritesOnly = it }
                        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = favoritesOnly, onCheckedChange = null)
                        Text("Favorites only", Modifier.padding(start = 8.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(if (filtered.size == 1) "1 recipe" else "${filtered.size} recipes",
                        style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider()
            }
            if (query.isNotBlank() || favoritesOnly || selectedTags.isNotEmpty()) {
                TextButton(onClick = {
                    query = ""
                    favoritesOnly = false
                    selectedTags = emptyList()
                    matchAll = false
                }) { Text("Clear filters") }
            }
            if (filtered.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (items.isEmpty()) "Create a recipe or import a .NVR file."
                        else "No recipes match your search and filters. Try clearing or changing them.")
                }
            }
        }
        items(count = rows?.size ?: filtered.size, key = { rows?.get(it)?.key ?: filtered[it].recipe.id }) { index ->
            val item = when (val row = rows?.get(index)) {
                is LibraryRow.Header -> {
                    val id = row.primary.id
                    GroupHeader(row, id in expanded) {
                        expanded = if (id in expanded) expanded - id else expanded + id
                    }
                    return@items
                }
                is LibraryRow.Entry -> row.item
                null -> filtered[index]
            }
            val r = item.recipe
            val group = groups?.byRecipe?.get(r.id)
            var more by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Edit recipe") { vm.openRecipe(r.id) }
                .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (group != null) Badge(matchLabel(group.primary, r))
                    else if (groups != null && r.id in groups.separate) Badge("Kept separate")
                    Text(r.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (r.description.isNotBlank()) {
                        Text(r.description, style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (r.tags.isNotEmpty()) {
                        Text(r.tags.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Text(listOfNotNull(r.film?.let { "$it ${r.strength}%" } ?: "No film", r.variant,
                        r.lut?.let { lutLabel(r) }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (r.title != r.exportName) Text("Camera name: ${r.exportName}", style = MaterialTheme.typography.bodySmall)
                    if (item.slots.isNotEmpty()) Badge(item.slots.joinToString("  ") { "R$it" })
                    if (item.isDraft || item.pendingExport) {
                        Text(if (item.isDraft) "Incomplete draft" else "Pending export",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (item.isDraft) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                }
                TextButton(onClick = { vm.openLibraryPreview(r) }) { Text("Preview") }
                IconButton(onClick = { scope.launch { vm.toggleFavorite(r.id, !r.favorite) } }) {
                    Icon(if (r.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        if (r.favorite) "Remove from favorites" else "Add to favorites",
                        tint = if (r.favorite) Color(0xFFAB6700) else MaterialTheme.colorScheme.outline)
                }
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreVert, "More actions for ${r.title}") }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        if (groups != null) GroupMenu(vm, r, groups, { more = false }) { groupDialog = it }
                        DropdownMenuItem(text = { Text("Duplicate") }, onClick = {
                            more = false
                            scope.launch { vm.duplicateRecipe(r.id)?.let { vm.openRecipe(it.id) } }
                        })
                        DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = {
                            more = false
                            scope.launch { deletePlan = vm.deletePlan(r.id) }
                        })
                    }
                }
            }
            groups?.suggestions?.get(r.id)?.let { other ->
                TextButton(onClick = { groupDialog = GroupDialog.Compare(other, r, suggestion = true) }) {
                    Text("${matchLabel(other, r)} to ${other.title} · Compare", maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider()
        }
    }

    if (groups != null) groupDialog?.let { dialog ->
        GroupActions(vm, dialog, groups, items) { groupDialog = null }
    }

    previewRecipe?.let { recipe ->
        LibraryPreviewDialog(vm = vm, recipe = recipe, slots = slots)
    }

    if (showTagDialog) {
        TagDialog(tags, selectedTags, matchAll, onDismiss = { showTagDialog = false }) { selection, all ->
            selectedTags = selection
            matchAll = all
            showTagDialog = false
        }
    }

    deletePlan?.let { plan ->
        val affected = plan.affectedSlots
        AlertDialog(
            onDismissRequest = { deletePlan = null },
            title = { Text("Delete recipe?") },
            text = {
                Text(
                    "This deletes the local recipe and clears its local slot references. " +
                        "Affected slots: " + (if (affected.isEmpty()) "none" else affected.joinToString(", ") { "R$it" }) + ".\n" +
                        "Shared/imported LUTs, other recipes, and files already on a card are NOT deleted. " +
                        "Card files can only be removed with the separate card-clear action in Slots."
                )
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        vm.confirmDelete(plan)
                        deletePlan = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deletePlan = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LibraryPreviewDialog(vm: AppViewModel, recipe: Recipe, slots: List<SlotUi>) {
    val scope = rememberCoroutineScope()
    val preview by vm.previewBitmap.collectAsState()
    val original by vm.sourceBitmap.collectAsState()
    val warnings by vm.previewWarnings.collectAsState()
    val rendering by vm.isRendering.collectAsState()
    val loadingPhoto by vm.isLoadingPhoto.collectAsState()
    val photoLabel by vm.photoLabel.collectAsState()
    val photoMessage by vm.photoMessage.collectAsState()
    var showOriginal by remember(recipe.id) { mutableStateOf(false) }
    var choosePhoto by remember(recipe.id) { mutableStateOf(false) }
    var replacementSlot by remember(recipe.id) { mutableStateOf<Int?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.loadPhoto(uri)
    }
    val photoFallback = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadPhoto(uri)
    }

    AlertDialog(
        onDismissRequest = vm::closeLibraryPreview,
        title = { Text(recipe.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = Color(0xFF162C2B)) {
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        val shown = if (showOriginal) original else preview
                        if (shown != null) {
                            Image(shown.asImageBitmap(),
                                contentDescription = if (showOriginal) "Original source" else "Approximate recipe preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().pointerInput(recipe.id) {
                                    awaitEachGesture {
                                        awaitFirstDown()
                                        showOriginal = true
                                        try { waitForUpOrCancellation() } finally { showOriginal = false }
                                    }
                                })
                        }
                        if (rendering || loadingPhoto) {
                            CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).width(24.dp).height(24.dp),
                                color = Color.White)
                        }
                    }
                }
                Text(if (showOriginal) "Original" else "Approximate preview · Hold image for original",
                    style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(photoLabel, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Box {
                        TextButton(onClick = { choosePhoto = true }) { Text("Choose photo") }
                        DropdownMenu(expanded = choosePhoto, onDismissRequest = { choosePhoto = false }) {
                            DropdownMenuItem(text = { Text("Photo library") }, onClick = {
                                choosePhoto = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            })
                            DropdownMenuItem(text = { Text("Browse files") }, onClick = {
                                choosePhoto = false
                                photoFallback.launch(arrayOf("image/*"))
                            })
                            DropdownMenuItem(text = { Text("Test chart") }, onClick = {
                                choosePhoto = false
                                vm.useTestChart()
                            })
                        }
                    }
                }
                if (photoMessage != null) Text(photoMessage!!, color = MaterialTheme.colorScheme.error)
                warnings.forEach {
                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Text("Camera slots on this phone", style = MaterialTheme.typography.titleSmall)
                Text("Changes here are local only. Use Slots to export to the SD card; unassigning does not delete card files.",
                    style = MaterialTheme.typography.bodySmall)
                slots.forEach { slot ->
                    val assigned = slot.recipe
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("R${slot.slot}: ${assigned?.title ?: "Unassigned"}",
                                style = MaterialTheme.typography.bodyMedium)
                            if (assigned != null && slot.pending) {
                                Text("Pending export", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (assigned?.id == recipe.id) {
                            TextButton(onClick = { scope.launch { vm.clearLocalSlot(slot.slot) } }) { Text("Unassign") }
                        } else {
                            TextButton(onClick = {
                                if (assigned == null) scope.launch { vm.assignSlot(slot.slot, recipe.id) }
                                else replacementSlot = slot.slot
                            }) { Text(if (assigned == null) "Assign" else "Replace") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.closeLibraryPreview()
                vm.openRecipe(recipe.id)
            }) { Text("Edit recipe") }
        },
        dismissButton = { TextButton(onClick = vm::closeLibraryPreview) { Text("Close") } },
    )

    replacementSlot?.let { slotNo ->
        val current = slots.firstOrNull { it.slot == slotNo }?.recipe
        AlertDialog(
            onDismissRequest = { replacementSlot = null },
            title = { Text("Replace R$slotNo?") },
            text = {
                Text("Replace ${current?.title ?: "the current recipe"} with ${recipe.title} on this phone? " +
                    "This does not change files on the SD card.")
            },
            confirmButton = {
                Button(onClick = {
                    replacementSlot = null
                    scope.launch { vm.assignSlot(slotNo, recipe.id) }
                }) { Text("Replace") }
            },
            dismissButton = { TextButton(onClick = { replacementSlot = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Badge(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Text(text, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}

internal fun lutLabel(r: Recipe): String = when (val lut = r.lut) {
    null -> "No Live LUT"
    is LutRef.Builtin -> "Built-in: ${lut.name}"
    is LutRef.Card -> "Card: ${lut.stem}.CUB (${r.base.wire}, ${r.lutOpacity}%)"
}

private enum class EditorTab { Recipe, Film, LUT, WB, Tone, Color, Grain }

@Composable
private fun EditorScreen(
    vm: AppViewModel,
    recipe: Recipe?,
    availableTags: List<String>,
    resolution: RecipeResolution?,
    previewBitmap: android.graphics.Bitmap?,
    previewWarnings: List<String>,
    isRendering: Boolean,
    isLoadingPhoto: Boolean,
    photoLabel: String,
    photoMessage: String?,
    message: String?,
    lutAssets: List<LutAssetEntity>,
    packState: PackState?,
    assignedSlots: List<Int>,
    hasCardFolder: Boolean,
) {
    if (recipe == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No recipe open") }
        return
    }
    val scope = rememberCoroutineScope()
    var showFilmDialog by remember { mutableStateOf(false) }
    var showVariantDialog by remember { mutableStateOf(false) }
    var showLutDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var showOriginal by remember { mutableStateOf(false) }
    var cardPlan by remember { mutableStateOf<ExportPreflight?>(null) }
    var cardReport by remember { mutableStateOf<ExportReport?>(null) }
    var cardBusy by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.loadPhoto(uri)
    }
    val photoFallback = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadPhoto(uri)
    }
    val metadataPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { vm.importRecipeMetadata(uri) }
    }
    val cubePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val res = vm.importLutFromUri(uri, null)
            res.onFailure { vm.editorMessage.value = "LUT import failed: ${it.message}" }
        }
    }
    val packPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val res = vm.selectPackFromUri(uri)
            res.onSuccess { vm.editorMessage.value = it }
            res.onFailure { vm.editorMessage.value = "NOVALUTS.BIN rejected: ${it.message}" }
        }
    }
    val missingCardStem = resolution?.unresolved?.firstOrNull { it.field == "lut" && it.value.startsWith("card:") }?.value
        ?.removePrefix("card:")?.removeSuffix(".CUB")
    val missingCubePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && missingCardStem != null) scope.launch {
            val res = vm.importLutFromUri(uri, missingCardStem)
            res.onFailure { vm.editorMessage.value = "LUT import failed: ${it.message}" }
        }
    }

    val filmInfo = recipe.film?.let { vm.catalog.filmsByName[it] }
    val model = vm.catalog
    var tab by rememberSaveable(recipe.id) { mutableStateOf(EditorTab.Recipe) }
    var choosePhoto by remember { mutableStateOf(false) }
    var confirmVlog by remember { mutableStateOf(false) }

    if (confirmVlog) {
        AlertDialog(
            onDismissRequest = { confirmVlog = false },
            title = { Text("Replace ${recipe.film}?") },
            text = { Text("The V-Log base turns off your film and scan variant. Your other adjustments stay in place.") },
            confirmButton = { Button(onClick = { confirmVlog = false; vm.setLutBase(LutBase.VLOG) }) { Text("Use V-Log") } },
            dismissButton = { TextButton(onClick = { confirmVlog = false }) { Text("Keep film") } },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val previewHeight = (maxHeight * 0.34f).coerceAtMost(320.dp)
        Column(Modifier.fillMaxSize()) {
            if (this@BoxWithConstraints.maxHeight >= 340.dp) {
                Surface(color = Color(0xFF162C2B)) {
                    Box(Modifier.fillMaxWidth().height(previewHeight - 26.dp), contentAlignment = Alignment.Center) {
                        val original by vm.sourceBitmap.collectAsState()
                        val shown = if (showOriginal) original else previewBitmap
                        if (shown != null) {
                            Image(shown.asImageBitmap(),
                                contentDescription = if (showOriginal) "Original source" else "Approximate recipe preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown()
                                        showOriginal = true
                                        try { waitForUpOrCancellation() } finally { showOriginal = false }
                                    }
                                })
                        }
                        if (isRendering || isLoadingPhoto) {
                            CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).width(24.dp).height(24.dp),
                                color = Color.White)
                        }
                    }
                }
                Surface(color = Color(0xFF162C2B), modifier = Modifier.fillMaxWidth()) {
                    Text(if (showOriginal) "Original" else "Approximate preview · Hold for original",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
            ScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                EditorTab.entries.forEach { section ->
                    Tab(selected = tab == section, onClick = { tab = section }, text = { Text(section.name) })
                }
            }
            key(tab) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (message != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { vm.editorMessage.value = null }) { Text("OK") }
                        }
                    }
                    if (photoMessage != null) Text(photoMessage, color = MaterialTheme.colorScheme.error)
                    previewWarnings.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                    if (previewWarnings.isNotEmpty() && tab == EditorTab.Recipe && resolution?.ok == true && packState == null) {
                        TextButton(onClick = { packPicker.launch(arrayOf("*/*")) }) { Text("Load NOVALUTS.BIN") }
                    }
                    if (tab == EditorTab.Recipe) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(photoLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Box {
                                TextButton(onClick = { choosePhoto = true }) { Text("Choose photo") }
                                DropdownMenu(expanded = choosePhoto, onDismissRequest = { choosePhoto = false }) {
                                    DropdownMenuItem(text = { Text("Photo library") }, onClick = {
                                        choosePhoto = false
                                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    })
                                    DropdownMenuItem(text = { Text("Browse files") }, onClick = {
                                        choosePhoto = false
                                        photoFallback.launch(arrayOf("image/*"))
                                    })
                                    DropdownMenuItem(text = { Text("Test chart") }, onClick = { choosePhoto = false; vm.useTestChart() })
                                }
                            }
                        }
                        TextButton(onClick = { metadataPicker.launch(arrayOf("application/json", "text/*")) }) {
                            Text("Import metadata JSON")
                        }
                        OutlinedTextField(value = recipe.title, onValueChange = vm::updateTitle,
                            label = { Text("Recipe name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = recipe.description,
                            onValueChange = { vm.updateEditorRecipe(recipe.copy(description = it)) },
                            label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                        RecipeTagEditor(recipe.tags, availableTags) {
                            vm.updateEditorRecipe(recipe.copy(tags = it))
                        }
                        OutlinedTextField(value = recipe.exportName, onValueChange = vm::updateExportName,
                            label = { Text("Camera name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text("Up to 24 letters (A–Z, a–z), numbers, spaces, - or _") })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = vm::suggestExportAlias) { Text("Suggest name") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    shareFile(context, vm.prepareShareNvr(), "Share .NVR") { vm.editorMessage.value = it }
                                }
                            }) { Text("Share .NVR") }
                        }
                        if (assignedSlots.isNotEmpty()) {
                            FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = hasCardFolder && !cardBusy,
                                onClick = {
                                    cardBusy = true
                                    scope.launch {
                                        try {
                                            if (vm.saveEditor()) cardPlan = vm.preflightExport(assignedSlots)
                                        } finally { cardBusy = false }
                                    }
                                }) {
                                Text(when {
                                    cardBusy -> "Checking card…"
                                    !hasCardFolder -> "Choose NOVAREC in Slots to export"
                                    else -> "Save & review export to ${assignedSlots.joinToString { "R$it" }}"
                                })
                            }
                        }
                        if (resolution != null && !resolution.ok) {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("Incomplete draft — export blocked", fontWeight = FontWeight.Bold)
                                    resolution.errors.forEach { Text(it) }
                                    resolution.unresolved.forEach { Text(it.message) }
                                    if (missingCardStem != null) {
                                        Button(onClick = { missingCubePicker.launch(arrayOf("*/*")) }) { Text("Import $missingCardStem.CUB") }
                                    }
                                    OutlinedButton(onClick = { packPicker.launch(arrayOf("*/*")) }) { Text("Load NOVALUTS.BIN") }
                                }
                            }
                        }
                    }
                    EditorControls(vm, recipe, tab, onFilm = { showFilmDialog = true }, onVariant = { showVariantDialog = true },
                        onLut = { showLutDialog = true }, onImport = { cubePicker.launch(arrayOf("*/*")) },
                        onVlog = { if (recipe.film != null) confirmVlog = true else vm.setLutBase(LutBase.VLOG) })
                }
            }
        }
    }

    if (showFilmDialog) {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += "None (no film)" to { vm.selectFilm(null) }
        model.films.forEach { f ->
            val unavailable = packState != null && f.canonicalLut != null && !packState.pack.contains(f.canonicalLut)
            val suffix = if (unavailable) "  [table unavailable in selected NOVALUTS.BIN]" else ""
            options += "${f.name} — ${f.brand} ${f.stock} (${f.group})$suffix" to { vm.selectFilm(f.name) }
        }
        SelectionDialog("Choose film", options, { showFilmDialog = false })
    }
    if (showVariantDialog && filmInfo != null) {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += "Canonical (-)" to { vm.selectVariant(null) }
        filmInfo.variants.forEach { v -> options += v to { vm.selectVariant(v) } }
        SelectionDialog("Choose scan variant for ${filmInfo.name}", options, { showVariantDialog = false }, searchable = false)
    }
    if (showLutDialog) {
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += "None (no Live LUT)" to { vm.selectLut(null) }
        lutAssets.forEach { a ->
            options += "Card: ${a.cardStem}.CUB — ${a.displayName} (${a.dim}³, ${a.size} B)" to { vm.selectLut(LutRef.Card(a.cardStem)) }
        }
        model.builtinLuts.forEach { name ->
            val unavailable = packState != null && !packState.pack.contains(name)
            val suffix = if (unavailable) "  [table unavailable in selected NOVALUTS.BIN]" else ""
            options += "Built-in: $name$suffix" to { vm.selectLut(LutRef.Builtin(name)) }
        }
        SelectionDialog("Choose Live LUT", options, { showLutDialog = false })
    }

    cardPlan?.let { p ->
        ExportDialog(p, cardBusy, onDismiss = { cardPlan = null }) {
            cardBusy = true
            scope.launch {
                try {
                    cardReport = vm.executeExport(p)
                    cardPlan = null
                } finally { cardBusy = false }
            }
        }
    }
    cardReport?.let { ExportResults(it) { cardReport = null } }
}

@Composable
private fun EditorControls(
    vm: AppViewModel, recipe: Recipe, tab: EditorTab, onFilm: () -> Unit, onVariant: () -> Unit,
    onLut: () -> Unit, onImport: () -> Unit, onVlog: () -> Unit,
) {
    fun change(next: Recipe) = vm.updateEditorRecipe(next)
    when (tab) {
        EditorTab.Recipe -> Unit
        EditorTab.Film -> SectionCard("Film", vm::resetFilmSection) {
            val film = recipe.film?.let { vm.catalog.filmsByName[it] }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(recipe.film ?: "No film")
                    if (film != null) {
                        Text("${film.brand} ${film.stock} · ${film.group}", style = MaterialTheme.typography.bodySmall)
                        film.vlogCompanion?.let { Text("Requires $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
                OutlinedButton(onClick = onFilm) { Text("Choose film") }
            }
            if (film != null && film.variants.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(recipe.variant ?: "Default scan", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = onVariant) { Text("Change scan") }
                }
            }
            IntSliderRow("Strength", recipe.strength, 0..100, { change(recipe.copy(strength = it)) },
                { change(recipe.copy(strength = 100)) }, suffix = "%")
        }
        EditorTab.LUT -> SectionCard("Live LUT", onReset = vm::resetLutSection) {
            Text(lutLabel(recipe))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onLut) { Text("Choose LUT") }
                TextButton(onClick = onImport) { Text("Import .cube") }
            }
            if (recipe.lut is LutRef.Card) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Use V-Log instead of camera base", Modifier.weight(1f))
                    Switch(checked = recipe.base == LutBase.VLOG,
                        onCheckedChange = { if (it) onVlog() else vm.setLutBase(LutBase.CAMERA) })
                }
            }
            IntSliderRow("Opacity", recipe.lutOpacity, 0..100, { change(recipe.copy(lutOpacity = it)) },
                { change(recipe.copy(lutOpacity = 100)) }, enabled = recipe.lut != null, suffix = "%")
            Text("At 0% you see the base. At 100% the full LUT is applied.", style = MaterialTheme.typography.bodySmall)
        }
        EditorTab.WB -> SectionCard("White balance", vm::resetWbSection) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Film white balance", modifier = Modifier.weight(1f))
                Switch(checked = recipe.filmWb, onCheckedChange = { change(recipe.copy(filmWb = it)) })
            }
            IntSliderRow("Blue / Amber", recipe.wbAmber, -12..12, { change(recipe.copy(wbAmber = it)) },
                { change(recipe.copy(wbAmber = 0)) }, signed = true)
            IntSliderRow("Magenta / Green", recipe.wbGreen, -12..12, { change(recipe.copy(wbGreen = it)) },
                { change(recipe.copy(wbGreen = 0)) }, signed = true)
        }
        EditorTab.Tone -> SectionCard("Tone", vm::resetToneSection) {
            IntSliderRow("Contrast", recipe.contrast, -50..50, { change(recipe.copy(contrast = it)) }, { change(recipe.copy(contrast = 0)) }, signed = true)
            IntSliderRow("Shadows", recipe.shadows, -50..50, { change(recipe.copy(shadows = it)) }, { change(recipe.copy(shadows = 0)) }, signed = true)
            IntSliderRow("Highlights", recipe.highlights, -50..50, { change(recipe.copy(highlights = it)) }, { change(recipe.copy(highlights = 0)) }, signed = true)
            IntSliderRow("Midtones", recipe.midtones, -50..50, { change(recipe.copy(midtones = it)) }, { change(recipe.copy(midtones = 0)) }, signed = true)
            IntSliderRow("Black", recipe.black, 0..30, { change(recipe.copy(black = it)) }, { change(recipe.copy(black = 0)) })
            IntSliderRow("White", recipe.white, 0..30, { change(recipe.copy(white = it)) }, { change(recipe.copy(white = 0)) })
        }
        EditorTab.Color -> SectionCard("Color mixer", vm::resetColorSection) {
            val names = colorBands
            var band by rememberSaveable { mutableStateOf(0) }
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { expanded = true }) { Text("Band: ${names[band]}") }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    names.forEachIndexed { i, name ->
                        DropdownMenuItem(text = { Text("$name   ${recipe.sat[i]} / ${recipe.hue[i]}") },
                            onClick = { band = i; expanded = false })
                    }
                }
            }
            fun setSat(value: Int) = change(recipe.copy(sat = recipe.sat.toMutableList().apply { this[band] = value }))
            fun setHue(value: Int) = change(recipe.copy(hue = recipe.hue.toMutableList().apply { this[band] = value }))
            IntSliderRow("Saturation", recipe.sat[band], -100..100, ::setSat, { setSat(0) }, signed = true)
            IntSliderRow("Hue", recipe.hue[band], -24..24, ::setHue, { setHue(0) }, signed = true)
        }
        EditorTab.Grain -> SectionCard("Grain", vm::resetGrainSection) {
            IntSliderRow("Level", recipe.grainLevel, 0..4, { change(recipe.copy(grainLevel = it)) },
                { change(recipe.copy(grainLevel = 0)) }, valueText = ::grainLevelLabel)
            IntSliderRow("Type", recipe.grainType, 0..1, { change(recipe.copy(grainType = it)) },
                { change(recipe.copy(grainType = 0)) }, valueText = { if (it == 0) "Lumix" else "Rough" })
            Text("Approximation for JPEG stills only, not RAW or video.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionCard(title: String, onReset: () -> Unit, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onReset) { Text("Reset section") }
            }
            content()
        }
    }
}

@Composable
private fun IntSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    onReset: () -> Unit,
    enabled: Boolean = true,
    signed: Boolean = false,
    suffix: String = "",
    valueText: ((Int) -> String)? = null,
) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            val shown = valueText?.invoke(value) ?: ((if (signed && value > 0) "+" else "") + value + suffix)
            Text(shown, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            TextButton(onClick = onReset, enabled = enabled) { Text("Reset") }
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { v ->
                val r = v.roundToInt().coerceIn(range.first, range.last)
                if (r != value) onChange(r)
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            enabled = enabled,
        )
    }
}

private fun grainLevelLabel(v: Int): String = when (v) {
    0 -> "0 Film default"
    1 -> "1 Off"
    2 -> "2 Low"
    3 -> "3 Standard"
    else -> "4 High"
}

@Composable
private fun SlotsScreen(
    vm: AppViewModel,
    slots: List<SlotUi>,
    recipes: List<Recipe>,
    cardFolders: Map<CardFolder, String>,
    cardScan: List<CardSlotScan>,
    cardMessage: String?,
    isSyncingCard: Boolean,
) {
    val scope = rememberCoroutineScope()
    // Only explicit choices override the pending default. Other slot changes must not reselect an opted-out row.
    var choices by rememberSaveable { mutableStateOf(emptyMap<Int, Boolean>()) }
    val selectedSlots = slots.filter { it.recipe != null && !it.unresolved && (choices[it.slot] ?: it.pending) }.map { it.slot }
    val hasRecipes = CardFolder.NOVAREC in cardFolders
    val needsLuts = slots.any { it.slot in selectedSlots && it.recipe?.lut is LutRef.Card }
    val missingLuts = needsLuts && CardFolder.LUTS !in cardFolders
    val needsImport = CardFolder.LUTS !in cardFolders && slots.any { it.unresolved && it.recipe?.lut is LutRef.Card }
    var showFolders by rememberSaveable { mutableStateOf(false) }
    var assignSlot by remember { mutableStateOf<Int?>(null) }
    var plan by remember { mutableStateOf<ExportPreflight?>(null) }
    var report by remember { mutableStateOf<ExportReport?>(null) }
    var clearDialog by remember { mutableStateOf(false) }
    var clearSlots by remember { mutableStateOf(emptySet<Int>()) }
    var clearResults by remember { mutableStateOf<List<CardOpResult>?>(null) }
    var busy by remember { mutableStateOf(false) }

    val novarecPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setCardFolder(CardFolder.NOVAREC, uri)
    }
    val lutsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setCardFolder(CardFolder.LUTS, uri)
    }

    val scanBySlot = cardScan.associateBy { it.slot }
    val working = busy || isSyncingCard
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (hasRecipes) "SD card · NOVAREC" else "Set up your SD card",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (hasRecipes) {
                    TextButton(enabled = !working, onClick = { scope.launch { vm.syncFromCard() } }) { Text("Reload") }
                    if (!missingLuts && !needsImport) {
                        TextButton(onClick = { showFolders = !showFolders }) { Text(if (showFolders) "Hide" else "Folders") }
                    }
                }
            }
            if (!hasRecipes || showFolders || missingLuts || needsImport) {
                Text("Choose or create NOVAREC on your card. For custom LUTs, choose LUTS on the same card. These folders reload when you open NOVA.",
                    style = MaterialTheme.typography.bodySmall)
                for (folder in listOf(CardFolder.NOVAREC, CardFolder.LUTS)) {
                    val connected = folder in cardFolders
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(enabled = !working, onClick = {
                            if (folder == CardFolder.NOVAREC) novarecPicker.launch(null) else lutsPicker.launch(null)
                        }) { Text((if (connected) "Change " else "Choose ") + folder.name) }
                        if (connected) {
                            TextButton(enabled = !working, onClick = { vm.clearCardFolder(folder) }) { Text("Disconnect") }
                        }
                    }
                }
            }
            if (working) {
                CircularProgressIndicator(Modifier.width(22.dp).height(22.dp))
            } else if (cardMessage != null) {
                Text(cardMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
            }
            HorizontalDivider()
            slots.forEach { slot ->
                val r = slot.recipe
                val card = scanBySlot[slot.slot]
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("R${slot.slot}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(r?.title ?: "Unassigned", fontWeight = if (r != null) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (r != null && r.title != r.exportName) Text("Camera: ${r.exportName}", style = MaterialTheme.typography.bodySmall)
                        if (slot.unresolved) Text(if (needsImport && r?.lut is LutRef.Card) "Choose LUTS or import the missing LUT" else "Fix draft in Library",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                        else if (slot.pending) Text("Pending export", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        if (card != null) Text("On card: ${card.recipeName ?: card.fileName}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(enabled = !working, onClick = { assignSlot = slot.slot }) { Text(if (r == null) "Assign" else "Change") }
                    if (r != null) {
                        Checkbox(checked = slot.slot in selectedSlots, enabled = !working && !slot.unresolved,
                            modifier = Modifier.semantics { contentDescription = "Export R${slot.slot}: ${r.title}" },
                            onCheckedChange = { choices = choices + (slot.slot to it) })
                    }
                }
                HorizontalDivider()
            }
            Text("Unassigning keeps the file on the card. Reloading can bring it back.",
                modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
            if (hasRecipes) TextButton(enabled = !working, onClick = { clearSlots = emptySet(); clearDialog = true }) {
                Text("Delete recipe files from card…", color = MaterialTheme.colorScheme.error)
            }
        }
        Surface(shadowElevation = 4.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                val prompt = when {
                    !hasRecipes -> "Choose NOVAREC to export"
                    missingLuts -> "Choose LUTS for custom LUTs"
                    selectedSlots.isEmpty() -> "Select recipes to export"
                    else -> "Review export (${selectedSlots.size})"
                }
                Button(modifier = Modifier.fillMaxWidth(),
                    enabled = hasRecipes && !missingLuts && selectedSlots.isNotEmpty() && !working,
                    onClick = {
                        busy = true
                        scope.launch {
                            try { plan = vm.preflightExport(selectedSlots) } finally { busy = false }
                        }
                    }) { Text(prompt) }
            }
        }
    }

    assignSlot?.let { slotNo ->
        val options = mutableListOf<Pair<String, () -> Unit>>()
        if (slots.any { it.slot == slotNo && it.recipe != null }) {
            options += "Unassign on phone (keep card file)" to {
                scope.launch { vm.clearLocalSlot(slotNo); choices = choices - slotNo }
            }
        }
        recipes.forEach { r ->
            options += "${r.title} — ${r.film ?: "No film"} · ${lutLabel(r)}" to {
                scope.launch { vm.assignSlot(slotNo, r.id); choices = choices - slotNo }
            }
        }
        if (options.isEmpty()) {
            AlertDialog(onDismissRequest = { assignSlot = null }, title = { Text("No recipes yet") },
                text = { Text("Create or import a recipe in the library before assigning R$slotNo.") },
                confirmButton = { TextButton(onClick = vm::openLibrary) { Text("Open library") } },
                dismissButton = { TextButton(onClick = { assignSlot = null }) { Text("Cancel") } })
        } else SelectionDialog("Assign R$slotNo", options, { assignSlot = null })
    }

    plan?.let { p ->
        ExportDialog(p, busy, onDismiss = { plan = null }) {
            busy = true
            scope.launch {
                try {
                    val result = vm.executeExport(p)
                    choices = choices + result.slotResults.filter { it.ok }.mapNotNull { it.slot }.associateWith { false }
                    report = result
                    plan = null
                } finally { busy = false }
            }
        }
    }
    report?.let { ExportResults(it) { report = null } }

    if (clearDialog) {
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text("Clear card slot(s)") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Delete only the selected files from NOVAREC. Phone recipes, LUTs and photos stay untouched.")
                    Spacer(Modifier.height(6.dp))
                    (1..8).forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = s in clearSlots, onCheckedChange = { c ->
                                clearSlots = if (c) clearSlots + s else clearSlots - s
                            })
                            Text("R$s" + (scanBySlot[s]?.let { " — ${it.fileName}" + (it.recipeName?.let { n -> " ($n)" } ?: "") } ?: ""))
                        }
                    }
                }
            },
            confirmButton = {
                Button(enabled = clearSlots.isNotEmpty(), onClick = {
                    clearDialog = false
                    busy = true
                    scope.launch {
                        try { clearResults = vm.clearCardSlots(clearSlots.sorted()) } finally { busy = false }
                    }
                }) { Text("Delete selected card files") }
            },
            dismissButton = { TextButton(onClick = { clearDialog = false }) { Text("Cancel") } },
        )
    }
    clearResults?.let { results ->
        AlertDialog(
            onDismissRequest = { clearResults = null },
            title = { Text("Card clear results") },
            text = { Column { results.forEach { Text("R${it.slot}: ${if (it.ok) "OK" else "FAIL"} — ${it.message}") } } },
            confirmButton = { TextButton(onClick = { clearResults = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun ExportDialog(plan: ExportPreflight, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (plan.errors.isEmpty()) "Review card export" else "Export blocked") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                plan.errors.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
                plan.slots.forEach { slot ->
                    Text("NOVAREC/${slot.targetName} · ${slot.recipe.exportName}", fontWeight = FontWeight.SemiBold)
                    Text(when {
                        slot.alreadyMatches -> "Already up to date"
                        slot.occupied -> "Replace ${slot.existingRecipeName ?: "unreadable recipe"}"
                        else -> "New card file"
                    })
                }
                plan.luts.forEach { lut ->
                    val action = if (lut.action == com.nova.mobile.card.LutAction.REUSE) "Reuse" else "Copy"
                    Text("$action LUTS/${lut.targetName}" + (lut.renamedFrom?.let { " (renamed from $it)" } ?: ""))
                }
                plan.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (plan.requiresReplaceConfirmation) Text("Existing recipes are backed up before replacement.")
                if (busy) Text("Writing and verifying… Keep the card connected.")
            }
        },
        confirmButton = {
            Button(enabled = !busy && plan.errors.isEmpty(), onClick = onConfirm) {
                Text(if (plan.requiresReplaceConfirmation) "Replace and export" else "Export")
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ExportResults(report: ExportReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (report.ok) "Export complete" else "Export incomplete") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                report.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                (report.lutResults + report.slotResults).forEach {
                    Text("${it.name}: ${it.message}", color = if (it.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                }
                if (report.ok) Text("Eject the SD card in Android before removing it. On the camera, open Tools > Recipes or use your assigned Fn button. Preview a slot and press SET to apply.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun AboutScreen(vm: AppViewModel, packState: PackState?) {
    val scope = rememberCoroutineScope()
    var packMessage by remember { mutableStateOf<String?>(null) }
    val packPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val res = vm.selectPackFromUri(uri)
            packMessage = res.fold({ it }, { "NOVALUTS.BIN rejected: ${it.message}" })
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("NOVA Mobile ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Offline recipe editor and SD-card exporter for NOVA. Built ${BuildConfig.BUILD_TYPE}. No network, account or telemetry.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Pinned catalog", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("NOVA revision: ${vm.catalog.revision}")
        Text("Commit date: ${vm.catalog.commitDate}")
        Text("Films: ${vm.catalog.films.size}; built-in LUT names: ${vm.catalog.builtinLuts.size} (${vm.catalog.packLutCount} pack + ${vm.catalog.vlogBuiltinLuts.size} V-Log companions).")
        Text("Generated by tools/generate_catalog.py from looks.c, filmdb.c, feat.c, lutc.c, cube.h, gen/mkluts.py, vlogluts.h and NOVALUTS.BIN. Metadata only: no third-party LUT tables or image assets are bundled. See docs/CATALOG.md for regeneration and attribution.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("NOVALUTS.BIN (preview + entry availability)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val ps = packState
        if (ps == null) {
            Text("No NOVALUTS.BIN selected. Built-in LUT and LUT-film preview tables are unavailable and will be flagged explicitly. The recipe catalog still resolves standard names for export. Select a matching NOVALUTS.BIN to enable real LUT previews and extra names.", style = MaterialTheme.typography.bodySmall)
        } else {
            Text(if (ps.matchesPinnedCatalog) "Selected pack matches the pinned build." else "Selected pack does NOT match the pinned build.", fontWeight = FontWeight.SemiBold)
            Text("Records: ${ps.pack.count}; SHA-256: ${ps.sha256.take(16)}…")
            Text("Missing pinned names: ${ps.missingPinnedNames.size}; extra names: ${ps.extraNames.size}")
            ps.note?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            if (ps.missingPinnedNames.isNotEmpty()) {
                Text("Unavailable entries (first 12): " + ps.missingPinnedNames.take(12).joinToString(", "), style = MaterialTheme.typography.labelSmall)
            }
        }
        packMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { packPicker.launch(arrayOf("*/*")) }) { Text("Select NOVALUTS.BIN") }
            OutlinedButton(onClick = { vm.clearPack(); packMessage = "Cleared selected NOVALUTS.BIN" }) { Text("Clear pack") }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Licences and attribution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("NOVA is MIT with the Commons Clause (camera code, docs); keep the licence with shared copies. Film emulation LUT sources include Film-Luts (MIT, Yahia 2024; derived from Pat David HaldCLUTs, CC BY-SA) and t3mujinpack (MIT, © 2017 João Almeida). This app redistributes names and metadata only; users supply any NOVALUTS.BIN or .cube assets they are licensed to use. Film and brand names identify approximated stocks; NOVA Mobile is not affiliated with Kodak, Fujifilm, CineStill, Panasonic or other trademark owners.", style = MaterialTheme.typography.bodySmall)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("App provenance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Application id ${BuildConfig.APPLICATION_ID}, version code ${BuildConfig.VERSION_CODE}. Test chart is generated in-app and license-cleared. Imported .cube files are copied into app-private storage; no URI dependency remains.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(24.dp))
    }
}

