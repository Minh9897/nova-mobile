package com.nova.mobile

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.content.FileProvider
import com.nova.mobile.card.CardFolder
import com.nova.mobile.card.CardOpResult
import com.nova.mobile.card.CardSlotScan
import com.nova.mobile.card.ExportPreflight
import com.nova.mobile.card.ExportReport
import com.nova.mobile.card.ExportService
import com.nova.mobile.card.FileBackupStore
import com.nova.mobile.card.SafCardFs
import com.nova.mobile.data.DeletePlan
import com.nova.mobile.data.LutAssetEntity
import com.nova.mobile.data.LutImportResult
import com.nova.mobile.data.NovaRepository
import com.nova.mobile.data.RecipeGroups
import com.nova.mobile.lut.CubeParser
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeCodec
import com.nova.mobile.recipe.RecipeMetadata
import com.nova.mobile.recipe.RecipeResolver
import com.nova.mobile.recipe.RecipeResolution
import com.nova.mobile.recipe.RecipeRules
import com.nova.mobile.recipe.UnresolvedRef
import com.nova.mobile.recipe.sanitizeExportName
import com.nova.mobile.render.ImageLoader
import com.nova.mobile.render.LatestRequestRunner
import com.nova.mobile.render.PreviewRenderer
import com.nova.mobile.share.NvrImport
import com.nova.mobile.share.NvrImportOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.math.max

enum class Screen { LIBRARY, EDITOR, LUTS, SLOTS, ABOUT }

data class ResolvedRecipe(
    val recipe: Recipe,
    val resolution: RecipeResolution,
    val fingerprint: String?,
)

data class SlotUi(
    val slot: Int,
    val recipe: Recipe?,
    val pending: Boolean,
    val unresolved: Boolean,
    val exportedAt: Long?,
)

data class LibraryItem(
    val recipe: Recipe,
    val resolution: RecipeResolution,
    val slots: List<Int>,
    val pendingSlots: List<Int>,
) {
    val isDraft: Boolean get() = recipe.draft || !resolution.ok
    val pendingExport: Boolean get() = pendingSlots.isNotEmpty()
}

data class Snapshot(
    val recipes: List<ResolvedRecipe>,
    val slots: List<SlotUi>,
    val library: List<LibraryItem>,
)

data class GalleryRender(val bitmap: Bitmap, val warnings: List<String>)

