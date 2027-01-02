package com.ronbox.ui.player

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.TimestampAdjuster
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.hls.BundledHlsMediaChunkExtractor
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaChunkExtractor
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.FilteringMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.ts.TsPayloadReader
import com.ronbox.data.model.CastleAudio
import java.io.EOFException
import java.util.Locale

/**
 * Castle live streaming multi-audio support ported from AnyFilm's
 * `l20` + `m30`/`l30`/`k30` + `ky3` pipeline.
 *
 * - When a Castle stream supplies a separate `audioUrl`, merges video-only and audio-only
 *   sources using [MergingMediaSource] + [FilteringMediaSource].
 * - When a Castle HLS MPEG-TS stream carries multiple embedded audio PIDs (`!individual`),
 *   wraps [TsExtractor] with [CastleTsPayloadReaderFactory] to keep only the selected track
 *   and discard unselected audio PIDs in real time.
 */
@OptIn(UnstableApi::class)
object CastleAudioPlayback {

    private const val TAG = "CastleAudioPlayback"

    private val AUDIO_STREAM_TYPES = setOf(3, 4, 15, 17, 45, 129, 130, 135, 136, 138, 139, 172)

    private val LANG_ALIASES: Map<String, Set<String>> = mapOf(
        "en" to setOf("en", "eng", "english"),
        "hi" to setOf("hi", "hin", "hindi"),
        "ta" to setOf("ta", "tam", "tamil"),
        "te" to setOf("te", "tel", "telugu"),
        "ml" to setOf("ml", "mal", "malayalam"),
        "kn" to setOf("kn", "kan", "kannada"),
        "mr" to setOf("mr", "mar", "marathi"),
        "pa" to setOf("pa", "pan", "punjabi"),
        "bn" to setOf("bn", "ben", "bengali"),
        "gu" to setOf("gu", "guj", "gujarati"),
        "ja" to setOf("ja", "jpn", "japanese"),
        "ko" to setOf("ko", "kor", "korean"),
        "zh" to setOf("zh", "zho", "chi", "chinese"),
        "es" to setOf("es", "spa", "spanish"),
        "fr" to setOf("fr", "fra", "fre", "french"),
        "de" to setOf("de", "deu", "ger", "german"),
        "ar" to setOf("ar", "ara", "arabic"),
        "pt" to setOf("pt", "por", "portuguese"),
        "ru" to setOf("ru", "rus", "russian")
    )

    fun normalizeLanguage(raw: String?): String? {
        val norm = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return LANG_ALIASES.entries.firstOrNull { norm in it.value }?.key ?: norm
    }

    /**
     * Picks the matching audio track index for [castleAudio] from discovered ES languages.
     */
    fun resolveAudioTrackIndex(castleAudio: CastleAudio, languages: List<String?>): Int? {
        val normalized = languages.map { normalizeLanguage(it) }
        val target = normalizeLanguage(castleAudio.language)
        if (target != null) {
            val match = normalized.indexOfFirst { it == target }
            if (match >= 0) return match
        }
        val idx = castleAudio.embeddedIndex
        val hasExternal = !castleAudio.audioUrl.isNullOrBlank()
        if (normalized.size == 1 && normalized[0] == null &&
            (castleAudio.individual || hasExternal || (castleAudio.embeddedCount == 1 && idx == 0))
        ) {
            return 0
        }
        if (idx != null && !castleAudio.individual && !hasExternal &&
            normalized.size == castleAudio.embeddedCount &&
            idx in normalized.indices && normalized[idx] == null
        ) {
            return idx
        }
        return null
    }

    fun createCastleMediaSource(
        mediaItem: MediaItem,
        baseMediaSourceFactory: DefaultMediaSourceFactory,
        dataSourceFactory: DataSource.Factory,
        castleAudio: CastleAudio,
        streamUrl: String
    ): MediaSource {
        val externalAudioUrl = castleAudio.audioUrl?.takeIf { it.isNotBlank() }
        if (externalAudioUrl != null) {
            val videoOnly = FilteringMediaSource(
                baseMediaSourceFactory.createMediaSource(mediaItem),
                setOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_TEXT, C.TRACK_TYPE_METADATA)
            )
            val audioOnly = FilteringMediaSource(
                baseMediaSourceFactory.createMediaSource(MediaItem.fromUri(externalAudioUrl)),
                C.TRACK_TYPE_AUDIO
            )
            return MergingMediaSource(true, videoOnly, audioOnly)
        }

        val cleanPath = streamUrl.substringBefore("?").substringBefore("#")
        val isMultiEmbeddedHls = cleanPath.endsWith(".m3u8", ignoreCase = true) &&
            !castleAudio.individual &&
            castleAudio.embeddedCount > 1

        if (!isMultiEmbeddedHls) {
            return baseMediaSourceFactory.createMediaSource(mediaItem)
        }

