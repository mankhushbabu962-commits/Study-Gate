package com.padhai.focusgate

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

object YouTubeGuard {

    enum class Result {
        ALLOW,
        BLOCK_SHORTS,
        BLOCK_NON_STUDY_VIDEO
    }

    data class EvalOutcome(
        val result: Result,
        val detectedTitle: String = "",
        val isOnWatchScreen: Boolean = false
    )

    val YOUTUBE_PACKAGES = setOf(
        "com.google.android.youtube",
        "app.revanced.android.youtube",
        "app.rvx.android.youtube",
        "com.vanced.android.youtube"
    )

    @Volatile
    private var activeStudySessionVerified = false

    @Volatile
    private var lastVerifiedStudyTitle = ""

    @Volatile
    private var lastVerifiedStudyMs = 0L

    @Volatile
    private var watchPageFirstSeenMs = 0L

    fun isYouTubePackage(pkg: String): Boolean = YOUTUBE_PACKAGES.contains(pkg)

    fun resetSession() {
        activeStudySessionVerified = false
        lastVerifiedStudyTitle = ""
        watchPageFirstSeenMs = 0L
    }

    // Active Shorts player view IDs only (NOT home-feed Shorts shelf thumbnails)
    private val shortsViewIds = listOf(
        "reel_recycler",
        "reel_watch_fragment_root",
        "reel_player_page_container",
        "reel_progress_bar",
        "reel_main_title",
        "reel_dyn_remix",
        "reel_player_underlay",
        "shorts_player",
        "reel_vod_link",
        "reel_player_overlay",
        "reel_action_bar",
        "reel_pivot_button"
    )

    private val playerViewIds = listOf(
        "watch_player",
        "player_view",
        "watch_while_time_bar_view",
        "player_fragment_container",
        "player_control_play_pause_replay_button",
        "time_bar",
        "fullscreen_button"
    )

    private val watchMetadataViewIds = listOf(
        "watch_metadata_cards",
        "video_metadata_layout",
        "watch_while_time_bar_view",
        "video_title"
    )

    // Subtrees to skip when collecting video metadata so ads, comments, or related videos
    // never falsely trigger entertainment blocking on a legit study lecture!
    private val excludedSubtreeIds = listOf(
        "engagement_panel",
        "comment",
        "related",
        "watch_next",
        "ad_badge",
        "sponsored",
        "promoted",
        "infeed_ad",
        "player_overflow"
    )

    private val ignoredUiStrings = setOf(
        "subscribe", "subscribed", "share", "remix", "download", "clip", "save", "thanks",
        "report", "comments", "comment", "autoplay", "learn more", "ad", "sponsored",
        "next video", "previous video", "pause video", "play video", "enter fullscreen",
        "exit fullscreen", "more actions", "minimize", "collapse", "captions", "settings",
        "सदस्यता लें", "सदस्यता ली गई", "शेयर करें", "डाउनलोड करें", "सेव करें",
        "टिप्पणियां", "ज़्यादा जानें", "वीडियो रोकें", "वीडियो चलाएं"
    )

