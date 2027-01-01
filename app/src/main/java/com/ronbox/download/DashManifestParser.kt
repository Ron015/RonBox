package com.ronbox.download

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil

/**
 * Pure JVM MPEG-DASH (.mpd) manifest parser supporting SegmentTemplate (with or without
 * SegmentTimeline), SegmentList, and SegmentBase addressing across nested BaseURLs.
 */
object DashManifestParser {

    data class DashRepresentation(
        val id: String,
        val isVideo: Boolean,
        val mimeType: String,
        val codecs: String,
        val bandwidth: Long,
        val width: Int,
        val height: Int,
        val language: String,
        val initUrl: String?,
        val segmentUrls: List<String>,
        val singleFileUrl: String? = null,
        val hasDrm: Boolean = false
    )

    data class ParsedDashManifest(
        val durationSeconds: Double,
        val isDynamic: Boolean,
        val hasDrm: Boolean,
        val videoRepresentations: List<DashRepresentation>,
        val audioRepresentations: List<DashRepresentation>
    )

    fun isValidManifest(content: String): Boolean {
        val trimmed = content.trimStart().trimStart('\uFEFF')
        return trimmed.contains("<MPD", ignoreCase = true)
    }

    fun parse(manifestXml: String, manifestUrl: String): ParsedDashManifest {
        var cleanXml = manifestXml.trimStart().trimStart('\uFEFF')
        // Some CDNs wrap or prefix the MPD; extract from first <MPD to last </MPD>
        val mpdStart = cleanXml.indexOf("<MPD", ignoreCase = true)
        val mpdEnd = cleanXml.lastIndexOf("</MPD>", ignoreCase = true)
        if (mpdStart >= 0 && mpdEnd > mpdStart) {
            cleanXml = cleanXml.substring(mpdStart, mpdEnd + 6)
        }
        if (!isValidManifest(cleanXml)) {
            throw IllegalArgumentException("Response is not a valid MPD (missing <MPD> root)")
        }
        val doc = parseXmlSafely(cleanXml)
        val mpd = doc.documentElement
            ?: throw IllegalArgumentException("MPD document has no root element")
        val isDynamic = mpd.getAttribute("type").equals("dynamic", ignoreCase = true)
        val mpdDuration = parseIsoDurationSeconds(mpd.getAttribute("mediaPresentationDuration"))
        val mpdBaseUrl = resolveBaseUrl(manifestUrl, directChildText(mpd, "BaseURL"))

        val videoReps = mutableListOf<DashRepresentation>()
        val audioReps = mutableListOf<DashRepresentation>()
        var anyDrm = false

        val periods = directChildren(mpd, "Period")
        // For multi-period VOD, download the primary (longest / first content) period.
        val period = periods.maxByOrNull { parseIsoDurationSeconds(it.getAttribute("duration")) } ?: periods.firstOrNull()
        if (period != null) {
            val periodDuration = parseIsoDurationSeconds(period.getAttribute("duration")).takeIf { it > 0.0 } ?: mpdDuration
            val periodBaseUrl = resolveBaseUrl(mpdBaseUrl, directChildText(period, "BaseURL"))

            for (adaptation in directChildren(period, "AdaptationSet")) {
                val adaptMime = adaptation.getAttribute("mimeType").orEmpty()
                val adaptContentType = adaptation.getAttribute("contentType").orEmpty()
                val adaptLang = adaptation.getAttribute("lang").orEmpty()
                val adaptBaseUrl = resolveBaseUrl(periodBaseUrl, directChildText(adaptation, "BaseURL"))
                val adaptTemplate = directChild(adaptation, "SegmentTemplate")
                val adaptList = directChild(adaptation, "SegmentList")
                val adaptBase = directChild(adaptation, "SegmentBase")
                val adaptDrm = hasRealContentProtection(adaptation)

                for (rep in directChildren(adaptation, "Representation")) {
                    val mime = rep.getAttribute("mimeType").ifBlank { adaptMime }
                    val codecs = rep.getAttribute("codecs").ifBlank { adaptation.getAttribute("codecs") }
                    val repId = rep.getAttribute("id")
                    val bandwidth = rep.getAttribute("bandwidth").toLongOrNull() ?: 0L
                    val width = rep.getAttribute("width").toIntOrNull()
                        ?: adaptation.getAttribute("width").toIntOrNull() ?: 0
                    val height = rep.getAttribute("height").toIntOrNull()
                        ?: adaptation.getAttribute("height").toIntOrNull() ?: 0
                    val repBaseUrl = resolveBaseUrl(adaptBaseUrl, directChildText(rep, "BaseURL"))
                    val repDrm = adaptDrm || hasRealContentProtection(rep)
                    if (repDrm) anyDrm = true

                    val isVideo = adaptContentType.equals("video", ignoreCase = true) ||
                        mime.startsWith("video/", ignoreCase = true) ||
                        height > 0 || width > 0
                    val isAudio = !isVideo && (
                        adaptContentType.equals("audio", ignoreCase = true) ||
                            mime.startsWith("audio/", ignoreCase = true)
                        )
                    if (!isVideo && !isAudio) continue

                    val template = directChild(rep, "SegmentTemplate") ?: adaptTemplate
                    val segList = directChild(rep, "SegmentList") ?: adaptList
                    val segBase = directChild(rep, "SegmentBase") ?: adaptBase

                    val (initUrl, segUrls, singleFileUrl) = when {
                        template != null -> resolveSegmentTemplate(
                            template = template,
                            parentTemplate = if (template !== adaptTemplate) adaptTemplate else null,
                            baseUrl = repBaseUrl,
                            manifestQuery = queryOf(manifestUrl),
                            repId = repId,
                            bandwidth = bandwidth,
                            durationSeconds = periodDuration
                        )
                        segList != null -> resolveSegmentList(
                            segList = segList,
                            baseUrl = repBaseUrl,
                            manifestQuery = queryOf(manifestUrl)
                        )
                        segBase != null || repBaseUrl != manifestUrl -> {
                            Triple(null, emptyList(), appendQueryIfMissing(repBaseUrl, queryOf(manifestUrl)))
                        }
                        else -> Triple(null, emptyList(), null)
                    }

                    val parsed = DashRepresentation(
                        id = repId,
                        isVideo = isVideo,
                        mimeType = mime,
                        codecs = codecs,
                        bandwidth = bandwidth,
                        width = width,
                        height = height,
                        language = adaptLang,
                        initUrl = initUrl,
                        segmentUrls = segUrls,
                        singleFileUrl = singleFileUrl,
                        hasDrm = repDrm
                    )
                    if (isVideo) videoReps.add(parsed) else audioReps.add(parsed)
                }
            }
        }

        return ParsedDashManifest(
            durationSeconds = mpdDuration,
            isDynamic = isDynamic,
            hasDrm = anyDrm && videoReps.all { it.hasDrm },
            videoRepresentations = videoReps,
            audioRepresentations = audioReps
        )
    }