        val fallbackFactory = DefaultHlsExtractorFactory()
        return HlsMediaSource.Factory(dataSourceFactory)
            .setAllowChunklessPreparation(false)
            .setExtractorFactory(
                HlsExtractorFactory { uri: Uri,
                                      format: Format,
                                      muxedCaptionFormats: MutableList<Format>?,
                                      timestampAdjuster: TimestampAdjuster,
                                      responseHeaders: MutableMap<String, MutableList<String>>,
                                      extractorInput: ExtractorInput,
                                      playerId: PlayerId ->
                    val delegateFactory = if (muxedCaptionFormats == null) {
                        DefaultTsPayloadReaderFactory(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)
                    } else {
                        DefaultTsPayloadReaderFactory(
                            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                                DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS,
                            muxedCaptionFormats
                        )
                    }
                    val tsExtractor = TsExtractor(
                        TsExtractor.MODE_HLS,
                        TsExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA,
                        SubtitleParser.Factory.UNSUPPORTED,
                        timestampAdjuster,
                        CastleTsPayloadReaderFactory(castleAudio, delegateFactory),
                        TsExtractor.DEFAULT_TIMESTAMP_SEARCH_BYTES
                    )
                    extractorInput.resetPeekPosition()
                    val sniffed = try {
                        val ok = tsExtractor.sniff(extractorInput)
                        extractorInput.resetPeekPosition()
                        ok
                    } catch (_: EOFException) {
                        extractorInput.resetPeekPosition()
                        false
                    } catch (e: Exception) {
                        Log.w(TAG, "Castle TsExtractor sniff failed: ${e.message}")
                        extractorInput.resetPeekPosition()
                        false
                    }
                    if (sniffed) {
                        BundledHlsMediaChunkExtractor(tsExtractor, format, timestampAdjuster) as HlsMediaChunkExtractor
                    } else {
                        fallbackFactory.createExtractor(
                            uri,
                            format,
                            muxedCaptionFormats,
                            timestampAdjuster,
                            responseHeaders,
                            extractorInput,
                            playerId
                        )
                    }
                }
            )
            .createMediaSource(mediaItem)
    }

    private class CastleTsPayloadReaderFactory(
        private val castleAudio: CastleAudio,
        private val delegate: DefaultTsPayloadReaderFactory
    ) : TsPayloadReader.Factory {
        private val audioLanguages = mutableListOf<String?>()

        override fun createInitialPayloadReaders() = delegate.createInitialPayloadReaders()

        override fun createPayloadReader(
            streamType: Int,
            esInfo: TsPayloadReader.EsInfo
        ): TsPayloadReader? {
            val baseReader = delegate.createPayloadReader(streamType, esInfo) ?: return null
            if (streamType !in AUDIO_STREAM_TYPES) return baseReader
            val trackIndex = audioLanguages.size
            audioLanguages.add(esInfo.language)
            return CastleTsPayloadReader(baseReader, castleAudio, audioLanguages, trackIndex)
        }
    }

    private class CastleTsPayloadReader(
        private val delegate: TsPayloadReader,
        private val castleAudio: CastleAudio,
        private val audioLanguages: List<String?>,
        private val trackIndex: Int
    ) : TsPayloadReader {
        override fun init(
            timestampAdjuster: TimestampAdjuster,
            extractorOutput: ExtractorOutput,
            idGenerator: TsPayloadReader.TrackIdGenerator
        ) {
            if (audioLanguages.size <= 1) {
                delegate.init(timestampAdjuster, extractorOutput, idGenerator)
                return
            }
            val selectedIndex = resolveAudioTrackIndex(castleAudio, audioLanguages)
            val filteredOutput = CastleAudioFilterOutput(extractorOutput, trackIndex, selectedIndex)
            delegate.init(timestampAdjuster, filteredOutput, idGenerator)
        }

        override fun seek() = delegate.seek()

        override fun consume(data: ParsableByteArray, flags: Int) = delegate.consume(data, flags)
    }

    private class CastleAudioFilterOutput(
        private val delegate: ExtractorOutput,
        private val trackIndex: Int,
        private val selectedIndex: Int?
    ) : ExtractorOutput {
        override fun track(id: Int, type: Int): TrackOutput {
            if (type != C.TRACK_TYPE_AUDIO) {
                return delegate.track(id, type)
            }
            // If no explicit match was found, keep track 0 so playback is never accidentally muted.
            val keepIndex = selectedIndex ?: 0
            return if (trackIndex == keepIndex) {
                delegate.track(id, type)
            } else {
                DiscardingTrackOutput()
            }
        }

        override fun endTracks() = delegate.endTracks()

        override fun seekMap(seekMap: SeekMap) = delegate.seekMap(seekMap)
    }
}
