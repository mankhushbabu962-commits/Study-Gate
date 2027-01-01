package com.padhai.focusgate

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MorningQuizGoalActivity : AppCompatActivity() {

    companion object {
        private val HOUR_CHOICES = listOf(1, 2, 3, 4, 5, 6, 7, 8, 10, 12)
        private const val STATE_QUIZ_PASSED = "state_quiz_passed"
        private const val STATE_SELECTED_HOURS = "state_selected_hours"
        private const val STATE_SELECTED_ANSWERS = "state_selected_answers"
        private const val STATE_QUESTION_TEXTS = "state_question_texts"
    }

    private lateinit var questions: List<McqQuestion>
    private var selectedAnswers = IntArray(5) { -1 }
    private var quizPassed = false
    private var selectedHours = 5
    private var goalCommitInFlight = false

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_QUIZ_PASSED, quizPassed)
        outState.putInt(STATE_SELECTED_HOURS, selectedHours)
        outState.putIntArray(STATE_SELECTED_ANSWERS, selectedAnswers)
        if (::questions.isInitialized) {
            outState.putStringArrayList(STATE_QUESTION_TEXTS, ArrayList(questions.map { it.q }))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.ensureDailyReset(this)

        if (!Prefs.canUpdateGoalToday(this)) {
            val msg = if (Prefs.wasGoalUpdatedToday(this)) {
                "आज का समय पहले ही सेट हो चुका है — अब कल सुबह 4:00 बजे ही बदल सकेंगे।"
            } else {
                "समय सिर्फ़ सुबह 4:00 से 10:00 बजे के बीच ही बदला जा सकता है!"
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val defaultHr = (Prefs.getBaseGoalMinutes(this) / 60).coerceIn(1, 12)
        selectedHours = HOUR_CHOICES.minByOrNull { kotlin.math.abs(it - defaultHr) } ?: 5

        if (savedInstanceState != null) {
            quizPassed = savedInstanceState.getBoolean(STATE_QUIZ_PASSED, false)
            val restoredHr = savedInstanceState.getInt(STATE_SELECTED_HOURS, selectedHours)
            selectedHours = if (HOUR_CHOICES.contains(restoredHr)) restoredHr else selectedHours
            val restoredAns = savedInstanceState.getIntArray(STATE_SELECTED_ANSWERS)
            val restoredTexts = savedInstanceState.getStringArrayList(STATE_QUESTION_TEXTS).orEmpty()
            val restoredQs = QuestionBank.findQuestionsByTexts(restoredTexts)
            if (restoredQs.size == 5) {
                questions = restoredQs
                if (restoredAns != null && restoredAns.size == 5) {
                    selectedAnswers = restoredAns
                }
            } else {
                questions = QuestionBank.pickFiveQuestions(
                    Prefs.getUserClass(this),
                    Prefs.getUserBoard(this),
                    ""
                )
            }
        } else {
            questions = QuestionBank.pickFiveQuestions(
                Prefs.getUserClass(this),
                Prefs.getUserBoard(this),
                ""
            )
        }

        renderScreen()
    }

    private fun renderScreen() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(UiKit.BG_WHITE)
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                UiKit.dp(this@MorningQuizGoalActivity, 18),
                UiKit.dp(this@MorningQuizGoalActivity, 20),
                UiKit.dp(this@MorningQuizGoalActivity, 18),
                UiKit.dp(this@MorningQuizGoalActivity, 28)
            )
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backBtn = UiKit.outlineButton(this, "← वापस").apply {
            setOnClickListener { finish() }
        }
        val heading = TextView(this).apply {
            text = if (quizPassed) "आज का समय चुनें (सिर्फ़ 1 बार)" else "5 ऑब्जेक्टिव प्रश्न"
            textSize = 18.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.INK_DARK)
            setPadding(UiKit.dp(this@MorningQuizGoalActivity, 12), 0, 0, 0)
        }
        topRow.addView(backBtn)
        topRow.addView(heading)

        val profileSub = TextView(this).apply {
            text = "${Prefs.getUserClass(this@MorningQuizGoalActivity)} • ${Prefs.getUserBoard(this@MorningQuizGoalActivity)}"
            textSize = 12f
            setTextColor(UiKit.ROYAL_BLUE_DEEP)
            setPadding(0, UiKit.dp(this@MorningQuizGoalActivity, 10), 0, UiKit.dp(this@MorningQuizGoalActivity, 6))
        }

        root.addView(topRow)
        root.addView(profileSub)

        val cardGap = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@MorningQuizGoalActivity, 12) }

        if (!quizPassed) {
            val infoTv = TextView(this).apply {
                text = "नीचे के 5 ऑब्जेक्टिव सवालों के सही जवाब दें और आज का पढ़ाई समय सेट करें। एक बार सेव होने के बाद आज दोबारा बदलने का मौका नहीं मिलेगा।"
                textSize = 12.5f
                setTextColor(UiKit.INK_MUTED)
            }
            root.addView(infoTv)

            questions.forEachIndexed { idx, qObj ->
                val qCard = UiKit.makeCard(this, 14)
                val qTv = TextView(this).apply {
                    text = "${idx + 1}. ${qObj.q}"
                    textSize = 14.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiKit.INK_DARK)
                    setPadding(0, 0, 0, UiKit.dp(this@MorningQuizGoalActivity, 8))
                }
                val rg = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
                qObj.options.forEachIndexed { optIdx, optText ->
                    val rb = RadioButton(this).apply {
                        id = View.generateViewId()
                        text = optText
                        textSize = 13.5f
                        setTextColor(UiKit.INK_DARK)
                        setPadding(
                            UiKit.dp(this@MorningQuizGoalActivity, 6),
                            UiKit.dp(this@MorningQuizGoalActivity, 6),
                            UiKit.dp(this@MorningQuizGoalActivity, 6),
                            UiKit.dp(this@MorningQuizGoalActivity, 6)
                        )
                        isChecked = selectedAnswers[idx] == optIdx
                        setOnClickListener { selectedAnswers[idx] = optIdx }
                    }
                    rg.addView(rb)
                }
                qCard.addView(qTv)
                qCard.addView(rg)
                root.addView(qCard, cardGap)
            }

            val submitBtn = UiKit.primaryButton(this, "उत्तर जाँचें और आगे बढ़ें").apply {
                setOnClickListener {
                    if (selectedAnswers.any { it == -1 }) {
                        Toast.makeText(
                            this@MorningQuizGoalActivity,
                            "कृपया सभी 5 प्रश्नों के उत्तर चुनें!",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@setOnClickListener
                    }
                    var correct = 0
                    for (i in questions.indices) {
                        if (selectedAnswers[i] == questions[i].correctIndex) correct++
                    }
                    if (correct > 0) {
                        FocusPetManager.earnQuizReward(this@MorningQuizGoalActivity, correct)
                    }
                    if (correct == questions.size) {
                        quizPassed = true
                        Toast.makeText(
                            this@MorningQuizGoalActivity,
                            "शाबाश! सभी 5 उत्तर सही — अब आज का समय चुनें।",
                            Toast.LENGTH_SHORT
                        ).show()
                        renderScreen()
                    } else {
                        Toast.makeText(
                            this@MorningQuizGoalActivity,
                            "$correct/5 सही हुए। नए 5 प्रश्न आ रहे हैं — फिर प्रयास करें!",
                            Toast.LENGTH_LONG
                        ).show()
                        selectedAnswers = IntArray(5) { -1 }
                        questions = QuestionBank.pickFiveQuestions(
                            Prefs.getUserClass(this@MorningQuizGoalActivity),
                            Prefs.getUserBoard(this@MorningQuizGoalActivity),
                            ""
                        )
                        renderScreen()
                    }
                }
            }
            root.addView(submitBtn, cardGap)
        } else {
            val pickCard = UiKit.makeCard(this, 18)
            val okBadge = TextView(this).apply {
                text = "✓ सभी 5 प्रश्न सही हल हुए"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.GREEN_OK)
                background = UiKit.roundedBox(this@MorningQuizGoalActivity, UiKit.GREEN_SOFT, UiKit.GREEN_OK, 999, 1)
                setPadding(
                    UiKit.dp(this@MorningQuizGoalActivity, 14),
                    UiKit.dp(this@MorningQuizGoalActivity, 6),
                    UiKit.dp(this@MorningQuizGoalActivity, 14),
                    UiKit.dp(this@MorningQuizGoalActivity, 6)
                )
            }
            val askTv = TextView(this).apply {
                text = "आज कितने घंटे पढ़ाई करनी है?"
                textSize = 18f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.INK_DARK)
                setPadding(0, UiKit.dp(this@MorningQuizGoalActivity, 16), 0, UiKit.dp(this@MorningQuizGoalActivity, 12))
            }

            val hourButtons = mutableListOf<Pair<Int, Button>>()
            val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            fun refreshHourChips() {
                for ((hr, btn) in hourButtons) {
                    if (hr == selectedHours) {
                        btn.setTextColor(Color.WHITE)
                        btn.background = UiKit.roundedBox(this@MorningQuizGoalActivity, UiKit.ROYAL_BLUE, Color.TRANSPARENT, 12, 0)
                    } else {
                        btn.setTextColor(UiKit.INK_DARK)
                        btn.background = UiKit.roundedBox(this@MorningQuizGoalActivity, UiKit.BG_SURFACE_SOFT, UiKit.BORDER_BLUE, 12, 1)
                    }
                }
            }

            for (pair in HOUR_CHOICES.chunked(2)) {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = UiKit.dp(this@MorningQuizGoalActivity, 8) }
                }
                for ((idxInRow, hr) in pair.withIndex()) {
                    val b = UiKit.outlineButton(this, "$hr घंटे").apply {
                        setTypeface(null, Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (idxInRow == 0) rightMargin = UiKit.dp(this@MorningQuizGoalActivity, 8)
                        }
                        setOnClickListener {
                            selectedHours = hr
                            refreshHourChips()
                        }
                    }
                    hourButtons.add(hr to b)
                    r.addView(b)
                }
                grid.addView(r)
            }
            refreshHourChips()

            val saveTimeBtn = UiKit.primaryButton(this, "आज का समय लॉक करें (दोबारा नहीं बदलेगा)").apply {
                setOnClickListener {
                    if (goalCommitInFlight) return@setOnClickListener
                    goalCommitInFlight = true
                    isEnabled = false
                    val result = Prefs.commitMorningGoalMinutes(
                        this@MorningQuizGoalActivity,
                        selectedHours * 60
                    )
                    if (result == null) {
                        Toast.makeText(
                            this@MorningQuizGoalActivity,
                            "आज का समय पहले से लॉक है।",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                        return@setOnClickListener
                    }
                    val (totalMins, addedDebt) = result
                    GuardForegroundService.start(this@MorningQuizGoalActivity)
                    if (UsageHelper.isGoalCompleted(this@MorningQuizGoalActivity)) {
                        BlockerAccessibilityService.dismissActiveBlockOverlays()
                    }
                    val msg = if (addedDebt > 0) {
                        "आज का कुल समय: ${totalMins / 60}h ${totalMins % 60}m (कल का बाकी ${addedDebt / 60}h ${addedDebt % 60}m भी जुड़ा!)"
                    } else {
                        "✓ आज का पढ़ाई लक्ष्य ${totalMins / 60}h ${totalMins % 60}m लॉक हो गया!"
                    }
                    Toast.makeText(this@MorningQuizGoalActivity, msg, Toast.LENGTH_LONG).show()
                    finish()
                }
            }

            pickCard.addView(okBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            pickCard.addView(askTv)
            pickCard.addView(grid)
            pickCard.addView(saveTimeBtn, cardGap)
            root.addView(pickCard, cardGap)
        }

        scroll.addView(root)
        UiKit.applySafeSystemInsets(scroll)
        setContentView(scroll)
    }
}