    fun selectVideoRepresentation(
        manifest: ParsedDashManifest,
        targetQuality: String?
    ): DashRepresentation? {
        val candidates = manifest.videoRepresentations.filter {
            !it.hasDrm && (it.segmentUrls.isNotEmpty() || !it.singleFileUrl.isNullOrBlank())
        }
        if (candidates.isEmpty()) return null
        val targetHeight = targetQuality
            ?.let { DownloadOptionsHelper.qualityRank(it) }
            ?.takeIf { it >= 144 }
        return when {
            targetHeight != null && candidates.any { it.height > 0 } -> {
                candidates.firstOrNull { it.height == targetHeight }
                    ?: candidates.filter { it.height > 0 }
                        .minByOrNull { kotlin.math.abs(it.height - targetHeight) }
                    ?: candidates.maxByOrNull { it.bandwidth }
            }
            else -> candidates.maxWithOrNull(compareBy<DashRepresentation> { it.height }.thenBy { it.bandwidth })
        }
    }

    fun selectAudioRepresentation(
        manifest: ParsedDashManifest,
        preferredLanguages: List<String> = listOf("en", "eng", "hi", "hin")
    ): DashRepresentation? {
        val candidates = manifest.audioRepresentations.filter {
            !it.hasDrm && (it.segmentUrls.isNotEmpty() || !it.singleFileUrl.isNullOrBlank())
        }
        if (candidates.isEmpty()) return null
        for (lang in preferredLanguages) {
            val match = candidates
                .filter { it.language.equals(lang, ignoreCase = true) || it.language.startsWith("$lang-", ignoreCase = true) }
                .maxByOrNull { it.bandwidth }
            if (match != null) return match
        }
        // Prefer AAC/mp4a for widest MP4 MediaMuxer compatibility.
        return candidates
            .filter { it.codecs.contains("mp4a", ignoreCase = true) || it.mimeType.contains("mp4", ignoreCase = true) }
            .maxByOrNull { it.bandwidth }
            ?: candidates.maxByOrNull { it.bandwidth }
    }

