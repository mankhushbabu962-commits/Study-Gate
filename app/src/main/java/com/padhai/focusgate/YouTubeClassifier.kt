package com.padhai.focusgate

import java.util.Locale

/**
 * Pure title/channel classification for the YouTube guard.
 * Kept free of Android APIs so it can be unit-tested on the JVM.
 *
 * A video is allowed only with a real study signal: board / class /
 * subject / exam / known teacher channel, or at least two weaker study
 * words. Generic tech/AI words (coding, tutorial, course) do not count.
 */
object YouTubeClassifier {

    // Strong study signals: enough on their own.
    private val strongStudyRegex = Regex(
        """\b(""" +
            """class\s*(?:[5-9]|1[0-2])|std\s*(?:[5-9]|1[0-2])|(?:8|9|10|11|12)th|matric|intermediate|""" +
            """bseb|bihar\s*board|cbse|ncert|icse|up\s*board|jac\s*board|rbse|mp\s*board|board\s*exam|""" +
            """model\s*paper|question\s*bank|sample\s*paper|previous\s*year|pyq|pyqs|vvi|mvvi|mcq|mcqs|""" +
            """objective\s*questions?|subjective\s*questions?|syllabus|mock\s*test|test\s*series|exam\s*prep|""" +
            """jee|neet|upsc|bpsc|ssc|cgl|chsl|mts|ntpc|rrb|ibps|nda|cds|cuet|gate|iit|aiims|ctet|stet|tet|daroga|""" +
            """math|maths|mathematics|algebra|geometry|trigonometry|calculus|mensuration|statistics|probability|""" +
            """quadratic|polynomial|arithmetic|percentage|ratio\s*and\s*proportion|""" +
            """science|physics|chemistry|biology|botany|zoology|organic\s*chemistry|inorganic\s*chemistry|""" +
            """thermodynamics|optics|electricity|periodic\s*table|""" +
            """history|geography|polity|civics|economics|social\s*science|sst|constitution|political\s*science|""" +
            """sanskrit|hindi\s*grammar|english\s*grammar|grammar|accountancy|commerce|business\s*studies|""" +
            """computer\s*science|general\s*knowledge|current\s*affairs|reasoning|aptitude|""" +
            """physics\s*wallah|physicswallah|alakh\s*pandey|khan\s*sir|khansir|khan\s*gs|target\s*board|disha\s*online|ask\s*class|""" +
            """sr\s*classes|pankaj\s*study|dear\s*sir|magnet\s*brains|vedantu|unacademy|byju|allen|aakash|""" +
            """drishti|vikas\s*divyakirti|ojha\s*sir|rojgar\s*with\s*ankit|utkarsh|exampur|study\s*iq|""" +
            """science\s*and\s*fun|ashu\s*sir|next\s*toppers|prashant\s*kirad|shobhit\s*nirwan|""" +
            """digraj\s*singh|shipra\s*mishra|rakesh\s*yadav|gagan\s*pratap|aditya\s*ranjan|neetu\s*mam|doubtnut|padhai""" +
            """)\b""",
        RegexOption.IGNORE_CASE
    )

    // Weaker study words: need at least two of them (or one strong signal).
    // Generic tech/AI words (coding, tutorial, course, ...) deliberately do
    // NOT count any more — they let AI/tech entertainment videos through.
    private val weakStudyRegex = Regex(
        """\b(study|studying|education|educational|academy|classes|coaching|institute|school|college|university|""" +
            """lecture|lesson|chapter|notes|concept|explained|explanation|definition|formula|formulas|equation|""" +
            """theorem|derivation|numerical|diagram|experiment|summary|homework|doubt|solutions?|""" +
            """revision|one\s*shot|oneshot|marathon|topper|toppers|vocabulary|tense|translation|essay|""" +
            """exercise|handwritten|board|exam|teacher)\b""",
        RegexOption.IGNORE_CASE
    )

    private val hindiStrongStudyKeywords = listOf(
        "कक्षा", "मैट्रिक", "इंटरमीडिएट", "बिहार बोर्ड", "बोर्ड परीक्षा", "बोर्ड एग्जाम",
        "मॉडल पेपर", "प्रश्न बैंक", "ऑब्जेक्टिव", "सब्जेक्टिव", "सिलेबस", "पिछले वर्ष",
        "परीक्षा", "गणित", "बीजगणित", "ज्यामिति", "त्रिकोणमिति", "अवकलन", "समाकलन", "क्षेत्रमिति",
        "सांख्यिकी", "प्रायिकता", "द्विघात", "बहुपद", "अंकगणित", "प्रतिशत",
        "विज्ञान", "भौतिकी", "भौतिक विज्ञान", "रसायन", "जीव विज्ञान", "आवर्त सारणी", "विद्युत धारा",
        "इतिहास", "भूगोल", "राजनीति शास्त्र", "नागरिक शास्त्र", "अर्थशास्त्र", "सामाजिक विज्ञान",
        "हिंदी व्याकरण", "संस्कृत", "व्याकरण", "समास", "संधि", "अलंकार", "गोधूलि", "वर्णिका",
        "वाणिज्य", "सामान्य ज्ञान", "करंट अफेयर्स", "रीजनिंग", "संविधान", "मानचित्र",
        "महत्वपूर्ण प्रश्न", "प्रश्न उत्तर", "रामायण", "महाभारत", "भगवद गीता", "उपनिषद", "चाणक्य"
    )

