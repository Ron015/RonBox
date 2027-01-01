package com.ronbox.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * All-in-One native MPEG-DASH (.mpd) download engine.
 *
 * - Parses `.mpd` manifests (SegmentTemplate / SegmentTimeline / SegmentList / SegmentBase).
 * - Downloads video (and optional separate audio) tracks in parallel using [HlsDownloadEngine]
 *   for segmented tracks or [DirectDownloadEngine] for single-file SegmentBase tracks.
 * - Remuxes separate video + audio tracks into a single playable MP4 via Android's built-in
 *   [MediaExtractor] + [MediaMuxer] with zero re-encoding.
 * - Supports pause, resume, cancel, progress reporting, and clean fallback if audio uses a
 *   codec incompatible with MP4 muxing.
 */
class DashDownloadEngine(
    private val fetcher: HttpFetcher,
    private val maxConnections: Int = 8
) {
    data class Progress(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val stage: String = "video"
    ) {
        val progressPercent: Int
            get() = if (totalBytes > 0L) ((downloadedBytes * 99L) / totalBytes).toInt().coerceIn(0, 99) else 0
    }

    sealed class Result {
        data class Completed(val totalBytes: Long, val sidecarAudioFile: File? = null) : Result()
        data class Paused(val downloadedBytes: Long) : Result()
        object Cancelled : Result()
        data class Failed(val reason: String, val downloadedBytes: Long) : Result()
    }

    fun download(
        mpdUrl: String,
        headers: Map<String, String>,
        partFile: File,
        targetQuality: String?,
        isCancelled: () -> Boolean,
        isPaused: () -> Boolean,
        onProgress: (Progress) -> Unit
    ): Result {
        if (isCancelled()) return Result.Cancelled
        if (isPaused()) return Result.Paused(partFile.length())

        val manifestResp = try {
            fetcher.get(mpdUrl, headers)
        } catch (e: Exception) {
            return Result.Failed("Failed to load MPD manifest: ${e.message ?: "network error"}", 0L)
        }
        val xml = manifestResp.body?.let { String(it, Charsets.UTF_8) }.orEmpty()
        val effectiveUrl = manifestResp.finalUrl.ifBlank { mpdUrl }
        if (xml.isBlank()) {
            return Result.Failed("Empty MPD response from server", 0L)
        }
        if (!DashManifestParser.isValidManifest(xml)) {
            val snippet = xml.take(120).replace("\n", " ")
            return Result.Failed("Server returned an invalid MPD manifest: $snippet", 0L)
        }

        val manifest = try {
            DashManifestParser.parse(xml, effectiveUrl)
        } catch (e: Exception) {
            android.util.Log.e("DashDownloadEngine", "MPD parse failed for $effectiveUrl", e)
            return Result.Failed("Failed to parse MPD manifest: ${e.message ?: "invalid XML"}", 0L)
        }
        if (manifest.hasDrm) {
            return Result.Failed("DRM-protected DASH stream cannot be saved offline", 0L)
        }

        val videoRep = DashManifestParser.selectVideoRepresentation(manifest, targetQuality)
            ?: return Result.Failed("No downloadable video track found in MPD", 0L)
        val audioRep = DashManifestParser.selectAudioRepresentation(manifest)

        val workDir = partFile.parentFile ?: File(".")
        if (!workDir.exists()) workDir.mkdirs()

        // Single-file SegmentBase video with no separate audio track: use DirectDownloadEngine directly.
        if (videoRep.segmentUrls.isEmpty() && !videoRep.singleFileUrl.isNullOrBlank() && audioRep == null) {
            val direct = DirectDownloadEngine(
                fetcher = fetcher,
                maxRetries = 3,
                retryBackoffMs = 1_000L,
                maxConnections = maxConnections
            )
            return when (val r = direct.download(
                url = videoRep.singleFileUrl,
                headers = headers,
                partFile = partFile,
                resume = partFile.exists() && DirectCheckpointStore.read(partFile) != null,
                isCancelled = isCancelled,
                isPaused = isPaused,
                onProgress = { p -> onProgress(Progress(p.downloadedBytes, p.totalBytes, "video")) }
            )) {
                is DirectResult.Completed -> Result.Completed(r.downloadedBytes)
                is DirectResult.Paused -> Result.Paused(r.downloadedBytes)
                is DirectResult.Cancelled -> Result.Cancelled
                is DirectResult.Failed -> Result.Failed(r.reason, r.downloadedBytes)
            }
        }

        val hasSeparateAudio = audioRep != null &&
            (audioRep.segmentUrls.isNotEmpty() || !audioRep.singleFileUrl.isNullOrBlank())

        val videoPart = if (hasSeparateAudio) File(workDir, "${partFile.name}.video") else partFile
        val audioPart = File(workDir, "${partFile.name}.audio")

        var lastVideoBytes = if (videoPart.exists()) videoPart.length() else 0L
        var lastAudioBytes = if (hasSeparateAudio && audioPart.exists()) audioPart.length() else 0L
        var estVideoTotal = estimateTrackBytes(videoRep.bandwidth, manifest.durationSeconds)
        var estAudioTotal = if (hasSeparateAudio) estimateTrackBytes(audioRep!!.bandwidth, manifest.durationSeconds) else 0L

        fun emitCombined(stage: String) {
            val dl = lastVideoBytes + lastAudioBytes
            val total = max(dl, estVideoTotal + estAudioTotal)
            onProgress(Progress(dl, total, stage))
        }

        // 1. Download Video track
        val videoRes = downloadRepresentation(
            rep = videoRep,
            manifestUrl = effectiveUrl,
            headers = headers,
            outPart = videoPart,
            isCancelled = isCancelled,
            isPaused = isPaused,
            onBytes = { dl, total ->
                lastVideoBytes = dl
                if (total > estVideoTotal) estVideoTotal = total
                emitCombined("video")
            }
        )
        when (videoRes) {
            is TrackResult.Paused -> return Result.Paused(lastVideoBytes + lastAudioBytes)
            is TrackResult.Cancelled -> {
                cleanupTemp(videoPart, audioPart, keepMain = false, main = partFile)
                return Result.Cancelled
            }
            is TrackResult.Failed -> return Result.Failed("Video track failed: ${videoRes.reason}", lastVideoBytes + lastAudioBytes)
            is TrackResult.Completed -> lastVideoBytes = videoRes.bytes
        }

        if (!hasSeparateAudio || audioRep == null) {
            return Result.Completed(lastVideoBytes)
        }

        // 2. Download Audio track
        val audioRes = downloadRepresentation(
            rep = audioRep,
            manifestUrl = effectiveUrl,
            headers = headers,
            outPart = audioPart,
            isCancelled = isCancelled,
            isPaused = isPaused,
            onBytes = { dl, total ->
                lastAudioBytes = dl
                if (total > estAudioTotal) estAudioTotal = total
                emitCombined("audio")
            }
        )
        when (audioRes) {
            is TrackResult.Paused -> return Result.Paused(lastVideoBytes + lastAudioBytes)
            is TrackResult.Cancelled -> {
                cleanupTemp(videoPart, audioPart, keepMain = false, main = partFile)
                return Result.Cancelled
            }
            is TrackResult.Failed -> {
                // Keep the completed video track rather than discarding the entire download.
                moveOrCopy(videoPart, partFile)
                deleteCheckpoints(videoPart)
                deleteCheckpoints(audioPart)
                try { audioPart.delete() } catch (_: Exception) {}
                return Result.Completed(partFile.length())
            }
            is TrackResult.Completed -> lastAudioBytes = audioRes.bytes
        }

        // 3. Remux Video + Audio into a single MP4 (zero re-encoding)
        emitCombined("mux")
        val muxOk = try {
            muxVideoAndAudioToMp4(videoPart, audioPart, partFile)
        } catch (_: Exception) {
            false
        }

        return if (muxOk && partFile.exists() && partFile.length() > 0L) {
            deleteCheckpoints(videoPart)
            deleteCheckpoints(audioPart)
            try { videoPart.delete() } catch (_: Exception) {}
            try { audioPart.delete() } catch (_: Exception) {}
            Result.Completed(partFile.length())
        } else {
            // Fallback: keep complete video MP4 and save audio sidecar instead of losing data.
            moveOrCopy(videoPart, partFile)
            deleteCheckpoints(videoPart)
            deleteCheckpoints(audioPart)
            val baseName = partFile.name.removeSuffix(".mp4.part").removeSuffix(".part")
            val sidecar = File(workDir, "${baseName}_audio.m4a")
            val keptAudio = if (moveOrCopy(audioPart, sidecar)) sidecar else null
            Result.Completed(partFile.length(), sidecarAudioFile = keptAudio)
        }
    }

    private sealed class TrackResult {
        data class Completed(val bytes: Long) : TrackResult()
        data class Paused(val bytes: Long) : TrackResult()
        object Cancelled : TrackResult()
        data class Failed(val reason: String) : TrackResult()
    }

    private fun downloadRepresentation(
        rep: DashManifestParser.DashRepresentation,
        manifestUrl: String,
        headers: Map<String, String>,
        outPart: File,
        isCancelled: () -> Boolean,
        isPaused: () -> Boolean,
        onBytes: (Long, Long) -> Unit
    ): TrackResult {
        if (rep.segmentUrls.isNotEmpty()) {
            val hls = HlsDownloadEngine(
                fetcher = fetcher,
                maxConnections = maxConnections.coerceIn(1, 16)
            )
            return when (val r = hls.download(
                mediaPlaylistUrl = "$manifestUrl#rep=${rep.id}",
                segmentUrls = rep.segmentUrls,
                headers = headers,
                partFile = outPart,
                startFromCheckpoint = true,
                isCancelled = isCancelled,
                isPaused = isPaused,
                onProgress = { p -> onBytes(p.downloadedBytes, p.totalBytes) },
                initSegmentUrl = rep.initUrl
            )) {
                is HlsDownloadEngine.Result.Completed -> TrackResult.Completed(r.downloadedBytes)
                is HlsDownloadEngine.Result.Paused -> TrackResult.Paused(r.downloadedBytes)
                is HlsDownloadEngine.Result.Cancelled -> TrackResult.Cancelled
                is HlsDownloadEngine.Result.Failed -> TrackResult.Failed(r.reason)
            }
        }
        val singleUrl = rep.singleFileUrl
        if (!singleUrl.isNullOrBlank()) {
            val direct = DirectDownloadEngine(
                fetcher = fetcher,
                maxRetries = 3,
                retryBackoffMs = 1_000L,
                maxConnections = maxConnections.coerceIn(1, 16)
            )
            return when (val r = direct.download(
                url = singleUrl,
                headers = headers,
                partFile = outPart,
                resume = outPart.exists() && DirectCheckpointStore.read(outPart) != null,
                isCancelled = isCancelled,
                isPaused = isPaused,
                onProgress = { p -> onBytes(p.downloadedBytes, p.totalBytes) }
            )) {
                is DirectResult.Completed -> TrackResult.Completed(r.downloadedBytes)
                is DirectResult.Paused -> TrackResult.Paused(r.downloadedBytes)
                is DirectResult.Cancelled -> TrackResult.Cancelled
                is DirectResult.Failed -> TrackResult.Failed(r.reason)
            }
        }
        return TrackResult.Failed("Representation has no segment URLs")
    }

    private fun muxVideoAndAudioToMp4(videoFile: File, audioFile: File, outputFile: File): Boolean {
        val tempOut = File(outputFile.parentFile ?: File("."), "${outputFile.name}.mux")
        if (tempOut.exists()) tempOut.delete()

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val vTrackIdx = findTrackIndex(videoExtractor, "video/")
            val aTrackIdx = findTrackIndex(audioExtractor, "audio/")
            if (vTrackIdx < 0) return false

            videoExtractor.selectTrack(vTrackIdx)
            val vFormat = videoExtractor.getTrackFormat(vTrackIdx)

            muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideoTrack = muxer.addTrack(vFormat)
            var outAudioTrack = -1
            if (aTrackIdx >= 0) {
                audioExtractor.selectTrack(aTrackIdx)
                val aFormat = audioExtractor.getTrackFormat(aTrackIdx)
                outAudioTrack = try {
                    muxer.addTrack(aFormat)
                } catch (_: Exception) {
                    -1
                }
            }
            muxer.start()

            val bufferSize = max(
                1024 * 1024,
                max(
                    if (vFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) vFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0,
                    0
                )
            )
            var buffer = ByteBuffer.allocateDirect(bufferSize)
            val info = MediaCodec.BufferInfo()

            buffer = copyTrack(videoExtractor, muxer, outVideoTrack, buffer, info)
            if (outAudioTrack >= 0) {
                copyTrack(audioExtractor, muxer, outAudioTrack, buffer, info)
            }

            muxer.stop()
            muxer.release()
            muxer = null

            if (tempOut.exists() && tempOut.length() > 0L) {
                if (outputFile.exists()) outputFile.delete()
                moveOrCopy(tempOut, outputFile)
            } else {
                false
            }
        } catch (_: Exception) {
            try { tempOut.delete() } catch (_: Exception) {}
            false
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            try { videoExtractor.release() } catch (_: Exception) {}
            try { audioExtractor.release() } catch (_: Exception) {}
        }
    }

    private fun copyTrack(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        muxTrackIndex: Int,
        initialBuffer: ByteBuffer,
        info: MediaCodec.BufferInfo
    ): ByteBuffer {
        var buffer = initialBuffer
        var lastPtsUs = -1L
        while (true) {
            buffer.clear()
            var sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            if (sampleSize >= buffer.capacity()) {
                buffer = ByteBuffer.allocateDirect(max(sampleSize * 2, buffer.capacity() * 2))
                sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
            }
            val rawPts = extractor.sampleTime.coerceAtLeast(0L)
            val safePts = if (lastPtsUs >= 0L && rawPts <= lastPtsUs) lastPtsUs + 1L else rawPts
            lastPtsUs = safePts
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = safePts
            info.flags = mapSampleFlags(extractor.sampleFlags)
            buffer.position(0)
            buffer.limit(sampleSize)
            muxer.writeSampleData(muxTrackIndex, buffer, info)
            if (!extractor.advance()) break
        }
        return buffer
    }

    private fun mapSampleFlags(extractorFlags: Int): Int {
        var flags = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        return flags
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix, ignoreCase = true)) return i
        }
        return -1
    }

    private fun estimateTrackBytes(bandwidthBps: Long, durationSeconds: Double): Long {
        if (bandwidthBps <= 0L || durationSeconds <= 0.0) return 0L
        return ((bandwidthBps.toDouble() * durationSeconds) / 8.0).toLong()
    }

    private fun deleteCheckpoints(partFile: File) {
        try { HlsCheckpointStore.delete(partFile) } catch (_: Exception) {}
        try { DirectCheckpointStore.delete(partFile) } catch (_: Exception) {}
    }

    private fun cleanupTemp(videoPart: File, audioPart: File, keepMain: Boolean, main: File) {
        deleteCheckpoints(videoPart)
        deleteCheckpoints(audioPart)
        if (!keepMain || videoPart.absolutePath != main.absolutePath) {
            try { videoPart.delete() } catch (_: Exception) {}
        }
        try { audioPart.delete() } catch (_: Exception) {}
    }

    private fun moveOrCopy(src: File, dst: File): Boolean {
        if (src.absolutePath == dst.absolutePath) return src.exists()
        if (dst.exists()) dst.delete()
        if (src.renameTo(dst)) return true
        return try {
            src.inputStream().use { input ->
                dst.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 256 * 1024)
                }
            }
            src.delete()
            dst.exists() && dst.length() > 0L
        } catch (_: Exception) {
            false
        }
    }
}
