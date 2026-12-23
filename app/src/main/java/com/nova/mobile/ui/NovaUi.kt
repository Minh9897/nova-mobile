@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.nova.mobile.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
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
import com.nova.mobile.recipe.sanitizeExportName
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = androidx.compose.material3.lightColorScheme(
            primary = Color(0xFF2F5D50),
            secondary = Color(0xFF6B5B3E),
            tertiary = Color(0xFF4A5A78),
            background = Color(0xFFF7F6F2),
            surface = Color(0xFFFFFEFA),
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

    var showExitDialog by remember { mutableStateOf(false) }

    fun requestLeaveEditor() {
        if (editorDirty) showExitDialog = true else vm.cancelEditor()
    }

    BackHandler(enabled = screen != Screen.LIBRARY) {
        when (screen) {
            Screen.EDITOR -> requestLeaveEditor()
            Screen.SLOTS, Screen.ABOUT -> vm.screen.value = Screen.LIBRARY
            Screen.LIBRARY -> Unit
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("NOVA Mobile · " + screen.name.lowercase().replaceFirstChar { it.uppercase() }) },
                actions = {
                    if (screen != Screen.EDITOR) {
                        TextButton(onClick = { vm.screen.value = Screen.LIBRARY }) { Text("Library") }
                        TextButton(onClick = vm::openSlots) { Text("Slots") }
                        TextButton(onClick = vm::openAbout) { Text("About") }
                    }
                }
            )
        }
    ) { padding ->
        Surface(modifier = Modifier.fillMaxSize().padding(padding), color = MaterialTheme.colorScheme.background) {
            when (screen) {
                Screen.LIBRARY -> LibraryScreen(
                    vm = vm,
                    items = snapshot.library,
                    showOnboarding = showOnboarding,
                )
                Screen.EDITOR -> EditorScreen(
                    vm = vm,
                    recipe = editorRecipe,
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
                    onBack = ::requestLeaveEditor,
                )
                Screen.SLOTS -> SlotsScreen(
                    vm = vm,
                    slots = snapshot.slots,
                    recipes = snapshot.library.map { it.recipe },
                    cardFolders = cardFolders,
                    cardScan = cardScan,
                    cardMessage = cardMessage,
                    lutAssets = lutAssets,
                    isSyncingCard = isSyncingCard,
                )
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
                Button(onClick = {
                    scope.launch {
                        if (vm.saveEditor()) {
                            showExitDialog = false
                            vm.cancelEditor()
                        }
                    }
                }) { Text("Save") }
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
            title = { Text("LUT import") },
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
private fun LibraryScreen(vm: AppViewModel, items: List<com.nova.mobile.LibraryItem>, showOnboarding: Boolean) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var deletePlan by remember { mutableStateOf<DeletePlan?>(null) }

    val nvrPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { vm.importNvrFromUri(uri) }
    }
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLutFromLibrary(uri)
    }

    val filtered = items.filter { item ->
        val r = item.recipe
        val hay = listOf(r.title, r.exportName, r.film ?: "", lutLabel(r)).joinToString(" ")
        (!favoritesOnly || r.favorite) && (query.isBlank() || hay.contains(query, ignoreCase = true))
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        if (showOnboarding) {
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Offline recipe library", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Everything stays on this phone. No account, no network, and no mandatory permissions are required. Build recipes here, import .cube LUTs and .NVR recipes, preview on a photo, then copy selected recipes and LUTs to the camera SD card through Android's system pickers.")
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.dismissOnboarding(); vm.openNewRecipe() }) { Text("New recipe") }
                        OutlinedButton(onClick = { vm.dismissOnboarding(); nvrPicker.launch(arrayOf("*/*")) }) { Text("Import .NVR") }
                        OutlinedButton(onClick = { vm.dismissOnboarding(); lutPicker.launch(arrayOf("*/*")) }) { Text("Import .cube LUT") }
                        TextButton(onClick = vm::dismissOnboarding) { Text("Dismiss") }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::openNewRecipe) { Text("New recipe") }
            OutlinedButton(onClick = { nvrPicker.launch(arrayOf("*/*")) }) { Text("Import .NVR") }
            OutlinedButton(onClick = { lutPicker.launch(arrayOf("*/*")) }) { Text("Import .cube LUT") }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search recipe, film or LUT") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = favoritesOnly, onCheckedChange = { favoritesOnly = it })
            Text("Favorites only")
            Spacer(Modifier.weight(1f))
            Text("${items.size} recipe(s); library is not limited to 8", style = MaterialTheme.typography.labelSmall)
        }
        HorizontalDivider()
        if (filtered.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (items.isEmpty()) "No recipes yet. Create one or import a .NVR." else "No recipes match your search/filter.")
                if (query.isNotBlank() || favoritesOnly) {
                    TextButton(onClick = { query = ""; favoritesOnly = false }) { Text("Clear search and filter") }
                }
            }
        }
        filtered.forEach { item ->
            val r = item.recipe
            Card(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.title.ifBlank { "(untitled)" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Film: ${r.film ?: "None"}" + (r.variant?.let { " · $it" } ?: "") + " · Strength ${r.strength}%", style = MaterialTheme.typography.bodySmall)
                            Text("LUT: ${lutLabel(r)} · Export alias: ${r.exportName.ifBlank { "(blank)" }}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (r.favorite) Text("★", style = MaterialTheme.typography.titleLarge, color = Color(0xFFB8860B))
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (r.favorite) Badge("Favorite")
                        item.slots.forEach { Badge("R$it") }
                        if (item.pendingExport) Badge("Pending export")
                        if (item.isDraft) Badge("Incomplete draft")
                        if (r.film == null && r.lut == null && item.slots.isEmpty() && !r.favorite && !item.isDraft && !item.pendingExport) {
                            Text("Neutral recipe", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { vm.openRecipe(r.id) }) { Text("Open") }
                        TextButton(onClick = {
                            scope.launch {
                                vm.toggleFavorite(r.id, !r.favorite)
                            }
                        }) { Text(if (r.favorite) "Unfavorite" else "Favorite") }
                        TextButton(onClick = {
                            scope.launch {
                                val copy = vm.duplicateRecipe(r.id)
                                if (copy != null) vm.openRecipe(copy.id)
                            }
                        }) { Text("Duplicate") }
                        TextButton(onClick = {
                            scope.launch { deletePlan = vm.deletePlan(r.id) }
                        }) { Text("Delete") }
                    }
                }
            }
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
private fun Badge(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Text(text, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}

private fun lutLabel(r: Recipe): String = when (val lut = r.lut) {
    null -> "No Live LUT"
    is LutRef.Builtin -> "Built-in: ${lut.name}"
    is LutRef.Card -> "Card: ${lut.stem}.CUB (${r.base.wire}, ${r.lutOpacity}%)"
}

@Composable
private fun EditorScreen(
    vm: AppViewModel,
    recipe: Recipe?,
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
    onBack: () -> Unit,
) {
    if (recipe == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No recipe open") }
        return
    }
    val scope = rememberCoroutineScope()
    var showFilmDialog by remember { mutableStateOf(false) }
    var showVariantDialog by remember { mutableStateOf(false) }
    var showLutDialog by remember { mutableStateOf(false) }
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

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = onBack) { Text("‹ Back") }
            Button(onClick = { scope.launch { vm.saveEditor() } }) { Text("Save") }
            OutlinedButton(onClick = vm::cancelEditor) { Text("Cancel") }
            OutlinedButton(onClick = {
                scope.launch {
                    val res = vm.prepareShareNvr()
                    res.onSuccess { uri ->
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "application/octet-stream"
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        vm.contextForIntents().startActivity(android.content.Intent.createChooser(intent, "Share .NVR"))
                    }.onFailure { vm.editorMessage.value = "Cannot share: ${it.message}" }
                }
            }) { Text("Share") }
        }
        if (message != null) {
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.editorMessage.value = null }) { Text("OK") }
                }
            }
        }

        OutlinedTextField(
            value = recipe.title,
            onValueChange = vm::updateTitle,
            label = { Text("Recipe title (phone; may be long/localized)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = recipe.exportName,
            onValueChange = vm::updateExportName,
            label = { Text("ASCII export alias (name=, 1-24 chars)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Proposed card name: ${recipe.exportName.ifBlank { "(blank)" }}", style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = vm::suggestExportAlias) { Text("Use suggested alias") }
        }
        if (assignedSlots.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    enabled = hasCardFolder && !cardBusy,
                    onClick = {
                        scope.launch {
                            cardBusy = true
                            if (vm.saveEditor()) {
                                cardPlan = vm.preflightExport(assignedSlots)
                            }
                            cardBusy = false
                        }
                    },
                ) {
                    Text(
                        if (hasCardFolder) "Save & write card (${assignedSlots.joinToString(", ") { "R$it" }})"
                        else "Select NOVAREC in Slots to write"
                    )
                }
                if (cardBusy) CircularProgressIndicator(Modifier.width(20.dp).height(20.dp))
            }
        }

        if (resolution != null && !resolution.ok) {
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Incomplete draft — camera export is blocked", fontWeight = FontWeight.Bold)
                    resolution.errors.forEach { Text("• $it") }
                    resolution.unresolved.forEach { Text("• ${it.message}") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (missingCardStem != null) {
                            Button(onClick = { missingCubePicker.launch(arrayOf("*/*")) }) { Text("Import missing $missingCardStem.CUB") }
                        }
                        OutlinedButton(onClick = { packPicker.launch(arrayOf("*/*")) }) { Text("Load matching NOVALUTS.BIN") }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Photo preview", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("Approximate preview", style = MaterialTheme.typography.labelSmall)
                }
                Text(photoLabel, style = MaterialTheme.typography.labelSmall)
                Box(Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 360.dp).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    val shown = if (showOriginal) vm.sourceBitmap.collectAsState().value else previewBitmap
                    if (shown != null) {
                        Image(
                            bitmap = shown.asImageBitmap(),
                            contentDescription = if (showOriginal) "Original source" else "Approximate recipe preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp)
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown()
                                        showOriginal = true
                                        waitForUpOrCancellation()
                                        showOriginal = false
                                    }
                                }
                        )
                    } else {
                        Text(if (isRendering) "Rendering preview…" else "No preview yet")
                    }
                    if (isRendering) {
                        CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(4.dp).width(22.dp).height(22.dp))
                    }
                    if (showOriginal) {
                        Surface(Modifier.align(Alignment.BottomEnd).padding(4.dp)) { Text("Original (hold)") }
                    }
                }
                Text("Press and hold the preview to compare the original without resetting edits. The source photo is never modified or uploaded.", style = MaterialTheme.typography.labelSmall)
                if (photoMessage != null) Text(photoMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Choose photo") }
                    OutlinedButton(onClick = { photoFallback.launch(arrayOf("image/*")) }) { Text("Other picker") }
                    OutlinedButton(onClick = vm::useTestChart) { Text("Chart") }
                }
                if (isLoadingPhoto) { Text("Loading photo…", style = MaterialTheme.typography.labelSmall) }
                previewWarnings.forEach { w ->
                    Text("⚠ $w", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // FILM
        SectionCard("Film", onReset = vm::resetFilmSection) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Film: " + (recipe.film ?: "None"))
                    if (filmInfo != null) {
                        Text("${filmInfo.brand} ${filmInfo.stock} · ${filmInfo.group} · ${filmInfo.kind}", style = MaterialTheme.typography.labelSmall)
                        if (filmInfo.vlogCompanion != null) Text("V-Log companion required: ${filmInfo.vlogCompanion}", style = MaterialTheme.typography.labelSmall)
                    }
                }
                OutlinedButton(onClick = { showFilmDialog = true }) { Text("Change") }
            }
            if (filmInfo != null && filmInfo.variants.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Variant: " + (recipe.variant ?: "Canonical (-)"), modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { showVariantDialog = true }) { Text("Change variant") }
                }
            }
            IntSliderRow("Film strength", recipe.strength, 0..100, { vm.updateEditorRecipe(recipe.copy(strength = it)) }, { vm.updateEditorRecipe(recipe.copy(strength = 100)) }, suffix = "%")
        }

        // LUT
        SectionCard("LUT", onReset = vm::resetLutSection) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(lutLabel(recipe), modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { showLutDialog = true }) { Text("Change") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { cubePicker.launch(arrayOf("*/*")) }) { Text("Import .cube / .CUB") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Base:")
                FilledTonalButton(onClick = { vm.setLutBase(LutBase.CAMERA) }) { Text(if (recipe.base == LutBase.CAMERA) "✓ Camera" else "Camera") }
                OutlinedButton(onClick = { vm.setLutBase(LutBase.VLOG) }) { Text(if (recipe.base == LutBase.VLOG) "✓ V-Log" else "V-Log") }
            }
            Text("Only a card LUT may use V-Log, and it replaces the film. Built-in LUTs use camera base.", style = MaterialTheme.typography.labelSmall)
            IntSliderRow(
                "LUT opacity", recipe.lutOpacity, 0..100,
                { if (recipe.lut != null) vm.updateEditorRecipe(recipe.copy(lutOpacity = it)) },
                { if (recipe.lut != null) vm.updateEditorRecipe(recipe.copy(lutOpacity = 100)) },
                enabled = recipe.lut != null, suffix = "%"
            )
            if (recipe.lut == null) Text("With no LUT: base camera and opacity 100.", style = MaterialTheme.typography.labelSmall)
            Text("Order: film at its strength first, then LUT at this opacity. Opacity 0 keeps the base only; 100 uses the full table.", style = MaterialTheme.typography.labelSmall)
        }

        // WB
        SectionCard("White balance", onReset = vm::resetWbSection) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Film WB (camera characteristic shift)", modifier = Modifier.weight(1f))
                Switch(checked = recipe.filmWb, onCheckedChange = { vm.updateEditorRecipe(recipe.copy(filmWb = it)) })
            }
            IntSliderRow("Amber / Blue", recipe.wbAmber, -12..12, { vm.updateEditorRecipe(recipe.copy(wbAmber = it)) }, { vm.updateEditorRecipe(recipe.copy(wbAmber = 0)) }, signed = true)
            IntSliderRow("Green / Magenta", recipe.wbGreen, -12..12, { vm.updateEditorRecipe(recipe.copy(wbGreen = it)) }, { vm.updateEditorRecipe(recipe.copy(wbGreen = 0)) }, signed = true)
            Text("Positive = amber / green.", style = MaterialTheme.typography.labelSmall)
        }

        // TONE
        SectionCard("Tone", onReset = vm::resetToneSection) {
            IntSliderRow("Contrast", recipe.contrast, -50..50, { vm.updateEditorRecipe(recipe.copy(contrast = it)) }, { vm.updateEditorRecipe(recipe.copy(contrast = 0)) }, signed = true)
            IntSliderRow("Shadows", recipe.shadows, -50..50, { vm.updateEditorRecipe(recipe.copy(shadows = it)) }, { vm.updateEditorRecipe(recipe.copy(shadows = 0)) }, signed = true)
            IntSliderRow("Highlights", recipe.highlights, -50..50, { vm.updateEditorRecipe(recipe.copy(highlights = it)) }, { vm.updateEditorRecipe(recipe.copy(highlights = 0)) }, signed = true)
            IntSliderRow("Midtones", recipe.midtones, -50..50, { vm.updateEditorRecipe(recipe.copy(midtones = it)) }, { vm.updateEditorRecipe(recipe.copy(midtones = 0)) }, signed = true)
            IntSliderRow("Black", recipe.black, 0..30, { vm.updateEditorRecipe(recipe.copy(black = it)) }, { vm.updateEditorRecipe(recipe.copy(black = 0)) })
            IntSliderRow("White", recipe.white, 0..30, { vm.updateEditorRecipe(recipe.copy(white = it)) }, { vm.updateEditorRecipe(recipe.copy(white = 0)) })
        }

        // COLOR MIXER
        SectionCard("Color (8 bands)", onReset = vm::resetColorSection) {
            val bandNames = listOf("Red", "Orange/Skin", "Yellow", "Green", "Cyan", "Blue", "Violet", "Magenta")
            for (i in 0..7) {
                Text(bandNames[i], fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                IntSliderRow("Saturation", recipe.sat[i], -100..100, { v ->
                    val list = recipe.sat.toMutableList(); list[i] = v; vm.updateEditorRecipe(recipe.copy(sat = list))
                }, {
                    val list = recipe.sat.toMutableList(); list[i] = 0; vm.updateEditorRecipe(recipe.copy(sat = list))
                }, signed = true)
                IntSliderRow("Hue", recipe.hue[i], -24..24, { v ->
                    val list = recipe.hue.toMutableList(); list[i] = v; vm.updateEditorRecipe(recipe.copy(hue = list))
                }, {
                    val list = recipe.hue.toMutableList(); list[i] = 0; vm.updateEditorRecipe(recipe.copy(hue = list))
                }, signed = true)
            }
        }

        // GRAIN
        SectionCard("Grain (JPEG stills only)", onReset = vm::resetGrainSection) {
            IntSliderRow("Level", recipe.grainLevel, 0..4, { vm.updateEditorRecipe(recipe.copy(grainLevel = it)) }, { vm.updateEditorRecipe(recipe.copy(grainLevel = 0)) }, valueText = { grainLevelLabel(it) })
            IntSliderRow("Type", recipe.grainType, 0..1, { vm.updateEditorRecipe(recipe.copy(grainType = it)) }, { vm.updateEditorRecipe(recipe.copy(grainType = 0)) }, valueText = { if (it == 0) "Lumix" else "Rough" })
            Text("0 film default, 1 off, 2 low, 3 standard, 4 high. Grain is a labelled still approximation for JPEGs, not RAW or live video.", style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(24.dp))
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
        AlertDialog(
            onDismissRequest = { if (!cardBusy) cardPlan = null },
            title = { Text("Write to card") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    p.slots.forEach { sp ->
                        Text("R${sp.slot}: ${sp.recipe.exportName} → ${sp.targetName}" + if (sp.occupied) " (replace existing)" else " (new)")
                    }
                    p.luts.forEach { lp ->
                        Text("LUT ${lp.targetName}: " + if (lp.action == com.nova.mobile.card.LutAction.REUSE) "reuse identical" else "write")
                    }
                    p.notes.forEach { Text("Note: $it", style = MaterialTheme.typography.labelSmall) }
                    if (p.errors.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        p.errors.forEach { Text("• $it", color = MaterialTheme.colorScheme.error) }
                    }
                    if (p.requiresReplaceConfirmation) {
                        Spacer(Modifier.height(6.dp))
                        Text("Replacing occupied slot(s); previous contents are backed up/renamed and restored on failure.", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(enabled = p.errors.isEmpty() && !cardBusy, onClick = {
                    scope.launch {
                        cardBusy = true
                        cardReport = vm.executeExport(p)
                        cardPlan = null
                        cardBusy = false
                    }
                }) { Text(if (p.requiresReplaceConfirmation) "Replace and write" else "Write") }
            },
            dismissButton = { TextButton(onClick = { cardPlan = null }, enabled = !cardBusy) { Text("Cancel") } },
        )
    }
    cardReport?.let { rep ->
        AlertDialog(
            onDismissRequest = { cardReport = null },
            title = { Text(if (rep.ok) "Card write complete" else "Card write finished with failures") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (rep.error != null) Text(rep.error, color = MaterialTheme.colorScheme.error)
                    rep.lutResults.forEach { r -> Text("LUT ${r.name}: ${if (r.ok) "OK" else "FAIL"} — ${r.message}") }
                    rep.slotResults.forEach { r -> Text("R${r.slot}: ${if (r.ok) "OK" else "FAIL"} — ${r.message}") }
                }
            },
            confirmButton = { TextButton(onClick = { cardReport = null }) { Text("Close") } },
        )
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
    lutAssets: List<LutAssetEntity>,
    isSyncingCard: Boolean,
) {
    val scope = rememberCoroutineScope()
    var selectedSlots by remember { mutableStateOf(emptySet<Int>()) }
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

    LaunchedEffect(slots.map { it.slot to it.pending }) {
        selectedSlots = selectedSlots + slots.filter { it.pending && it.recipe != null }.map { it.slot }
    }

    val scanBySlot = cardScan.associateBy { it.slot }
    val recipeTitles = recipes.associateBy { it.id }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text("Card folders (SAF)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Pick NOVAREC and LUTS folders individually on the same SD card. Android may deny selecting the card root. Raw paths and all-files access are not used. Selecting a folder auto-loads R1–R8 recipes and any .cube/.CUB LUTs (long names accepted; camera-visible 8.3 names are allocated on import) into the library and binds them to their slots; later launches reload the persisted folder.", style = MaterialTheme.typography.labelSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("NOVAREC: " + if (cardFolders.containsKey(CardFolder.NOVAREC)) "selected" else "not selected", modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { novarecPicker.launch(null) }) { Text("Select NOVAREC") }
            if (cardFolders.containsKey(CardFolder.NOVAREC)) TextButton(onClick = { vm.clearCardFolder(CardFolder.NOVAREC) }) { Text("Clear") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("LUTS: " + if (cardFolders.containsKey(CardFolder.LUTS)) "selected" else "not selected", modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { lutsPicker.launch(null) }) { Text("Select LUTS") }
            if (cardFolders.containsKey(CardFolder.LUTS)) TextButton(onClick = { vm.clearCardFolder(CardFolder.LUTS) }) { Text("Clear") }
        }
        if (isSyncingCard) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CircularProgressIndicator(Modifier.width(18.dp).height(18.dp))
                Text("Loading recipes and LUTs from card…", style = MaterialTheme.typography.labelSmall)
            }
        }
        if (cardMessage != null) Text(cardMessage!!, style = MaterialTheme.typography.labelSmall)
        TextButton(enabled = !isSyncingCard, onClick = { scope.launch { vm.syncFromCard() } }) { Text("Reload card recipes & LUTs") }
        HorizontalDivider(Modifier.padding(vertical = 6.dp))

        Text("Slots R1–R8 (independent of P profiles)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        slots.forEach { slot ->
            val r = slot.recipe
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = slot.slot in selectedSlots,
                            onCheckedChange = { checked ->
                                selectedSlots = if (checked) selectedSlots + slot.slot else selectedSlots - slot.slot
                            },
                            enabled = r != null,
                        )
                        Column(Modifier.weight(1f)) {
                            Text("R${slot.slot}", fontWeight = FontWeight.Bold)
                            Text(r?.title?.ifBlank { "(untitled)" } ?: "Empty local slot")
                            if (r != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (slot.pending) Badge("Pending export") else Badge("Synced")
                                    if (slot.unresolved) Badge("Unresolved")
                                }
                                Text("Export alias: ${r.exportName.ifBlank { "(blank)" }}", style = MaterialTheme.typography.labelSmall)
                            }
                            val card = scanBySlot[slot.slot]
                            if (card != null) Text("On card: ${card.fileName}" + (card.recipeName?.let { " — $it" } ?: ""), style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = { assignSlot = slot.slot }) { Text(if (r == null) "Assign" else "Replace") }
                    }
                    if (r != null) {
                        TextButton(onClick = {
                            scope.launch { vm.clearLocalSlot(slot.slot) }
                        }) { Text("Clear local assignment (card file untouched)") }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = selectedSlots.isNotEmpty() && !busy, onClick = {
                busy = true
                scope.launch {
                    val p = vm.preflightExport(selectedSlots.sorted().toList())
                    plan = p
                    busy = false
                }
            }) { Text("Review export of selected changes") }
            if (busy) CircularProgressIndicator(Modifier.width(22.dp).height(22.dp))
        }
        Text("Export writes only NOVAREC/Rk.NVR for selected slots and required LUTS/*.CUB. Empty local assignments never delete card files. NOVA.CFG and NOVAPn.CFG are never written.", style = MaterialTheme.typography.labelSmall)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Text("Separate card-clear action", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Explicitly removes only selected NOVAREC/Rk.NVR files from the card. Never deletes LUTs or other files.", style = MaterialTheme.typography.labelSmall)
        OutlinedButton(onClick = { clearSlots = emptySet(); clearDialog = true }) { Text("Clear card slot(s)…") }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        Text("Safe eject and camera picker", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("1. In Android Settings, unmount/eject the SD card before removing it.\n2. Put the card in the camera, press the assigned Fn quick-pick button (or open NOVA's recipe quick-pick from the menu), preview R1–R8 and commit one.\n3. The phone only writes NOVAREC/Rk.NVR and LUTS/*.CUB; it never writes NOVA.CFG or NOVAPn.CFG.")
        if (lutAssets.isNotEmpty()) {
            Text("Imported local LUTs (${lutAssets.size}) are never deleted by recipe or card-clear actions.", style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(24.dp))
    }

    assignSlot?.let { slotNo ->
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += "Empty (clear local assignment)" to { scope.launch { vm.assignSlot(slotNo, null) } }
        recipes.forEach { r -> options += "${r.title.ifBlank { "(untitled)" }} — ${r.film ?: "No film"}" to { scope.launch { vm.assignSlot(slotNo, r.id) } } }
        SelectionDialog("Assign R$slotNo", options, { assignSlot = null })
    }

    plan?.let { p ->
        AlertDialog(
            onDismissRequest = { plan = null },
            title = { Text("Review card export") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Destination: NOVAREC/Rk.NVR (selected changes only)", fontWeight = FontWeight.Bold)
                    p.slots.forEach { sp ->
                        val status = when {
                            sp.alreadyMatches -> "already up to date"
                            sp.occupied -> "REPLACE occupied ${sp.targetName}" + (sp.existingRecipeName?.let { " (currently '$it')" } ?: "")
                            else -> "new ${sp.targetName}"
                        }
                        Text("R${sp.slot}: ${sp.recipe.exportName} → ${sp.targetName} · $status")
                    }
                    if (p.luts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Required LUT copies:", fontWeight = FontWeight.Bold)
                        p.luts.forEach { lp ->
                            val act = if (lp.action == com.nova.mobile.card.LutAction.REUSE) "reuse identical existing ${lp.targetName}" else "write ${lp.targetName} (${lp.bytes.size} B)"
                            Text("• ${lp.asset.cardStem}.CUB: $act" + (lp.renamedFrom?.let { " — collision with $it" } ?: ""))
                        }
                    }
                    p.notes.forEach { Text("Note: $it", style = MaterialTheme.typography.labelSmall) }
                    if (p.errors.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Export blocked:", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                        p.errors.forEach { Text("• $it", color = MaterialTheme.colorScheme.error) }
                    }
                    if (p.requiresReplaceConfirmation) {
                        Spacer(Modifier.height(6.dp))
                        Text("Occupied slots require replacement confirmation:", fontWeight = FontWeight.Bold)
                        p.occupiedSlots.forEach { sp ->
                            Text("• ${sp.targetName}" + (sp.existingRecipeName?.let { " (existing recipe '$it')" } ?: " (existing file unknown/invalid)"))
                        }
                        Text("Previous contents are preserved via safe rename or verified app-private backup and restored on failure.")
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = p.errors.isEmpty() && !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val r = vm.executeExport(p)
                            plan = null
                            report = r
                            busy = false
                        }
                    }
                ) { Text(if (p.requiresReplaceConfirmation) "Replace and export" else "Export") }
            },
            dismissButton = { TextButton(onClick = { plan = null }) { Text("Cancel") } },
        )
    }

    report?.let { rep ->
        AlertDialog(
            onDismissRequest = { report = null },
            title = { Text(if (rep.ok) "Export complete" else "Export finished with failures") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (rep.error != null) Text(rep.error, color = MaterialTheme.colorScheme.error)
                    rep.lutResults.forEach { res ->
                        Text("LUT ${res.name}: ${if (res.ok) "OK" else "FAIL"} — ${res.message}")
                    }
                    rep.slotResults.forEach { res ->
                        Text("R${res.slot}: ${if (res.ok) "OK" else "FAIL"} — ${res.message}")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { report = null }) { Text("Close") } },
        )
    }

    if (clearDialog) {
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text("Clear card slot(s)") },
            text = {
                Column {
                    Text("Select NOVAREC/Rk.NVR files to delete from the card. This never deletes local recipes, imported LUTs, LUTS/*.CUB, NOVA.CFG, DCIM or other files.")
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
                    scope.launch { clearResults = vm.clearCardSlots(clearSlots.sorted().toList()) }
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

