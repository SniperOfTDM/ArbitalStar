// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar.app

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.sqrt

data class RemoteHrtfPack(
    val id: String,
    val name: String,
    val shortLabel: String,
    val category: String,
    val blindWizardCandidate: Boolean,
    val tagline: String,
    val path: String,
    val calibrationTablePath: String?,
    val license: String,
    val nonCommercial: Boolean,
    val upstream: String,
    val upstreamUrl: String,
    val directions: Int,
    val taps: Int,
    val sampleRate: Int,
    val ildRightDb: Double,
    val itdRightUs: Double,
    val sizeBytes: Long,
    val sha256: String
)

data class RemoteAutoEqPack(
    val id: String,
    val name: String,
    val path: String,
    val profileCount: Int,
    val sizeBytes: Long,
    val sha256: String,
    val license: String
)

data class RemotePresetPack(
    val id: String,
    val name: String,
    val path: String,
    val presetCount: Int,
    val sizeBytes: Long,
    val sha256: String,
    val license: String
)

data class ExtensionManifest(
    val schemaVersion: Int,
    val repo: String,
    val rawBaseUrl: String,
    val disclaimer: String,
    val hrtfPacks: List<RemoteHrtfPack>,
    val autoeqPacks: List<RemoteAutoEqPack>,
    val presetPacks: List<RemotePresetPack>
)

data class InstalledHrtfPack(
    val id: String,
    val name: String,
    val filePath: String,
    val directions: Int,
    val taps: Int,
    val sampleRate: Int,
    val sizeBytes: Long,
    val license: String = "User Pack"
)

data class HutubsSubject(
    val id: String,
    val subjectId: String,
    val path: String,
    val headWidthCm: Float,
    val pinnaHeightCm: Float,
    val earFlareDeg: Float,
    val headWidthNorm: Float,
    val earSizeNorm: Float,
    val earFlareNorm: Float,
    val sizeBytes: Long,
    val sha256: String
)

data class HutubsCalibrationTable(
    val source: String,
    val headWidthMinCm: Float,
    val headWidthMaxCm: Float,
    val pinnaHeightMinCm: Float,
    val pinnaHeightMaxCm: Float,
    val earFlareMinDeg: Float,
    val earFlareMaxDeg: Float,
    val subjects: List<HutubsSubject>
)

data class SonicomArchetype(
    val id: String,
    val archetypeNumber: Int,
    val subjectId: String,
    val name: String,
    val description: String,
    val path: String,
    val sizeBytes: Long,
    val sha256: String
)

data class CommunityAutoEqProfile(
    val id: String,
    val name: String,
    val category: String,
    val gainsDb: List<Float>
)

data class CommunitySoundstagePreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val recommendedHrtf: String,
    val spreadDeg: Float,
    val roomMode: Int,
    val roomSize: Float,
    val roomDamping: Float,
    val bassAnchor: Boolean,
    val enhancedElevation: Boolean,
    val audioGlaze: Boolean,
    val eqGainsDb: List<Float>
)

/**
 * Downloads, SHA-256-verifies, caches, and manages optional HRTF datasets,
 * calibration tables (HUTUBS / SONICOM), AutoEQ profiles, and 3D presets
 * from SniperOfTDM/arbital-extensions (or any user-provided compatible registry URL).
 */
class ArbitalExtensionsManager(context: Context) {

    private val appContext = context.applicationContext
    private val rootDir = File(appContext.filesDir, "arbital_extensions").apply { mkdirs() }
    private val hrtfDir = File(rootDir, "hrtf").apply { mkdirs() }
    private val tempDir = File(rootDir, "temp_preview").apply { mkdirs() }
    private val jsonDir = File(rootDir, "json").apply { mkdirs() }
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getRegistryBaseUrl(): String {
        val raw = prefs.getString(KEY_REGISTRY_URL, DEFAULT_REGISTRY_URL).orEmpty().trim()
        val base = raw.ifBlank { DEFAULT_REGISTRY_URL }
        return if (base.endsWith("/")) base else "$base/"
    }

    fun setRegistryBaseUrl(url: String) {
        val trimmed = url.trim().ifBlank { DEFAULT_REGISTRY_URL }
        prefs.edit().putString(KEY_REGISTRY_URL, trimmed).apply()
    }