    private val hindiWeakStudyKeywords = listOf(
        "पढ़ाई", "लेक्चर", "अध्याय", "नोट्स", "व्याख्या", "समझाया", "सारांश", "कोर्स",
        "तैयारी", "रिवीजन", "मैराथन", "महामैराथन", "टॉपर", "सूत्र", "प्रमेय", "समीकरण",
        "परिभाषा", "चित्र सहित", "कोचिंग", "क्लासेस", "प्रश्नावली", "निबंध", "कंप्यूटर"
    )

    // Always block, even if study words are mixed in (e.g. "Class 10 song", "Class 10 comedy").
    // Standalone "episode" / "movie" are in softEntertainmentRegex so genuine study lectures
    // like "NCERT History Lecture Episode 2" are not falsely blocked.
    private val hardEntertainmentRegex = Regex(
        """\b(""" +
            """official\s*video|music\s*video|full\s*song|dj\s*remix|bhojpuri\s*song|song|songs|""" +
            """full\s*movie|hindi\s*dubbed|south\s*movie|bhojpuri\s*movie|movies|web\s*series|serial|""" +
            """daily\s*vlog|vlog|vlogs|prank|pranks|roast|standup|stand\s*up|mukbang|""" +
            """comedy|meme|memes|dance|remix|mashup|lofi|""" +
            """gameplay|gaming|bgmi|pubg|free\s*fire|gta\s*5|gta\s*v|minecraft|valorant|fortnite|""" +
            """ipl|cricket\s*match|football\s*match|wwe|smackdown|bigg\s*boss|kapil\s*sharma|tmkoc|taarak\s*mehta|""" +
            """motu\s*patlu|doraemon|shinchan|chhota\s*bheem|cartoon|anime|""" +
            """t-series|zee\s*music|sony\s*music|saregama|wave\s*music|khesari|pawan\s*singh|shilpi\s*raj|""" +
            """carryminati|round2hell|bb\s*ki\s*vines|ashish\s*chanchlani|harsh\s*beniwal|elvish\s*yadav|""" +
            """fukra\s*insaan|triggered\s*insaan|sourav\s*joshi|mrbeast|mr\s*beast|crazy\s*xyz|mr\s*indian\s*hacker|""" +
            """techno\s*gamerz|total\s*gaming|ajju\s*bhai|whatsapp\s*status|status\s*video|ringtone|unboxing|""" +
            """make\s*money|earn\s*money|online\s*earning|crypto|trading|stock\s*market""" +
            """)\b""",
        RegexOption.IGNORE_CASE
    )

    // Block unless the title also has a strong study signal.
    private val softEntertainmentRegex = Regex(
        """\b(movie|episode|trailer|teaser|funny|highlights|review|reaction|challenge|""" +
            """viral|trending|promo\s*video|motion\s*ads|ai\s*agents?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val hindiHardEntertainmentKeywords = listOf(
        "गाना", "भोजपुरी गाना", "नया गाना", "सॉन्ग", "डांस वीडियो", "मूवी", "फिल्म", "वेब सीरीज",
        "सीरियल", "व्लॉग", "डेली ब्लॉग", "प्रैंक", "रोस्ट", "गेमिंग", "कार्टून",
        "क्रिकेट मैच", "ट्रेलर", "स्टेटस वीडियो", "कॉमेडी", "मीम", "मस्ती"
    )

    private val hindiSoftEntertainmentKeywords = listOf(
        "मजेदार", "हाइलाइट्स", "डायलॉग"
    )

    private val mathSymbolRegex = Regex("[²³√πθΩ∫∑]")

    /** True if this title (+ channel) is a study video that may play. */
    fun isStudyAllowed(classifyText: String): Boolean {
        val lower = classifyText.lowercase(Locale.ROOT)

        val hasStrongStudy = mathSymbolRegex.containsMatchIn(classifyText) ||
            strongStudyRegex.containsMatchIn(lower) ||
            hindiStrongStudyKeywords.any { lower.contains(it) }

        val weakHits = weakStudyRegex.findAll(lower)
            .map { it.value.lowercase(Locale.ROOT) }.toSet().size +
            hindiWeakStudyKeywords.count { lower.contains(it) }

        val hasHardEnt = hardEntertainmentRegex.containsMatchIn(lower) ||
            hindiHardEntertainmentKeywords.any { lower.contains(it) }
        val hasSoftEnt = softEntertainmentRegex.containsMatchIn(lower) ||
            hindiSoftEntertainmentKeywords.any { lower.contains(it) }

        if (hasHardEnt || (hasSoftEnt && !hasStrongStudy)) return false
        return hasStrongStudy || weakHits >= 2
    }
}
