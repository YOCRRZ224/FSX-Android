/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.extensions.normalizeForSearch
import kotlin.math.abs

enum class MatchConfidence {
    EXACT_ISRC,
    HIGH,
    MEDIUM,
    LOW,
    CANDIDATE_UNCERTAIN,
    REJECTED,
    UNVERIFIED,
}

data class TrackQuery(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long? = null,
    val isrc: String? = null,
)

data class TrackMatchResult(
    val candidate: RemoteTrack,
    val confidence: MatchConfidence,
    val score: Float,
    val reasons: List<String>,
)

/**
 * Deterministic metadata normalizer and candidate matcher that separates
 * verified matches from alternate versions (remixes, covers, live recordings,
 * slowed/sped-up edits, karaoke/instrumental versions).
 */
object TrackMatcher {

    private enum class VersionMarker(val pattern: Regex, val label: String) {
        REMIX(Regex("\\b(remix|rework|bootleg|edit|vip|club mix|dub)\\b"), "remix"),
        LIVE(Regex("\\b(live|concert|unplugged|session|tour)\\b"), "live"),
        COVER(Regex("\\b(cover|tribute|in the style of)\\b"), "cover"),
        ACOUSTIC(Regex("\\b(acoustic|piano version|stripped)\\b"), "acoustic"),
        INSTRUMENTAL(Regex("\\b(instrumental|karaoke|backing track|minus one)\\b"), "instrumental"),
        TEMPO_MOD(Regex("\\b(sped up|slowed|reverb|nightcore|8d|bass boosted)\\b"), "tempo_mod"),
    }

    private val VIDEO_NOISE_REGEX = Regex(
        "\\s*[\\[(](official\\s*(audio|video|music video|lyric video|visualizer)?|hd|hq|4k|lyrics?|audio)[)\\]]",
        RegexOption.IGNORE_CASE,
    )
    private val FEAT_SEGMENT_REGEX = Regex("\\s*[\\[(]?(feat\\.?|ft\\.?|featuring)\\s+[^\\])]+([)\\]]|$)", RegexOption.IGNORE_CASE)
    private val PUNCT_REGEX = Regex("[^a-z0-9\\s]")

    data class NormalizedTitle(
        val core: String,
        val markers: Set<String>,
    )

