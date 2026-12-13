package com.trozovka.wxlite.data

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.util.Log
import com.trozovka.wxlite.chart.Storm
import com.trozovka.wxlite.chart.StormFix
import com.trozovka.wxlite.chart.WeatherField
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * The weather kept on the phone and the one place that goes on the internet.
 *
 * Offline first: every read is from the phone's own storage (not the cache
 * folder, which Android may empty). The internet is used only by [download],
 * which the user starts.
 *
 * [tier] bounds both what is read and what is fetched: the 1-day forecast
 * never downloads the later hours.
 */
class ForecastRepository(
    private val context: Context,
    private val tier: ForecastTier = ForecastTier.FREE,
) {
    private val baseDir: File
        get() = File(context.filesDir, "weather").apply { mkdirs() }

    private val executor = Executors.newSingleThreadExecutor()

    /** Deletes all downloaded weather. */
    fun clearCache() {
        baseDir.deleteRecursively()
    }

    /** Deletes weather files saved more than [days] days ago (null = keep them). Returns how many went. */
    fun deleteOlderThan(days: Int?): Int = WeatherPrune.deleteOld(baseDir, System.currentTimeMillis(), days)

    // ---------- offline reads ----------

    /** What is on the phone, by valid time. Reads only the first bytes of each file. */
    fun index(): WeatherIndex {
        val refs = ArrayList<WeatherFileRef>()
        val header = ByteArray(WxlFile.HEADER_SIZE)
        for (dir in baseDir.listFiles { f -> f.isDirectory }.orEmpty()) {
            for (file in dir.listFiles().orEmpty()) {
                val hour = WeatherIndex.hourOfFileName(file.name) ?: continue
                if (hour > tier.maxHour) continue
                val valid = runCatching {
                    FileInputStream(file).use { if (it.read(header) == header.size) WxlFile.validTimeOf(header) else null }
                }.getOrNull() ?: continue
                refs.add(WeatherFileRef(dir.name, hour, valid))
            }
        }
        return WeatherIndex(refs)
    }

    /** The weather of one valid time, all downloaded sea areas joined. */
    fun fieldAt(index: WeatherIndex, timeSeconds: Long): WeatherField? {
        val files = index.filesAt(timeSeconds).mapNotNull { ref ->
            runCatching { WxlFile.parse(tileFile(ref.tileId, ref.hour).readBytes()) }.getOrNull()
        }
        return WeatherField.of(files)
    }

    fun note(): DownloadNote? = runCatching { DownloadNote.parse(File(baseDir, NOTE_FILE).readText()) }.getOrNull()

    private fun saveNote(note: DownloadNote) {
        runCatching { File(baseDir, NOTE_FILE).writeText(note.toText()) }
    }

    /** Tropical cyclones from the downloaded storm file. Forecast positions are read when the file has them. */
    fun cachedStormsList(): List<Storm> {
        val file = File(baseDir, "storms.json")
        if (!file.exists()) return emptyList()
        return runCatching { parseStorms(file.readText()) }.getOrDefault(emptyList())
    }

    /** Tropical cyclones from the text of a storm file. */
    private fun parseStorms(text: String): List<Storm> {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return emptyList()
        val active = json.optJSONArray("activeStorms") ?: return emptyList()
        val result = ArrayList<Storm>(active.length())
        for (i in 0 until active.length()) {
            val s = active.optJSONObject(i) ?: continue
            val track = ArrayList<StormFix>()
            val fixes = s.optJSONArray("track")
            if (fixes != null) {
                for (j in 0 until fixes.length()) {
                    val f = fixes.optJSONObject(j) ?: continue
                    val t = f.optLong("t", 0L)
                    val lat = f.optDouble("lat"); val lon = f.optDouble("lon")
                    if (t <= 0L || lat.isNaN() || lon.isNaN()) continue
                    track.add(StormFix(t, lat, lon, if (f.has("kt")) f.optInt("kt") else null))
                }
            }
            result.add(
                Storm(
                    id = s.optString("id"),
                    name = s.optString("name"),
                    classification = s.optString("classification"),
                    pressureHpa = s.optString("pressure").toIntOrNull(),
                    lat = s.optDouble("latitudeNumeric"),
                    lon = s.optDouble("longitudeNumeric"),
                    track = track,
                ),
            )
        }
        return result
    }

    private fun tileFile(tileId: String, hour: Int): File = File(File(baseDir, tileId), WeatherIndex.fileName(hour))

    // ---------- download (the only place this class touches the internet) ----------

    sealed class DownloadResult {
        /** [files] = 0 means the phone already had the newest weather. */
        data class Done(val files: Int, val notPublished: Int = 0) : DownloadResult()
        data class Stopped(val done: Int, val total: Int) : DownloadResult()
        data class Failed(val message: String, val done: Int, val total: Int) : DownloadResult()
    }

    /** A running download. [stop] ends it after the file in hand; what is already on the phone stays. */
    class Job {
        @Volatile var stopped: Boolean = false
            private set
        fun stop() { stopped = true }
    }

    /**
     * Downloads the weather for [tileIds]. Files already on the phone from the newest model run
     * are not fetched again, so a download that was cut off carries on where it stopped.
     * Weather of other sea areas is kept. [onProgress] and [onDone] are called on a background thread.
     */
    fun download(
        tileIds: List<String>,
        area: WeatherArea,
        onProgress: (done: Int, total: Int) -> Unit,
        onDone: (DownloadResult) -> Unit,
        /** More sea areas to take, worked out from the fresh tropical cyclone file (cyclones near the route). */
        extraTiles: (List<Storm>) -> List<String> = { emptyList() },
    ): Job {
        val job = Job()
        executor.execute {
            var done = 0
            var total = 0
            // What this download costs is counted by Android itself: every byte the app sent and received.
            val bytesBefore = appBytes()
            val result = try {
                downloadBlocking(tileIds, area, job, extraTiles, bytesBefore) { d, t -> done = d; total = t; onProgress(d, t) }
            } catch (e: Exception) {
                Log.w(TAG, "Download failed", e)
                DownloadResult.Failed(e.message ?: "Unknown error", done, total)
            }
            if (result !is DownloadResult.Done) {
                saveNote(DownloadNote(area, tileIds, complete = false, filesDone = done, filesTotal = total,
                    bytes = bytesSince(bytesBefore), endedSeconds = System.currentTimeMillis() / 1000L))
            }
            onDone(result)
        }
        return job
    }

    private fun downloadBlocking(
        askedTiles: List<String>, area: WeatherArea, job: Job,
        extraTiles: (List<Storm>) -> List<String>, bytesBefore: Long, progress: (Int, Int) -> Unit,
    ): DownloadResult {
        // The published address may answer with a redirect. Following it once and then using the
        // final address saves one extra request for every file after this.
        val (manifestBytes, manifestUrl) = fetch("$BASE_URL/manifest.json")
        val base = manifestUrl.substringBeforeLast('/')
        val manifest = JSONObject(String(manifestBytes))
        val run = WeatherIndex.parseRunTime(manifest.optString("run_time"))
        val tiles = manifest.optJSONObject("tiles") ?: return DownloadResult.Failed("The list of weather files could not be read.", 0, 0)
        // The cyclone file first (a few KB): a cyclone near the route brings its own sea area with it.
        val stormBytes = runCatching { fetch("$base/storms.json").first }.getOrNull()
        val extra = stormBytes?.let { bytes -> runCatching { extraTiles(parseStorms(String(bytes))) }.getOrNull() }.orEmpty()
        val tileIds = (askedTiles + extra).distinct()

        // What is needed: every file of the asked areas, less the ones already here from this run.
        val needed = LinkedHashMap<String, MutableList<Int>>()
        val header = ByteArray(WxlFile.HEADER_SIZE)
        var notPublished = 0
        for (tileId in tileIds) {
            // an area not in the published list (60 N to 90 N before it was published) is left out, no error
            val files = tiles.optJSONObject(tileId)?.optJSONObject("files") ?: run { notPublished++; null } ?: continue
            val hours = files.keys().asSequence().mapNotNull { it.toIntOrNull() }.filter { it <= tier.maxHour }.sorted().toList()
            val missing = hours.filter { hour ->
                val file = tileFile(tileId, hour)
                val valid = if (run != null && file.exists()) {
                    runCatching { FileInputStream(file).use { if (it.read(header) == header.size) WxlFile.validTimeOf(header) else null } }.getOrNull()
                } else {
                    null
                }
                valid == null || valid != run!! + hour * 3600L
            }
            if (missing.isNotEmpty()) needed[tileId] = missing.toMutableList()
        }
        val total = needed.values.sumOf { it.size }
        var done = 0
        progress(done, total)

        for ((tileId, hours) in needed) {
            val tile = tiles.getJSONObject(tileId)
            val files = tile.getJSONObject("files")
            val dir = File(baseDir, tileId).apply { mkdirs() }
            // Bundles first (several hours in one request), when the published data has them.
            val bundles = tile.optJSONArray("bundles")
            if (bundles != null) {
                for (i in 0 until bundles.length()) {
                    if (job.stopped) return DownloadResult.Stopped(done, total)
                    val bundle = bundles.optJSONObject(i) ?: continue
                    val name = bundle.optString("file")
                    val inBundle = bundle.optJSONArray("hours") ?: continue
                    val bundleHours = (0 until inBundle.length()).map { inBundle.optInt(it, -1) }
                    if (name.isEmpty() || bundleHours.any { it < 0 || it > tier.maxHour }) continue
                    val wanted = hours.filter { it in bundleHours }
                    if (wanted.size < 2) continue   // one file is as cheap on its own
                    val parts = runCatching { WxlBundle.split(fetch("$base/$tileId/$name").first) }.getOrNull() ?: continue
                    for ((hour, bytes) in parts) {
                        if (hour !in bundleHours || WxlFile.validTimeOf(bytes) == null) continue
                        writeWhole(File(dir, WeatherIndex.fileName(hour)), bytes)
                        if (hours.remove(hour)) done++
                    }
                    progress(done, total)
                }
            }
            for (hour in hours.toList()) {
                if (job.stopped) return DownloadResult.Stopped(done, total)
                val bytes = fetch("$base/$tileId/${files.getString(hour.toString())}").first
                check(WxlFile.validTimeOf(bytes) != null) { "Not a weather file" }
                // saved under the app's own file name, whatever the published list calls it
                writeWhole(File(dir, WeatherIndex.fileName(hour)), bytes)
                done++
                progress(done, total)
            }
        }

        stormBytes?.let { bytes -> runCatching { writeWhole(File(baseDir, "storms.json"), bytes) } }
        writeWhole(File(baseDir, "manifest.json"), manifestBytes)

        // Other sea areas stay as they were: a refresh of the route keeps the rest of the world on the chart.
        // Their age is shown in the status line, and where they have nothing for the time shown they are hatched.
        saveNote(DownloadNote(area, tileIds, complete = true, filesDone = done, filesTotal = total,
            bytes = bytesSince(bytesBefore), endedSeconds = System.currentTimeMillis() / 1000L))
        return DownloadResult.Done(done, notPublished)
    }

    /** Bytes this app has sent and received since the phone started, or -1 when Android does not say. */
    private fun appBytes(): Long {
        val uid = Process.myUid()
        val rx = TrafficStats.getUidRxBytes(uid)
        val tx = TrafficStats.getUidTxBytes(uid)
        return if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) -1L else rx + tx
    }

    private fun bytesSince(before: Long): Long {
        if (before < 0L) return -1L
        val now = appBytes()
        return if (now < before) -1L else now - before
    }

    /** Written to a spare name first and then renamed, so a cut-off download never leaves half a file. */
    private fun writeWhole(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".part")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "Could not save ${target.name}" }
        }
    }

    /** The bytes at [url] and the address they finally came from (after any redirect). Tried up to three times. */
    private fun fetch(url: String): Pair<ByteArray, String> {
        var last: Exception? = null
        repeat(ATTEMPTS) {
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                try {
                    check(connection.responseCode == 200) { "HTTP ${connection.responseCode} for $url" }
                    // The stream is read to the end and closed, not disconnected: the connection is kept
                    // open for the next file, which saves a new handshake for each one.
                    val bytes = connection.inputStream.use { it.readBytes() }
                    return Pair(bytes, connection.url.toString())
                } catch (e: Exception) {
                    connection.disconnect()
                    throw e
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("Download failed")
    }

    companion object {
        private const val TAG = "ForecastRepository"
        private const val BASE_URL = "https://trozovka.github.io/wx-lite-for-cfarers"
        private const val NOTE_FILE = "download.txt"
        private const val TIMEOUT_MS = 30_000
        private const val ATTEMPTS = 3
    }
}
