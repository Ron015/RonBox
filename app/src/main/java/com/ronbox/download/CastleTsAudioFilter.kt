package com.ronbox.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.util.Locale
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Castle / MPEG-TS multi-audio track filter and external-audio MP4 muxer,
 * ported from AnyFilm's `n30` + `ox5.G` download post-processing pipeline.
 *
 * - For multi-audio MPEG-TS downloads (sync byte 0x47, 188-byte packets), keeps only
 *   the requested ISO-639 audio PID in the PMT (recomputing MPEG-2 CRC-32) and drops
 *   unselected audio PID packets.
 * - For separate video + audio downloads, muxes them into a single MP4 with zero re-encoding.
 */
object CastleTsAudioFilter {

    private const val TAG = "CastleTsAudioFilter"
    private const val TS_PACKET_SIZE = 188
    private const val TS_SYNC_BYTE = 0x47
    private const val BUFFER_SIZE = 65_536
    private const val CRC32_POLY = 0x04C11DB7

    private val AUDIO_STREAM_TYPES = setOf(
        0x03, // MPEG-1 audio
        0x04, // MPEG-2 audio
        0x0F, // AAC ADTS
        0x11, // AAC LATM
        0x81, // AC-3
        0x87, // E-AC-3
        0x8A, // DTS
        0xAC  // AC-4
    )

    private val ISO_ALIASES = mapOf(
        "en" to listOf("eng", "en"),
        "hi" to listOf("hin", "hi"),
        "ta" to listOf("tam", "ta"),
        "te" to listOf("tel", "te"),
        "ml" to listOf("mal", "ml"),
        "kn" to listOf("kan", "kn"),
        "bn" to listOf("ben", "bn"),
        "mr" to listOf("mar", "mr"),
        "gu" to listOf("guj", "gu"),
        "pa" to listOf("pan", "pa"),
        "ja" to listOf("jpn", "ja"),
        "ko" to listOf("kor", "ko"),
        "es" to listOf("spa", "es"),
        "fr" to listOf("fra", "fre", "fr"),
        "de" to listOf("deu", "ger", "de"),
        "it" to listOf("ita", "it"),
        "pt" to listOf("por", "pt"),
        "ru" to listOf("rus", "ru"),
        "ar" to listOf("ara", "ar"),
        "zh" to listOf("zho", "chi", "zh")
    )

    /** AnyFilm Castle language-name to track-ID map. */
    val CASTLE_AUDIO_IDS: Map<String, String> = mapOf(
        "english" to "1003",
        "hindi" to "1018",
        "tamil" to "1033",
        "telugu" to "1037",
        "malayalam" to "1039",
        "kannada" to "1035",
        "marathi" to "1038",
        "punjabi" to "1063",
        "bengali" to "1041",
        "japanese" to "1004",
        "korean" to "1005",
        "chinese" to "1002"
    )

    fun castleAudioIdFor(language: String?): String? {
        val key = language?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return CASTLE_AUDIO_IDS[key]
    }

