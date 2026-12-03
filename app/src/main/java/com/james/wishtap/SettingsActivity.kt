package com.james.wishtap

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * SettingsActivity — halaman pengaturan Wishtap (UI programmatic, tanpa XML).
 *
 * Bisa dibuka dari 3 tempat:
 *  1. Ikon aplikasi Wishtap (lewat MainActivity)
 *  2. Ikon gear di keyboard (WishtapIME memanggil Intent ini)
 *  3. Pengaturan Android > Bahasa & input > Keyboard di layar > Wishtap
 *     (android:settingsActivity di res/xml/method.xml, exported=true di Manifest)
 *
 * Semua pengaturan disimpan lokal di HP (Prefs), tanpa akun dan tanpa server.
 * UI tidak pernah dibangun ulang saat toggle berubah, supaya posisi scroll
 * tidak lompat ke atas.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var scrollView: ScrollView

    private lateinit var swSound: Switch
    private lateinit var swVibrate: Switch
    private lateinit var swPredict: Switch
    private lateinit var swAutotext: Switch
    private lateinit var swDyn: Switch

    private lateinit var rgNum: RadioGroup
    private lateinit var rgDynMode: RadioGroup
    private lateinit var rgCorner: RadioGroup
    private lateinit var rgPad: RadioGroup
    private lateinit var rgLang: RadioGroup

    private lateinit var numButtons: Map<String, RadioButton>
    private lateinit var dynModeButtons: Map<String, RadioButton>
    private lateinit var cornerButtons: Map<String, RadioButton>
    private lateinit var padButtons: Map<String, RadioButton>
    private lateinit var langButtons: Map<String, RadioButton>

    private lateinit var btnLang: Button
    private lateinit var themeNameView: TextView

    private val themeSwatches = mutableListOf<Button>()
    private val accentSwatches = mutableListOf<Button>()

    /** true saat refreshAll() mengubah widget secara programmatic; listener diabaikan. */
    private var updating = false

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use {
                    it.write(Prefs.exportJson().toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Diekspor", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal mengekspor", Toast.LENGTH_SHORT).show()
            }
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val json = contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                if (Prefs.importJson(json)) {
                    refreshAll()
                    Toast.makeText(this, "Impor berhasil", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "File tidak valid", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal mengimpor", Toast.LENGTH_SHORT).show()
            }
        }

    fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        AutoTextManager.init(this)

        scrollView = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        scrollView.addView(container)
        setContentView(scrollView)

        // Judul
        container.addView(TextView(this).apply {
            text = "Pengaturan Wishtap"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        container.addView(TextView(this).apply {
            text = "Semua tersimpan di HP, tanpa akun dan tanpa server."
            textSize = 14f
            setPadding(0, dp(4), 0, 0)
        })

        // ---- Baris cepat ----
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, 0)
        }
        fun quickButton(label: String): Button = Button(this).apply {
            text = label
            textSize = 11f
            setPadding(dp(2), dp(4), dp(2), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(4)
            }
        }
        btnLang = quickButton("🌐 " + Prefs.lang.uppercase())
        btnLang.setOnClickListener {
            val order = listOf("id", "en", "ar")
            val next = order[(order.indexOf(Prefs.lang) + 1).mod(order.size)]
            Prefs.lang = next
            refreshLang()
        }
        val btnClipboard = quickButton("Clipboard")
        btnClipboard.setOnClickListener {
            Toast.makeText(this, "Buka dari keyboard", Toast.LENGTH_SHORT).show()
        }
        val btnInstan = quickButton("Instan")
        btnInstan.setOnClickListener {
            Toast.makeText(this, "Buka dari keyboard", Toast.LENGTH_SHORT).show()
        }
        val btnAutoText = quickButton("Auto-Text")
        btnAutoText.setOnClickListener {
            startActivity(Intent(this, AutoTextActivity::class.java))
        }
        val btnExport = quickButton("Ekspor")
        btnExport.setOnClickListener { exportLauncher.launch("wishtap-backup.json") }
        val btnImport = quickButton("Impor")
        btnImport.setOnClickListener { importLauncher.launch("application/json") }
        for (b in listOf(btnLang, btnClipboard, btnInstan, btnAutoText, btnExport, btnImport)) {
            quickRow.addView(b)
        }
        container.addView(quickRow)

        // ---- Toggle ----
        swSound = makeSwitch(container, "Suara ketik", Prefs.sound) { Prefs.sound = it }
        swVibrate = makeSwitch(container, "Getar", Prefs.vibrate) { Prefs.vibrate = it }
        swPredict = makeSwitch(container, "Prediksi/Saran", Prefs.predict) { Prefs.predict = it }
        swAutotext = makeSwitch(container, "Auto-Text aktif", Prefs.autotextEnabled) { Prefs.autotextEnabled = it }

        // ---- Mode Angka (saling eksklusif) ----
        container.addView(sectionTitle("Mode Angka — pilih salah satu"))
        val num = makeRadioGroup(
            listOf("none" to "Tidak ada", "numrow" to "Baris Angka", "swipenum" to "Geser Bawah Huruf = Angka"),
            Prefs.numMode
        ) { Prefs.numMode = it }
        rgNum = num.first
        numButtons = num.second
        container.addView(rgNum)

        // ---- Tema: 20 swatch ----
        container.addView(sectionTitle("Tema"))
        val grid = GridLayout(this).apply { columnCount = 10 }
        for (theme in ThemeManager.THEMES) {
            val swatch = Button(this).apply {
                contentDescription = theme.name
                layoutParams = GridLayout.LayoutParams().apply {
                    width = dp(28)
                    height = dp(28)
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
                setOnClickListener {
                    Prefs.themeId = theme.id
                    Prefs.dynEnabled = false
                    if (::swDyn.isInitialized) swDyn.isChecked = false
                    refreshThemeSelection()
                }
            }
            themeSwatches.add(swatch)
            grid.addView(swatch)
        }
        container.addView(grid)
        themeNameView = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(4), 0, 0)
        }
        container.addView(themeNameView)

        // ---- Tema Dinamis ----
        container.addView(sectionTitle("Tema Dinamis"))
        swDyn = Switch(this).apply {
            text = "Tema Dinamis"
            isChecked = Prefs.dynEnabled
            setOnCheckedChangeListener { _, checked ->
                if (updating) return@setOnCheckedChangeListener
                Prefs.dynEnabled = checked
                refreshThemeSelection()
            }
        }
        container.addView(swDyn)
        val accentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        for ((name, hex) in ThemeManager.DYN_ACCENTS) {
            val swatch = Button(this).apply {
                contentDescription = name
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    Prefs.dynAccent = hex
                    Prefs.dynEnabled = true
                    swDyn.isChecked = true
                    refreshAccentSelection()
                    refreshThemeSelection()
                }
            }
            accentSwatches.add(swatch)
            accentRow.addView(swatch)
        }
        container.addView(accentRow)
        val dynMode = makeRadioGroup(
            listOf("auto" to "Otomatis", "light" to "Terang", "dark" to "Gelap"),
            Prefs.dynMode
        ) { Prefs.dynMode = it }
        rgDynMode = dynMode.first
        dynModeButtons = dynMode.second
        container.addView(rgDynMode)

        // ---- Sudut Keyboard ----
        container.addView(sectionTitle("Sudut Keyboard"))
        val corner = makeRadioGroup(
            listOf(
                "rounded" to "Rounded",
                "rounder" to "Lebih Rounded",
                "pill" to "Lonjong/Pill",
                "sharp" to "Lancip"
            ),
            Prefs.corner
        ) { Prefs.corner = it }
        rgCorner = corner.first
        cornerButtons = corner.second
        container.addView(rgCorner)

        // ---- Padding Bawah ----
        container.addView(sectionTitle("Padding Bawah"))
        val pad = makeRadioGroup(
            listOf("none" to "0", "s" to "S", "m" to "M", "l" to "L"),
            Prefs.bottomPad
        ) { Prefs.bottomPad = it }
        rgPad = pad.first
        padButtons = pad.second
        container.addView(rgPad)

        // ---- Bahasa ----
        container.addView(sectionTitle("Bahasa"))
        val lang = makeRadioGroup(
            listOf("id" to "Indonesia", "en" to "English", "ar" to "العربية"),
            Prefs.lang
        ) {
            Prefs.lang = it
            refreshLang()
        }
        rgLang = lang.first
        langButtons = lang.second
        container.addView(rgLang)

        // ---- Kembali ----
        container.addView(Button(this).apply {
            text = "Kembali"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(24) }
            setOnClickListener { finish() }
        })

        refreshAll()

        // Pulihkan posisi scroll
        val savedY = savedInstanceState?.getInt(KEY_SCROLL_Y, 0) ?: 0
        if (savedY > 0) scrollView.post { scrollView.scrollTo(0, savedY) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(KEY_SCROLL_Y, scrollView.scrollY)
        super.onSaveInstanceState(outState)
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 16f
        setTypeface(null, android.graphics.Typeface.BOLD)
        setPadding(0, dp(20), 0, dp(4))
    }

    private fun makeSwitch(parent: LinearLayout, label: String, checked: Boolean, onChange: (Boolean) -> Unit): Switch {
        return Switch(this).apply {
            text = label
            isChecked = checked
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            setOnCheckedChangeListener { _, isChecked ->
                if (updating) return@setOnCheckedChangeListener
                onChange(isChecked)
            }
        }.also { parent.addView(it) }
    }

    /** RadioGroup + peta nilai -> RadioButton. Pilihan awal dicentang dulu, listener dipasang setelahnya. */
    private fun makeRadioGroup(
        options: List<Pair<String, String>>,
        current: String,
        onSelect: (String) -> Unit
    ): Pair<RadioGroup, Map<String, RadioButton>> {
        val rg = RadioGroup(this)
        val map = mutableMapOf<String, RadioButton>()
        for ((value, label) in options) {
            val rb = RadioButton(this).apply {
                text = label
                id = View.generateViewId()
            }
            map[value] = rb
            rg.addView(rb)
        }
        map[current]?.isChecked = true
        rg.setOnCheckedChangeListener { _, checkedId ->
            if (updating) return@setOnCheckedChangeListener
            val value = map.entries.firstOrNull { it.value.id == checkedId }?.key ?: return@setOnCheckedChangeListener
            onSelect(value)
        }
        return rg to map
    }

    /** Swatch bulat. Warna sudah berupa Int (ThemeDef.c1/c2 adalah Int);
        aksen dinamis berupa hex String, jadi diparse dulu di pemanggil. */
    private fun swatchDrawable(color: Int, selected: Boolean, ring: Int?): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            if (selected) {
                setStroke(dp(3), ring ?: Color.BLACK)
            } else {
                setStroke(dp(1), Color.parseColor("#CCCCCC"))
            }
        }
    }

    private fun currentThemeLabel(): String {
        if (Prefs.dynEnabled) {
            val accentName = ThemeManager.DYN_ACCENTS.firstOrNull { it.second == Prefs.dynAccent }?.first
            return if (accentName != null) "Dinamis · $accentName" else "Dinamis"
        }
        return ThemeManager.THEMES.firstOrNull { it.id == Prefs.themeId }?.name ?: Prefs.themeId
    }

    private fun refreshThemeSelection() {
        ThemeManager.THEMES.forEachIndexed { index, theme ->
            val selected = !Prefs.dynEnabled && theme.id == Prefs.themeId
            themeSwatches.getOrNull(index)?.background = swatchDrawable(theme.c1, selected, theme.c2)
        }
        themeNameView.text = currentThemeLabel()
    }

    private fun refreshAccentSelection() {
        ThemeManager.DYN_ACCENTS.forEachIndexed { index, (_, hex) ->
            val selected = Prefs.dynEnabled && Prefs.dynAccent == hex
            accentSwatches.getOrNull(index)?.background =
                swatchDrawable(ThemeManager.parseColor(hex), selected, null)
        }
    }

    private fun refreshLang() {
        btnLang.text = "🌐 " + Prefs.lang.uppercase()
        langButtons[Prefs.lang]?.isChecked = true
    }

    /** Perbarui semua widget dari Prefs tanpa membangun ulang UI (posisi scroll aman). */
    private fun refreshAll() {
        updating = true
        try {
            swSound.isChecked = Prefs.sound
            swVibrate.isChecked = Prefs.vibrate
            swPredict.isChecked = Prefs.predict
            swAutotext.isChecked = Prefs.autotextEnabled
            swDyn.isChecked = Prefs.dynEnabled
            numButtons[Prefs.numMode]?.isChecked = true
            dynModeButtons[Prefs.dynMode]?.isChecked = true
            cornerButtons[Prefs.corner]?.isChecked = true
            padButtons[Prefs.bottomPad]?.isChecked = true
            refreshLang()
            refreshThemeSelection()
            refreshAccentSelection()
        } finally {
            updating = false
        }
    }

    companion object {
        private const val KEY_SCROLL_Y = "scroll_y"
    }
}
