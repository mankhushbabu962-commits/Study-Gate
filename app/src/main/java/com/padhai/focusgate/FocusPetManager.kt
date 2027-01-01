package com.padhai.focusgate

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.view.View
import java.util.Calendar
import java.util.Locale

object FocusPetManager {

    private const val PREF_NAME = "focus_pet_coins_prefs"
    private const val KEY_PET_ID = "selected_pet_id"
    private const val KEY_CUSTOM_NAME_PREFIX = "pet_custom_name_"
    private const val KEY_PET_XP = "pet_xp"
    private const val KEY_PET_MOOD = "pet_mood"
    private const val KEY_TIME_COINS = "time_coins"
    private const val KEY_BONUS_UNTIL_MS = "bonus_unlock_until_ms"
    private const val KEY_FLOATING_ENABLED = "floating_buddy_enabled"
    private const val KEY_PET_POS_X = "floating_pet_pos_x"
    private const val KEY_PET_POS_Y = "floating_pet_pos_y"

    const val MOOD_FOCUSED = 0
    const val MOOD_HAPPY = 1
    const val MOOD_ANGRY = 2
    const val MOOD_LAUGH = 3
    const val MOOD_CLAP = 4
    const val MOOD_SLEEP = 5
    const val MOOD_TALK = 6

    data class PetBuddy(
        val id: String,
        val defaultName: String,
        val drawableRes: Int,
        val talkRawRes: Int,
        val isFemale: Boolean = false,
        val wakeKeyword: String = defaultName,
        val supportsTalking: Boolean = true
    )

    // All 17 Ultra-HD 384px uncropped transparent talking avatars
    val allBuddies: List<PetBuddy> = listOf(
        PetBuddy("hanuman", "बाल हनुमान", R.drawable.pet_hanuman, R.raw.talk_hanuman, false, "बजरंगी"),
        PetBuddy("krishna", "बाल कृष्ण", R.drawable.pet_krishna, R.raw.talk_krishna, false, "कान्हा"),
        PetBuddy("radha", "राधा रानी", R.drawable.pet_radha, R.raw.talk_radha, true, "राधा"),
        PetBuddy("paramanand", "परमानंद जी", R.drawable.pet_paramanand, R.raw.talk_paramanand, false, "महाराज"),
        PetBuddy("doll", "गुड़िया", R.drawable.pet_doll, R.raw.talk_doll, true, "गुड़िया"),
        PetBuddy("robot", "मिनी बॉट", R.drawable.pet_robot, R.raw.talk_robot, false, "रोबोट"),
        PetBuddy("cat", "बिल्ली", R.drawable.pet_cat, R.raw.talk_cat, true, "किट्टी"),
        PetBuddy("dog", "पपी", R.drawable.pet_dog, R.raw.talk_dog, false, "ब्रूनो"),
        PetBuddy("panda", "पांडा", R.drawable.pet_panda, R.raw.talk_panda, false, "पांडा"),
        PetBuddy("bunny", "खरगोश", R.drawable.pet_bunny, R.raw.talk_bunny, true, "बनी"),
        PetBuddy("bird", "चिड़िया", R.drawable.pet_bird, R.raw.talk_bird, true, "चीकू"),
        PetBuddy("penguin", "पेंगुइन", R.drawable.pet_penguin, R.raw.talk_penguin, false, "पेंगू"),
        PetBuddy("fox", "लोमड़ी", R.drawable.pet_fox, R.raw.talk_fox, false, "फॉक्सी"),
        PetBuddy("monkey", "बंदर", R.drawable.pet_monkey, R.raw.talk_monkey, false, "मोंकी"),
        PetBuddy("deer", "हिरण", R.drawable.pet_deer, R.raw.talk_deer, true, "हिरण"),
        PetBuddy("tree", "पेड़ अवतार", R.drawable.pet_tree, R.raw.talk_tree, false, "पेड़"),
        PetBuddy("koala", "कोआला", R.drawable.pet_koala, R.raw.talk_koala, false, "कोआला")
    )

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getSelectedPet(ctx: Context): PetBuddy {
        val id = sp(ctx).getString(KEY_PET_ID, "hanuman") ?: "hanuman"
        return allBuddies.firstOrNull { it.id == id } ?: allBuddies.first()
    }

