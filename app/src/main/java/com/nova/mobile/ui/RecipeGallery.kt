package com.nova.mobile.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.mobile.AppViewModel
import com.nova.mobile.GalleryRender
import com.nova.mobile.LibraryItem
import com.nova.mobile.recipe.Recipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private sealed interface GalleryImageState {
    data object Loading : GalleryImageState
    data class Ready(val render: GalleryRender) : GalleryImageState
    data class Failed(val message: String) : GalleryImageState
}

/** A render belongs to exactly one source, recipe and set of local assets. */
@Composable
private fun galleryImage(
    vm: AppViewModel,
    source: Bitmap,
    recipe: Recipe,
    maxDimension: Int,
    pack: Any?,
    luts: Any,
    permits: Semaphore,
): GalleryImageState {
    var result by remember(source, recipe, maxDimension, pack, luts) {
        mutableStateOf<GalleryImageState>(GalleryImageState.Loading)
    }
    LaunchedEffect(source, recipe, maxDimension, pack, luts) {
        result = try {
            permits.withPermit {
                val rendered = vm.renderGalleryImage(recipe, source, maxDimension)
                currentCoroutineContext().ensureActive()
                GalleryImageState.Ready(rendered)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            GalleryImageState.Failed(e.message ?: "Could not render this recipe.")
        }
    }
    return result
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecipeGallery(
    vm: AppViewModel,
    items: List<LibraryItem>,
    onClose: () -> Unit,
    onRecipeDetails: (Recipe) -> Unit,
) {
    val source by vm.sourceBitmap.collectAsState()
    val photoLabel by vm.photoLabel.collectAsState()
    val photoMessage by vm.photoMessage.collectAsState()
    val loadingPhoto by vm.isLoadingPhoto.collectAsState()
    val pack by vm.packState.collectAsState()
    val luts by vm.lutAssets.collectAsState()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var choosePhoto by remember { mutableStateOf(false) }
    val selectedIndex = remember(items, selectedId) {
        selectedId?.let { id -> items.indexOfFirst { it.recipe.id == id } } ?: -1
    }
    val selected = items.getOrNull(selectedIndex)?.recipe
    val thumbnails = rememberLazyListState()
    LaunchedEffect(selectedId, selectedIndex) {
        // Saving updates the sort order; keep the selected recipe in view.
        if (selectedId != null && selectedIndex < 0) selectedId = null
        val index = selectedIndex + 1 // Original is first.
        if (thumbnails.layoutInfo.visibleItemsInfo.none { it.index == index }) thumbnails.scrollToItem(index)
    }
    var originalPinned by remember(selectedId, source) { mutableStateOf(false) }
    val interactions = remember(selectedId, source) { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val permits = remember { Semaphore(2) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.loadPhoto(uri)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.loadPhoto(uri)
    }

    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).height(maxHeight.coerceAtLeast(560.dp))) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close gallery")
                    }
                    Text("Recipe gallery", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold)
                    Box {
                        TextButton(onClick = { choosePhoto = true }) { Text("Change photo") }
                        DropdownMenu(expanded = choosePhoto, onDismissRequest = { choosePhoto = false }) {
                            DropdownMenuItem(text = { Text("Photo library") }, onClick = {
                                choosePhoto = false
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            })
                            DropdownMenuItem(text = { Text("Browse files") }, onClick = {
                                choosePhoto = false
                                filePicker.launch(arrayOf("image/*"))
                            })
                            DropdownMenuItem(text = { Text("Test chart") }, onClick = {
                                choosePhoto = false
                                vm.useTestChart()
                            })
                        }
                    }
                }
                Text(photoLabel, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)

                val imageState = if (!loadingPhoto && source != null && selected != null) {
                    galleryImage(vm, source!!, selected, 768, pack, luts, permits)
                } else null
                val canCompare = imageState is GalleryImageState.Ready
                val showOriginal = selected == null || (canCompare && (originalPinned || pressed))
                val shown = when {
                    loadingPhoto -> null
                    showOriginal -> source
                    imageState is GalleryImageState.Ready -> imageState.render.bitmap
                    else -> null
                }
                Box(
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(16.dp)).background(Color(0xFF172925)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (shown != null) {
                        val compare = if (canCompare) Modifier.combinedClickable(
                            interactionSource = interactions,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = if (originalPinned) "Show recipe preview" else "Show original photo",
                            onClick = { originalPinned = !originalPinned },
                            onLongClickLabel = "Compare while holding",
                            onLongClick = { originalPinned = false },
                        ) else Modifier
                        Image(shown.asImageBitmap(),
                            contentDescription = if (showOriginal) "Original photo" else "Approximate preview of ${selected?.title}",
                            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().then(compare))
                        if (showOriginal && selected != null) {
                            Surface(Modifier.align(Alignment.TopStart).padding(10.dp),
                                color = Color.Black.copy(alpha = 0.7f), shape = MaterialTheme.shapes.small) {
                                Text("Original", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = MaterialTheme.typography.labelMedium, color = Color.White)
                            }
                        }
                    } else if (loadingPhoto || imageState is GalleryImageState.Loading) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(32.dp))
                    } else {
                        Text(if (source == null) "Choose a photo or use the test chart" else "Preview unavailable",
                            color = Color.White, modifier = Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(selected?.title?.ifBlank { "Untitled recipe" } ?: "Original",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            items.isEmpty() -> "No recipes match. Go back to change filters."
                            selected == null -> "Unedited photo"
                            showOriginal -> "Original photo\nTap to return to preview"
                            canCompare -> "Approximate preview\nTap or hold for original"
                            else -> "Approximate preview"
                        },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected != null) {
                        Button(onClick = { onRecipeDetails(selected) }) { Text("Edit recipe") }
                    }
                }
                val warnings = when (imageState) {
                    is GalleryImageState.Ready -> imageState.render.warnings
                    is GalleryImageState.Failed -> listOf(imageState.message)
                    else -> emptyList()
                }
                if (photoMessage != null || warnings.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().heightIn(max = 92.dp).verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 6.dp)) {
                        photoMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        warnings.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                LazyRow(state = thumbnails, modifier = Modifier.height(150.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "original") {
                        GalleryThumbnail("Original", !loadingPhoto && selected == null, if (loadingPhoto) null else source,
                            loadingPhoto, onClick = { selectedId = null })
                    }
                    items(items, key = { "recipe:${it.recipe.id}" }) { item ->
                        val state = if (!loadingPhoto && source != null) {
                            galleryImage(vm, source!!, item.recipe, 160, pack, luts, permits)
                        } else null
                        GalleryThumbnail(item.recipe.title.ifBlank { "Untitled recipe" }, selected?.id == item.recipe.id,
                            (state as? GalleryImageState.Ready)?.render?.bitmap,
                            loadingPhoto || state is GalleryImageState.Loading,
                            onClick = { originalPinned = false; selectedId = item.recipe.id })
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryThumbnail(label: String, selected: Boolean, bitmap: Bitmap?, loading: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(98.dp).semantics { this.selected = selected }.clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF263D37))
            .border(if (selected) 3.dp else 0.dp,
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(if (selected) 3.dp else 0.dp).clip(RoundedCornerShape(7.dp)))
            } else if (loading) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
