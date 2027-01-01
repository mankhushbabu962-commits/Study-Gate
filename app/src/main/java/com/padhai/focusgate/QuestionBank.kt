package com.padhai.focusgate

data class McqQuestion(
    val q: String,
    val options: List<String>,
    val correctIndex: Int,
    val category: String
)

object QuestionBank {

    private val class8to10SciMath = listOf(
        McqQuestion("शुद्ध जल (Pure Water) का pH मान कितना होता है?", listOf("5", "7", "9", "14"), 1, "sci10"),
        McqQuestion("ओम के नियम (Ohm's Law) का सही सूत्र क्या है?", listOf("V = I × R", "V = I / R", "R = V × I", "I = V × R"), 0, "sci10"),
        McqQuestion("मानव हृदय में कितने कक्ष (Chambers) होते हैं?", listOf("2", "3", "4", "6"), 2, "sci10"),
        McqQuestion("प्रकाश संश्लेषण (Photosynthesis) में पौधे कौन-सी गैस छोड़ते हैं?", listOf("CO₂", "नाइट्रोजन", "ऑक्सीजन (O₂)", "मीथेन"), 2, "sci10"),
        McqQuestion("विद्युत धारा (Electric Current) का SI मात्रक क्या है?", listOf("वोल्ट", "एम्पीयर", "ओम", "वाट"), 1, "sci10"),
        McqQuestion("sin 30° का मान कितना होता है?", listOf("0", "1/2", "√3/2", "1"), 1, "sci10"),
        McqQuestion("द्विघात समीकरण ax² + bx + c = 0 का विविक्तकर (D) क्या होता है?", listOf("b² - 4ac", "b² + 4ac", "4ac - b²", "2a + b"), 0, "sci10"),
        McqQuestion("कोशिका का 'ऊर्जा गृह' (Powerhouse of Cell) किसे कहते हैं?", listOf("केंद्रक", "राइबोसोम", "माइटोकॉन्ड्रिया", "लाइसोसोम"), 2, "sci10"),
        McqQuestion("साधारण नमक का रासायनिक सूत्र क्या है?", listOf("NaOH", "NaCl", "HCl", "Na₂CO₃"), 1, "sci10"),
        McqQuestion("अवतल दर्पण की फोकस दूरी (f) और वक्रता त्रिज्या (R) में क्या संबंध है?", listOf("f = R/2", "f = 2R", "f = R²", "f = R + 2"), 0, "sci10"),
        McqQuestion("वृत्त की परिधि (Circumference) का सूत्र क्या है?", listOf("πr²", "2πr", "4πr²", "πr"), 1, "sci10"),
        McqQuestion("मानव नेत्र में प्रतिबिंब कहाँ बनता है?", listOf("कॉर्निया", "पुतली", "रेटिना (दृष्टिपटल)", "आइरिस"), 2, "sci10"),
        McqQuestion("त्रिभुज के तीनों अंतःकोणों का योग कितना होता है?", listOf("90°", "180°", "270°", "360°"), 1, "sci10"),
        McqQuestion("अम्ल (Acid) नीले लिटमस पत्र को किस रंग में बदल देता है?", listOf("हरा", "पीला", "लाल", "काला"), 2, "sci10"),
        McqQuestion("स्पष्ट दृष्टि की न्यूनतम दूरी कितनी होती है?", listOf("10 cm", "25 cm", "50 cm", "100 cm"), 1, "sci10"),
        McqQuestion("वृक्क (किडनी) की संरचनात्मक एवं क्रियात्मक इकाई क्या है?", listOf("न्यूरॉन", "नेफ्रॉन", "एल्वियोली", "विली"), 1, "sci10"),
        McqQuestion("tan 45° का मान कितना होता है?", listOf("0", "1/√3", "1", "√3"), 2, "sci10"),
        McqQuestion("लेंस की क्षमता (Power) का SI मात्रक क्या है?", listOf("मीटर", "डायोप्टर (D)", "जूल", "न्यूटन"), 1, "sci10")
    )

