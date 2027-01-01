package com.padhai.focusgate

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * FocusGate — YouTube study-only guard (v16 + audit fixes):
 *  1. Detects watch screen from several independent signals (player/surface, metadata layout,
 *     action row including Hindi "सदस्य बनें", seek bar, fullscreen, miniplayer).
 *  2. Prefers explicit title/channel view IDs and skips hashtags/duration badges so banners
 *     cannot steal the primary title slot.
 *  3. Detects short title changes (>= 2 chars, e.g. "LOL") during an active study session
 *     so short-titled non-study videos cannot piggyback on an earlier lecture.
 */
object YouTubeGuard {

    enum class Result {
        ALLOW,
        BLOCK_SHORTS,
        BLOCK_NON_STUDY_VIDEO
    }

    data class EvalOutcome(
        val result: Result,
        val detectedTitle: String = "",
        val isOnWatchScreen: Boolean = false,
        /** True only when the currently playing video itself verified as study. */
        val verifiedStudy: Boolean = false
    )

    val YOUTUBE_PACKAGES = setOf(
        "com.google.android.youtube",
        "app.revanced.android.youtube",
        "app.rvx.android.youtube"
    )

    @Volatile
    private var activeStudySessionVerified = false

    @Volatile
    private var lastVerifiedStudyTitle = ""

    @Volatile
    private var watchPageFirstSeenMs = 0L

    fun isYouTubePackage(pkg: String): Boolean = YOUTUBE_PACKAGES.contains(pkg)

    fun resetSession() {
        activeStudySessionVerified = false
        lastVerifiedStudyTitle = ""
        watchPageFirstSeenMs = 0L
    }

    private val shortsPlayerViewIds = listOf(
        "reel_watch_fragment_root",
        "reel_player_page_container",
        "reel_player_overlay",
        "reel_player_underlay",
        "reel_action_bar",
        "shorts_player",
        "reel_player"
    )

    private val playerViewIds = listOf(
        "watch_player",
        "player_view",
        "player_fragment_container",
        "player_container",
        "watch_while_player",
        "inline_player",
        "video_player",
        "player_control_play_pause_replay_button"
    )

    private val seekBarViewIds = listOf(
        "watch_while_time_bar_view",
        "time_bar",
        "seek_bar",
        "player_seek_bar"
    )

    private val watchMetadataViewIds = listOf(
        "watch_metadata_cards",
        "watch_metadata",
        "video_metadata_layout",
        "video_metadata",
        "metadata_layout",
        "watch_panel",
        "video_title",
        "title_layout",
        "channel_name",
        "owner_name",
        "subscribe_button",
        "like_button",
        "dislike_button",
        "share_button",
        "download_button",
        "save_button",
        "comments_entry_point",
        "comment_entry_point"
    )

    private val excludedSubtreeIds = listOf(
        "engagement_panel",
        "comment",
        "related",
        "watch_next",
        "ad_slot",
        "sponsored",
        "promoted",
        "infeed_ad",
        "player_overflow",
        "description"
    )

    private val noiseStatsRegex = Regex(
        """^([0-9.,kmb]+\s*(views|likes|watching|subscribers|subs|k\s*views|m\s*views|lakh\s*views|व्यूज़|व्यूज|लाइक|लाख|करोड़|हज़ार|सब्सक्राइबर).*|""" +
            """[0-9]+:[0-9]{2}(:[0-9]{2})?(\s*/\s*[0-9]+:[0-9]{2}(:[0-9]{2})?)?|""" +
            """[0-9]+\s*(sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|day|days|week|weeks|month|months|year|years|सेकंड|मिनट|घंट|दिन|सप्ताह|महीने|साल).*(ago|पहले).*|""" +
            """@\S+|.*\bviews?\b.*\bago\b.*|.*व्यू.*पहले.*)$""",
        RegexOption.IGNORE_CASE
    )

    private val uiLabels = setOf(
        "subscribe", "subscribed", "join", "share", "remix", "download", "clip", "save",
        "thanks", "report", "comments", "comment", "autoplay", "learn more", "ad",
        "sponsored", "premium", "home", "shorts", "subscriptions", "you", "library",
        "create", "search", "notifications", "trending", "music", "gaming", "news",
        "live", "podcasts", "all", "new", "more", "less", "show more", "show less",
        "सदस्य बनें", "सदस्य बने", "सदस्यता लें", "सदस्यता ली गई", "शेयर करें", "शेयर",
        "डाउनलोड करें", "डाउनलोड", "सेव करें", "सेव", "टिप्पणियां", "टिप्पणियाँ",
        "ज़्यादा जानें", "होम पेज", "होम", "सदस्यता", "संगीत", "लाइव", "पॉडकास्ट",
        "नया", "और देखें", "खोजें", "आप", "बनाएं", "बनाएँ"
    )