    fun selectPet(ctx: Context, petId: String) {
        sp(ctx).edit().putString(KEY_PET_ID, petId).apply()
    }

    fun getCustomName(ctx: Context): String {
        val pet = getSelectedPet(ctx)
        val saved = sp(ctx).getString(KEY_CUSTOM_NAME_PREFIX + pet.id, "")?.trim().orEmpty()
        return if (saved.isNotEmpty()) saved else pet.defaultName
    }

    fun setCustomName(ctx: Context, name: String) {
        val pet = getSelectedPet(ctx)
        sp(ctx).edit().putString(KEY_CUSTOM_NAME_PREFIX + pet.id, name.trim()).apply()
    }

    fun isFloatingBuddyEnabled(ctx: Context): Boolean =
        sp(ctx).getBoolean(KEY_FLOATING_ENABLED, true)

    fun setFloatingBuddyEnabled(ctx: Context, enabled: Boolean) {
        sp(ctx).edit().putBoolean(KEY_FLOATING_ENABLED, enabled).apply()
    }

    fun getSavedPetPosition(ctx: Context): Pair<Int, Int>? {
        val prefs = sp(ctx)
        if (!prefs.contains(KEY_PET_POS_X) || !prefs.contains(KEY_PET_POS_Y)) return null
        return prefs.getInt(KEY_PET_POS_X, -1) to prefs.getInt(KEY_PET_POS_Y, -1)
    }

    fun savePetPosition(ctx: Context, x: Int, y: Int) {
        sp(ctx).edit()
            .putInt(KEY_PET_POS_X, x)
            .putInt(KEY_PET_POS_Y, y)
            .apply()
    }

    fun getXp(ctx: Context): Int = sp(ctx).getInt(KEY_PET_XP, 0).coerceAtLeast(0)

    fun getLevel(ctx: Context): Int = (getXp(ctx) / 100) + 1

    fun getMood(ctx: Context): Int {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val saved = sp(ctx).getInt(KEY_PET_MOOD, MOOD_FOCUSED)
        if (saved == MOOD_FOCUSED && (hour >= 23 || hour < 4)) return MOOD_SLEEP
        return saved
    }

    fun setMood(ctx: Context, mood: Int) {
        sp(ctx).edit().putInt(KEY_PET_MOOD, mood).apply()
    }

    fun getTimeCoins(ctx: Context): Int = sp(ctx).getInt(KEY_TIME_COINS, 0).coerceAtLeast(0)

    @Synchronized
    fun earnQuizReward(ctx: Context, correctCount: Int) {
        if (correctCount <= 0) return
        val prefs = sp(ctx)
        val newXp = getXp(ctx) + (correctCount * 15)
        val newCoins = getTimeCoins(ctx) + (correctCount * 2)
        prefs.edit()
            .putInt(KEY_PET_XP, newXp)
            .putInt(KEY_TIME_COINS, newCoins)
            .putInt(KEY_PET_MOOD, MOOD_CLAP)
            .apply()
    }

    fun onDistractionBlocked(ctx: Context) {
        sp(ctx).edit().putInt(KEY_PET_MOOD, MOOD_ANGRY).apply()
    }

    fun setFocusedMood(ctx: Context) {
        sp(ctx).edit().putInt(KEY_PET_MOOD, MOOD_FOCUSED).apply()
    }

    @Synchronized
    fun spendCoinsForBonusMinutes(ctx: Context, costCoins: Int = 10, bonusMinutes: Int = 10): Boolean {
        val current = getTimeCoins(ctx)
        if (current < costCoins) return false
        val now = System.currentTimeMillis()
        val existingUntil = sp(ctx).getLong(KEY_BONUS_UNTIL_MS, 0L)
        val base = if (existingUntil > now) existingUntil else now
        val newUntil = base + (bonusMinutes * 60_000L)
        sp(ctx).edit()
            .putInt(KEY_TIME_COINS, current - costCoins)
            .putLong(KEY_BONUS_UNTIL_MS, newUntil)
            .putInt(KEY_PET_MOOD, MOOD_CLAP)
            .apply()
        return true
    }

    fun isBonusTimeActive(ctx: Context): Boolean =
        sp(ctx).getLong(KEY_BONUS_UNTIL_MS, 0L) > System.currentTimeMillis()

