package com.nova.mobile

import com.nova.mobile.card.CardFile
import com.nova.mobile.card.CardFolder
import com.nova.mobile.card.CardFs
import com.nova.mobile.card.CardFsException
import com.nova.mobile.data.GroupChoice
import com.nova.mobile.data.LutAssetEntity
import com.nova.mobile.data.LutBlobStore
import com.nova.mobile.data.NovaDao
import com.nova.mobile.data.RecipeEntity
import com.nova.mobile.data.SlotEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeNovaDao : NovaDao {
    private val recipeList = mutableListOf<RecipeEntity>()
    private val lutList = mutableListOf<LutAssetEntity>()
    private val slotMap = LinkedHashMap<Int, SlotEntity>()
    private val recipesFlow = MutableStateFlow<List<RecipeEntity>>(emptyList())
    private val lutsFlow = MutableStateFlow<List<LutAssetEntity>>(emptyList())
    private val slotsFlow = MutableStateFlow<List<SlotEntity>>(emptyList())

    private fun refresh() {
        recipesFlow.value = recipeList.sortedByDescending { it.updatedAt }
        lutsFlow.value = lutList.toList()
        slotsFlow.value = slotMap.values.toList()
    }

    override fun observeRecipes(): Flow<List<RecipeEntity>> = recipesFlow
    override suspend fun recipe(id: String): RecipeEntity? = recipeList.firstOrNull { it.id == id }
    override suspend fun recipesNow(): List<RecipeEntity> = recipeList.toList()
    override suspend fun upsertRecipe(entity: RecipeEntity) {
        recipeList.removeAll { it.id == entity.id }; recipeList.add(entity); refresh()
    }
    override suspend fun deleteRecipeById(id: String) {
        recipeList.removeAll { it.id == id }
        resetGrouping(id)
        refresh()
    }
    private val choices = MutableStateFlow<List<GroupChoice>>(emptyList())
    override fun observeGroupChoices(): Flow<List<GroupChoice>> = choices
    override suspend fun saveGroupChoices(choices: List<GroupChoice>) {
        this.choices.value = (this.choices.value + choices).associateBy { it.recipeId }.values.toList()
    }
    override suspend fun resetGrouping(id: String) {
        choices.value = choices.value.filterNot { it.recipeId == id }
    }
    override fun observeLuts(): Flow<List<LutAssetEntity>> = lutsFlow
    override suspend fun lutsNow(): List<LutAssetEntity> = lutList.sortedBy { it.displayName.lowercase() }
    override suspend fun lutBySha(sha: String): LutAssetEntity? = lutList.firstOrNull { it.sha256 == sha }
    override suspend fun lut(id: String): LutAssetEntity? = lutList.firstOrNull { it.id == id }
    override suspend fun lutByStem(stem: String): LutAssetEntity? = lutList.firstOrNull { it.cardStem.equals(stem, ignoreCase = true) }
    override suspend fun lutsByFileName(name: String): List<LutAssetEntity> = lutList.filter { it.fileName.equals(name, ignoreCase = true) }
    override suspend fun upsertLut(entity: LutAssetEntity) {
        lutList.removeAll { it.id == entity.id }; lutList.add(entity); refresh()
    }
    override suspend fun deleteUnusedLut(id: String): Int {
        val asset = lut(id) ?: return 0
        if (recipeList.any { it.lutKind == "card" && it.lutValue.equals(asset.cardStem, ignoreCase = true) }) return 0
        lutList.remove(asset)
        refresh()
        return 1
    }
    override fun observeSlots(): Flow<List<SlotEntity>> = slotsFlow
    override suspend fun slotsNow(): List<SlotEntity> = slotMap.values.toList()
    override suspend fun slot(slot: Int): SlotEntity? = slotMap[slot]
    override suspend fun upsertSlot(entity: SlotEntity) { slotMap[entity.slot] = entity; refresh() }
    override suspend fun clearSlotsForRecipe(recipeId: String) {
        slotMap.replaceAll { _, v -> if (v.recipeId == recipeId) v.copy(recipeId = null, exportedFingerprint = null, exportedAt = null) else v }
        refresh()
    }
    override suspend fun markSlotExported(slot: Int, fingerprint: String, at: Long) {
        val cur = slotMap[slot] ?: return
        slotMap[slot] = cur.copy(exportedFingerprint = fingerprint, exportedAt = at); refresh()
    }
}