    private fun resolveSegmentTemplate(
        template: Element,
        parentTemplate: Element?,
        baseUrl: String,
        manifestQuery: String,
        repId: String,
        bandwidth: Long,
        durationSeconds: Double
    ): Triple<String?, List<String>, String?> {
        fun attr(name: String): String =
            template.getAttribute(name).ifBlank { parentTemplate?.getAttribute(name).orEmpty() }

        val timescale = attr("timescale").toLongOrNull()?.takeIf { it > 0L } ?: 1L
        val startNumber = attr("startNumber").toLongOrNull() ?: 1L
        val durationTicks = attr("duration").toLongOrNull() ?: 0L
        val initTemplate = attr("initialization")
        val mediaTemplate = attr("media")
        val timeline = directChild(template, "SegmentTimeline")
            ?: parentTemplate?.let { directChild(it, "SegmentTimeline") }

        val initUrl = initTemplate.takeIf { it.isNotBlank() }?.let { tpl ->
            val replaced = substituteDashVars(tpl, repId, bandwidth, startNumber, 0L)
            appendQueryIfMissing(resolveUri(baseUrl, replaced), manifestQuery)
        }

        if (mediaTemplate.isBlank()) {
            return Triple(initUrl, emptyList(), null)
        }

        val segmentUrls = mutableListOf<String>()
        if (timeline != null) {
            var currentTime = 0L
            var currentNumber = startNumber
            val sElements = directChildren(timeline, "S")
            for (s in sElements) {
                val tAttr = s.getAttribute("t")
                if (tAttr.isNotBlank()) {
                    currentTime = tAttr.toLongOrNull() ?: currentTime
                }
                val d = s.getAttribute("d").toLongOrNull() ?: continue
                if (d <= 0L) continue
                val r = s.getAttribute("r").toLongOrNull() ?: 0L
                val repeatCount = if (r < 0L) {
                    if (durationSeconds > 0.0) {
                        val endTicks = (durationSeconds * timescale).toLong()
                        val remaining = (endTicks - currentTime).coerceAtLeast(d)
                        ceil(remaining.toDouble() / d.toDouble()).toLong().coerceIn(1L, 20_000L)
                    } else {
                        1L
                    }
                } else {
                    (r + 1L).coerceAtMost(20_000L)
                }
                for (i in 0L until repeatCount) {
                    val replaced = substituteDashVars(mediaTemplate, repId, bandwidth, currentNumber, currentTime)
                    segmentUrls.add(appendQueryIfMissing(resolveUri(baseUrl, replaced), manifestQuery))
                    currentTime += d
                    currentNumber += 1L
                    if (segmentUrls.size >= 25_000) break
                }
                if (segmentUrls.size >= 25_000) break
            }
        } else if (durationTicks > 0L && durationSeconds > 0.0) {
            val segDurationSec = durationTicks.toDouble() / timescale.toDouble()
            val totalSegments = ceil(durationSeconds / segDurationSec).toLong().coerceIn(1L, 25_000L)
            for (i in 0L until totalSegments) {
                val number = startNumber + i
                val time = i * durationTicks
                val replaced = substituteDashVars(mediaTemplate, repId, bandwidth, number, time)
                segmentUrls.add(appendQueryIfMissing(resolveUri(baseUrl, replaced), manifestQuery))
            }
        }

        return Triple(initUrl, segmentUrls, null)
    }

    private fun resolveSegmentList(
        segList: Element,
        baseUrl: String,
        manifestQuery: String
    ): Triple<String?, List<String>, String?> {
        val initEl = directChild(segList, "Initialization")
        val initUrl = initEl?.getAttribute("sourceURL")?.takeIf { it.isNotBlank() }?.let {
            appendQueryIfMissing(resolveUri(baseUrl, it), manifestQuery)
        }
        val urls = directChildren(segList, "SegmentURL").mapNotNull { el ->
            val media = el.getAttribute("media").trim()
            if (media.isNotEmpty()) appendQueryIfMissing(resolveUri(baseUrl, media), manifestQuery) else null
        }
        return Triple(initUrl, urls, null)
    }

    private val dashVarRegex = Regex("""\$(RepresentationID|Bandwidth|Number|Time)(%0(\d+)d)?\$""")