    fun getBonusRemainingMinutes(ctx: Context): Int {
        val remMs = sp(ctx).getLong(KEY_BONUS_UNTIL_MS, 0L) - System.currentTimeMillis()
        if (remMs <= 0L) return 0
        return ((remMs + 59_999L) / 60_000L).toInt()
    }

    fun getMoodLabel(ctx: Context): String {
        return when (getMood(ctx)) {
            MOOD_ANGRY -> "गुस्सा (फालतू ऐप बंद करो)"
            MOOD_LAUGH -> "हँसी-मज़ाक (Laughing)"
            MOOD_CLAP -> "ताली और शाबाशी (Clapping)"
            MOOD_SLEEP -> "सोने का समय (Zzz...)"
            MOOD_TALK -> "मैसेज मोड (Chatting)"
            MOOD_HAPPY -> "खुश (Happy)"
            else -> "पढ़ाई मोटिवेशन (Focused)"
        }
    }

    fun getGreetingForPet(pet: PetBuddy, customName: String): String {
        return when (pet.id) {
            "hanuman" -> "जय श्री राम मित्र! मैं $customName आ गया, बोलो आज क्या पढ़ाई करनी है?"
            "krishna" -> "राधे-राधे मित्र! मैं $customName हाज़िर हूँ, बोलो क्या पूछना है?"
            "radha" -> "राधे-राधे! मैं $customName आ गई हूँ, बताइए क्या बात है?"
            "paramanand" -> "राधे-राधे! शांत मन से पढ़ाई करो, बताओ क्या प्रश्न है?"
            else -> "नमस्ते दोस्त! मैं $customName अब तुम्हारे साथ पढ़ाई करूँगा!"
        }
    }

    fun getSpeechBubble(ctx: Context): String {
        val bonusMin = getBonusRemainingMinutes(ctx)
        if (bonusMin > 0) {
            return "शाबाश दोस्त! तुम्हारे पास $bonusMin मिनट का इनाम समय चालू है।"
        }
        val name = getCustomName(ctx)
        return when (getMood(ctx)) {
            MOOD_ANGRY -> "अरे! यह फालतू ऐप क्यों खोला? तुरंत बंद करो और पढ़ाई पर लौटो!"
            MOOD_LAUGH -> "हाहा! थोड़ा हँस लिया, अब फिर से सुपरस्टार की तरह पढ़ाई शुरू करें!"
            MOOD_CLAP -> "तालियाँ! कमाल कर दिया दोस्त, ऐसे ही रोज़ लक्ष्य पूरा करो!"
            MOOD_SLEEP -> "ज़्ज़्ज़... रात हो गई है, थोड़ा आराम भी ज़रूरी है दोस्त।"
            MOOD_TALK -> "हाँ दोस्त! मैं $name तुम्हारे मैसेज के लिए तैयार हूँ।"
            MOOD_HAPPY -> "वाह! तुम बहुत बढ़िया पढ़ रहे हो। सही जवाब देकर और Coins कमाओ!"
            else -> "चलो साथ मिलकर पढ़ाई करें! मुझे स्क्रीन पर कहीं भी घुमा सकते हो।"
        }
    }

    fun getRandomMotivation(ctx: Context): String {
        val name = getCustomName(ctx)
        val list = listOf(
            "शाबाश दोस्त! हर मिनट की पढ़ाई तुम्हें टॉपर बना रही है। — $name",
            "बस थोड़ा और फोकस! आज का लक्ष्य पूरा करके ही दम लेना है।",
            "तुम कर सकते हो! मुश्किल टॉपिक भी आसान हो जाएगा, लगे रहो।",
            "ध्यान मत भटकाओ, तुम्हारी मेहनत एक दिन बड़ा रंग लाएगी!",
            "वाह! लगातार पढ़ते देख मुझे बहुत खुशी हो रही है। ऐसे ही बढ़ते रहो!"
        )
        return list.random()
    }

    fun getRandomAngryScold(blockedAppName: String): String {
        val app = if (blockedAppName.isBlank()) "फालतू ऐप" else blockedAppName
        val list = listOf(
            "ओए! $app खोलने का टाइम नहीं है! चुपचाप पढ़ाई पर वापस जाओ!",
            "मैं गुस्सा हो गया! $app बंद करो, पहले आज का लक्ष्य पूरा करो!",
            "ध्यान भटकाना मना है! $app छोड़ो और किताब या पढ़ाई ऐप खोलो!",
            "अरे दोस्त, $app से नंबर नहीं आएँगे! वापस पढ़ाई शुरू करो!"
        )
        return list.random()
    }