    fun normalizeTrackTitle(raw: String): NormalizedTitle {
        val noNoise = raw.normalizeForSearch()
            .replace(VIDEO_NOISE_REGEX, " ")
            .replace(FEAT_SEGMENT_REGEX, " ")
            .trim()
        val markers = VersionMarker.entries
            .filter { it.pattern.containsMatchIn(noNoise) }
            .map { it.label }
            .toSet()

        var stripped = noNoise
        VersionMarker.entries.forEach { marker ->
            stripped = stripped.replace(Regex("\\s*[\\[(][^\\])]*${marker.pattern.pattern}[^\\])]*[)\\]]"), " ")
                .replace(Regex("\\s+-\\s+.*${marker.pattern.pattern}.*$"), " ")
        }

        val core = stripped
            .replace(PUNCT_REGEX, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank {
                noNoise.replace(PUNCT_REGEX, " ").replace(Regex("\\s+"), " ").trim()
            }

        return NormalizedTitle(core = core, markers = markers)
    }

    fun normalizeArtist(raw: String): Set<String> {
        return raw.normalizeForSearch()
            .split(Regex("(,|&|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bx\\b|/)"))
            .map { it.replace(PUNCT_REGEX, " ").replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotBlank() }
            .toSet()
    }

    fun evaluate(query: TrackQuery, candidate: RemoteTrack): TrackMatchResult {
        val reasons = mutableListOf<String>()

        val queryIsrc = query.isrc?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        val candIsrc = candidate.isrc?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        if (queryIsrc != null && candIsrc != null) {
            if (queryIsrc == candIsrc) {
                reasons += "Exact ISRC match ($queryIsrc)"
                val enriched = candidate.copy(score = 1.0f, matchConfidence = MatchConfidence.EXACT_ISRC)
                return TrackMatchResult(enriched, MatchConfidence.EXACT_ISRC, 1.0f, reasons)
            } else {
                reasons += "ISRC mismatch ($candIsrc != $queryIsrc)"
                val enriched = candidate.copy(score = 0.05f, matchConfidence = MatchConfidence.REJECTED)
                return TrackMatchResult(enriched, MatchConfidence.REJECTED, 0.05f, reasons)
            }
        }

        val qTitle = normalizeTrackTitle(query.title)
        val cTitle = normalizeTrackTitle(candidate.title)
        val qArtists = normalizeArtist(query.artist)
        val cArtists = normalizeArtist(candidate.artist)

        val titleSimilarity = tokenJaccard(qTitle.core, cTitle.core)
        val artistSimilarity = artistOverlap(qArtists, cArtists)

        var score = (titleSimilarity * 0.55f) + (artistSimilarity * 0.35f)
        reasons += "Title overlap=${"%.2f".format(titleSimilarity)}, artist overlap=${"%.2f".format(artistSimilarity)}"

        // Alternate version protection: reject mismatches on remix/live/cover/karaoke/sped-up
        val unexpectedMarkers = cTitle.markers - qTitle.markers
        val missingMarkers = qTitle.markers - cTitle.markers
        val versionMismatch = unexpectedMarkers.isNotEmpty() || missingMarkers.isNotEmpty()
        if (unexpectedMarkers.isNotEmpty()) {
            score -= 0.45f
            reasons += "Unexpected version markers: ${unexpectedMarkers.joinToString()}"
        }
        if (missingMarkers.isNotEmpty()) {
            score -= 0.35f
            reasons += "Missing expected version markers: ${missingMarkers.joinToString()}"
        }

        // Duration check (within 3s bonus, >15s penalty)
        var largeDurationMismatch = false
        if (query.durationMs != null && candidate.duration != null && query.durationMs > 0 && candidate.duration > 0) {
            val deltaMs = abs(query.durationMs - candidate.duration)
            when {
                deltaMs <= 3_000L -> {
                    score += 0.10f
                    reasons += "Duration delta ${deltaMs}ms (close)"
                }
                deltaMs <= 10_000L -> {
                    score += 0.03f
                }
                deltaMs > 15_000L -> {
                    score -= 0.25f
                    largeDurationMismatch = true
                    reasons += "Duration delta ${deltaMs}ms (mismatch)"
                }
            }
        }

        // Album confirmation bonus
        if (!query.album.isNullOrBlank() && !candidate.album.isNullOrBlank()) {
            val albumSim = tokenJaccard(
                query.album.normalizeForSearch().replace(PUNCT_REGEX, " "),
                candidate.album.normalizeForSearch().replace(PUNCT_REGEX, " "),
            )
            if (albumSim >= 0.7f) {
                score += 0.05f
                reasons += "Album match"
            }
        }

        val clamped = score.coerceIn(0f, 1f)
        val confidence = when {
            titleSimilarity < 0.35f || artistSimilarity == 0f && qArtists.isNotEmpty() -> MatchConfidence.REJECTED
            versionMismatch && clamped < 0.7f -> MatchConfidence.REJECTED
            versionMismatch || largeDurationMismatch -> MatchConfidence.CANDIDATE_UNCERTAIN
            clamped >= 0.85f -> MatchConfidence.HIGH
            clamped >= 0.65f -> MatchConfidence.MEDIUM
            clamped >= 0.45f -> MatchConfidence.LOW
            else -> MatchConfidence.CANDIDATE_UNCERTAIN
        }

        val enriched = candidate.copy(score = clamped, matchConfidence = confidence)
        return TrackMatchResult(enriched, confidence, clamped, reasons)
    }

    fun rankAndFilter(
        query: TrackQuery,
        candidates: List<RemoteTrack>,
        includeUncertain: Boolean = true,
    ): List<TrackMatchResult> {
        return candidates
            .map { evaluate(query, it) }
            .filter { result ->
                result.confidence != MatchConfidence.REJECTED &&
                    (includeUncertain || result.confidence != MatchConfidence.CANDIDATE_UNCERTAIN)
            }
            .sortedWith(
                compareByDescending<TrackMatchResult> { it.confidence.ordinal == MatchConfidence.EXACT_ISRC.ordinal }
                    .thenByDescending { it.score }
                    .thenByDescending { it.candidate.canDownload }
            )
    }

    private fun tokenJaccard(a: String, b: String): Float {
        if (a.isBlank() || b.isBlank()) return 0f
        if (a == b) return 1f
        val tokensA = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotBlank() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        return intersection.toFloat() / union.toFloat()
    }

    private fun artistOverlap(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a.intersect(b).isNotEmpty()) {
            val common = a.intersect(b).size.toFloat()
            return (common / minOf(a.size, b.size).toFloat()).coerceIn(0f, 1f)
        }
        // Check partial substring match (e.g., primary artist containment)
        val hasPartial = a.any { qa -> b.any { ca -> qa.contains(ca) || ca.contains(qa) } }
        return if (hasPartial) 0.7f else 0f
    }
}