    private data class NodeSnap(
        val text: String,
        val desc: String,
        val viewId: String,
        val className: String,
        val bounds: Rect,
        val excluded: Boolean
    )

    fun evaluate(
        root: AccessibilityNodeInfo?,
        screenHeightPx: Int,
        screenWidthPx: Int = 0
    ): EvalOutcome {
        if (root == null) return EvalOutcome(Result.ALLOW, isOnWatchScreen = false)

        val screenH = if (screenHeightPx > 400) screenHeightPx else 2000
        val rootBounds = Rect().also { try { root.getBoundsInScreen(it) } catch (_: Exception) {} }
        val screenW = when {
            screenWidthPx > 200 -> screenWidthPx
            rootBounds.width() > 200 -> rootBounds.width()
            else -> (screenH * 9) / 16
        }

        val snaps = mutableListOf<NodeSnap>()
        var nodeCount = 0
        val tmpRect = Rect()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int, inExcludedSubtree: Boolean) {
            if (node == null || depth > 32 || nodeCount > 800) return
            nodeCount++

            val viewId = node.viewIdResourceName?.lowercase(Locale.ROOT) ?: ""
            val excluded = inExcludedSubtree ||
                (viewId.isNotEmpty() && excludedSubtreeIds.any { viewId.contains(it) })

            val visible = try { node.isVisibleToUser } catch (_: Exception) { true }
            if (visible) {
                node.getBoundsInScreen(tmpRect)
                val onScreen = tmpRect.width() > 0 && tmpRect.height() > 0 &&
                    tmpRect.bottom > 0 && tmpRect.top < screenH &&
                    tmpRect.right > 0 && tmpRect.left < screenW
                if (onScreen) {
                    snaps.add(
                        NodeSnap(
                            text = node.text?.toString()?.trim().orEmpty(),
                            desc = node.contentDescription?.toString()?.trim().orEmpty(),
                            viewId = viewId,
                            className = node.className?.toString()?.lowercase(Locale.ROOT) ?: "",
                            bounds = Rect(tmpRect),
                            excluded = excluded
                        )
                    )
                }
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChild(i), depth + 1, excluded)
            }
        }
        traverse(root, 0, inExcludedSubtree = false)

        // 1. Shorts player -> instant block
        val isShorts = snaps.any { s ->
            val tallPlayer = s.bounds.height() > (screenH * 0.45f).toInt()
            val idHit = tallPlayer && shortsPlayerViewIds.any { s.viewId.contains(it) }
            val d = s.desc.lowercase(Locale.ROOT)
            val descHit =
                d == "remix this short" || d == "pause short" || d == "play short" ||
                    d.startsWith("like this short") || d.startsWith("dislike this short") ||
                    d.contains("comments for this short") ||
                    (d.contains("शॉर्ट") && (
                        d.contains("पसंद") || d.contains("टिप्पणी") ||
                            d.contains("रोकें") || d.contains("चलाएं") || d.contains("रीमिक्स")
                        ))
            idHit || descHit
        }
        if (isShorts) {
            resetSession()
            return EvalOutcome(Result.BLOCK_SHORTS, isOnWatchScreen = true)
        }

        // 2. Watch-screen detection from independent signals
        var hasPlayerId = false
        var hasLargeSurface = false
        var hasMetadataId = false
        var hasSeekBar = false
        var hasFullscreen = false
        var hasSearchBox = false
        var playerBottomY = 0
        val actionCategories = mutableSetOf<String>()
        var bottomNavCount = 0
        var miniplayerBounds: Rect? = null

        for (s in snaps) {
            val h = s.bounds.height()
            val w = s.bounds.width()
            val top = s.bounds.top

            if (s.viewId.isNotEmpty()) {
                if (playerViewIds.any { s.viewId.contains(it) } && h >= 160 && w >= 260) {
                    hasPlayerId = true
                    if (h <= (screenH * 0.45f).toInt() &&
                        s.bounds.bottom in 1 until (screenH * 0.75f).toInt()
                    ) {
                        playerBottomY = maxOf(playerBottomY, s.bounds.bottom)
                    }
                }
                if (seekBarViewIds.any { s.viewId.contains(it) }) hasSeekBar = true
                if (watchMetadataViewIds.any { s.viewId.contains(it) }) hasMetadataId = true
                if (s.viewId.contains("search_edit_text")) hasSearchBox = true
            }

            if ((s.className.contains("surfaceview") || s.className.contains("textureview") ||
                    s.className.contains("videoview")) &&
                w >= (screenW * 0.75f).toInt() &&
                h >= (screenH * 0.16f).toInt() && h <= (screenH * 0.65f).toInt() &&
                top < (screenH * 0.35f).toInt()
            ) {
                hasLargeSurface = true
                if (h <= (screenH * 0.45f).toInt() &&
                    s.bounds.bottom in 1 until (screenH * 0.75f).toInt()
                ) {
                    playerBottomY = maxOf(playerBottomY, s.bounds.bottom)
                }
            }

            if ((s.viewId.contains("miniplayer") || s.viewId.contains("mini_player")) &&
                h in 80..(screenH * 0.30f).toInt() && w >= (screenW * 0.55f).toInt()
            ) {
                miniplayerBounds = Rect(s.bounds)
            }

            if (s.className.contains("seekbar") && top < (screenH * 0.60f).toInt()) {
                hasSeekBar = true
            }

            val label = s.text.lowercase(Locale.ROOT)
            val d = s.desc.lowercase(Locale.ROOT)
            val inUpperArea = top < (screenH * 0.72f).toInt()

            if (d == "exit fullscreen" || d.contains("पूर्ण स्क्रीन से बाहर")) {
                hasFullscreen = true
            }
            if (inUpperArea) {
                when {
                    label in setOf(
                        "subscribe", "subscribed", "सदस्य बनें", "सदस्य बने",
                        "सदस्यता लें", "सदस्यता ली गई"
                    ) || d.startsWith("subscribe to") || d.startsWith("unsubscribe") ->
                        actionCategories.add("subscribe")
                    d.startsWith("like this video") || d.startsWith("dislike this video") ||
                        (d.contains("वीडियो") && (d.contains("पसंद") || d.contains("नापसंद"))) ->
                        actionCategories.add("like")
                    label == "share" || label == "शेयर करें" || label == "शेयर" ||
                        d == "share" || d.startsWith("share this video") ->
                        actionCategories.add("share")
                    label == "download" || label == "डाउनलोड करें" || label == "डाउनलोड" ->
                        actionCategories.add("download")
                    label == "save" || label == "सेव करें" || label == "सेव" ||
                        label == "clip" || label == "thanks" || label == "join" ->
                        actionCategories.add("save")
                    label.startsWith("comments") || label.startsWith("टिप्पण") ||
                        (d.contains("comments") && d.contains("video")) ->
                        actionCategories.add("comments")
                    d == "pause video" || d == "play video" ||
                        d.contains("वीडियो रोकें") || d.contains("वीडियो चलाएं") ||
                        d == "enter fullscreen" || d.contains("पूर्ण स्क्रीन में") ->
                        actionCategories.add("controls")
                }
            }

            if (top > (screenH * 0.86f).toInt()) {
                val navLabel = label.ifBlank { d }
                if (navLabel in setOf(
                        "home", "shorts", "subscriptions", "you", "library", "create",
                        "होम", "होम पेज", "सदस्यता", "आप", "बनाएं", "बनाएँ"
                    )
                ) {
                    bottomNavCount++
                }
            }
        }

        var score = 0
        if (hasPlayerId) score += 3
        if (hasLargeSurface) score += 2
        if (hasMetadataId) score += 2
        if (hasSeekBar) score += 2
        score += when {
            actionCategories.size >= 3 -> 3
            actionCategories.size == 2 -> 2
            actionCategories.size == 1 -> 1
            else -> 0
        }
        if (actionCategories.contains("subscribe")) score += 1

        val hasActionRow = actionCategories.size >= 2
        var isWatchScreen = hasFullscreen || score >= 5 ||
            (hasPlayerId && hasActionRow) ||
            (hasLargeSurface && hasActionRow && hasMetadataId) ||
            (hasMetadataId && actionCategories.size >= 3)

        if (bottomNavCount >= 3 && !(actionCategories.contains("subscribe") && actionCategories.size >= 3)) {
            isWatchScreen = false
        }
        if (hasSearchBox && !hasPlayerId && !hasFullscreen) {
            isWatchScreen = false
        }
        if (miniplayerBounds != null) {
            isWatchScreen = true
        }

        if (!isWatchScreen) {
            resetSession()
            return EvalOutcome(Result.ALLOW, isOnWatchScreen = false)
        }

        // 3. Title + channel: prefer explicit title/channel IDs below the player, ignore hashtags & timers
        val now = System.currentTimeMillis()
        if (watchPageFirstSeenMs == 0L) watchPageFirstSeenMs = now

        val titleTopMin = if (miniplayerBounds != null) {
            (miniplayerBounds.top - 10).coerceAtLeast(0)
        } else if (playerBottomY > 120) {
            (playerBottomY - (screenH * 0.02f).toInt()).coerceAtLeast(0)
        } else {
            (screenH * 0.10f).toInt()
        }
        val titleTopMax = if (miniplayerBounds != null) {
            miniplayerBounds.bottom + 10
        } else {
            (screenH * 0.68f).toInt()
        }

        fun isTitleCandidate(raw: String, minLen: Int = 6): Boolean {
            val t = raw.trim()
            if (t.length < minLen) return false
            val low = t.lowercase(Locale.ROOT)
            if (low in uiLabels) return false
            if (low.startsWith("http") || t.startsWith("#")) return false
            if (noiseStatsRegex.matches(t)) return false
            if (t.all { it.isDigit() || it == ':' || it == '/' || it == ' ' || it == '.' || it == ',' }) return false
            return true
        }

        val regionSnaps = snaps
            .filter { !it.excluded && it.bounds.top in titleTopMin..titleTopMax }
            .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))

        val idTitleTexts = regionSnaps
            .filter { it.viewId.contains("video_title") || it.viewId.contains("channel_name") || it.viewId.contains("owner_name") }
            .map { it.text.ifBlank { it.desc } }
            .filter { isTitleCandidate(it, minLen = 2) }
            .distinct()

        val textCandidates = regionSnaps
            .map { it.text }
            .filter { isTitleCandidate(it, minLen = 6) }
            .distinct()

        val candidates = when {
            idTitleTexts.isNotEmpty() -> idTitleTexts
            textCandidates.isNotEmpty() -> textCandidates
            else -> regionSnaps
                .map { it.desc }
                .filter { it.length >= 12 && isTitleCandidate(it, minLen = 12) }
                .distinct()
        }

        // Also capture short visible title (>= 2 chars) at the top metadata slot so switching to a
        // 3-4 letter non-study video (e.g. "LOL", "Cat!") still invalidates the old study session!
        val shortBadges = setOf("hd", "4k", "cc", "vr", "sd", "2k", "8k", "hdr", "ad")
        val firstShortTitle = regionSnaps
            .firstOrNull {
                val t = it.text.trim()
                val low = t.lowercase(Locale.ROOT)
                isTitleCandidate(t, minLen = 2) && t.length < 6 &&
                    low !in shortBadges && t.any { ch -> ch.isLetter() }
            }
            ?.text
            .orEmpty()

        val title = candidates.firstOrNull().orEmpty()
        val effectiveTitle = title.ifBlank { firstShortTitle }
        val classifyText = candidates.take(2).joinToString(" ").ifBlank { firstShortTitle }
        val displayTitle = effectiveTitle.take(72)

        // 4. Ongoing verified study video (fullscreen, comments, taps)
        if (activeStudySessionVerified) {
            if (effectiveTitle.isBlank() || titlesMatch(effectiveTitle, lastVerifiedStudyTitle)) {
                return EvalOutcome(
                    Result.ALLOW, lastVerifiedStudyTitle,
                    isOnWatchScreen = true, verifiedStudy = true
                )
            }
            activeStudySessionVerified = false
            lastVerifiedStudyTitle = ""
            watchPageFirstSeenMs = now
        }

        if (effectiveTitle.isBlank()) {
            return if (now - watchPageFirstSeenMs < 700L) {
                EvalOutcome(Result.ALLOW, isOnWatchScreen = true)
            } else {
                EvalOutcome(Result.BLOCK_NON_STUDY_VIDEO, isOnWatchScreen = true)
            }
        }

        // 5. Strict study-only classification (title + channel only)
        if (YouTubeClassifier.isStudyAllowed(classifyText)) {
            activeStudySessionVerified = true
            lastVerifiedStudyTitle = effectiveTitle
            return EvalOutcome(
                Result.ALLOW, displayTitle,
                isOnWatchScreen = true, verifiedStudy = true
            )
        }

        return EvalOutcome(Result.BLOCK_NON_STUDY_VIDEO, displayTitle, isOnWatchScreen = true)
    }

    private fun titlesMatch(current: String, verified: String): Boolean {
        if (current.isBlank() || verified.isBlank()) return false
        val cur = current.lowercase(Locale.ROOT).trim()
        val ver = verified.lowercase(Locale.ROOT).trim()
        if (cur == ver) return true
        val minLen = minOf(24, cur.length, ver.length)
        if (minLen >= 6 && (cur.contains(ver.take(minLen)) || ver.contains(cur.take(minLen)))) return true
        val curTokens = cur.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()
        val verTokens = ver.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()
        if (curTokens.isEmpty() || verTokens.isEmpty()) return false
        val overlap = curTokens.intersect(verTokens).size
        return overlap.toDouble() / minOf(curTokens.size, verTokens.size) >= 0.6
    }
}