    fun getRandomJoke(): String {
        val jokes = listOf(
            "टीचर: बताओ, सबसे तेज़ क्या चलता है? छात्र: सर, एग्जाम से एक रात पहले सिलेबस खत्म करने का डर!",
            "दोस्त: यार नींद बहुत आ रही है! मैं: किताब खोलकर बैठ जाओ, दुनिया की सबसे तेज़ नींद की दवा वही है! हाहा!",
            "किताबें भी सोचती होंगी—साल भर तो हाथ नहीं लगाया, अब एग्जाम के दिन हमें घूर-घूर कर क्यों देख रहा है! हाहा!",
            "मोटिवेशन सुनो: अगर आज 1 घंटा और पढ़ लिया, तो कल दोस्तों के सामने हीरो बन जाओगे! चलो मुस्कुराओ और लग जाओ!",
            "एग्जाम हॉल में पेन भी सोचता है—भाई कुछ तो याद कर ले, मुझे खाली क्यों घुमा रहा है! हाहा, चलो अब रिवीज़न करें!"
        )
        return jokes.random()
    }

    private fun containsExactToken(textLower: String, phraseLower: String): Boolean {
        if (phraseLower.isBlank()) return false
        val pattern = "(^|[\\s,.!?।:;\"'()\\-])${Regex.escape(phraseLower)}([\\s,.!?।:;\"'()\\-]|$)"
        return Regex(pattern).containsMatchIn(textLower)
    }