    fun isTransportStream(file: File): Boolean {
        if (!file.exists() || file.length() < TS_PACKET_SIZE) return false
        return try {
            FileInputStream(file).use { input ->
                val b0 = input.read()
                if (b0 != TS_SYNC_BYTE) return false
                if (file.length() >= TS_PACKET_SIZE * 2L) {
                    input.skip((TS_PACKET_SIZE - 1).toLong())
                    val b1 = input.read()
                    b1 == TS_SYNC_BYTE
                } else {
                    true
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Filters an MPEG-TS file so only the matching audio PID remains when multiple
     * audio streams are present. Returns true if a filtered file was written.
     */
    fun filterAudioLanguage(
        inputFile: File,
        outputFile: File,
        preferredLanguage: String?,
        isCancelled: () -> Boolean = { false }
    ): Boolean {
        if (!isTransportStream(inputFile)) return false
        val targetLang = preferredLanguage?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

        val packet = ByteArray(TS_PACKET_SIZE)
        var pmtPid = -1
        var keptAudioPid = -1
        var droppedAudioPids: Set<Int> = emptySet()
        var sawMatchingAudio = false
        var packetIndex = 0
        var multipleAudioDetected = false

        try {
            BufferedInputStream(FileInputStream(inputFile), BUFFER_SIZE).use { input ->
                BufferedOutputStream(FileOutputStream(outputFile), BUFFER_SIZE).use { output ->
                    while (true) {
                        var read = input.read(packet)
                        if (read < 0) break
                        while (read < TS_PACKET_SIZE) {
                            val extra = input.read(packet, read, TS_PACKET_SIZE - read)
                            if (extra <= 0) return@use
                            read += extra
                        }
                        if (packetIndex++ % 4096 == 0 && isCancelled()) {
                            return false
                        }
                        if ((packet[0].toInt() and 0xFF) != TS_SYNC_BYTE) {
                            return false
                        }
                        val pid = (((packet[1].toInt() and 0xFF) shl 8) or (packet[2].toInt() and 0xFF)) and 0x1FFF
                        val payloadUnitStart = (packet[1].toInt() and 0x40) != 0

                        if ((pid == 0 || pid == pmtPid) && payloadUnitStart) {
                            val hasAdaptation = (packet[3].toInt() and 0x20) != 0
                            val payloadStart = if (hasAdaptation) (packet[4].toInt() and 0xFF) + 5 else 4
                            if (payloadStart >= TS_PACKET_SIZE) return false
                            val tableStart = payloadStart + 1 + (packet[payloadStart].toInt() and 0xFF)
                            if (tableStart + 3 >= TS_PACKET_SIZE) return false
                            val sectionLength =
                                (((packet[tableStart + 1].toInt() and 0xFF) shl 8) or (packet[tableStart + 2].toInt() and 0xFF)) and 0x0FFF
                            val tableEnd = tableStart + 3 + sectionLength
                            val sectionEnd = tableEnd - 4
                            if (tableEnd > TS_PACKET_SIZE || sectionEnd <= tableStart + 8) return false

                            if (pid == 0) {
                                var pos = tableStart + 8
                                while (pos + 4 <= sectionEnd) {
                                    val programNum = ((packet[pos].toInt() and 0xFF) shl 8) or (packet[pos + 1].toInt() and 0xFF)
                                    if (programNum != 0) {
                                        pmtPid = (((packet[pos + 2].toInt() and 0xFF) shl 8) or (packet[pos + 3].toInt() and 0xFF)) and 0x1FFF
                                        break
                                    }
                                    pos += 4
                                }
                            } else {
                                val result = rewritePmt(packet, tableStart, sectionEnd, targetLang)
                                if (result != null) {
                                    multipleAudioDetected = true
                                    keptAudioPid = result.first
                                    droppedAudioPids = result.second
                                }
                            }
                        }

                        if (pid == keptAudioPid) sawMatchingAudio = true
                        if (pid !in droppedAudioPids) {
                            output.write(packet)
                        }
                    }
                }
            }

            if (!multipleAudioDetected || !sawMatchingAudio || outputFile.length() == 0L) {
                if (outputFile.exists()) outputFile.delete()
                return false
            }
            return true
        } catch (e: Exception) {
            Log.w(TAG, "TS audio filter skipped: ${e.message}")
            if (outputFile.exists()) outputFile.delete()
            return false
        }
    }

    /**
     * Parses a PMT section inside [packet]. If multiple audio PIDs exist and a matching
     * language (or first audio track) is selected, rewrites the PMT in-place with an
     * updated section_length and MPEG-2 CRC-32. Returns `(keptPid, droppedPids)` or null.
     */
    private fun rewritePmt(
        packet: ByteArray,
        tableStart: Int,
        sectionEnd: Int,
        targetLang: String?
    ): Pair<Int, Set<Int>>? {
        val pcrPid = (((packet[tableStart + 8].toInt() and 0xFF) shl 8) or (packet[tableStart + 9].toInt() and 0xFF)) and 0x1FFF
        val programInfoLen =
            (((packet[tableStart + 10].toInt() and 0xFF) shl 8) or (packet[tableStart + 11].toInt() and 0xFF)) and 0x0FFF
        val esStart = tableStart + 12 + programInfoLen
        if (esStart >= sectionEnd) return null

        val entries = mutableListOf<Triple<Int, Int, Int>>() // (start, end, pid)
        val audioPidToLang = LinkedHashMap<Int, String?>()

        var pos = esStart
        while (pos + 5 <= sectionEnd) {
            val streamType = packet[pos].toInt() and 0xFF
            val esPid = (((packet[pos + 1].toInt() and 0xFF) shl 8) or (packet[pos + 2].toInt() and 0xFF)) and 0x1FFF
            val esInfoLen = (((packet[pos + 3].toInt() and 0xFF) shl 8) or (packet[pos + 4].toInt() and 0xFF)) and 0x0FFF
            val entryEnd = pos + 5 + esInfoLen
            if (entryEnd > sectionEnd) return null

            var isAudio = streamType in AUDIO_STREAM_TYPES
            var lang: String? = null
            var dPos = pos + 5
            while (dPos + 2 <= entryEnd) {
                val tag = packet[dPos].toInt() and 0xFF
                val len = packet[dPos + 1].toInt() and 0xFF
                if (dPos + 2 + len > entryEnd) break
                when (tag) {
                    0x0A -> if (len >= 3) {
                        lang = String(packet, dPos + 2, 3, Charsets.US_ASCII).trim().lowercase(Locale.ROOT)
                    }
                    0x6A, 0x7A, 0x7B, 0x7C -> isAudio = true
                }
                dPos += 2 + len
            }
            entries.add(Triple(pos, entryEnd, esPid))
            if (isAudio) audioPidToLang[esPid] = lang
            pos = entryEnd
        }

        if (audioPidToLang.size <= 1) return null

        val chosenPid = selectAudioPid(audioPidToLang, targetLang)
        val dropped = audioPidToLang.keys.filter { it != chosenPid }.toSet()
        if (dropped.isEmpty() || pcrPid in dropped) return null

        val keptBuffer = ByteArray(sectionEnd - esStart)
        var writeLen = 0
        for ((start, end, pid) in entries) {
            if (pid !in dropped) {
                val len = end - start
                System.arraycopy(packet, start, keptBuffer, writeLen, len)
                writeLen += len
            }
        }
        System.arraycopy(keptBuffer, 0, packet, esStart, writeLen)

        val newSectionEnd = esStart + writeLen
        val newSectionLen = (newSectionEnd + 4 - tableStart) - 3
        packet[tableStart + 1] = ((packet[tableStart + 1].toInt() and 0xF0) or (newSectionLen ushr 8)).toByte()
        packet[tableStart + 2] = (newSectionLen and 0xFF).toByte()

        val crc = mpeg2Crc32(packet, tableStart, newSectionEnd)
        packet[newSectionEnd] = ((crc ushr 24) and 0xFF).toByte()
        packet[newSectionEnd + 1] = ((crc ushr 16) and 0xFF).toByte()
        packet[newSectionEnd + 2] = ((crc ushr 8) and 0xFF).toByte()
        packet[newSectionEnd + 3] = (crc and 0xFF).toByte()

        for (i in (newSectionEnd + 4) until (sectionEnd + 4)) {
            packet[i] = 0xFF.toByte()
        }
        return chosenPid to dropped
    }

    private fun selectAudioPid(audioPidToLang: Map<Int, String?>, targetLang: String?): Int {
        if (!targetLang.isNullOrBlank()) {
            val candidates = ISO_ALIASES[targetLang] ?: listOf(targetLang)
            for ((pid, lang) in audioPidToLang) {
                if (lang != null && candidates.any { lang.startsWith(it) }) {
                    return pid
                }
            }
        }
        return audioPidToLang.keys.first()
    }

    private fun mpeg2Crc32(data: ByteArray, start: Int, end: Int): Int {
        var crc = -1
        for (i in start until end) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 24)
            repeat(8) {
                crc = if (crc < 0) (crc shl 1) xor CRC32_POLY else crc shl 1
            }
        }
        return crc
    }

    /**
     * Muxes a video file with a separate audio track into an MP4 without re-encoding.
     */
    fun muxWithExternalAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File,
        isCancelled: () -> Boolean = { false }
    ): Boolean {
        if (!videoFile.exists() || !audioFile.exists()) return false
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val vTrack = findTrack(videoExtractor, "video/") ?: return false
            val aTrack = findTrack(audioExtractor, "audio/") ?: return false

            videoExtractor.selectTrack(vTrack)
            audioExtractor.selectTrack(aTrack)

            val vFormat = videoExtractor.getTrackFormat(vTrack)
            val aFormat = audioExtractor.getTrackFormat(aTrack)

            if (outputFile.exists()) outputFile.delete()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideo = muxer.addTrack(vFormat)
            val outAudio = muxer.addTrack(aFormat)
            muxer.start()

            copySamples(videoExtractor, muxer, outVideo, isCancelled)
            copySamples(audioExtractor, muxer, outAudio, isCancelled)

            muxer.stop()
            muxer.release()
            muxer = null
            outputFile.exists() && outputFile.length() > 0L
        } catch (e: Exception) {
            Log.e(TAG, "External audio mux failed: ${e.message}", e)
            if (outputFile.exists()) outputFile.delete()
            false
        } finally {
            try { videoExtractor.release() } catch (_: Exception) {}
            try { audioExtractor.release() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    /**
     * Downloads a separate external audio stream (direct file or HLS `.m3u8` segments)
     * and muxes it with [videoFile] into [outputFile] with zero re-encoding.
     */
    fun downloadAndMuxExternalAudio(
        videoFile: File,
        audioUrl: String,
        headers: Map<String, String>,
        outputFile: File,
        isCancelled: () -> Boolean = { false }
    ): Boolean {
        if (audioUrl.isBlank() || !videoFile.exists()) return false
        val audioFile = File("${videoFile.path}.audio")
        return try {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .build()

            val path = try { URI(audioUrl).path.orEmpty() } catch (_: Exception) { audioUrl }
            if (path.endsWith(".m3u8", ignoreCase = true)) {
                val reqBuilder = Request.Builder().url(audioUrl)
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                val playlistText = client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return false
                    resp.body?.string().orEmpty()
                }
                val baseUri = URI(audioUrl)
                val segments = HlsPlaylistParser.parseSegments(playlistText).map { seg ->
                    try { baseUri.resolve(seg).toString() } catch (_: Exception) { seg }
                }
                if (segments.isEmpty()) return false
                BufferedOutputStream(FileOutputStream(audioFile), BUFFER_SIZE).use { out ->
                    for (segUrl in segments) {
                        if (isCancelled()) return false
                        val segReq = Request.Builder().url(segUrl)
                        headers.forEach { (k, v) -> segReq.header(k, v) }
                        client.newCall(segReq.build()).execute().use { segResp ->
                            if (!segResp.isSuccessful) return false
                            segResp.body?.byteStream()?.copyTo(out)
                        }
                    }
                }
            } else {
                val reqBuilder = Request.Builder().url(audioUrl)
                headers.forEach { (k, v) -> reqBuilder.header(k, v) }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return false
                    BufferedOutputStream(FileOutputStream(audioFile), BUFFER_SIZE).use { out ->
                        resp.body?.byteStream()?.copyTo(out)
                    }
                }
            }
            muxWithExternalAudio(videoFile, audioFile, outputFile, isCancelled)
        } catch (e: Exception) {
            Log.e(TAG, "Castle external audio download failed: ${e.message}", e)
            false
        } finally {
            if (audioFile.exists()) audioFile.delete()
        }
    }

    private fun findTrack(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return null
    }

    private fun copySamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        trackIndex: Int,
        isCancelled: () -> Boolean
    ) {
        val buffer = ByteBuffer.allocate(1024 * 1024)
        val info = MediaCodec.BufferInfo()
        while (true) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
            info.flags = extractor.sampleFlags
            muxer.writeSampleData(trackIndex, buffer, info)
            extractor.advance()
        }
    }
}