    private val englishStudyRegex = Regex(
        "\\b(" +
            "class\\s*(?:[5-9]|1[0-2])|std\\s*(?:[5-9]|1[0-2])|(?:8|9|10|11|12)th|matric|intermediate|" +
            "bseb|bihar\\s*board|cbse|ncert|icse|up\\s*board|jac\\s*board|rbse|mp\\s*board|board\\s*exam|" +
            "model\\s*paper|question\\s*bank|sample\\s*paper|previous\\s*year|pyq|pyqs|vvi|mvvi|mcq|mcqs|objective|subjective|syllabus|" +
            "jee|neet|upsc|bpsc|ssc|cgl|chsl|mts|ntpc|rrb|ibps|nda|cds|cuet|gate|iit|aiims|ctet|stet|tet|daroga|" +
            "mock\\s*test|test\\s*series|exam\\s*prep|revision|one\\s*shot|oneshot|marathon|topper|toppers|" +
            "math|maths|mathematics|algebra|geometry|trigonometry|calculus|mensuration|statistics|probability|" +
            "quadratic|polynomial|arithmetic|fraction|percentage|ratio|theorem|formula|formulas|equation|numerical|derivation|" +
            "science|physics|chemistry|biology|botany|zoology|anatomy|organic|inorganic|thermodynamics|optics|electricity|" +
            "history|geography|polity|civics|economics|social\\s*science|sst|constitution|computer\\s*science|" +
            "sanskrit|grammar|hindi\\s*grammar|english\\s*grammar|vocabulary|tense|translation|essay|accountancy|commerce|business\\s*studies|" +
            "general\\s*knowledge|current\\s*affairs|reasoning|aptitude|gk|gs|" +
            "coding|programming|python|java|kotlin|javascript|typescript|html|css|react|flutter|android\\s*dev|" +
            "web\\s*dev|sql|dsa|data\\s*structure|algorithm|machine\\s*learning|excel\\s*tutorial|tally|github|tutorial|course|" +
            "chapter\\s*\\d*|lesson\\s*\\d*|lecture\\s*\\d*|lec\\s*\\d+|exercise\\s*\\d*|ex\\s*\\d+\\.\\d+|" +
            "solutions?|definition|concept|diagram|experiment|notes|handwritten|explained|explanation|summary|" +
            "study|studying|education|educational|academy|classes|coaching|institute|school|college|university|" +
            "physics\\s*wallah|physicswallah|alakh\\s*pandey|khan\\s*sir|khansir|khan\\s*gs|target\\s*board|disha\\s*online|ask\\s*class|" +
            "sr\\s*classes|pankaj\\s*study|dear\\s*sir|magnet\\s*brains|vedantu|unacademy|byju|allen|aakash|" +
            "drishti|vikas\\s*divyakirti|ojha\\s*sir|rojgar\\s*with\\s*ankit|utkarsh|exampur|study\\s*iq|" +
            "apna\\s*college|apnacollege|codewithharry|code\\s*with\\s*harry|chai\\s*aur\\s*code|nptel|padhai|doubtnut|" +
            "science\\s*and\\s*fun|ashu\\s*sir|next\\s*toppers|prashant\\s*kirad|shobhit\\s*nirwan|" +
            "digraj\\s*singh|shipra\\s*mishra|rakesh\\s*yadav|gagan\\s*pratap|aditya\\s*ranjan|neetu\\s*mam|" +
            "bhagavad\\s*gita|book\\s*summary|h2o|co2|ph\\s*scale" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val hindiStudyKeywords = listOf(
        "कक्षा", "मैट्रिक", "इंटरमीडिएट", "बिहार बोर्ड", "बोर्ड परीक्षा", "बोर्ड एग्जाम",
        "मॉडल पेपर", "प्रश्न बैंक", "ऑब्जेक्टिव", "सब्जेक्टिव", "सिलेबस", "पिछले वर्ष",
        "परीक्षा", "तैयारी", "टॉपर", "रिवीजन", "मैराथन", "महामैराथन",
        "गणित", "बीजगणित", "ज्यामिति", "त्रिकोणमिति", "अवकलन", "समाकलन", "क्षेत्रमिति",
        "सांख्यिकी", "प्रायिकता", "द्विघात", "बहुपद", "अंकगणित", "प्रतिशत",
        "विज्ञान", "भौतिकी", "भौतिक विज्ञान", "रसायन", "जीव विज्ञान", "आवर्त सारणी", "विद्युत धारा",
        "इतिहास", "भूगोल", "राजनीति शास्त्र", "नागरिक शास्त्र", "अर्थशास्त्र", "सामाजिक विज्ञान",
        "हिंदी व्याकरण", "संस्कृत", "व्याकरण", "समास", "संधि", "अलंकार", "निबंध", "गोधूलि", "वर्णिका",
        "वाणिज्य", "सामान्य ज्ञान", "करंट अफेयर्स", "रीजनिंग", "संविधान", "मानचित्र",
        "कंप्यूटर", "कोडिंग", "कोर्स", "अध्याय", "प्रश्नावली", "लेक्चर", "सूत्र", "प्रमेय",
        "समीकरण", "परिभाषा", "चित्र सहित", "नोट्स", "व्याख्या", "समझाया", "पढ़ाई", "कोचिंग", "क्लासेस",
        "महत्वपूर्ण प्रश्न", "प्रश्न उत्तर", "सारांश", "रामायण", "महाभारत", "भगवद गीता", "उपनिषद", "चाणक्य"
    )

    // Strong unambiguous entertainment terms (always block even if mixed with study tags)
    private val hardEntertainmentRegex = Regex(
        "\\b(" +
            "official\\s*video|music\\s*video|full\\s*song|dj\\s*remix|bhojpuri\\s*song|" +
            "full\\s*movie|hindi\\s*dubbed|south\\s*movie|bhojpuri\\s*movie|web\\s*series|" +
            "daily\\s*vlog|prank|pranks|roast|standup|stand\\s*up|mukbang|" +
            "gameplay|bgmi|pubg|free\\s*fire|gta\\s*5|gta\\s*v|minecraft|valorant|fortnite|" +
            "ipl|cricket\\s*match|wwe|smackdown|bigg\\s*boss|kapil\\s*sharma|tmkoc|taarak\\s*mehta|" +
            "motu\\s*patlu|doraemon|shinchan|chhota\\s*bheem|" +
            "t-series|zee\\s*music|sony\\s*music|saregama|wave\\s*music|khesari|pawan\\s*singh|shilpi\\s*raj|" +
            "carryminati|round2hell|bb\\s*ki\\s*vines|ashish\\s*chanchlani|harsh\\s*beniwal|elvish\\s*yadav|" +
            "fukra\\s*insaan|triggered\\s*insaan|sourav\\s*joshi|mrbeast|mr\\s*beast|crazy\\s*xyz|mr\\s*indian\\s*hacker|" +
            "techno\\s*gamerz|total\\s*gaming|ajju\\s*bhai" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    // Softer entertainment terms (blocked unless primary title is clearly a verified study lecture)
    private val softEntertainmentRegex = Regex(
        "\\b(" +
            "song|songs|mashup|lofi|movie|trailer|teaser|serial|vlog|vlogs|" +
            "comedy|funny|meme|memes|gaming|highlights|cartoon|anime|arijit" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val hindiEntertainmentKeywords = listOf(
        "गाना", "भोजपुरी गाना", "नया गाना", "सॉन्ग", "डांस वीडियो", "मूवी", "फिल्म", "वेब सीरीज",
        "सीरियल", "व्लॉग", "डेली ब्लॉग", "प्रैंक", "कॉमेडी", "मजेदार", "रोस्ट", "मीम",
        "गेमिंग", "कार्टून", "हाइलाइट्स", "क्रिकेट मैच", "मस्ती", "ट्रेलर", "डायलॉग"
    )

    private val mathSymbolRegex = Regex("[²³√πθΩ∫∑]")

    private val noiseStatsRegex = Regex(
        "^([0-9.,kmb]+\\s*(views|likes|watching|subscribers|sub|k\\s*views|m\\s*views|lakh\\s*views|डिस्लाइक|व्यूज़|लाइक|लाख|करोड़|हज़ार)|" +
            "[0-9]+:[0-9]{2}(?::[0-9]{2})?|" +
            "[0-9]+\\s*(sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|day|days|week|weeks|month|months|year|years|सेकंड|मिनट|घंट|दिन|सप्ताह|महीने|साल).*(ago|पहले))",
        RegexOption.IGNORE_CASE
    )

    fun evaluate(root: AccessibilityNodeInfo?, screenHeightPx: Int): EvalOutcome {
        if (root == null) return EvalOutcome(Result.ALLOW, isOnWatchScreen = false)

        val safeScreenH = if (screenHeightPx > 400) screenHeightPx else 2000
        var isShortsDetected = false
        var hasActiveLargePlayer = false
        var hasMetadataLayout = false
        var hasWatchMetadataUi = false
        var hasFullscreenPlayer = false
        var hasSearchEditBox = false
        var playerBottomY = 0

        val primaryMetaTexts = mutableListOf<String>()
        var nodeCount = 0
        val tmpRect = Rect()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int, inExcludedSubtree: Boolean) {
            if (node == null || depth > 24 || nodeCount > 360) return
            nodeCount++

            val visible = try { node.isVisibleToUser } catch (_: Exception) { true }
            val viewId = node.viewIdResourceName?.lowercase(Locale.ROOT) ?: ""

            if (visible && viewId.isNotEmpty()) {
                for (sid in shortsViewIds) {
                    if (viewId.contains(sid)) {
                        isShortsDetected = true
                        return
                    }
                }
                if (viewId.contains("search_edit_text")) {
                    hasSearchEditBox = true
                }
                for (mid in watchMetadataViewIds) {
                    if (viewId.contains(mid)) {
                        hasMetadataLayout = true
                        break
                    }
                }
            }

            val nextExcluded = inExcludedSubtree ||
                (viewId.isNotEmpty() && excludedSubtreeIds.any { viewId.contains(it) })

            val txt = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()

            if (visible && (
                desc.equals("Remix this Short", ignoreCase = true) ||
                desc.equals("Pause Short", ignoreCase = true) ||
                desc.equals("Play Short", ignoreCase = true) ||
                desc.startsWith("Like this short", ignoreCase = true) ||
                desc.startsWith("Dislike this short", ignoreCase = true) ||
                desc.equals("Next Short", ignoreCase = true) ||
                desc.equals("Previous Short", ignoreCase = true) ||
                desc.contains("comments for this Short", ignoreCase = true) ||
                desc.contains("शॉर्ट रीमिक्स", ignoreCase = true) ||
                desc.contains("शॉर्ट वीडियो रोकें", ignoreCase = true) ||
                desc.contains("शॉर्ट चलाएं", ignoreCase = true)
            )) {
                isShortsDetected = true
                return
            }

            if (visible) {
                node.getBoundsInScreen(tmpRect)
                val h = tmpRect.height()
                val w = tmpRect.width()

                if (viewId.isNotEmpty()) {
                    for (pid in playerViewIds) {
                        if (viewId.contains(pid) && h >= 200 && w >= 280) {
                            hasActiveLargePlayer = true
                            if (tmpRect.bottom > playerBottomY && tmpRect.bottom < (safeScreenH * 0.72f).toInt()) {
                                playerBottomY = tmpRect.bottom
                            }
                            break
                        }
                    }
                }

                if (desc.equals("Exit fullscreen", ignoreCase = true) ||
                    desc.contains("पूर्ण स्क्रीन से बाहर", ignoreCase = true)
                ) {
                    hasFullscreenPlayer = true
                    hasActiveLargePlayer = true
                }

                if (tmpRect.top < (safeScreenH * 0.72f).toInt()) {
                    if (txt.equals("Subscribe", ignoreCase = true) ||
                        txt.equals("Subscribed", ignoreCase = true) ||
                        txt.equals("सदस्यता लें", ignoreCase = true) ||
                        txt.equals("सदस्यता ली गई", ignoreCase = true) ||
                        desc.startsWith("like this video", ignoreCase = true) ||
                        desc.startsWith("Dislike this video", ignoreCase = true) ||
                        desc.equals("Enter fullscreen", ignoreCase = true) ||
                        desc.equals("Pause video", ignoreCase = true) ||
                        desc.equals("Play video", ignoreCase = true) ||
                        desc.contains("वीडियो रोकें", ignoreCase = true) ||
                        desc.contains("वीडियो चलाएं", ignoreCase = true)
                    ) {
                        hasWatchMetadataUi = true
                    }
                }

                if (!nextExcluded) {
                    val maxMetaY = if (playerBottomY > 180) {
                        (playerBottomY + (safeScreenH * 0.22f).toInt()).coerceAtMost((safeScreenH * 0.60f).toInt())
                    } else {
                        (safeScreenH * 0.52f).toInt()
                    }

                    if (tmpRect.top >= 0 && tmpRect.bottom <= maxMetaY && primaryMetaTexts.size < 25) {
                        if (txt.length >= 4 && !ignoredUiStrings.contains(txt.lowercase(Locale.ROOT))) {
                            primaryMetaTexts.add(txt)
                        }
                        if (txt.isEmpty() && desc.length >= 8 &&
                            !ignoredUiStrings.contains(desc.lowercase(Locale.ROOT)) &&
                            !desc.startsWith("Navigate up", ignoreCase = true) &&
                            !desc.startsWith("Go to channel", ignoreCase = true) &&
                            !desc.startsWith("Expand", ignoreCase = true)
                        ) {
                            primaryMetaTexts.add(desc)
                        }
                    }
                }
            }

            for (i in 0 until node.childCount) {
                if (isShortsDetected) return
                traverse(node.getChild(i), depth + 1, nextExcluded)
            }
        }

        traverse(root, 0, inExcludedSubtree = false)

        // 1. YouTube Shorts -> INSTANT block!
        if (isShortsDetected) {
            resetSession()
            return EvalOutcome(Result.BLOCK_SHORTS, isOnWatchScreen = true)
        }

        // 2. Typing in Search -> ALLOW & reset watch session!
        if (hasSearchEditBox) {
            resetSession()
            return EvalOutcome(Result.ALLOW, isOnWatchScreen = false)
        }

        // Require actual watch metadata UI / layout or fullscreen to avoid blocking Home/Search inline previews
        val isWatchScreen = hasFullscreenPlayer || (hasActiveLargePlayer && (hasWatchMetadataUi || hasMetadataLayout))

        if (!isWatchScreen) {
            resetSession()
            return EvalOutcome(Result.ALLOW, isOnWatchScreen = false)
        }

        val now = System.currentTimeMillis()
        if (watchPageFirstSeenMs == 0L) {
            watchPageFirstSeenMs = now
        }

        val cleanCandidates = primaryMetaTexts
            .map { it.trim() }
            .filter { it.length >= 4 && !noiseStatsRegex.matches(it) }
        val primaryTitleArea = cleanCandidates.take(4).joinToString(" ")
        val primaryTitleLower = primaryTitleArea.lowercase(Locale.ROOT)
        val combined = primaryMetaTexts.joinToString(" ")
        val combinedLower = combined.lowercase(Locale.ROOT)
        val displayTitle = cleanCandidates.firstOrNull { it.length >= 6 }?.take(64) ?: ""

        val hasStudySignal = mathSymbolRegex.containsMatchIn(combined) ||
            englishStudyRegex.containsMatchIn(combinedLower) ||
            hindiStudyKeywords.any { combinedLower.contains(it) }

        // 3. Entertainment Override checked on PRIMARY video metadata area (NOT ads/comments/related videos!)
        val hasHardEnt = hardEntertainmentRegex.containsMatchIn(primaryTitleLower)
        val hasSoftEnt = softEntertainmentRegex.containsMatchIn(primaryTitleLower) ||
            hindiEntertainmentKeywords.any { primaryTitleLower.contains(it) }

        if (hasHardEnt || (hasSoftEnt && !hasStudySignal)) {
            activeStudySessionVerified = false
            return EvalOutcome(Result.BLOCK_NON_STUDY_VIDEO, displayTitle, isOnWatchScreen = true)
        }

        // 4. Verified Study Signal -> ALLOW & lock in study session so taps/comments/fullscreen NEVER flicker!
        if (hasStudySignal) {
            activeStudySessionVerified = true
            if (displayTitle.isNotBlank()) lastVerifiedStudyTitle = displayTitle
            lastVerifiedStudyMs = now
            return EvalOutcome(Result.ALLOW, displayTitle, isOnWatchScreen = true)
        }

        // 5. Ongoing verified study video: if user tapped screen, hid controls, scrolled comments, or went fullscreen
        //    WITHOUT switching to a brand-new unrelated video title -> keep ALLOW smoothly (ZERO flicker!)
        if (activeStudySessionVerified && (now - lastVerifiedStudyMs) < 3_600_000L) {
            val normCur = displayTitle.lowercase(Locale.ROOT).trim()
            val normPrev = lastVerifiedStudyTitle.lowercase(Locale.ROOT).trim()
            val cmpLen = minOf(12, normCur.length, normPrev.length)
            val switchedToDifferentTitle = normCur.length >= 6 &&
                normPrev.length >= 6 &&
                cmpLen >= 6 &&
                !normCur.contains(normPrev.take(cmpLen)) &&
                !normPrev.contains(normCur.take(cmpLen)) &&
                !combinedLower.contains(normPrev.take(cmpLen))
            if (!switchedToDifferentTitle) {
                return EvalOutcome(Result.ALLOW, lastVerifiedStudyTitle, isOnWatchScreen = true)
            } else {
                // User clicked a different non-study video -> re-evaluate and block!
                activeStudySessionVerified = false
            }
        }

        // 6. Very brief loading grace (250ms) ONLY if title hasn't appeared yet
        if (combined.length < 8 && (now - watchPageFirstSeenMs) < 250L) {
            return EvalOutcome(Result.ALLOW, isOnWatchScreen = true)
        }

        // 7. STRICT STUDY-ONLY DEFAULT: Watch player open with zero study signals -> BLOCK!
        return EvalOutcome(Result.BLOCK_NON_STUDY_VIDEO, displayTitle, isOnWatchScreen = true)
    }
}