    private val class11to12Sci = listOf(
        McqQuestion("बल (Force) का विमीय सूत्र (Dimensional Formula) क्या है?", listOf("[MLT⁻¹]", "[MLT⁻²]", "[ML²T⁻²]", "[M⁻¹LT⁻²]"), 1, "sci12"),
        McqQuestion("d/dx (sin x) का अवकलन (Derivative) क्या होता है?", listOf("-cos x", "cos x", "tan x", "-sin x"), 1, "sci12"),
        McqQuestion("आवोगाद्रो संख्या (Avogadro's Number) का मान लगभग कितना होता है?", listOf("6.022 × 10²³", "3.0 × 10⁸", "9.8 × 10²", "1.6 × 10⁻¹⁹"), 0, "sci12"),
        McqQuestion("विद्युत आवेश (Charge) का SI मात्रक क्या है?", listOf("वोल्ट", "कूलॉम (C)", "फैराड", "टेस्ला"), 1, "sci12"),
        McqQuestion("DNA में एडेनीन (A) किस क्षार के साथ जुड़ता है?", listOf("ग्वानीन (G)", "साइटोसीन (C)", "थायमीन (T)", "यूरेसिल (U)"), 2, "sci12"),
        McqQuestion("निर्वात में प्रकाश की चाल कितनी होती है?", listOf("3 × 10⁶ m/s", "3 × 10⁸ m/s", "3 × 10⁵ m/s", "1.5 × 10⁸ m/s"), 1, "sci12"),
        McqQuestion("आदर्श गैस समीकरण (Ideal Gas Equation) क्या है?", listOf("PV = nRT", "P = nRT", "PT = nRV", "PV = RT/n"), 0, "sci12"),
        McqQuestion("∫ x dx का समाकलन (Integration) क्या होगा?", listOf("x² + C", "x²/2 + C", "2x + C", "log x + C"), 1, "sci12"),
        McqQuestion("चुंबकीय क्षेत्र (Magnetic Field) का SI मात्रक क्या है?", listOf("वेबर", "टेस्ला", "हेनरी", "ओम"), 1, "sci12"),
        McqQuestion("बेंजीन (Benzene) का अणुसूत्र क्या है?", listOf("C₆H₁₂", "C₆H₆", "C₂H₆", "CH₄"), 1, "sci12")
    )

    private val artsSstBihar = listOf(
        McqQuestion("भारत का संविधान कब लागू हुआ था?", listOf("15 अगस्त 1947", "26 नवंबर 1949", "26 जनवरी 1950", "2 अक्टूबर 1950"), 2, "arts"),
        McqQuestion("बिहार की राजधानी कौन-सी है?", listOf("गया", "भागलपुर", "पटना", "मुजफ्फरपुर"), 2, "arts"),
        McqQuestion("चंपारण सत्याग्रह किस वर्ष हुआ था?", listOf("1915", "1917", "1920", "1930"), 1, "arts"),
        McqQuestion("भारत में नीति आयोग (NITI Aayog) के अध्यक्ष कौन होते हैं?", listOf("राष्ट्रपति", "प्रधानमंत्री", "वित्त मंत्री", "राज्यपाल"), 1, "arts"),
        McqQuestion("जलियाँवाला बाग हत्याकांड कब हुआ था?", listOf("13 अप्रैल 1919", "5 फरवरी 1922", "15 अगस्त 1947", "12 मार्च 1930"), 0, "arts"),
        McqQuestion("भारत का सबसे बड़ा राज्य (क्षेत्रफल की दृष्टि से) कौन-सा है?", listOf("उत्तर प्रदेश", "मध्य प्रदेश", "राजस्थान", "महाराष्ट्र"), 2, "arts"),
        McqQuestion("रिज़र्व बैंक ऑफ इंडिया (RBI) की स्थापना कब हुई थी?", listOf("1935", "1947", "1950", "1969"), 0, "arts"),
        McqQuestion("बिहार का शोक किस नदी को कहा जाता है?", listOf("गंगा", "सोन", "कोसी", "गंडक"), 2, "arts"),
        McqQuestion("लोकसभा के सदस्य बनने की न्यूनतम आयु कितनी होती है?", listOf("18 वर्ष", "21 वर्ष", "25 वर्ष", "30 वर्ष"), 2, "arts"),
        McqQuestion("महात्मा गाँधी ने दांडी यात्रा किस वर्ष शुरू की थी?", listOf("1920", "1930", "1942", "1919"), 1, "arts"),
        McqQuestion("सौरमंडल का सबसे बड़ा ग्रह कौन-सा है?", listOf("पृथ्वी", "मंगल", "बृहस्पति", "शनि"), 2, "arts"),
        McqQuestion("भारत के प्रथम राष्ट्रपति कौन थे?", listOf("डॉ. राजेंद्र प्रसाद", "पं. नेहरू", "डॉ. राधाकृष्णन", "सरदार पटेल"), 0, "arts")
    )

