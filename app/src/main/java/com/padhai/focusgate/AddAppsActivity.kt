package com.padhai.focusgate

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class AddAppsActivity : AppCompatActivity() {

    private data class AppEntry(
        val name: String,
        val pkg: String,
        val icon: Drawable
    )

    companion object {
        private const val STATE_SELECTED = "state_newly_selected"
    }

    private var isStudyMode = true
    private val newlySelected = mutableSetOf<String>()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_SELECTED, ArrayList(newlySelected))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Prefs.isSetupCompleted(this)) {
            finish()
            return
        }
        savedInstanceState?.getStringArrayList(STATE_SELECTED)?.let { newlySelected.addAll(it) }
        isStudyMode = intent.getBooleanExtra("is_study_mode", true)
        Prefs.ensureBaselineSnapshot(this)

        // STRICT FILTER: ONLY apps downloaded/installed AFTER setup/update!
        val newlyDownloadedApps = loadOnlyNewlyDownloadedApps()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiKit.BG_WHITE)
            setPadding(
                UiKit.dp(this@AddAppsActivity, 18),
                UiKit.dp(this@AddAppsActivity, 20),
                UiKit.dp(this@AddAppsActivity, 18),
                UiKit.dp(this@AddAppsActivity, 18)
            )
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backBtn = UiKit.outlineButton(this, "← वापस").apply {
            setOnClickListener { finish() }
        }
        val titleTv = TextView(this).apply {
            text = if (isStudyMode) "नया डाउनलोड पढ़ाई ऐप" else "नया डाउनलोड ज़रूरी ऐप"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(UiKit.INK_DARK)
            setPadding(UiKit.dp(this@AddAppsActivity, 12), 0, 0, 0)
        }
        topRow.addView(backBtn)
        topRow.addView(titleTv)

        val noteTv = TextView(this).apply {
            text = "यहाँ सिर्फ़ वही नए ऐप्स दिखेंगे जो आपने FocusGate सेटअप करने के बाद डाउनलोड किए हैं। पहले से मौजूद कोई भी पुराना ऐप यहाँ नहीं जोड़ा जा सकता।"
            textSize = 12f
            setTextColor(UiKit.ROYAL_BLUE_DEEP)
            background = UiKit.roundedBox(this@AddAppsActivity, UiKit.ROYAL_BLUE_SOFT, Color.TRANSPARENT, 12, 0)
            setPadding(
                UiKit.dp(this@AddAppsActivity, 12),
                UiKit.dp(this@AddAppsActivity, 8),
                UiKit.dp(this@AddAppsActivity, 12),
                UiKit.dp(this@AddAppsActivity, 8)
            )
        }

        val gapSm = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@AddAppsActivity, 10) }

        root.addView(topRow)
        root.addView(noteTv, gapSm)

        if (newlyDownloadedApps.isEmpty()) {
            val emptyCard = UiKit.makeCard(this, 22).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val emptyTitle = TextView(this).apply {
                text = "कोई नया डाउनलोड ऐप नहीं मिला"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(UiKit.INK_DARK)
                gravity = Gravity.CENTER
            }
            val emptyDesc = TextView(this).apply {
                text = "सेटअप पूरा होने के बाद अभी तक कोई नया ऐप इंस्टॉल नहीं किया गया है।\n\nजब आप भविष्य में कोई नया पढ़ाई ऐप डाउनलोड करेंगे, तो सिर्फ़ वही ऐप यहाँ ऊपर दिखाई देगा।"
                textSize = 13f
                setTextColor(UiKit.INK_MUTED)
                gravity = Gravity.CENTER
                setPadding(0, UiKit.dp(this@AddAppsActivity, 10), 0, 0)
            }
            emptyCard.addView(emptyTitle)
            emptyCard.addView(emptyDesc)
            root.addView(
                emptyCard,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiKit.dp(this@AddAppsActivity, 24) }
            )
            UiKit.applySafeSystemInsets(root, extraLeftDp = 18, extraTopDp = 16, extraRightDp = 18, extraBottomDp = 18)
            setContentView(root)
            return
        }

        val searchEt = EditText(this).apply {
            hint = "नया ऐप खोजें (${newlyDownloadedApps.size} नए ऐप्स)..."
            textSize = 14f
            setTextColor(UiKit.INK_DARK)
            background = UiKit.roundedBox(this@AddAppsActivity, UiKit.CARD_WHITE, UiKit.BORDER_LIGHT, 14, 1)
            setPadding(
                UiKit.dp(this@AddAppsActivity, 14),
                UiKit.dp(this@AddAppsActivity, 10),
                UiKit.dp(this@AddAppsActivity, 14),
                UiKit.dp(this@AddAppsActivity, 10)
            )
            isSingleLine = true
            visibility = if (newlyDownloadedApps.size > 4) View.VISIBLE else View.GONE
        }

        val listScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                topMargin = UiKit.dp(this@AddAppsActivity, 10)
                bottomMargin = UiKit.dp(this@AddAppsActivity, 10)
            }
        }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listScroll.addView(listBox)

        val saveBtn = UiKit.primaryButton(this, "जोड़ने के लिए नया ऐप चुनें").apply {
            setOnClickListener {
                if (newlySelected.isEmpty()) {
                    Toast.makeText(this@AddAppsActivity, "जोड़ने के लिए कम से कम 1 नया ऐप चुनें", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val added = if (isStudyMode) {
                    Prefs.addNewStudyAppsOnly(this@AddAppsActivity, newlySelected)
                } else {
                    Prefs.addNewEssentialAppsOnly(this@AddAppsActivity, newlySelected)
                }
                if (added > 0) {
                    Toast.makeText(this@AddAppsActivity, "✓ $added नया ऐप परमानेंट जोड़ दिया गया!", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this@AddAppsActivity, "यह ऐप पहले से मौजूद था — कोई नया ऐप नहीं जोड़ा गया।", Toast.LENGTH_LONG).show()
                }
                finish()
            }
        }

        fun updateSaveLabel() {
            saveBtn.text = if (newlySelected.isEmpty()) {
                "जोड़ने के लिए नया ऐप चुनें"
            } else {
                "जोड़ें और लॉक करें (+${newlySelected.size})"
            }
        }

        fun populate(query: String) {
            listBox.removeAllViews()
            val q = query.trim().lowercase(Locale.ROOT)
            val filtered = if (q.isEmpty()) newlyDownloadedApps else newlyDownloadedApps.filter { it.name.lowercase(Locale.ROOT).contains(q) }
            val rowLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = UiKit.dp(this@AddAppsActivity, 8) }

            for (app in filtered) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiKit.roundedBox(this@AddAppsActivity, UiKit.CARD_WHITE, UiKit.BORDER_LIGHT, 14, 1)
                    val p = UiKit.dp(this@AddAppsActivity, 11)
                    setPadding(p, p, p, p)
                }

                val iv = ImageView(this).apply {
                    setImageDrawable(app.icon)
                    layoutParams = LinearLayout.LayoutParams(
                        UiKit.dp(this@AddAppsActivity, 38),
                        UiKit.dp(this@AddAppsActivity, 38)
                    )
                }

                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(UiKit.dp(this@AddAppsActivity, 12), 0, UiKit.dp(this@AddAppsActivity, 8), 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val nameTv = TextView(this).apply {
                    text = app.name
                    textSize = 14.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(UiKit.INK_DARK)
                    maxLines = 1
                }
                val stateTv = TextView(this).apply {
                    val on = newlySelected.contains(app.pkg)
                    text = if (on) "जोड़ने के लिए चुना गया" else "नया डाउनलोड ऐप"
                    textSize = 11.5f
                    setTextColor(if (on) UiKit.ROYAL_BLUE_DEEP else UiKit.INK_MUTED)
                }
                col.addView(nameTv)
                col.addView(stateTv)

                val sw = Switch(this).apply {
                    isChecked = newlySelected.contains(app.pkg)
                    setOnCheckedChangeListener { _, isChecked ->
                        if (isChecked) newlySelected.add(app.pkg) else newlySelected.remove(app.pkg)
                        stateTv.text = if (isChecked) "जोड़ने के लिए चुना गया" else "नया डाउनलोड ऐप"
                        stateTv.setTextColor(if (isChecked) UiKit.ROYAL_BLUE_DEEP else UiKit.INK_MUTED)
                        updateSaveLabel()
                    }
                }

                row.setOnClickListener { sw.isChecked = !sw.isChecked }
                row.addView(iv)
                row.addView(col)
                row.addView(sw)
                listBox.addView(row, rowLp)
            }
        }

        searchEt.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                populate(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        populate("")
        updateSaveLabel()

        root.addView(searchEt, gapSm)
        root.addView(listScroll)
        root.addView(
            saveBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        UiKit.applySafeSystemInsets(root, extraLeftDp = 18, extraTopDp = 16, extraRightDp = 18, extraBottomDp = 18)
        setContentView(root)
    }

    /**
     * Returns ONLY apps that were NOT present on the device at setup/update time!
     */
    private fun loadOnlyNewlyDownloadedApps(): List<AppEntry> {
        val pm = packageManager
        val map = linkedMapOf<String, AppEntry>()

        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            } else {
                pm.queryIntentActivities(mainIntent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (map.containsKey(pkg) || !Prefs.isNewlyDownloadedApp(this, pkg)) continue
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isBlank()) continue
            val icon = try { ri.loadIcon(pm) } catch (_: Exception) { pm.defaultActivityIcon }
            map[pkg] = AppEntry(label, pkg, icon)
        }

        val installed = try {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
        } catch (_: Exception) {
            emptyList()
        }
        for (ai in installed) {
            val pkg = ai.packageName ?: continue
            if (map.containsKey(pkg) || !Prefs.isNewlyDownloadedApp(this, pkg)) continue
            val isUser = (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0
            if (!isUser) continue
            val label = pm.getApplicationLabel(ai)?.toString()?.trim().orEmpty()
            if (label.isBlank() || label == pkg) continue
            val icon = try { pm.getApplicationIcon(ai) } catch (_: Exception) { pm.defaultActivityIcon }
            map[pkg] = AppEntry(label, pkg, icon)
        }

        return map.values.sortedBy { it.name.lowercase(Locale.ROOT) }
    }
}