    fun replyToUserMessage(ctx: Context, userText: String): Pair<Int, String> {
        val low = userText.lowercase(Locale.ROOT).trim()

        // Allow summoning another avatar by name/wake-keyword (boundary-safe to prevent "आदत बनी" -> bunny!)
        val matchedBuddy = allBuddies.firstOrNull { b ->
            val wk = b.wakeKeyword.lowercase(Locale.ROOT)
            val dn = b.defaultName.lowercase(Locale.ROOT)
            if (wk == "बनी") {
                containsExactToken(low, "बनी") && (low.contains("बुला") || low.contains("आओ") || low.contains("आजा") || low.contains("दोस्त") || low.contains("खरगोश"))
            } else {
                containsExactToken(low, wk) || containsExactToken(low, dn)
            }
        }
        if (matchedBuddy != null && matchedBuddy.id != getSelectedPet(ctx).id) {
            selectPet(ctx, matchedBuddy.id)
            FloatingPetOverlayManager.refreshAppearance(ctx)
            return MOOD_CLAP to getGreetingForPet(matchedBuddy, getCustomName(ctx))
        }

        // Quick inline math helper (e.g., "25 गुना 4", "12 + 18")
        val normalizedExpr = userText
            .replace("गुना", "*").replace("गुणा", "*").replace("into", "*").replace("×", "*")
            .replace("जोड़", "+").replace("प्लस", "+")
            .replace("घटाव", "-").replace("माइनस", "-")
            .replace("भाग", "/").replace("÷", "/")
        val mathMatch = Regex("""(\d+(?:\.\d+)?)\s*([+\-*/])\s*(\d+(?:\.\d+)?)""").find(normalizedExpr)
        if (mathMatch != null) {
            val a = mathMatch.groupValues[1].toDoubleOrNull()
            val op = mathMatch.groupValues[2]
            val b = mathMatch.groupValues[3].toDoubleOrNull()
            if (a != null && b != null) {
                val ansText = when (op) {
                    "+" -> formatNum(a + b)
                    "-" -> formatNum(a - b)
                    "*" -> formatNum(a * b)
                    "/" -> if (b == 0.0) "अनंत" else formatNum(a / b)
                    else -> ""
                }
                if (ansText.isNotEmpty()) {
                    return MOOD_CLAP to "इसका सही उत्तर $ansText है दोस्त! ऐसे ही तेज़ पढ़ाई करते रहो!"
                }
            }
        }

        val myName = getCustomName(ctx)
        return when {
            low.contains("joke") || low.contains("जोक") || low.contains("मजाक") || low.contains("हंसा") || low.contains("बोर") -> {
                MOOD_LAUGH to getRandomJoke()
            }
            low.contains("थक") || low.contains("tired") || low.contains("नींद") || low.contains("सो") -> {
                MOOD_SLEEP to "थोड़ा पानी पी लो दोस्त, 2 मिनट आँख बंद करके गहरी साँस लो, फिर ताज़ा होकर पढ़ना!"
            }
            low.contains("मोटिव") || low.contains("मन नहीं") || low.contains("डिमोटिव") || low.contains("पढ़ाई") -> {
                MOOD_CLAP to getRandomMotivation(ctx)
            }
            low.contains("टाइम") || low.contains("समय") || low.contains("कितना बजा") -> {
                val cal = Calendar.getInstance()
                val h = cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }
                val m = cal.get(Calendar.MINUTE)
                MOOD_TALK to "अभी $h बजकर $m मिनट हो रहे हैं दोस्त।"
            }
            low.contains("नाम") || low.contains(myName.lowercase(Locale.ROOT)) -> {
                MOOD_TALK to "हाँ दोस्त! मैं तुम्हारा साथी $myName हाज़िर हूँ। बोलो, मज़ेदार जोक देखोगे या पढ़ाई का जोश बढ़ाएँ?"
            }
            else -> {
                MOOD_TALK to "अरे वाह दोस्त, तुमने मैसेज किया तो अच्छा लगा! मैं $myName हमेशा तुम्हारे साथ हूँ। एक मज़ेदार जोक दिखाऊँ?"
            }
        }
    }

    private fun formatNum(v: Double): String {
        if (!v.isFinite()) return "बहुत बड़ी संख्या"
        return if (v >= Long.MIN_VALUE.toDouble() && v <= Long.MAX_VALUE.toDouble() && v == v.toLong().toDouble()) {
            v.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", v)
        }
    }

    /**
     * Gentle mood motion applied to the container (kept smooth & uncropped with safe amplitude).
     */
    fun applyStateAnimation(view: View, mood: Int): AnimatorSet {
        view.animate().cancel()
        view.translationX = 0f
        view.translationY = 0f
        view.rotation = 0f
        view.scaleX = 1f
        view.scaleY = 1f

        val set = AnimatorSet()
        when (mood) {
            MOOD_ANGRY -> {
                val shake = ObjectAnimator.ofFloat(view, "translationX", -6f, 6f, -5f, 5f, -3f, 3f, 0f).apply {
                    duration = 420L
                    repeatCount = ValueAnimator.INFINITE
                }
                set.play(shake)
            }
            MOOD_LAUGH -> {
                val bounce = ObjectAnimator.ofFloat(view, "translationY", 0f, -9f, 0f, -5f, 0f).apply {
                    duration = 560L
                    repeatCount = ValueAnimator.INFINITE
                }
                val wiggle = ObjectAnimator.ofFloat(view, "rotation", -3.5f, 3.5f, -3.5f).apply {
                    duration = 560L
                    repeatCount = ValueAnimator.INFINITE
                }
                set.playTogether(bounce, wiggle)
            }
            MOOD_CLAP -> {
                val jump = ObjectAnimator.ofFloat(view, "translationY", 0f, -10f, 0f).apply {
                    duration = 600L
                    repeatCount = ValueAnimator.INFINITE
                }
                val sx = ObjectAnimator.ofFloat(view, "scaleX", 1f, 1.04f, 0.98f, 1.03f, 1f).apply {
                    duration = 600L
                    repeatCount = ValueAnimator.INFINITE
                }
                set.playTogether(jump, sx)
            }
            MOOD_SLEEP -> {
                val tilt = ObjectAnimator.ofFloat(view, "rotation", -3f, 3f).apply {
                    duration = 2200L
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                }
                set.play(tilt)
            }
            MOOD_TALK -> {
                val pulse = ObjectAnimator.ofFloat(view, "translationY", 0f, -3f, 0f).apply {
                    duration = 440L
                    repeatCount = ValueAnimator.INFINITE
                }
                set.play(pulse)
            }
            else -> {
                val gentleFloat = ObjectAnimator.ofFloat(view, "translationY", 0f, -5f).apply {
                    duration = 1600L
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                }
                set.play(gentleFloat)
            }
        }
        set.start()
        return set
    }
}