    private val commerceQuestions = listOf(
        McqQuestion("लेखांकन समीकरण (Accounting Equation) का सही रूप क्या है?", listOf("Assets = Liabilities + Capital", "Assets = Liabilities - Capital", "Capital = Assets + Liabilities", "Profit = Assets - Cash"), 0, "com"),
        McqQuestion("भारत में GST (वस्तु एवं सेवा कर) कब लागू हुआ था?", listOf("1 अप्रैल 2016", "1 जुलाई 2017", "1 जनवरी 2018", "8 नवंबर 2016"), 1, "com"),
        McqQuestion("माँग के नियम के अनुसार कीमत बढ़ने पर माँग पर क्या प्रभाव पड़ता है?", listOf("बढ़ती है", "घटती है", "स्थिर रहती है", "दोगुनी होती है"), 1, "com"),
        McqQuestion("भारत का केंद्रीय बैंक (Central Bank) कौन-सा है?", listOf("SBI", "PNB", "RBI", "HDFC"), 2, "com"),
        McqQuestion("बैलेंस शीट (Balance Sheet) क्या दर्शाती है?", listOf("केवल नकद बिक्री", "व्यापार की वित्तीय स्थिति", "केवल कर्मचारियों की संख्या", "केवल टैक्स दर"), 1, "com"),
        McqQuestion("व्यापार में स्वामी द्वारा लगाई गई राशि को क्या कहते हैं?", listOf("दायित्व", "पूँजी (Capital)", "व्यय", "ऋण"), 1, "com")
    )

    private val allQuestions by lazy {
        (class8to10SciMath + class11to12Sci + artsSstBihar + commerceQuestions).associateBy { it.q }
    }

    fun findQuestionsByTexts(texts: List<String>): List<McqQuestion> {
        return texts.mapNotNull { allQuestions[it] }
    }

    fun pickFiveQuestions(userClass: String, userBoard: String, userSyllabus: String): List<McqQuestion> {
        val pool = mutableListOf<McqQuestion>()
        val cls = userClass.lowercase()
        val syl = userSyllabus.lowercase()

        when {
            syl.contains("वाणिज्य") || syl.contains("commerce") -> {
                pool.addAll(commerceQuestions)
                pool.addAll(artsSstBihar)
            }
            syl.contains("कला") || syl.contains("arts") -> {
                pool.addAll(artsSstBihar)
                pool.addAll(class8to10SciMath.take(4))
            }
            cls.contains("11") || cls.contains("12") || cls.contains("jee") || cls.contains("neet") -> {
                pool.addAll(class11to12Sci)
                pool.addAll(class8to10SciMath)
            }
            cls.contains("ssc") || cls.contains("upsc") || userBoard.contains("प्रतियोगी") -> {
                pool.addAll(artsSstBihar)
                pool.addAll(class8to10SciMath)
                pool.addAll(commerceQuestions)
            }
            else -> {
                // Class 8, 9, 10 (BSEB / CBSE / State Boards)
                pool.addAll(class8to10SciMath)
                pool.addAll(artsSstBihar)
            }
        }
        return pool.distinctBy { it.q }.shuffled().take(5)
    }
}
