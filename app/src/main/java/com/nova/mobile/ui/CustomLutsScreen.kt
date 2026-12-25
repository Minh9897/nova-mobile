package com.nova.mobile.ui

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nova.mobile.AppViewModel
import com.nova.mobile.LibraryItem
import com.nova.mobile.data.LutAssetEntity
import com.nova.mobile.recipe.LutRef
import kotlinx.coroutines.launch

@Composable
internal fun rememberLutPicker(vm: AppViewModel) =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLutFromLibrary(uri)
    }

@Composable
internal fun CustomLutsScreen(
    vm: AppViewModel,
    assets: List<LutAssetEntity>,
    library: List<LibraryItem>,
    syncing: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLutPicker(vm)
    val importing by vm.importingLut.collectAsState()
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    val usage = remember(library) {
        buildMap<String, MutableList<String>> {
            for (item in library) {
                val lut = item.recipe.lut as? LutRef.Card ?: continue
                getOrPut(lut.stem.uppercase()) { mutableListOf() }.add(item.recipe.title)
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(when {
                importing -> "Importing LUT…"
                syncing -> "Loading from card…"
                assets.isEmpty() -> "Add a .cube or .CUB file to use it in your recipes."
                assets.size == 1 -> "1 LUT on this phone"
                else -> "${assets.size} LUTs on this phone"
            }, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !importing && !syncing) { Text("Add LUT") }
        }
        LazyColumn {
            items(assets, key = { it.id }) { asset ->
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(asset.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        Text("${asset.cardStem}.CUB · ${asset.dim}³ · ${Formatter.formatShortFileSize(context, asset.size)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        usage[asset.cardStem.uppercase()]?.let { names ->
                            Text(if (names.size == 1) "Used by ${names.first()}" else "Used by ${names.size} recipes",
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            shareFile(context, vm.prepareShareLut(asset.id), "Share LUT") { vm.lutMessage.value = it }
                        }
                    }) { Icon(Icons.Default.Share, "Share ${asset.displayName}") }
                    IconButton(onClick = { removeId = asset.id }, enabled = !importing && !syncing) {
                        Icon(Icons.Default.Delete, "Remove ${asset.displayName}")
                    }
                }
            }
        }
    }

    val asset = removeId?.let { id -> assets.firstOrNull { it.id == id } } ?: return
    val names = usage[asset.cardStem.uppercase()].orEmpty()
    AlertDialog(
        onDismissRequest = { removeId = null },
        title = { Text(if (names.isEmpty()) "Remove LUT?" else "LUT in use") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${asset.displayName} (${asset.cardStem}.CUB)", style = MaterialTheme.typography.titleMedium)
                if (names.isEmpty()) {
                    Text("Only the copy in NOVA will be removed. Your original file and SD card won’t change.")
                } else {
                    Text("Choose a different LUT or None in these recipes and save them before removing this LUT:")
                    names.forEach { Text("• $it") }
                }
            }
        },
        confirmButton = {
            if (names.isEmpty()) {
                TextButton(onClick = { removeId = null; vm.removeLut(asset.id) }, enabled = !importing && !syncing) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            } else {
                TextButton(onClick = { removeId = null }) { Text("OK") }
            }
        },
        dismissButton = {
            if (names.isEmpty()) TextButton(onClick = { removeId = null }) { Text("Cancel") }
        },
    )
}