    fun hasAcceptedDisclaimer(): Boolean = prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)

    fun setDisclaimerAccepted(accepted: Boolean) {
        prefs.edit().putBoolean(KEY_DISCLAIMER_ACCEPTED, accepted).apply()
    }

    suspend fun fetchManifest(baseUrl: String = getRegistryBaseUrl()): Result<ExtensionManifest> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = normalizeBaseUrl(baseUrl) + "manifest.json"
                val text = httpGetString(url)
                File(jsonDir, "manifest_cache.json").writeText(text)
                parseManifest(text, normalizeBaseUrl(baseUrl))
            }.recoverCatching { err ->
                val cached = File(jsonDir, "manifest_cache.json")
                if (cached.exists()) {
                    parseManifest(cached.readText(), normalizeBaseUrl(baseUrl))
                } else {
                    throw err
                }
            }
        }

    suspend fun downloadHrtfFile(
        id: String,
        displayName: String,
        license: String,
        relativePath: String,
        expectedSha256: String?,
        toTempCache: Boolean = false,
        baseUrl: String = getRegistryBaseUrl(),
        onProgress: ((Float) -> Unit)? = null
    ): Result<InstalledHrtfPack> = withContext(Dispatchers.IO) {
        runCatching {
            val targetDir = if (toTempCache) tempDir else hrtfDir
            targetDir.mkdirs()
            val safeId = sanitizeId(id)
            val targetFile = File(targetDir, "$safeId.bin")

            // Reuse verified file if already present; purge if corrupted/mismatched
            if (targetFile.exists()) {
                val cachedValid = isValidHrtfBin(targetFile) &&
                    (expectedSha256.isNullOrBlank() || sha256(targetFile).equals(expectedSha256, ignoreCase = true))
                if (cachedValid) {
                    onProgress?.invoke(1f)
                    val hdr = readHrtfHeader(targetFile)
                    if (!toTempCache) saveInstalledMetadata(safeId, displayName, license)
                    return@runCatching InstalledHrtfPack(
                        id = safeId,
                        name = displayName,
                        filePath = targetFile.absolutePath,
                        directions = hdr.first,
                        taps = hdr.second,
                        sampleRate = hdr.third,
                        sizeBytes = targetFile.length(),
                        license = license
                    )
                } else {
                    runCatching { targetFile.delete() }
                }
            }

            val url = normalizeBaseUrl(baseUrl) + relativePath.trimStart('/')
            val tmpPart = File(targetDir, "$safeId.bin.tmp")
            runCatching { tmpPart.delete() }
            try {
                httpDownloadToFile(url, tmpPart, onProgress)

                if (!expectedSha256.isNullOrBlank()) {
                    val actual = sha256(tmpPart)
                    if (!actual.equals(expectedSha256, ignoreCase = true)) {
                        error("SHA-256 verification failed for $displayName")
                    }
                }
                if (!isValidHrtfBin(tmpPart)) {
                    error("Downloaded file is not a valid ArbitalStar HRTF binary")
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tmpPart.renameTo(targetFile)) {
                    tmpPart.copyTo(targetFile, overwrite = true)
                    tmpPart.delete()
                }
            } catch (e: Throwable) {
                runCatching { tmpPart.delete() }
                throw e
            }

            val hdr = readHrtfHeader(targetFile)
            if (!toTempCache) {
                saveInstalledMetadata(safeId, displayName, license)
            }
            InstalledHrtfPack(
                id = safeId,
                name = displayName,
                filePath = targetFile.absolutePath,
                directions = hdr.first,
                taps = hdr.second,
                sampleRate = hdr.third,
                sizeBytes = targetFile.length(),
                license = license
            )
        }
    }

    fun promoteTempPackToInstalled(id: String, displayName: String, license: String): InstalledHrtfPack? {
        val safeId = sanitizeId(id)
        val src = File(tempDir, "$safeId.bin")
        val dst = File(hrtfDir, "$safeId.bin")
        val file = when {
            src.exists() && isValidHrtfBin(src) -> {
                src.copyTo(dst, overwrite = true)
                dst
            }
            dst.exists() && isValidHrtfBin(dst) -> dst
            else -> return null
        }
        saveInstalledMetadata(safeId, displayName, license)
        val hdr = readHrtfHeader(file)
        return InstalledHrtfPack(
            id = safeId,
            name = displayName,
            filePath = file.absolutePath,
            directions = hdr.first,
            taps = hdr.second,
            sampleRate = hdr.third,
            sizeBytes = file.length(),
            license = license
        )
    }

    fun clearTempPreviews() {
        tempDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun listInstalledHrtfPacks(): List<InstalledHrtfPack> {
        val files = hrtfDir.listFiles { f -> f.isFile && f.name.endsWith(".bin") } ?: return emptyList()
        return files.mapNotNull { file ->
            if (!isValidHrtfBin(file)) return@mapNotNull null
            val id = file.name.removeSuffix(".bin")
            val hdr = readHrtfHeader(file)
            val name = prefs.getString("pack_name_$id", id) ?: id
            val license = prefs.getString("pack_lic_$id", "User Pack") ?: "User Pack"
            InstalledHrtfPack(
                id = id,
                name = name,
                filePath = file.absolutePath,
                directions = hdr.first,
                taps = hdr.second,
                sampleRate = hdr.third,
                sizeBytes = file.length(),
                license = license
            )
        }.sortedBy { it.name }
    }

    fun isPackInstalled(id: String): Boolean {
        val file = File(hrtfDir, "${sanitizeId(id)}.bin")
        return file.exists() && isValidHrtfBin(file)
    }

    fun installedPackPath(id: String): String? {
        val file = File(hrtfDir, "${sanitizeId(id)}.bin")
        return if (file.exists() && isValidHrtfBin(file)) file.absolutePath else null
    }

    fun uninstallHrtfPack(id: String): Boolean {
        val safeId = sanitizeId(id)
        prefs.edit().remove("pack_name_$safeId").remove("pack_lic_$safeId").apply()
        val file = File(hrtfDir, "$safeId.bin")
        return !file.exists() || file.delete()
    }

    suspend fun importLocalHrtfUri(uri: Uri, displayName: String): Result<InstalledHrtfPack> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeId = "local_${sanitizeId(displayName.ifBlank { "custom_hrtf" })}_${System.currentTimeMillis() % 10000}"
                val tmp = File(hrtfDir, "$safeId.bin.tmp")
                try {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tmp).use { output ->
                            val buf = ByteArray(16_384)
                            var copied = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                copied += n
                                if (copied > MAX_HRTF_FILE_BYTES) {
                                    error("Selected HRTF file exceeds maximum supported size (32 MB)")
                                }
                                output.write(buf, 0, n)
                            }
                            output.flush()
                        }
                    } ?: error("Could not read selected file")

                    if (!isValidHrtfBin(tmp)) {
                        error("Selected file is not a valid ArbitalStar .bin HRTF dataset")
                    }
                    val dst = File(hrtfDir, "$safeId.bin")
                    if (!tmp.renameTo(dst)) {
                        tmp.copyTo(dst, overwrite = true)
                        tmp.delete()
                    }
                    val cleanName = displayName.removeSuffix(".bin").ifBlank { "Custom HRTF" }
                    saveInstalledMetadata(safeId, cleanName, "Local File")
                    val hdr = readHrtfHeader(dst)
                    InstalledHrtfPack(
                        id = safeId,
                        name = cleanName,
                        filePath = dst.absolutePath,
                        directions = hdr.first,
                        taps = hdr.second,
                        sampleRate = hdr.third,
                        sizeBytes = dst.length(),
                        license = "Local File"
                    )
                } catch (e: Throwable) {
                    runCatching { tmp.delete() }
                    throw e
                }
            }
        }

    suspend fun fetchHutubsTable(baseUrl: String = getRegistryBaseUrl()): Result<HutubsCalibrationTable> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cacheFile = File(jsonDir, "hutubs_anthro.json")
                val text = runCatching {
                    val fetched = httpGetString(normalizeBaseUrl(baseUrl) + "calibration/hutubs_anthro.json")
                    cacheFile.writeText(fetched)
                    fetched
                }.getOrElse { err ->
                    if (cacheFile.exists()) cacheFile.readText() else throw err
                }
                val root = JSONObject(text)
                val ranges = root.getJSONObject("ranges")
                val hw = ranges.getJSONArray("headWidthCm")
                val ph = ranges.getJSONArray("pinnaHeightCm")
                val ef = ranges.getJSONArray("earFlareDeg")
                val arr = root.getJSONArray("subjects")
                val subjects = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            HutubsSubject(
                                id = o.getString("id"),
                                subjectId = o.getString("subjectId"),
                                path = o.getString("path"),
                                headWidthCm = o.getDouble("headWidthCm").toFloat(),
                                pinnaHeightCm = o.getDouble("pinnaHeightCm").toFloat(),
                                earFlareDeg = o.getDouble("earFlareDeg").toFloat(),
                                headWidthNorm = o.getDouble("headWidthNorm").toFloat(),
                                earSizeNorm = o.getDouble("earSizeNorm").toFloat(),
                                earFlareNorm = o.getDouble("earFlareNorm").toFloat(),
                                sizeBytes = o.getLong("sizeBytes"),
                                sha256 = o.optString("sha256")
                            )
                        )
                    }
                }
                HutubsCalibrationTable(
                    source = root.optString("source", "HUTUBS"),
                    headWidthMinCm = hw.getDouble(0).toFloat(),
                    headWidthMaxCm = hw.getDouble(1).toFloat(),
                    pinnaHeightMinCm = ph.getDouble(0).toFloat(),
                    pinnaHeightMaxCm = ph.getDouble(1).toFloat(),
                    earFlareMinDeg = ef.getDouble(0).toFloat(),
                    earFlareMaxDeg = ef.getDouble(1).toFloat(),
                    subjects = subjects
                )
            }
        }

    fun matchHutubsKnn(
        table: HutubsCalibrationTable,
        headWidthNorm: Float,
        earSizeNorm: Float,
        earFlareNorm: Float,
        k: Int = 3
    ): List<Pair<HutubsSubject, Int>> {
        val hw = if (headWidthNorm.isFinite()) headWidthNorm.coerceIn(0f, 1f) else 0.5f
        val es = if (earSizeNorm.isFinite()) earSizeNorm.coerceIn(0f, 1f) else 0.5f
        val ef = if (earFlareNorm.isFinite()) earFlareNorm.coerceIn(0f, 1f) else 0.5f
        return table.subjects
            .map { s ->
                val dx = (s.headWidthNorm - hw) * 1.15f
                val dy = (s.earSizeNorm - es) * 1.10f
                val dz = (s.earFlareNorm - ef) * 0.85f
                val dist = sqrt(dx * dx + dy * dy + dz * dz)
                val matchPct = ((1f - (dist / 1.45f)).coerceIn(0.42f, 0.99f) * 100f).toInt()
                Triple(s, dist, matchPct)
            }
            .sortedBy { it.second }
            .take(k.coerceAtLeast(1))
            .map { it.first to it.third }
    }

    suspend fun fetchSonicomArchetypes(baseUrl: String = getRegistryBaseUrl()): Result<List<SonicomArchetype>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cacheFile = File(jsonDir, "sonicom_archetypes.json")
                val text = runCatching {
                    val fetched = httpGetString(normalizeBaseUrl(baseUrl) + "calibration/sonicom_archetypes.json")
                    cacheFile.writeText(fetched)
                    fetched
                }.getOrElse { err ->
                    if (cacheFile.exists()) cacheFile.readText() else throw err
                }
                val arr = JSONObject(text).getJSONArray("archetypes")
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            SonicomArchetype(
                                id = o.getString("id"),
                                archetypeNumber = o.getInt("archetypeNumber"),
                                subjectId = o.getString("subjectId"),
                                name = o.getString("name"),
                                description = o.getString("description"),
                                path = o.getString("path"),
                                sizeBytes = o.getLong("sizeBytes"),
                                sha256 = o.optString("sha256")
                            )
                        )
                    }
                }
            }
        }

    suspend fun fetchCommunityAutoEq(baseUrl: String = getRegistryBaseUrl()): Result<List<CommunityAutoEqProfile>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cacheFile = File(jsonDir, "autoeq_headphones_v1.json")
                val text = runCatching {
                    val fetched = httpGetString(normalizeBaseUrl(baseUrl) + "autoeq/headphones_v1.json")
                    cacheFile.writeText(fetched)
                    fetched
                }.getOrElse { err ->
                    if (cacheFile.exists()) cacheFile.readText() else throw err
                }
                val arr = JSONObject(text).getJSONArray("profiles")
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val gainsArr = o.getJSONArray("gainsDb")
                        val gains = List(gainsArr.length()) { idx -> gainsArr.getDouble(idx).toFloat() }
                        add(
                            CommunityAutoEqProfile(
                                id = o.getString("id"),
                                name = o.getString("name"),
                                category = o.optString("category", "Headphones"),
                                gainsDb = gains
                            )
                        )
                    }
                }
            }
        }

    suspend fun fetchCommunityPresets(baseUrl: String = getRegistryBaseUrl()): Result<List<CommunitySoundstagePreset>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cacheFile = File(jsonDir, "presets_soundstages_v1.json")
                val text = runCatching {
                    val fetched = httpGetString(normalizeBaseUrl(baseUrl) + "presets/soundstages_v1.json")
                    cacheFile.writeText(fetched)
                    fetched
                }.getOrElse { err ->
                    if (cacheFile.exists()) cacheFile.readText() else throw err
                }
                val arr = JSONObject(text).getJSONArray("presets")
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val gainsArr = o.optJSONArray("eqGainsDb") ?: JSONArray()
                        val gains = List(gainsArr.length()) { idx -> gainsArr.getDouble(idx).toFloat() }
                        add(
                            CommunitySoundstagePreset(
                                id = o.getString("id"),
                                name = o.getString("name"),
                                subtitle = o.optString("subtitle"),
                                recommendedHrtf = o.optString("recommendedHrtf"),
                                spreadDeg = o.optDouble("spreadDeg", 30.0).toFloat(),
                                roomMode = o.optInt("roomMode", 1),
                                roomSize = o.optDouble("roomSize", 1.0).toFloat(),
                                roomDamping = o.optDouble("roomDamping", 0.34).toFloat(),
                                bassAnchor = o.optBoolean("bassAnchor", false),
                                enhancedElevation = o.optBoolean("enhancedElevation", false),
                                audioGlaze = o.optBoolean("audioGlaze", true),
                                eqGainsDb = gains
                            )
                        )
                    }
                }
            }
        }

    private fun saveInstalledMetadata(safeId: String, displayName: String, license: String) {
        prefs.edit()
            .putString("pack_name_$safeId", displayName)
            .putString("pack_lic_$safeId", license)
            .apply()
    }

    private fun parseManifest(text: String, fallbackBase: String): ExtensionManifest {
        val root = JSONObject(text)
        val rawBase = normalizeBaseUrl(root.optString("rawBaseUrl", fallbackBase).ifBlank { fallbackBase })

        val hrtfArr = root.optJSONArray("hrtfPacks") ?: JSONArray()
        val hrtfPacks = buildList {
            for (i in 0 until hrtfArr.length()) {
                val o = hrtfArr.getJSONObject(i)
                add(
                    RemoteHrtfPack(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        shortLabel = o.optString("shortLabel", o.getString("name")),
                        category = o.optString("category", "dummy_head"),
                        blindWizardCandidate = o.optBoolean("blindWizardCandidate", false),
                        tagline = o.optString("tagline"),
                        path = o.getString("path"),
                        calibrationTablePath = o.optString("calibrationTablePath").takeIf { it.isNotBlank() },
                        license = o.optString("license", "Open Research"),
                        nonCommercial = o.optBoolean("nonCommercial", false),
                        upstream = o.optString("upstream"),
                        upstreamUrl = o.optString("upstreamUrl"),
                        directions = o.optInt("directions", 0),
                        taps = o.optInt("taps", 128),
                        sampleRate = o.optInt("sampleRate", 48000),
                        ildRightDb = o.optDouble("ildRightDb", 0.0),
                        itdRightUs = o.optDouble("itdRightUs", 0.0),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        sha256 = o.optString("sha256")
                    )
                )
            }
        }

        val eqArr = root.optJSONArray("autoeqPacks") ?: JSONArray()
        val autoeqPacks = buildList {
            for (i in 0 until eqArr.length()) {
                val o = eqArr.getJSONObject(i)
                add(
                    RemoteAutoEqPack(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        path = o.getString("path"),
                        profileCount = o.optInt("profileCount", 0),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        sha256 = o.optString("sha256"),
                        license = o.optString("license", "MIT")
                    )
                )
            }
        }

        val presetArr = root.optJSONArray("presetPacks") ?: JSONArray()
        val presetPacks = buildList {
            for (i in 0 until presetArr.length()) {
                val o = presetArr.getJSONObject(i)
                add(
                    RemotePresetPack(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        path = o.getString("path"),
                        presetCount = o.optInt("presetCount", 0),
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        sha256 = o.optString("sha256"),
                        license = o.optString("license", "MIT")
                    )
                )
            }
        }

        return ExtensionManifest(
            schemaVersion = root.optInt("schemaVersion", 1),
            repo = root.optString("repo", "SniperOfTDM/arbital-extensions"),
            rawBaseUrl = rawBase,
            disclaimer = root.optString("disclaimer"),
            hrtfPacks = hrtfPacks,
            autoeqPacks = autoeqPacks,
            presetPacks = presetPacks
        )
    }

    private fun validateDownloadUrl(url: URL) {
        val scheme = url.protocol.lowercase()
        val host = url.host.lowercase()
        val isLocalTest = host == "localhost" || host == "127.0.0.1"
        if (scheme != "https" && !(scheme == "http" && isLocalTest)) {
            throw SecurityException("Refusing insecure non-HTTPS extension URL: ${url.protocol}")
        }
    }

    private fun openValidatedConnection(urlString: String, connectTimeoutMs: Int, readTimeoutMs: Int): HttpURLConnection {
        var current = URL(urlString)
        repeat(6) {
            validateDownloadUrl(current)
            val conn = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "ArbitalStar-Android/1.4")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) error("Redirect missing Location header")
                current = URL(current, location)
            } else {
                return conn
            }
        }
        error("Too many redirects while downloading extension")
    }

    private fun httpGetString(urlString: String): String {
        val conn = openValidatedConnection(urlString, connectTimeoutMs = 12_000, readTimeoutMs = 18_000)
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code for $urlString")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpDownloadToFile(urlString: String, dst: File, onProgress: ((Float) -> Unit)?) {
        val conn = openValidatedConnection(urlString, connectTimeoutMs = 15_000, readTimeoutMs = 30_000)
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code for $urlString")
            val total = conn.contentLengthLong
            if (total > MAX_HRTF_FILE_BYTES) {
                error("Extension file exceeds maximum allowed size (32 MB)")
            }
            var readTotal = 0L
            val buf = ByteArray(16_384)
            conn.inputStream.use { input ->
                FileOutputStream(dst).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        readTotal += n
                        if (readTotal > MAX_HRTF_FILE_BYTES) {
                            error("Extension download exceeded maximum allowed size (32 MB)")
                        }
                        output.write(buf, 0, n)
                        if (total > 0L) {
                            onProgress?.invoke((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }
            if (readTotal <= 0L || (total > 0L && readTotal != total)) {
                error("Download incomplete ($readTotal / ${total.coerceAtLeast(0L)} bytes)")
            }
            onProgress?.invoke(1f)
        } catch (e: Throwable) {
            runCatching { dst.delete() }
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun readHrtfHeader(file: File): Triple<Int, Int, Int> {
        val header = ByteArray(12)
        file.inputStream().use { input ->
            if (input.read(header) != 12) return Triple(0, 0, 0)
        }
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        return Triple(bb.int, bb.int, bb.int)
    }

    private fun isValidHrtfBin(file: File): Boolean {
        val len = file.length()
        if (!file.isFile || len < 12L || len > MAX_HRTF_FILE_BYTES) return false
        val (count, taps, sr) = readHrtfHeader(file)
        if (count !in 1..20_000 || taps !in 32..256 || sr !in 8000..384_000) return false
        val expectedBytes = 12L + count.toLong() * (8L + taps.toLong() * 4L)
        return expectedBytes in 13L..MAX_HRTF_FILE_BYTES && len == expectedBytes
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16_384)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun normalizeBaseUrl(url: String): String {
        val trimmed = url.trim().ifBlank { DEFAULT_REGISTRY_URL }
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    private fun sanitizeId(raw: String): String =
        raw.lowercase().replace(Regex("[^a-z0-9_\\-]"), "_").take(48).ifBlank { "pack" }

    companion object {
        const val DEFAULT_REGISTRY_URL =
            "https://raw.githubusercontent.com/SniperOfTDM/arbital-extensions/main/"
        private const val PREFS_NAME = "arbital_extensions_store"
        private const val KEY_REGISTRY_URL = "registry_base_url"
        private const val KEY_DISCLAIMER_ACCEPTED = "disclaimer_accepted"
        private const val MAX_HRTF_FILE_BYTES = 32L * 1024L * 1024L
    }
}