class FakeBlobStore : LutBlobStore {
    val files = mutableMapOf<String, ByteArray>()
    private var counter = 0
    override fun write(id: String, bytes: ByteArray): String {
        val path = "$id-${counter++}.cube"
        files[path] = bytes.copyOf()
        return path
    }
    override fun read(path: String): ByteArray = files[path] ?: error("missing blob $path")
    override fun exists(path: String): Boolean = files.containsKey(path)
    override fun delete(path: String) { files.remove(path) }
}

class FakeCardFs(
    folders: Set<CardFolder> = setOf(CardFolder.NOVAREC, CardFolder.LUTS),
) : CardFs {
    private val folderSet = folders.toMutableSet()
    val files = mutableMapOf<CardFolder, LinkedHashMap<String, ByteArray>>().apply {
        CardFolder.entries.forEach { put(it, LinkedHashMap()) }
    }
    var renameEnabled = true
    val providerRenameOnCreate = mutableMapOf<String, String>()
    val failWriteNames = mutableSetOf<String>()
    val failReadNames = mutableSetOf<String>()
    val failDeleteNames = mutableSetOf<String>()
    var throwOnList: CardFolder? = null
    var corruptReadNames: MutableSet<String> = mutableSetOf()
    var createCount = 0
    var writeCount = 0

    fun put(folder: CardFolder, name: String, bytes: ByteArray) {
        files.getValue(folder)[name] = bytes.copyOf()
    }

    fun get(folder: CardFolder, name: String): ByteArray = files.getValue(folder)[name] ?: error("missing ${folder.name}/$name")
    fun has(folder: CardFolder, name: String): Boolean = files.getValue(folder).containsKey(name)
    fun names(folder: CardFolder): List<String> = files.getValue(folder).keys.toList()

    private fun find(folder: CardFolder, name: String): Pair<String, ByteArray>? =
        files.getValue(folder).entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.let { it.key to it.value }

    override fun hasFolder(folder: CardFolder): Boolean = folder in folderSet
    override suspend fun list(folder: CardFolder): List<CardFile> {
        if (throwOnList == folder) throw CardFsException("Permission lost while listing ${folder.name}")
        if (folder !in folderSet) throw CardFsException("Select the ${folder.name} folder first")
        return files.getValue(folder).entries.map { (name, bytes) -> CardFile(name, "${folder.name}/$name", bytes.size.toLong()) }
    }

    override suspend fun create(folder: CardFolder, displayName: String, mime: String): CardFile {
        if (folder !in folderSet) throw CardFsException("Select the ${folder.name} folder first")
        createCount++
        val actual = providerRenameOnCreate[displayName] ?: displayName
        files.getValue(folder)[actual] = ByteArray(0)
        return CardFile(actual, "${folder.name}/$actual", 0)
    }

    private fun tokenName(file: CardFile): String = file.token.substringAfter("/")

    override suspend fun read(folder: CardFolder, file: CardFile): ByteArray {
        val name = tokenName(file)
        if (name in failReadNames) throw CardFsException("Read failed for $name")
        val hit = find(folder, name) ?: throw CardFsException("Missing file $name")
        return if (name in corruptReadNames) hit.second + 1.toByte() else hit.second.copyOf()
    }

    override suspend fun write(folder: CardFolder, file: CardFile, bytes: ByteArray) {
        val name = tokenName(file)
        if (name in failWriteNames) {
            failWriteNames.remove(name)
            throw CardFsException("Write failed for $name")
        }
        writeCount++
        val key = find(folder, name)?.first ?: name
        files.getValue(folder)[key] = bytes.copyOf()
    }

    override suspend fun delete(folder: CardFolder, file: CardFile): Boolean {
        val name = tokenName(file)
        if (name in failDeleteNames) throw CardFsException("Delete failed for $name")
        return files.getValue(folder).remove(name) != null
    }

    override suspend fun rename(folder: CardFolder, file: CardFile, newName: String): CardFile? {
        if (!renameEnabled) return null
        val oldName = tokenName(file)
        val entry = files.getValue(folder).remove(oldName) ?: return null
        val lowerNew = newName.lowercase()
        if (files.getValue(folder).keys.any { it.lowercase() == lowerNew }) {
            files.getValue(folder)[oldName] = entry
            return null
        }
        files.getValue(folder)[newName] = entry
        return CardFile(newName, "${folder.name}/$newName", entry.size.toLong())
    }
}