private data class RenderPayload(val bitmap: Bitmap, val warnings: List<String>)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val container = (application as NovaApplication).container
    val catalog = container.catalog
    private val repository: NovaRepository = container.repository
    private val prefs = application.getSharedPreferences("nova_mobile_prefs", Context.MODE_PRIVATE)

    val screen = MutableStateFlow(Screen.LIBRARY)
    val groupedView = MutableStateFlow(prefs.getBoolean("grouped_view", false))

    fun setGroupedView(grouped: Boolean) {
        groupedView.value = grouped
        prefs.edit().putBoolean("grouped_view", grouped).apply()
    }
    val showOnboarding = MutableStateFlow(!prefs.getBoolean("onboarding_seen", false))
    val editorMessage = MutableStateFlow<String?>(null)
    val importErrorDialog = MutableStateFlow<String?>(null)
    val lutMessage = MutableStateFlow<String?>(null)
    val importingLut = MutableStateFlow(false)
    val editorRecipe = MutableStateFlow<Recipe?>(null)
    val libraryPreviewRecipe = MutableStateFlow<Recipe?>(null)
    val editorDirty = MutableStateFlow(false)
    val editorIsNew = MutableStateFlow(false)
    private var editorBaseline: Recipe? = null

    val sourceBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewWarnings = MutableStateFlow<List<String>>(emptyList())
    val previewApproximate = MutableStateFlow(true)
    val photoLabel = MutableStateFlow("Generated test chart")
    val photoMessage = MutableStateFlow<String?>(null)
    val isLoadingPhoto = MutableStateFlow(false)
    val isRendering = MutableStateFlow(false)
    private var sourcePixels: IntArray? = null
    private var sourceW = 0
    private var sourceH = 0
    private var sourceRequest = 0L

    val cardFolders = MutableStateFlow(loadCardFolders())
    val cardScan = MutableStateFlow<List<CardSlotScan>>(emptyList())
    val cardMessage = MutableStateFlow<String?>(null)
    val isSyncingCard = MutableStateFlow(false)

    private val recipesFlow = repository.observeRecipes()
    private val lutsFlow = repository.observeLutAssets()
    private val slotsFlow = repository.observeSlots()

    val snapshot: StateFlow<Snapshot> = combine(
        recipesFlow, lutsFlow, slotsFlow, container.packState
    ) { recipes, luts, slots, pack ->
        val assets = luts.map { it.toInfo() }
        val packNames = pack?.pack?.names?.toSet() ?: emptySet()
        val resolver = RecipeResolver(catalog, assets, packNames)
        val resolved = recipes.map { r ->
            val res = resolver.resolve(r)
            val fp = if (res.ok) runCatching { NovaRepository.sha256Hex(RecipeCodec.encodeBytes(r, resolver)) }.getOrNull() else null
            ResolvedRecipe(r, res, fp)
        }
        val bySlot = slots.associateBy { it.slot }
        val slotUi = (1..8).map { s ->
            val st = bySlot[s]
            val rr = st?.recipeId?.let { rid -> resolved.firstOrNull { it.recipe.id == rid } }
            val pending = rr != null && (rr.fingerprint == null || st.exportedFingerprint != rr.fingerprint)
            SlotUi(s, rr?.recipe, pending, rr != null && !rr.resolution.ok, st?.exportedAt)
        }
        val library = resolved.map { rr ->
            val assigned = slots.filter { it.recipeId == rr.recipe.id }.map { it.slot }.sorted()
            val pendingSlots = assigned.filter { s -> slotUi.first { it.slot == s }.pending }
            LibraryItem(rr.recipe, rr.resolution, assigned, pendingSlots)
        }
        Snapshot(resolved, slotUi, library)
    }.stateIn(
        viewModelScope, SharingStarted.Eagerly,
        Snapshot(emptyList(), (1..8).map { SlotUi(it, null, false, false, null) }, emptyList())
    )

    internal val groups = combine(recipesFlow, repository.observeGroupChoices()) { recipes, choices ->
        RecipeGroups.build(recipes, choices)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), RecipeGroups())

    fun groupRecipes(primaryId: String, members: Set<String>) {
        viewModelScope.launch { repository.groupRecipes(primaryId, members) }
    }

    fun keepSeparate(ids: Collection<String>) {
        viewModelScope.launch { repository.keepSeparate(ids) }
    }

    fun resetGrouping(id: String) {
        viewModelScope.launch { repository.resetGrouping(id) }
    }

    suspend fun mergeRecipes(keep: Recipe, remove: Recipe) = repository.mergeRecipes(keep, remove)

    val editorResolution: StateFlow<RecipeResolution?> = combine(
        editorRecipe, lutsFlow, container.packState
    ) { recipe, luts, pack ->
        recipe?.let {
            RecipeResolver(catalog, luts.map { l -> l.toInfo() }, pack?.pack?.names?.toSet() ?: emptySet()).resolve(it)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val packState: StateFlow<PackState?> = container.packState
    val lutAssets: StateFlow<List<LutAssetEntity>> = lutsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val renderRunner = LatestRequestRunner<RenderPayload>(
        viewModelScope, Dispatchers.Default, Dispatchers.Main.immediate
    )

    init {
        // Generate the license-cleared test chart so the app works without a card or photo.
        useTestChart()
        viewModelScope.launch {
            container.packState.collect { scheduleRender() }
        }
        viewModelScope.launch {
            lutsFlow.collect { scheduleRender() }
        }
        viewModelScope.launch {
            recipesFlow.collect { recipes ->
                val selected = libraryPreviewRecipe.value ?: return@collect
                val updated = recipes.firstOrNull { it.id == selected.id } ?: return@collect
                if (updated != selected) {
                    libraryPreviewRecipe.value = updated
                    scheduleRender()
                }
            }
        }
        // Direct card mode: folders persist via SAF; reload card recipes/LUTs on launch.
        if (cardFolders.value.isNotEmpty()) {
            viewModelScope.launch { syncFromCard() }
        }
    }

    private fun setSource(bmp: Bitmap, label: String) {
        sourceBitmap.value = bmp
        sourceW = bmp.width
        sourceH = bmp.height
        val px = IntArray(sourceW * sourceH)
        bmp.getPixels(px, 0, sourceW, 0, 0, sourceW, sourceH)
        sourcePixels = px
        photoLabel.value = label
        scheduleRender()
    }

    fun dismissOnboarding() {
        showOnboarding.value = false
        prefs.edit().putBoolean("onboarding_seen", true).apply()
    }

    fun openNewRecipe() {
        closeLibraryPreview()
        val recipe = Recipe.neutral().copy(exportName = "")
        editorBaseline = null
        editorIsNew.value = true
        editorDirty.value = false
        editorMessage.value = null
        editorRecipe.value = recipe
        screen.value = Screen.EDITOR
        scheduleRender()
    }

    fun openRecipe(id: String) {
        viewModelScope.launch {
            val r = repository.recipe(id) ?: return@launch
            openLoadedRecipe(r)
        }
    }

    private fun openLoadedRecipe(r: Recipe) {
        closeLibraryPreview()
        editorBaseline = r
        editorIsNew.value = false
        editorDirty.value = false
        editorMessage.value = null
        editorRecipe.value = r
        screen.value = Screen.EDITOR
        scheduleRender()
    }

    fun openLibrary() {
        if (editorRecipe.value != null && editorDirty.value) {
            // Back with edits is handled by the editor dialog; this direct call discards nothing.
            editorMessage.value = "Use Back in the editor to Save, Discard or Keep editing."
            return
        }
        renderRunner.cancel()
        isRendering.value = false
        editorRecipe.value = null
        screen.value = Screen.LIBRARY
    }

    fun openLuts() {
        screen.value = Screen.LUTS
    }

    fun openSlots() {
        screen.value = Screen.SLOTS
    }

    fun openAbout() {
        screen.value = Screen.ABOUT
    }

    fun cancelEditor() {
        // Don't flash the last recipe while the next preview is rendering.
        renderRunner.cancel()
        previewBitmap.value = null
        previewWarnings.value = emptyList()
        isRendering.value = false
        editorRecipe.value = null
        editorDirty.value = false
        editorBaseline = null
        screen.value = Screen.LIBRARY
    }

    fun discardEditor() = cancelEditor()

    fun updateEditorRecipe(next: Recipe, message: String? = null, dirty: Boolean = true) {
        editorRecipe.value = next
        if (message != null) editorMessage.value = message
        val base = editorBaseline
        editorDirty.value = if (editorIsNew.value) true else base == null || !contentSame(base, next)
        scheduleRender()
    }

    private fun contentSame(a: Recipe, b: Recipe): Boolean {
        val ka = a.copy(createdAt = 0, updatedAt = 0, draft = false)
        val kb = b.copy(createdAt = 0, updatedAt = 0, draft = false)
        return ka == kb
    }

    fun updateTitle(title: String) {
        val cur = editorRecipe.value ?: return
        val oldSuggested = cur.sanitizeExportName("")
        val newName = if (cur.exportName.isBlank() || cur.exportName == oldSuggested) Recipe(title = title).sanitizeExportName("") else cur.exportName
        updateEditorRecipe(cur.copy(title = title, exportName = newName))
    }

    fun updateExportName(name: String) {
        val cur = editorRecipe.value ?: return
        updateEditorRecipe(cur.copy(exportName = name.take(40)))
    }

    fun suggestExportAlias() {
        val cur = editorRecipe.value ?: return
        updateEditorRecipe(cur.copy(exportName = cur.sanitizeExportName()))
    }

    fun toggleEditorFavorite() {
        val cur = editorRecipe.value ?: return
        updateEditorRecipe(cur.copy(favorite = !cur.favorite))
    }

    fun selectFilm(name: String?) {
        val cur = editorRecipe.value ?: return
        val (next, msg) = RecipeRules.selectFilm(cur, name, catalog)
        updateEditorRecipe(next, msg)
    }

    fun selectVariant(variant: String?) {
        val cur = editorRecipe.value ?: return
        val (next, msg) = RecipeRules.setVariant(cur, variant, catalog)
        updateEditorRecipe(next, msg)
    }

    fun selectLut(lut: LutRef?) {
        val cur = editorRecipe.value ?: return
        val (next, msg) = RecipeRules.selectLut(cur, lut, catalog)
        updateEditorRecipe(next, msg)
    }

    fun setLutBase(base: LutBase) {
        val cur = editorRecipe.value ?: return
        val (next, msg) = RecipeRules.setBase(cur, base)
        updateEditorRecipe(next, msg)
    }

    fun resetFilmSection() {
        val cur = editorRecipe.value ?: return
        val (next, message) = RecipeRules.selectFilm(cur, null, catalog)
        updateEditorRecipe(next.copy(strength = 100, lutOpacity = if (next.lut == null) 100 else next.lutOpacity), message)
    }

    fun resetLutSection() {
        val cur = editorRecipe.value ?: return
        selectLut(null)
    }

    fun resetWbSection() {
        val cur = editorRecipe.value ?: return
        updateEditorRecipe(cur.copy(filmWb = true, wbAmber = 0, wbGreen = 0))
    }

    fun resetToneSection() {
        val cur = editorRecipe.value ?: return
        updateEditorRecipe(cur.copy(contrast = 0, shadows = 0, highlights = 0, midtones = 0, black = 0, white = 0))
    }

    fun resetColorSection() {
        val cur = editorRecipe.value ?: return
        updateEditorRecipe(cur.copy(sat = List(8) { 0 }, hue = List(8) { 0 }))
    }

    fun resetGrainSection() {
        val cur = editorRecipe.value ?: return
        updateEditorRecipe(cur.copy(grainLevel = 0, grainType = 0))
    }

    suspend fun saveEditor(): Boolean {
        val cur = editorRecipe.value ?: return false
        if (cur.title.isBlank()) {
            editorMessage.value = "Title is required"
            return false
        }
        var exportName = cur.exportName.trim()
        if (exportName.isEmpty()) exportName = cur.sanitizeExportName()
        if (!exportName.matches(Regex("[A-Za-z0-9 _-]{1,24}"))) {
            editorMessage.value = "Export alias must be 1..24 ASCII letters, digits, spaces, hyphens or underscores"
            return false
        }
        val resolver = RecipeResolver(
            catalog,
            repository.lutEntitiesNow().map { it.toInfo() },
            container.packState.value?.pack?.names?.toSet() ?: emptySet(),
        )
        val candidate = cur.copy(exportName = exportName, title = cur.title.trim())
        val res = resolver.resolve(candidate)
        val saved = candidate.copy(draft = !res.ok, updatedAt = System.currentTimeMillis())
        repository.saveRecipe(saved)
        editorBaseline = saved
        editorRecipe.value = saved
        editorDirty.value = false
        editorIsNew.value = false
        editorMessage.value = if (res.ok) "Saved" else "Saved as an incomplete draft; export is blocked until references resolve."
        return true
    }

    suspend fun duplicateRecipe(id: String): Recipe? {
        val copy = repository.duplicateRecipe(id) ?: return null
        return copy
    }

    suspend fun deletePlan(id: String): DeletePlan = repository.deletePlan(id)
    suspend fun confirmDelete(plan: DeletePlan) = repository.deleteRecipeConfirmed(plan)
    suspend fun toggleFavorite(id: String, favorite: Boolean) = repository.setFavorite(id, favorite)

    suspend fun assignSlot(slot: Int, recipeId: String?) = repository.assignSlot(slot, recipeId)
    suspend fun clearLocalSlot(slot: Int) = repository.assignSlot(slot, null)

    // ---------------- Photo preview ----------------
    fun openLibraryPreview(recipe: Recipe) {
        renderRunner.cancel()
        libraryPreviewRecipe.value = recipe
        previewBitmap.value = null
        previewWarnings.value = emptyList()
        isRendering.value = false
        scheduleRender()
    }

    fun closeLibraryPreview() {
        if (libraryPreviewRecipe.value == null) return
        libraryPreviewRecipe.value = null
        renderRunner.cancel()
        previewBitmap.value = null
        previewWarnings.value = emptyList()
        isRendering.value = false
        if (screen.value == Screen.EDITOR) scheduleRender()
    }

    fun loadPhoto(uri: Uri) {
        val request = ++sourceRequest
        isLoadingPhoto.value = true
        photoMessage.value = null
        viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { ImageLoader.loadSampled(app, uri) } }
            if (request != sourceRequest) return@launch
            result.fold(
                onSuccess = { bmp ->
                    setSource(bmp, "Selected photo (read-only, sampled for screen)")
                    photoMessage.value = null
                },
                onFailure = { e ->
                    photoMessage.value = "Could not open photo (picker canceled or access revoked): ${e.message ?: "decode failed"}. Keeping the previous preview source."
                }
            )
            isLoadingPhoto.value = false
        }
    }

    fun useTestChart() {
        val request = ++sourceRequest
        isLoadingPhoto.value = false
        viewModelScope.launch {
            val chart = withContext(Dispatchers.Default) { ImageLoader.createTestChart() }
            if (request != sourceRequest) return@launch
            setSource(chart, "Generated test chart (license-cleared)")
            photoMessage.value = null
        }
    }

    suspend fun renderGalleryImage(recipe: Recipe, source: Bitmap, maxDimension: Int): GalleryRender =
        withContext(Dispatchers.Default) {
            require(maxDimension > 0) { "maxDimension must be positive" }
            val largest = max(source.width, source.height)
            val scaled = if (largest > maxDimension) {
                val width = (source.width.toLong() * maxDimension / largest).toInt().coerceAtLeast(1)
                val height = (source.height.toLong() * maxDimension / largest).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(source, width, height, true)
            } else {
                source
            }
            try {
                currentCoroutineContext().ensureActive()
                val width = scaled.width
                val height = scaled.height
                val pixels = IntArray(width * height)
                scaled.getPixels(pixels, 0, width, 0, 0, width, height)
                val pack = container.packState.value?.pack
                val lut = recipe.lut as? LutRef.Card
                val cubes = if (lut != null) {
                    val assets = repository.lutEntitiesNow()
                    container.cubeMap(assets.filter { it.cardStem.equals(lut.stem, ignoreCase = true) })
                } else {
                    emptyMap()
                }
                currentCoroutineContext().ensureActive()
                val result = PreviewRenderer(catalog).render(pixels, width, height, recipe, pack, cubes)
                currentCoroutineContext().ensureActive()
                GalleryRender(Bitmap.createBitmap(result.pixels, width, height, Bitmap.Config.ARGB_8888), result.warnings)
            } finally {
                if (scaled !== source) scaled.recycle()
            }
        }

    private fun scheduleRender() {
        val recipe = libraryPreviewRecipe.value ?: editorRecipe.value ?: return
        val pixels = sourcePixels ?: return
        val w = sourceW
        val h = sourceH
        if (w <= 0 || h <= 0) return
        isRendering.value = true
        renderRunner.submit(
            compute = {
                val luts = repository.lutEntitiesNow()
                val cubes = luts.mapNotNull { e -> container.cubeFor(e)?.let { e.cardStem.uppercase() to it } }.toMap()
                val pack = container.packState.value?.pack
                val result = PreviewRenderer(container.catalog).render(pixels, w, h, recipe, pack, cubes)
                RenderPayload(Bitmap.createBitmap(result.pixels, w, h, Bitmap.Config.ARGB_8888), result.warnings)
            },
            onResult = { payload ->
                previewBitmap.value = payload.bitmap
                previewWarnings.value = payload.warnings
                previewApproximate.value = true
                isRendering.value = false
            },
            onError = { e ->
                previewWarnings.value = listOf("Preview failed: ${e.message ?: "unknown error"}")
                isRendering.value = false
            },
        )
    }

    // ---------------- LUT / pack import ----------------
    suspend fun importLutFromUri(uri: Uri, requestedStem: String? = null): Result<LutImportResult> {
        return withContext(Dispatchers.IO) {
            try {
                val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "LUT.cube"
                val bytes = readBytesLimited(uri, CubeParser.MAX_FILE_BYTES + 1)
                if (bytes.size > CubeParser.MAX_FILE_BYTES) {
                    return@withContext Result.failure(Exception("LUT file is larger than 16 MB"))
                }
                val result = repository.importCube(name, bytes, requestedStem)
                result.onSuccess { res ->
                    withContext(Dispatchers.Main) {
                        if (res.note != null) editorMessage.value = res.note
                        if (requestedStem != null) {
                            val cur = editorRecipe.value
                            if (cur != null) {
                                val (next, msg) = RecipeRules.selectLut(cur, LutRef.Card(res.allocatedStem), catalog)
                                updateEditorRecipe(next, msg ?: "Imported ${res.allocatedStem}.CUB")
                            }
                        }
                        scheduleRender()
                    }
                }
                result
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun selectPackFromUri(uri: Uri): Result<String> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = readBytesLimited(uri, 32 * 1024 * 1024)
                val state = container.selectPack(bytes).getOrThrow()
                val msg = when {
                    state.note != null -> state.note!!
                    else -> "Matched pinned NOVALUTS.BIN build (${state.pack.count} LUTs, ${state.pack.count} records)."
                }
                withContext(Dispatchers.Main) { scheduleRender() }
                msg
            }
        }
    }

    fun clearPack() {
        container.clearPack()
        scheduleRender()
    }

    suspend fun importRecipeMetadata(uri: Uri) {
        val recipeId = editorRecipe.value?.id ?: return
        try {
            val metadata = withContext(Dispatchers.IO) {
                val bytes = readBytesLimited(uri, RecipeMetadata.MAX_BYTES)
                require(bytes.size <= RecipeMetadata.MAX_BYTES) { "File is larger than 1 MB" }
                val text = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                RecipeMetadata.parse(text)
            }
            val current = editorRecipe.value
            if (screen.value == Screen.EDITOR && current?.id == recipeId) {
                updateEditorRecipe(metadata.applyTo(current), "Metadata imported. Save to keep changes.")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (screen.value == Screen.EDITOR && editorRecipe.value?.id == recipeId) {
                editorMessage.value = "Metadata import failed: ${e.message ?: "Invalid JSON"}"
            }
        }
    }

    suspend fun importNvrFromUri(uri: Uri) {
        val bytes = withContext(Dispatchers.IO) {
            try {
                readBytesLimited(uri, NvrImport.MAX_IMPORT_BYTES)
            } catch (e: Exception) {
                importErrorDialog.value = "Could not read .NVR: ${e.message}"
                return@withContext null
            }
        } ?: return
        val resolver = currentResolver()
        when (val outcome = NvrImport.importBytes(bytes, repository, resolver)) {
            is NvrImportOutcome.Invalid -> importErrorDialog.value = outcome.message
            is NvrImportOutcome.Imported -> {
                openLoadedRecipe(outcome.recipe)
                if (outcome.unresolved.isNotEmpty() || outcome.errors.isNotEmpty()) {
                    editorMessage.value = "Imported as an incomplete draft. Resolve missing references before camera export."
                } else {
                    editorMessage.value = "Imported as a new recipe."
                }
            }
        }
    }

    fun clearImportError() {
        importErrorDialog.value = null
    }

    fun clearLutMessage() {
        lutMessage.value = null
    }

    fun importLutFromLibrary(uri: Uri) {
        if (importingLut.value) return
        viewModelScope.launch {
            importingLut.value = true
            try {
                lutMessage.value = importLutFromUri(uri).fold(
                    onSuccess = { result ->
                        val asset = result.asset
                        val status = if (result.deduplicated) "Already imported" else "Added"
                        "$status: ${asset.displayName} (${asset.cardStem}.CUB)." +
                            (result.note?.let { " $it" } ?: "") +
                            "\n\nIn a recipe, open LUT → Choose LUT to use it."
                    },
                    onFailure = { "LUT import failed: ${it.message}" },
                )
            } finally {
                importingLut.value = false
            }
        }
    }

    fun removeLut(id: String) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { container.removeLut(id) }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                lutMessage.value = "Could not remove LUT: ${e.message}"
            }
        }
    }

    suspend fun prepareShareLut(id: String): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val asset = repository.lut(id) ?: error("This LUT is no longer in the library.")
            val file = container.blobs.file(asset.storedPath)
            check(file.isFile) { "The LUT file is missing." }
            val name = when (asset.fileName.substringAfterLast('.', "").lowercase()) {
                "cube", "cub" -> asset.fileName
                else -> "${asset.cardStem}.CUB"
            }
            FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file, name)
        }
    }

    private suspend fun currentResolver(): RecipeResolver = RecipeResolver(
        catalog,
        repository.lutEntitiesNow().map { it.toInfo() },
        container.packState.value?.pack?.names?.toSet() ?: emptySet(),
    )

    // ---------------- Card / slots ----------------
    private fun loadCardFolders(): Map<CardFolder, String> {
        val out = HashMap<CardFolder, String>()
        prefs.getString("card_novarec_uri", null)?.let { out[CardFolder.NOVAREC] = it }
        prefs.getString("card_luts_uri", null)?.let { out[CardFolder.LUTS] = it }
        return out
    }

    fun setCardFolder(folder: CardFolder, uri: Uri) {
        try {
            app.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        val key = if (folder == CardFolder.NOVAREC) "card_novarec_uri" else "card_luts_uri"
        prefs.edit().putString(key, uri.toString()).apply()
        cardFolders.value = loadCardFolders()
        cardScan.value = emptyList()
        cardMessage.value = "Selected ${folder.name} folder. Persisted read/write access."
        viewModelScope.launch { syncFromCard() }
    }

    fun clearCardFolder(folder: CardFolder) {
        val key = if (folder == CardFolder.NOVAREC) "card_novarec_uri" else "card_luts_uri"
        prefs.edit().remove(key).apply()
        cardFolders.value = loadCardFolders()
        if (folder == CardFolder.NOVAREC) cardScan.value = emptyList()
        cardMessage.value = "Disconnected ${folder.name}. No card files were deleted."
    }

    private fun exportService(): ExportService {
        val uris = cardFolders.value.mapValues { (_, s) -> Uri.parse(s) }
        val fs = SafCardFs(app, uris)
        return ExportService(
            repository = repository,
            cardFs = fs,
            catalog = catalog,
            backups = FileBackupStore(File(app.filesDir, "card_backups")),
            packBuiltinNames = container.packState.value?.pack?.names?.toSet() ?: emptySet(),
        )
    }

    suspend fun refreshCardScan(): Result<List<CardSlotScan>> {
        return try {
            val scan = exportService().scanCardSlots()
            cardScan.value = scan
            cardMessage.value = if (scan.isEmpty()) "No recipes found in NOVAREC." else "On card: ${scan.joinToString { "R${it.slot}" }}"
            Result.success(scan)
        } catch (e: Exception) {
            cardScan.value = emptyList()
            cardMessage.value = "Card scan failed: ${e.message ?: "provider error"}"
            Result.failure(e)
        }
    }

    /**
     * Direct card mode: loads NOVAREC/R1..R8.NVR into the local library (bound to
     * their slots) and imports LUTS/ .CUB files so card recipes resolve and preview.
     * Does not touch NOVA.CFG or camera profiles.
     */
    suspend fun syncFromCard(): String {
        if (cardFolders.value.isEmpty()) {
            cardMessage.value = "Select NOVAREC and LUTS folders in Slots first."
            return cardMessage.value!!
        }
        isSyncingCard.value = true
        return try {
            val res = exportService().importCardContents()
            cardScan.value = res.scannedRecipes.map { (slot, recipe) -> CardSlotScan(slot, "R$slot.NVR", recipe.exportName) }
            val summary = buildList {
                if (res.scannedRecipes.isNotEmpty()) add("On card: ${res.scannedRecipes.joinToString { "R${it.first}" }}")
                if (res.importedRecipes.isNotEmpty()) add("Recipes imported: ${res.importedRecipes.size}")
                if (res.importedLuts.isNotEmpty()) add("LUTs imported: ${res.importedLuts.size}")
            }.joinToString(" · ")
            val details = (res.errors + res.conflicts + res.notes).distinct()
            cardMessage.value = (listOf(summary) + details).filter { it.isNotBlank() }
                .joinToString("\n").ifEmpty { "No recipes found in NOVAREC." }
            scheduleRender()
            cardMessage.value!!
        } catch (e: Exception) {
            cardScan.value = emptyList()
            cardMessage.value = "Card load failed: ${e.message ?: "provider error"}"
            cardMessage.value!!
        } finally {
            isSyncingCard.value = false
        }
    }

    suspend fun preflightExport(selectedSlots: List<Int>): ExportPreflight = exportService().preflight(selectedSlots)

    suspend fun executeExport(plan: ExportPreflight): ExportReport {
        val report = exportService().execute(plan)
        refreshCardScan()
        return report
    }

    suspend fun clearCardSlots(slots: List<Int>): List<CardOpResult> {
        val results = exportService().clearCardSlots(slots)
        refreshCardScan()
        return results
    }

    suspend fun prepareShareNvr(): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val recipe = editorRecipe.value ?: error("No recipe open")
            val resolver = RecipeResolver(
                catalog,
                repository.lutEntitiesNow().map { it.toInfo() },
                container.packState.value?.pack?.names?.toSet() ?: emptySet(),
            )
            val bytes = RecipeCodec.encodeBytes(recipe, resolver)
            val dir = File(app.cacheDir, "shared_nvr").apply { mkdirs() }
            val safe = recipe.exportName.ifBlank { "recipe" }.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(dir, "$safe.nvr")
            file.writeBytes(bytes)
            FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        }
    }

    // ---------------- Content URI helpers ----------------
    private fun queryDisplayName(uri: Uri): String? {
        return try {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readBytesLimited(uri: Uri, limit: Int): ByteArray {
        val input: InputStream = app.contentResolver.openInputStream(uri) ?: error("Cannot open selected file")
        input.use { inp ->
            val buf = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0
            while (true) {
                val toRead = minOf(chunk.size, limit - total + 1)
                if (toRead <= 0) break
                val n = inp.read(chunk, 0, toRead)
                if (n < 0) break
                total += n
                if (total > limit) {
                    // Read one extra byte to distinguish exactly-at-limit from oversized.
                    buf.write(chunk, 0, n)
                    return buf.toByteArray()
                }
                buf.write(chunk, 0, n)
            }
            return buf.toByteArray()
        }
    }
}