    private fun substituteDashVars(
        template: String,
        repId: String,
        bandwidth: Long,
        number: Long,
        time: Long
    ): String {
        val replaced = dashVarRegex.replace(template) { m ->
            val name = m.groupValues[1]
            val widthStr = m.groupValues.getOrNull(3)
            val width = widthStr?.toIntOrNull()
            when (name) {
                "RepresentationID" -> repId
                "Bandwidth" -> if (width != null) formatZeroPad(bandwidth, width) else bandwidth.toString()
                "Number" -> if (width != null) formatZeroPad(number, width) else number.toString()
                "Time" -> if (width != null) formatZeroPad(time, width) else time.toString()
                else -> m.value
            }
        }
        return replaced.replace("$$", "$")
    }

    private fun formatZeroPad(value: Long, width: Int): String =
        value.toString().padStart(width.coerceIn(1, 20), '0')

    private fun parseIsoDurationSeconds(raw: String?): Double {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty() || !s.startsWith("P", ignoreCase = true)) return 0.0
        val regex = Regex("""P(?:(\d+)Y)?(?:(\d+)M)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?)?""", RegexOption.IGNORE_CASE)
        val m = regex.matchEntire(s) ?: return 0.0
        val days = m.groupValues[3].toDoubleOrNull() ?: 0.0
        val hours = m.groupValues[4].toDoubleOrNull() ?: 0.0
        val mins = m.groupValues[5].toDoubleOrNull() ?: 0.0
        val secs = m.groupValues[6].toDoubleOrNull() ?: 0.0
        return days * 86400.0 + hours * 3600.0 + mins * 60.0 + secs
    }

    private fun hasRealContentProtection(el: Element): Boolean {
        val cps = directChildren(el, "ContentProtection")
        if (cps.isEmpty()) return false
        return cps.any { cp ->
            val scheme = cp.getAttribute("schemeIdUri").lowercase(Locale.ROOT)
            val value = cp.getAttribute("value").lowercase(Locale.ROOT)
            // mp4protection alone only declares encryption system; real DRM uses Widevine/PlayReady/ClearKey UUIDs
            val isMp4ProtectionOnly = scheme.contains("2011:mp4protection")
            val isDrmScheme = scheme.isNotBlank() && !isMp4ProtectionOnly && (
                scheme.contains("edef8ba9") || // Widevine
                scheme.contains("9a04f079") || // PlayReady
                scheme.contains("e2719d58") || // ClearKey
                scheme.contains("widevine") ||
                scheme.contains("playready") ||
                scheme.contains("clearkey") ||
                scheme.contains("cenc")
            )
            val isCencValue = value == "cenc" || value == "cbcs"
            isDrmScheme || (isMp4ProtectionOnly && isCencValue)
        }
    }

    private fun parseXmlSafely(xml: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isXIncludeAware = false
            isExpandEntityReferences = false
            isCoalescing = true
            isIgnoringComments = true
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            // Do not disallow doctype — some CDNs still emit a DOCTYPE; block external entities instead
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        return try {
            factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid MPD XML: ${e.message ?: e.javaClass.simpleName}", e)
        }
    }

    private fun directChildren(parent: Element, localName: String): List<Element> {
        val list = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                val name = el.tagName.substringAfter(':')
                if (name.equals(localName, ignoreCase = true)) {
                    list.add(el)
                }
            }
        }
        return list
    }

    private fun directChild(parent: Element, localName: String): Element? =
        directChildren(parent, localName).firstOrNull()

    private fun directChildText(parent: Element, localName: String): String? =
        directChild(parent, localName)?.textContent?.trim()?.takeIf { it.isNotEmpty() }

    private fun resolveBaseUrl(parentUrl: String, childBase: String?): String {
        if (childBase.isNullOrBlank()) return parentUrl
        return resolveUri(parentUrl, childBase)
    }

    private fun resolveUri(baseUrl: String, ref: String): String {
        val cleanRef = ref.trim()
        if (cleanRef.startsWith("http://", ignoreCase = true) || cleanRef.startsWith("https://", ignoreCase = true)) {
            return cleanRef
        }
        return try {
            URI(baseUrl).resolve(cleanRef).toString()
        } catch (_: Exception) {
            if (baseUrl.endsWith("/")) "$baseUrl$cleanRef"
            else baseUrl.substringBeforeLast('/') + "/" + cleanRef
        }
    }

    private fun queryOf(url: String): String {
        val idx = url.indexOf('?')
        return if (idx >= 0) url.substring(idx + 1).substringBefore('#') else ""
    }

    private fun appendQueryIfMissing(url: String, query: String): String {
        if (query.isBlank() || url.contains("?")) return url
        return "$url?$query"
    }
}
