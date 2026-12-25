package com.nova.mobile

import android.content.Context
import com.nova.mobile.catalog.Catalog
import com.nova.mobile.data.AndroidLutBlobStore
import com.nova.mobile.data.NovaDatabase
import com.nova.mobile.data.NovaRepository
import com.nova.mobile.lut.CubeData
import com.nova.mobile.lut.CubeParser
import com.nova.mobile.lut.NovaPack
import com.nova.mobile.lut.NovaPackException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class PackState(
    val pack: NovaPack,
    val sha256: String,
    val matchesPinnedCatalog: Boolean,
    val missingPinnedNames: List<String>,
    val extraNames: List<String>,
    val note: String?,
)

class AppContainer(context: Context) {
    private val app = context.applicationContext
    val catalog: Catalog = Catalog.fromJson(
        app.assets.open("catalog.json").bufferedReader().use { it.readText() }
    )
    private val database = NovaDatabase.get(app)
    val blobs = AndroidLutBlobStore(File(app.filesDir, "luts"))
    val repository = NovaRepository(database.dao(), blobs, catalog)
    val packFile = File(app.filesDir, "novaluts.bin")

    private val _packState = MutableStateFlow<PackState?>(null)
    val packState: StateFlow<PackState?> = _packState

    private val cubeCache = ConcurrentHashMap<String, CubeData>()

    init {
        if (packFile.isFile) {
            runCatching { parseAndSetPack(packFile.readBytes(), persist = false) }
        }
    }

    private fun parseAndSetPack(bytes: ByteArray, persist: Boolean): PackState {
        val pack = NovaPack.parse(bytes)
        val sha = NovaRepository.sha256Hex(bytes)
        val expected = catalog.builtinLuts.take(catalog.packLutCount)
        val expectedSet = expected.toSet()
        val actualSet = pack.names.toSet()
        val missing = expected.filter { it !in actualSet }
        val extra = pack.names.filter { it !in expectedSet }
        val shaMatches = sha == catalog.packSha256
        val matches = shaMatches || (missing.isEmpty() && extra.isEmpty())
        val note = when {
            matches -> null
            else -> "Selected NOVALUTS.BIN does not match the pinned build ${catalog.revision.take(8)}: " +
                "${missing.size} pinned entries missing, ${extra.size} extra entries. Missing entries stay flagged as unavailable."
        }
        val state = PackState(pack, sha, matches, missing, extra, note)
        _packState.value = state
        if (persist) packFile.writeBytes(bytes)
        return state
    }

    fun selectPack(bytes: ByteArray): Result<PackState> = runCatching {
        parseAndSetPack(bytes, persist = true)
    }

    fun clearPack() {
        _packState.value = null
        packFile.delete()
    }

    suspend fun removeLut(id: String) {
        repository.removeLut(id)
        cubeCache.remove(id)
    }

    fun cubeFor(entity: com.nova.mobile.data.LutAssetEntity): CubeData? {
        cubeCache[entity.id]?.let { return it }
        return runCatching {
            val data = CubeParser.parse(blobs.read(entity.storedPath))
            cubeCache[entity.id] = data
            data
        }.getOrNull()
    }

    fun cubeMap(entities: List<com.nova.mobile.data.LutAssetEntity>): Map<String, CubeData> =
        entities.mapNotNull { e -> cubeFor(e)?.let { e.cardStem.uppercase() to it } }.toMap()
}
