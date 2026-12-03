package com.james.wishtap

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager as SysClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodSubtype
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.james.wishtap.ThemeManager.Palette
import java.util.ArrayDeque
import java.util.Locale

/**
 * WishtapIME — InputMethodService lengkap untuk keyboard Wishtap.
 *
 * UI dibangun sepenuhnya secara programatik (tanpa KeyboardView yang
 * sudah deprecated): suggestion bar, toolbar edit, lapisan huruf /
 * simbol / numpad, serta panel Pengaturan, Clipboard, Instan,
 * Auto-Text, Emoji, dan Suara — semuanya di dalam satu container
 * dengan tinggi tetap supaya ukuran keyboard tidak berubah saat
 * berpindah mode.
 *
 * Lapisan data (Prefs / ThemeManager / AutoTextManager / ClipStore /
 * EmojiData / InstantHelper) dipakai persis sesuai kontrak API yang
 * diberikan; file ini tidak mendefinisikan ulang API tersebut.
 */
class KeyboardRootView(context: Context) : LinearLayout(context) {

    /** Dipanggil saat gesture swipe terdeteksi: (dx, dy, downX, downY) dalam px. */
    var onSwipe: ((dx: Float, dy: Float, downX: Float, downY: Float) -> Unit)? = null

    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private val swipeThresholdPx: Float
        get() = 24f * resources.displayMetrics.density

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                swiping = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!swiping) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (dx * dx + dy * dy > swipeThresholdPx * swipeThresholdPx) {
                        swiping = true
                    }
                }
                if (swiping) return true // telan MOVE supaya tidak ada tombol yang terpicu
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (swiping) {
                    swiping = false
                    if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        onSwipe?.invoke(ev.x - downX, ev.y - downY, downX, downY)
                    }
                    return true // telan UP supaya klik tombol tidak ikut jalan
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}

private enum class Layer {
    LETTERS, SYMBOLS, SYMBOLS2, NUMPAD, SETTINGS, CLIPBOARD, INSTANT, AUTOTEXT, EMOJI, VOICE
}

class WishtapIME : InputMethodService() {

    // ---------- state ----------
    private var rootView: KeyboardRootView? = null
    private var kbContainer: FrameLayout? = null
    private var suggestionBar: LinearLayout? = null
    private var toolbarRow: LinearLayout? = null
    private val suggestionViews = mutableListOf<TextView>()
    private val toolbarButtons = mutableListOf<Button>()
    private var candidates: List<Pair<String, Boolean>> = emptyList() // (teks, isAutoText)

    private var layer: Layer = Layer.LETTERS
    /** 0 = mati, 1 = shift sekali, 2 = caps lock. */
    private var shiftState = 0
    private var lastShiftTap = 0L
    private var favRowShown = false
    private var settingsScrollY = 0
    private var settingsScroll: ScrollView? = null
    private var activeEmojiCat = "histori"
    private var emojiEditFav = false
    private var altPopup: PopupWindow? = null

    /** Tombol huruf baris atas (q..p) untuk hit-test gesture geser-angka. */
    private var topLetterKeys: List<Pair<Char, View>> = emptyList()

    // Undo / Redo: snapshot (teks sebelum kursor, teks sesudah kursor).
    private val undoStack = ArrayDeque<Pair<String, String>>()
    private val redoStack = ArrayDeque<Pair<String, String>>()

    // Delete long-press repeat.
    private val deleteHandler = Handler(Looper.getMainLooper())
    private var deleteRepeating = false
    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            if (!deleteRepeating) return
            currentInputConnection?.deleteSurroundingText(1, 0)
            updateSuggestions()
            deleteHandler.postDelayed(this, 80)
        }
    }

    // Voice.
    private var recognizer: SpeechRecognizer? = null
    private var voiceStatus: TextView? = null

    // Tema aktif (diisi ulang di buildKeyboard()).
    private var curPalette: Palette? = null
    private var curKeyRadiusDp = 8
    private var curPanelRadiusDp = 12
    private var curKbRadiusDp = 12

    private val wordList = listOf(
        "selamat", "pagi", "siang", "sore", "malam", "terima", "kasih", "saya",
        "kamu", "kita", "sudah", "belum", "akan", "sedang", "hari", "ini",
        "besok", "kemarin", "keyboard", "wishtap", "coba", "halo", "apa",
        "kabar", "baik", "tolong", "maaf", "permisi", "sampai", "jumpa",
        "semoga", "sehat", "selalu", "kerja", "rumah", "sekolah", "makan",
        "minum", "tidur", "pergi", "pulang", "datang", "lihat", "baca",
        "tulis", "ketik", "cepat", "tekan", "tombol", "huruf", "angka",
        "simbol", "bahasa", "tema", "suara"
    )

    private val alternates: Map<Char, List<String>> = mapOf(
        'a' to listOf("à", "á", "â", "ä", "ã", "å", "æ"),
        'e' to listOf("è", "é", "ê", "ë"),
        'i' to listOf("ì", "í", "î", "ï"),
        'o' to listOf("ò", "ó", "ô", "ö", "õ"),
        'u' to listOf("ù", "ú", "û", "ü"),
        'c' to listOf("ç"),
        'n' to listOf("ñ"),
        's' to listOf("ß"),
        'y' to listOf("ÿ")
    )

    private val swipeNumMap: Map<Char, String> = mapOf(
        'q' to "1", 'w' to "2", 'e' to "3", 'r' to "4", 't' to "5",
        'y' to "6", 'u' to "7", 'i' to "8", 'o' to "9", 'p' to "0"
    )

    // ---------- lifecycle ----------

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        AutoTextManager.init(this)
        ClipStore.init(this)
    }

    override fun onCreateInputView(): View {
        if (rootView == null) buildRoot()
        buildKeyboard()
        return rootView!!
    }

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        super.onStartInput(info, restarting)
        layer = Layer.LETTERS
        shiftState = 0
        favRowShown = false
        rootView?.let {
            buildKeyboard()
            updateSuggestions()
        }
    }

    override fun onFinishInput() {
        altPopup?.dismiss()
        altPopup = null
        super.onFinishInput()
    }

    override fun onDestroy() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        super.onDestroy()
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        try {
            val tag = try {
                newSubtype.languageTag
            } catch (_: Exception) {
                ""
            }
            val lang = when {
                tag.startsWith("id", ignoreCase = true) -> "id"
                tag.startsWith("en", ignoreCase = true) -> "en"
                tag.startsWith("ar", ignoreCase = true) -> "ar"
                else -> null
            }
            if (lang != null && lang != Prefs.lang) {
                Prefs.lang = lang
                rootView?.let { buildKeyboard() }
            }
        } catch (_: Exception) {
        }
    }

    // ---------- util dasar ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpF(v: Int): Float = v * resources.displayMetrics.density

    private fun palette(): Palette = curPalette ?: ThemeManager.paletteFor(this)

    private fun keyDrawable(bg: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(bg)
            cornerRadius = dpF(if (Prefs.corner == "pill") 100 else radiusDp)
        }

    private fun styleKey(btn: Button, special: Boolean, activeAccent: Boolean = false) {
        val p = palette()
        val bg = when {
            activeAccent -> p.accent
            special -> p.specialBg
            else -> p.keyBg
        }
        val fg = when {
            activeAccent -> p.specialText
            special -> p.specialText
            else -> p.keyText
        }
        btn.background = keyDrawable(bg, curKeyRadiusDp)
        btn.setTextColor(fg)
        btn.elevation = dpF(2)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                btn.outlineSpotShadowColor = p.shadow
            } catch (_: Exception) {
            }
        }
    }

    private fun stylePanelButton(btn: Button, selected: Boolean = false) {
        val p = palette()
        btn.background = keyDrawable(if (selected) p.accent else p.keyBg, curKeyRadiusDp)
        btn.setTextColor(if (selected) p.specialText else p.keyText)
    }

    private fun playClick() {
        try {
            if (Prefs.sound) {
                (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
                    ?.playSoundEffect(AudioManager.FX_KEY_CLICK)
            }
        } catch (_: Exception) {
        }
        try {
            if (Prefs.vibrate) {
                val vib = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (vib != null && vib.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib.vibrate(
                            VibrationEffect.createOneShot(
                                18, VibrationEffect.DEFAULT_AMPLITUDE
                            )
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vib.vibrate(18)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun ic(): InputConnection? = currentInputConnection

    private fun extractedText(): android.view.inputmethod.ExtractedText? {
        return try {
            ic()?.getExtractedText(ExtractedTextRequest(), 0)
        } catch (_: Exception) {
            null
        }
    }

    private fun isPasswordField(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: 0
        val variation = type and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
    }

    // ---------- commit / edit ----------

    private fun commitText(text: String, newCursor: Int = 1) {
        val conn = ic() ?: return
        pushUndo()
        try {
            conn.commitText(text, newCursor)
        } catch (_: Exception) {
        }
        updateSuggestions()
    }

    /** Commit satu karakter teks biasa (huruf / simbol / angka). */
    private fun commitChar(ch: String) {
        if (ch == "." || ch == ",") {
            maybeExpandAutotext()
            commitText(ch)
            return
        }
        commitText(ch)
        if (shiftState == 1) {
            shiftState = 0
            buildKeyboard()
        }
    }

    private fun currentWord(): String {
        return try {
            val before = ic()?.getTextBeforeCursor(40, 0)?.toString() ?: ""
            before.takeLastWhile { it.isLetterOrDigit() || it == ';' }
        } catch (_: Exception) {
            ""
        }
    }

    /** Jika kata sebelum kursor adalah shortcut Auto-Text, ganti dengan ekspansinya. */
    private fun maybeExpandAutotext(): Boolean {
        if (!Prefs.autotextEnabled) return false
        val word = currentWord()
        if (word.isEmpty()) return false
        val expansion = try {
            AutoTextManager.lookup(word)
        } catch (_: Exception) {
            null
        } ?: return false
        val conn = ic() ?: return false
        pushUndo()
        try {
            conn.deleteSurroundingText(word.length, 0)
            conn.commitText(expansion, 1)
        } catch (_: Exception) {
        }
        updateSuggestions()
        return true
    }

    // ---------- undo / redo ----------

    private fun pushUndo() {
        if (isPasswordField()) return
        try {
            val et = extractedText() ?: return
            val text = et.text?.toString() ?: return
            val start = et.selectionStart.coerceIn(0, text.length)
            val before = text.substring(0, start).takeLast(1000)
            val after = text.substring(start).take(200)
            undoStack.addLast(before to after)
            while (undoStack.size > 30) undoStack.removeFirst()
            redoStack.clear()
        } catch (_: Exception) {
        }
    }

    private fun restoreSnapshot(snapshot: Pair<String, String>) {
        val conn = ic() ?: return
        try {
            val len = extractedText()?.text?.length ?: 0
            if (len > 0) conn.setSelection(0, len)
            conn.commitText(snapshot.first + snapshot.second, 1)
            conn.setSelection(snapshot.first.length, snapshot.first.length)
        } catch (_: Exception) {
        }
        updateSuggestions()
    }

    private fun doUndo() {
        if (undoStack.isEmpty() || isPasswordField()) return
        try {
            val et = extractedText()
            val text = et?.text?.toString() ?: ""
            val start = (et?.selectionStart ?: 0).coerceIn(0, text.length)
            redoStack.addLast(text.substring(0, start).takeLast(1000) to text.substring(start).take(200))
            val snap = undoStack.removeLast()
            restoreSnapshot(snap)
        } catch (_: Exception) {
        }
    }

    private fun doRedo() {
        if (redoStack.isEmpty() || isPasswordField()) return
        try {
            val et = extractedText()
            val text = et?.text?.toString() ?: ""
            val start = (et?.selectionStart ?: 0).coerceIn(0, text.length)
            undoStack.addLast(text.substring(0, start).takeLast(1000) to text.substring(start).take(200))
            val snap = redoStack.removeLast()
            restoreSnapshot(snap)
        } catch (_: Exception) {
        }
    }

    // ---------- suggestion bar ----------

    private fun updateSuggestions() {
        if (suggestionViews.isEmpty()) return
        val word = currentWord()
        val list = mutableListOf<Pair<String, Boolean>>()
        if (word.isNotEmpty()) {
            if (Prefs.autotextEnabled) {
                try {
                    AutoTextManager.lookup(word)?.let { list.add(it to true) }
                } catch (_: Exception) {
                }
            }
            if (Prefs.predict) {
                val lower = word.lowercase(Locale.getDefault())
                wordList.filter { it.startsWith(lower) && it != lower }
                    .take(2)
                    .forEach { list.add(it to false) }
            }
        }
        candidates = list.take(3)
        val p = palette()
        suggestionViews.forEachIndexed { i, tv ->
            if (i < candidates.size) {
                tv.text = candidates[i].first
                tv.setTextColor(if (candidates[i].second) p.accent else p.keyText)
            } else {
                tv.text = ""
            }
        }
    }

    private fun onCandidateTapped(index: Int) {
        if (index >= candidates.size) return
        val (candidate, isAutoText) = candidates[index]
        val word = currentWord()
        val conn = ic() ?: return
        pushUndo()
        try {
            if (word.isNotEmpty()) conn.deleteSurroundingText(word.length, 0)
            conn.commitText(candidate + if (isAutoText) " " else "", 1)
        } catch (_: Exception) {
        }
        updateSuggestions()
    }

    // ---------- clipboard sistem ----------

    private fun sysClipboard(): SysClipboardManager? =
        getSystemService(Context.CLIPBOARD_SERVICE) as? SysClipboardManager

    private fun sysClipboardText(): String? {
        return try {
            sysClipboard()?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun copyToSysClipboard(text: String) {
        try {
            sysClipboard()?.setPrimaryClip(ClipData.newPlainText("Wishtap", text))
        } catch (_: Exception) {
        }
    }

    private fun selectedText(): String? {
        return try {
            val et = extractedText() ?: return null
            val text = et.text?.toString() ?: return null
            val start = et.selectionStart
            val end = et.selectionEnd
            if (start < 0 || end < 0 || start == end) null
            else text.substring(minOf(start, end), maxOf(start, end))
        } catch (_: Exception) {
            null
        }
    }

    // ---------- membangun root & keyboard ----------

    private fun buildRoot() {
        val root = KeyboardRootView(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            onSwipe = { dx, dy, x, y -> handleSwipe(dx, dy, x, y) }
        }
        rootView = root

        // Suggestion bar — 46dp, 3 kandidat, LTR terkunci.
        val sugBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
            )
        }
        suggestionBar = sugBar
        suggestionViews.clear()
        repeat(3) { i ->
            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setPadding(dp(4), 0, dp(4), 0)
                isSingleLine = true
                setOnClickListener { onCandidateTapped(i) }
            }
            suggestionViews.add(tv)
            sugBar.addView(tv)
        }
        root.addView(sugBar)

        // Toolbar edit — 9 tombol icon-only.
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
            )
        }
        toolbarRow = toolbar
        toolbarButtons.clear()
        val tools: List<Triple<String, String, () -> Unit>> = listOf(
            Triple("▣", "Pilih semua", ::selectAll),
            Triple("✂", "Potong", ::cutSelection),
            Triple("⧉", "Salin", ::copySelection),
            Triple("📋", "Tempel", ::pasteFromClipboard),
            Triple("↩", "Urungkan", ::doUndo),
            Triple("↪", "Ulangi", ::doRedo),
            Triple("↑", "Kursor ke atas", ::cursorUp),
            Triple("↓", "Kursor ke bawah", ::cursorDown),
            Triple("⚙", "Pengaturan", { showLayer(Layer.SETTINGS) })
        )
        tools.forEach { (label, desc, action) ->
            val btn = Button(this).apply {
                text = label
                contentDescription = desc
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                setOnClickListener { playClick(); action() }
            }
            toolbarButtons.add(btn)
            toolbar.addView(btn)
        }
        root.addView(toolbar)

        // Container keyboard — tinggi tetap, diisi buildKeyboard().
        val container = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(234)
            )
        }
        kbContainer = container
        root.addView(container)
    }

    private fun showLayer(newLayer: Layer) {
        layer = newLayer
        buildKeyboard()
    }

    private fun buildKeyboard() {
        val root = rootView ?: return
        val container = kbContainer ?: return
        val p = ThemeManager.paletteFor(this)
        curPalette = p
        val (keyDp, panelDp, kbDp) = ThemeManager.cornerRadius(Prefs.corner)
        curKeyRadiusDp = keyDp
        curPanelRadiusDp = panelDp
        curKbRadiusDp = kbDp

        // Root: warna latar keyboard + padding bawah (IME sudah menangani inset).
        root.setBackgroundColor(p.kbBg)
        root.setPadding(0, 0, 0, dp(ThemeManager.padBottomDp(Prefs.bottomPad)))
        suggestionBar?.setBackgroundColor(p.kbBg)
        toolbarRow?.setBackgroundColor(p.kbBg)
        toolbarButtons.forEach { styleKey(it, special = true) }

        // Tinggi tetap: 293dp dengan baris angka, 234dp tanpa.
        val hasNumRow = Prefs.numMode == "numrow" && layer == Layer.LETTERS
        val heightDp = if (hasNumRow) 293 else 234
        container.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)
        )
        container.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(p.kbBg)
            cornerRadii = floatArrayOf(
                dpF(kbDp), dpF(kbDp), dpF(kbDp), dpF(kbDp),
                0f, 0f, 0f, 0f
            )
        }

        if (layer == Layer.SETTINGS && settingsScroll != null) {
            settingsScrollY = settingsScroll!!.scrollY
        }
        settingsScroll = null
        container.removeAllViews()
        altPopup?.dismiss()
        altPopup = null

        val view: View = when (layer) {
            Layer.LETTERS -> buildLettersLayer()
            Layer.SYMBOLS -> buildSymbolsLayer()
            Layer.SYMBOLS2 -> buildSymbols2Layer()
            Layer.NUMPAD -> buildNumpadLayer()
            Layer.SETTINGS -> buildSettingsPanel()
            Layer.CLIPBOARD -> buildClipboardPanel()
            Layer.INSTANT -> buildInstantPanel()
            Layer.AUTOTEXT -> buildAutoTextPanel()
            Layer.EMOJI -> buildEmojiPanel()
            Layer.VOICE -> buildVoicePanel()
        }
        container.addView(view)
        updateSuggestions()
    }

    // ---------- pembangun tombol / baris ----------

    private fun makeKey(
        label: String,
        weight: Float = 1f,
        special: Boolean = false,
        textSizeSp: Float = 20f,
        bold: Boolean = false,
        onClick: () -> Unit,
        onLongClick: (() -> Boolean)? = null
    ): Button {
        return Button(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
                .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            styleKey(this, special)
            setOnClickListener { playClick(); onClick() }
            if (onLongClick != null) setOnLongClickListener { onLongClick() }
        }
    }

    private fun makeRow(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

    private fun makeLayer(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

    private fun spaceLabel(): String = Prefs.lang.uppercase(Locale.getDefault())

    private fun shiftKey(): Button {
        val label = if (shiftState == 2) "⇪" else "⇧"
        return makeKey(label, weight = 1.5f, special = true, textSizeSp = 18f,
            onClick = ::onShiftTapped).apply {
            if (shiftState > 0) styleKey(this, special = true, activeAccent = true)
        }
    }

    private fun onShiftTapped() {
        val now = System.currentTimeMillis()
        when {
            shiftState == 2 -> shiftState = 0
            shiftState == 1 && now - lastShiftTap < 400 -> shiftState = 2
            shiftState == 1 -> shiftState = 0
            else -> shiftState = 1
        }
        lastShiftTap = now
        buildKeyboard()
    }

    private fun backKey(): Button {
        val btn = makeKey("⌫", weight = 1.5f, special = true, textSizeSp = 18f, onClick = {
            pushUndo()
            ic()?.deleteSurroundingText(1, 0)
            updateSuggestions()
        })
        btn.setOnLongClickListener {
            deleteRepeating = true
            deleteHandler.post(deleteRepeatRunnable)
            true
        }
        btn.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_UP ||
                ev.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                deleteRepeating = false
                deleteHandler.removeCallbacks(deleteRepeatRunnable)
            }
            false // biarkan klik / long-click tetap jalan
        }
        return btn
    }

    private fun micKey(): Button =
        makeKey("🎤", special = true, textSizeSp = 18f, onClick = { showLayer(Layer.VOICE) })

    private fun enterKey(): Button =
        makeKey("⏎", weight = 1.5f, special = true, textSizeSp = 18f, onClick = {
            pushUndo()
            val conn = ic()
            conn?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            conn?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            updateSuggestions()
        })

    private fun bottomRow(
        firstLabel: String,
        firstAction: () -> Unit,
        numpadKey: Boolean = false
    ): LinearLayout {
        val row = makeRow()
        row.addView(makeKey(firstLabel, weight = 1.5f, special = true, textSizeSp = 16f, onClick = firstAction))
        if (numpadKey) {
            row.addView(makeKey("123", special = true, textSizeSp = 16f, onClick = { showLayer(Layer.NUMPAD) }))
        }
        row.addView(makeKey(",", textSizeSp = 18f, onClick = { commitChar(",") }))
        row.addView(micKey())
        row.addView(makeKey(spaceLabel(), weight = 4f, special = true, textSizeSp = 14f, onClick = {
            maybeExpandAutotext()
            commitText(" ")
        }))
        row.addView(makeKey(".", textSizeSp = 18f, onClick = { commitChar(".") }))
        row.addView(enterKey())
        return row
    }

    private fun letterKey(ch: Char): Button {
        val display = if (shiftState > 0) ch.uppercaseChar() else ch
        val alts = alternates[ch.lowercaseChar()]
        val btn = makeKey(display.toString(), onClick = { commitChar(display.toString()) })
        if (alts != null) {
            btn.setOnLongClickListener {
                showAlternates(btn, ch)
                true
            }
        }
        return btn
    }

    private fun showAlternates(anchor: Button, base: Char) {
        val alts = alternates[base.lowercaseChar()] ?: return
        altPopup?.dismiss()
        val p = palette()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = keyDrawable(p.specialBg, curKeyRadiusDp)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        alts.forEach { alt ->
            val b = Button(this).apply {
                text = alt
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(p.keyText)
                background = keyDrawable(p.keyBg, curKeyRadiusDp)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener {
                    commitChar(alt)
                    altPopup?.dismiss()
                    altPopup = null
                }
            }
            row.addView(b)
        }
        val popup = PopupWindow(row, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        altPopup = popup
        try {
            popup.showAsDropDown(anchor, 0, -(anchor.height * 2))
        } catch (_: Exception) {
            try {
                popup.showAsDropDown(anchor)
            } catch (_: Exception) {
            }
        }
    }

    // ---------- lapisan huruf / simbol / numpad ----------

    private fun buildLettersLayer(): LinearLayout {
        val col = makeLayer()
        topLetterKeys = emptyList()
        val isAr = Prefs.lang == "ar"
        val showNumRow = Prefs.numMode == "numrow"

        if (showNumRow && !favRowShown) {
            val numRow = makeRow()
            "1234567890".forEach { d ->
                numRow.addView(makeKey(d.toString(), textSizeSp = 18f, onClick = { commitChar(d.toString()) }))
            }
            col.addView(numRow)
        } else if (showNumRow && favRowShown) {
            col.addView(buildFavRow())
        }

        val top: List<Char>
        val mid: List<Char>
        val bot: List<Char>
        if (isAr) {
            top = "ضصثقفغعهخحجد".toList()
            mid = "شسيبلاتنمكط".toList()
            bot = "ئءؤرلاىةوزظ".toList()
        } else {
            top = "qwertyuiop".toList()
            mid = "asdfghjkl".toList()
            bot = "zxcvbnm".toList()
        }

        val topRow = makeRow()
        val topBtns = mutableListOf<Pair<Char, View>>()
        top.forEach { ch ->
            val b = letterKey(ch)
            topBtns.add(ch to b)
            topRow.addView(b)
        }
        topLetterKeys = topBtns
        col.addView(topRow)

        val midRow = makeRow()
        // Tombol tengah sedikit menjorok: beri spacer di kiri/kanan.
        midRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.5f)
        })
        mid.forEach { ch -> midRow.addView(letterKey(ch)) }
        midRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.5f)
        })
        col.addView(midRow)

        val botRow = makeRow()
        if (!isAr) botRow.addView(shiftKey())
        bot.forEach { ch -> botRow.addView(letterKey(ch)) }
        botRow.addView(backKey())
        col.addView(botRow)

        col.addView(bottomRow("123", { showLayer(Layer.SYMBOLS) }))
        return col
    }

    private fun buildFavRow(): LinearLayout {
        val row = makeRow()
        val favs = try {
            Prefs.favEmojis().ifEmpty { EmojiData.FAV_DEFAULT }
        } catch (_: Exception) {
            EmojiData.FAV_DEFAULT
        }
        if (favs.isEmpty()) {
            val tv = TextView(this).apply {
                text = "Belum ada favorit — tambahkan lewat panel emoji."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(palette().keySub)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, 1f
                )
            }
            row.addView(tv)
        } else {
            favs.take(10).forEach { emoji ->
                row.addView(makeKey(emoji, textSizeSp = 20f, onClick = { commitChar(emoji) }))
            }
        }
        return row
    }

    private fun buildSymbolsLayer(): LinearLayout {
        val col = makeLayer()
        val rows: List<List<String>> = listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("@", "#", "Rp", "_", "&", "-", "+", "(", ")", "/"),
            listOf("= ", "*", "\"", "'", ":", ";", "!", "?")
        )
        rows.forEachIndexed { idx, keys ->
            val row = makeRow()
            if (idx == 2) {
                row.addView(makeKey("?123", special = true, textSizeSp = 15f, onClick = { showLayer(Layer.SYMBOLS2) }))
            }
            keys.forEach { k ->
                val label = k.trim()
                row.addView(makeKey(label, textSizeSp = 18f, onClick = { commitChar(label) }))
            }
            if (idx == 2) row.addView(backKey())
            col.addView(row)
        }
        col.addView(bottomRow("ABC", { showLayer(Layer.LETTERS) }, numpadKey = true))
        return col
    }

    private fun buildSymbols2Layer(): LinearLayout {
        val col = makeLayer()
        val rows: List<List<String>> = listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "Δ"),
            listOf("£", "€", "¥", "^", "\\", "{", "}", "[", "]", "§"),
            listOf("<", ">", "©", "®", "°", "±", "∞", "…")
        )
        rows.forEachIndexed { idx, keys ->
            val row = makeRow()
            if (idx == 2) {
                row.addView(makeKey("123", special = true, textSizeSp = 15f, onClick = { showLayer(Layer.SYMBOLS) }))
            }
            keys.forEach { k ->
                row.addView(makeKey(k, textSizeSp = 18f, onClick = { commitChar(k) }))
            }
            if (idx == 2) row.addView(backKey())
            col.addView(row)
        }
        col.addView(bottomRow("ABC", { showLayer(Layer.LETTERS) }))
        return col
    }

    private fun buildNumpadLayer(): LinearLayout {
        val col = makeLayer()
        val rows: List<List<String>> = listOf(
            listOf("+", "-", "1", "2", "3", "/", "⌫"),
            listOf("×", "÷", "4", "5", "6", ":", "%"),
            listOf("=", "(", "7", "8", "9", ")", "Rp")
        )
        rows.forEach { keys ->
            val row = makeRow()
            keys.forEach { k ->
                when (k) {
                    "⌫" -> row.addView(backKey())
                    "1", "2", "3", "4", "5", "6", "7", "8", "9" ->
                        row.addView(makeKey(k, textSizeSp = 22f, bold = true, onClick = { commitChar(k) }))
                    else -> row.addView(makeKey(k, special = true, textSizeSp = 16f, onClick = { commitChar(k) }))
                }
            }
            col.addView(row)
        }
        val botRow = makeRow()
        botRow.addView(makeKey("ABC", weight = 1.5f, special = true, textSizeSp = 16f, onClick = { showLayer(Layer.LETTERS) }))
        botRow.addView(makeKey(",", textSizeSp = 18f, onClick = { commitChar(",") }))
        botRow.addView(makeKey("0", textSizeSp = 22f, bold = true, onClick = { commitChar("0") }))
        botRow.addView(makeKey(".", textSizeSp = 18f, onClick = { commitChar(".") }))
        botRow.addView(makeKey("ID", weight = 3f, special = true, textSizeSp = 14f, onClick = {
            maybeExpandAutotext()
            commitText(" ")
        }).apply { text = spaceLabel() })
        botRow.addView(enterKey())
        col.addView(botRow)
        return col
    }

    // ---------- aksi toolbar ----------

    private fun selectAll() {
        try {
            val et = extractedText() ?: return
            val len = et.text?.length ?: 0
            ic()?.setSelection(0, len)
        } catch (_: Exception) {
        }
    }

    private fun cutSelection() {
        val text = selectedText() ?: return
        pushUndo()
        copyToSysClipboard(text)
        try {
            ClipStore.add(text)
        } catch (_: Exception) {
        }
        try {
            ic()?.commitText("", 1)
        } catch (_: Exception) {
        }
        updateSuggestions()
    }

    private fun copySelection() {
        val text = selectedText() ?: return
        copyToSysClipboard(text)
        try {
            ClipStore.add(text)
        } catch (_: Exception) {
        }
        Toast.makeText(this, "Disalin", Toast.LENGTH_SHORT).show()
    }

    private fun pasteFromClipboard() {
        val text = sysClipboardText() ?: return
        commitText(text)
    }

    private fun cursorUp() {
        moveCursorLine(up = true)
    }

    private fun cursorDown() {
        moveCursorLine(up = false)
    }

    private fun moveCursorLine(up: Boolean) {
        try {
            val et = extractedText() ?: return
            val text = et.text?.toString() ?: return
            val cursor = et.selectionStart
            if (cursor < 0) return
            if (up) {
                val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
                if (lineStart == 0) {
                    // Sudah di baris pertama: lompat ke awal teks.
                    ic()?.setSelection(0, 0)
                    return
                }
                val column = cursor - lineStart
                val prevLineEnd = lineStart - 1
                val prevLineStart = text.lastIndexOf('\n', prevLineEnd - 1) + 1
                val newPos = minOf(prevLineStart + column, prevLineEnd)
                ic()?.setSelection(newPos, newPos)
            } else {
                val lineEnd = text.indexOf('\n', cursor)
                if (lineEnd == -1) {
                    // Sudah di baris terakhir: lompat ke akhir teks.
                    ic()?.setSelection(text.length, text.length)
                    return
                }
                val nextLineStart = lineEnd + 1
                if (nextLineStart >= text.length) return
                val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
                val column = cursor - lineStart
                val nextLineEnd = text.indexOf('\n', nextLineStart).let { if (it == -1) text.length else it }
                val newPos = minOf(nextLineStart + column, nextLineEnd)
                ic()?.setSelection(newPos, newPos)
            }
        } catch (_: Exception) {
        }
    }

    // ---------- pembangun panel ----------

    private fun panelBase(title: String): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)
            )
        }
        val titleView = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(palette().keyText)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        header.addView(titleView)
        val close = Button(this).apply {
            text = "ABC"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            layoutParams = LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.MATCH_PARENT)
                .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            stylePanelButton(this)
            setOnClickListener { playClick(); showLayer(Layer.LETTERS) }
        }
        header.addView(close)
        col.addView(header)
        return col
    }

    private fun sectionLabel(text: String): TextView =
        TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(palette().keySub)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(8), dp(8), dp(2))
        }

    private fun panelBtn(label: String, selected: Boolean = false, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
            ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            stylePanelButton(this, selected)
            setOnClickListener { playClick(); onClick() }
        }

    private fun radioRow(
        title: String,
        options: List<Pair<String, String>>,
        current: String,
        onSelect: (String) -> Unit
    ): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        col.addView(sectionLabel(title))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        options.forEach { (value, label) ->
            val btn = Button(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                    .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                stylePanelButton(this, current == value)
                setOnClickListener { playClick(); onSelect(value) }
            }
            row.addView(btn)
        }
        col.addView(row)
        return col
    }

    private fun openActivity(cls: Class<*>) {
        try {
            val intent = Intent(this, cls).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak dapat membuka: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cycleLanguage() {
        Prefs.lang = when (Prefs.lang) {
            "id" -> "en"
            "en" -> "ar"
            else -> "id"
        }
        buildKeyboard()
    }

    // ---------- panel Pengaturan ----------

    private fun buildSettingsPanel(): View {
        val col = panelBase("Pengaturan")
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        settingsScroll = scroll
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Baris cepat — 6 tombol dalam satu baris horizontal.
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val quickItems: List<Pair<String, () -> Unit>> = listOf(
            "Bahasa" to { cycleLanguage() },
            "Clipboard" to { showLayer(Layer.CLIPBOARD) },
            "Instan" to { showLayer(Layer.INSTANT) },
            "Auto-Text" to { openActivity(AutoTextActivity::class.java) },
            "Ekspor" to {
                Toast.makeText(this, "Ekspor/Impor dibuka di Pengaturan", Toast.LENGTH_SHORT).show()
                openActivity(SettingsActivity::class.java)
            },
            "Impor" to {
                Toast.makeText(this, "Ekspor/Impor dibuka di Pengaturan", Toast.LENGTH_SHORT).show()
                openActivity(SettingsActivity::class.java)
            }
        )
        quickItems.forEach { (label, action) ->
            val btn = Button(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                    .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                stylePanelButton(this)
                setOnClickListener { playClick(); action() }
            }
            quick.addView(btn)
        }
        content.addView(quick)

        // Toggle Suara / Getar / Prediksi / Auto-Text.
        val toggles = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val toggleItems: List<Pair<String, () -> Unit>> = listOf(
            "Suara: ${if (Prefs.sound) "Aktif" else "Mati"}" to {
                Prefs.sound = !Prefs.sound; buildKeyboard()
            },
            "Getar: ${if (Prefs.vibrate) "Aktif" else "Mati"}" to {
                Prefs.vibrate = !Prefs.vibrate; buildKeyboard()
            },
            "Prediksi: ${if (Prefs.predict) "Aktif" else "Mati"}" to {
                Prefs.predict = !Prefs.predict; buildKeyboard()
            },
            "Auto-Text: ${if (Prefs.autotextEnabled) "Aktif" else "Mati"}" to {
                Prefs.autotextEnabled = !Prefs.autotextEnabled; buildKeyboard()
            }
        )
        toggleItems.forEach { (label, action) ->
            val btn = Button(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                    .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                stylePanelButton(this)
                setOnClickListener { playClick(); action() }
            }
            toggles.addView(btn)
        }
        content.addView(toggles)

        content.addView(radioRow(
            "Mode Angka",
            listOf("none" to "Mati", "numrow" to "Baris Angka", "swipenum" to "Geser Huruf"),
            Prefs.numMode
        ) { value ->
            Prefs.numMode = value
            favRowShown = false
            buildKeyboard()
        })

        // Grid tema — 10 kolom, 20 swatch dari ThemeManager.THEMES.
        content.addView(sectionLabel("Tema"))
        val themeGrid = GridLayout(this).apply {
            columnCount = 10
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        ThemeManager.THEMES.forEach { theme ->
            val btn = Button(this).apply {
                text = theme.name.firstOrNull()?.toString() ?: "?"
                contentDescription = theme.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                val params = GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f)
                ).apply {
                    width = 0
                    height = dp(34)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                layoutParams = params
                val selected = Prefs.themeId == theme.id
                background = keyDrawable(
                    if (selected) theme.c2 else theme.c1, curKeyRadiusDp
                )
                setTextColor(if (selected) theme.c1 else theme.c2)
                setOnClickListener {
                    playClick()
                    Prefs.themeId = theme.id
                    Prefs.dynEnabled = false
                    buildKeyboard()
                }
            }
            themeGrid.addView(btn)
        }
        content.addView(themeGrid)

        // Tema dinamis.
        content.addView(sectionLabel("Tema Dinamis"))
        content.addView(panelBtn(
            "Tema Dinamis: ${if (Prefs.dynEnabled) "Aktif" else "Mati"}",
            selected = Prefs.dynEnabled
        ) {
            Prefs.dynEnabled = !Prefs.dynEnabled
            buildKeyboard()
        })
        val accentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        ThemeManager.DYN_ACCENTS.forEach { (accName, hex) ->
            val btn = Button(this).apply {
                text = if (Prefs.dynAccent == hex) "✓" else ""
                contentDescription = accName
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f)
                    .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                try {
                    background = keyDrawable(ThemeManager.parseColor(hex), curKeyRadiusDp)
                } catch (_: Exception) {
                    stylePanelButton(this)
                }
                setTextColor(palette().specialText)
                setOnClickListener {
                    playClick()
                    Prefs.dynAccent = hex
                    Prefs.dynEnabled = true
                    buildKeyboard()
                }
            }
            accentRow.addView(btn)
        }
        content.addView(accentRow)
        content.addView(radioRow(
            "Mode Dinamis",
            listOf("auto" to "Otomatis", "light" to "Terang", "dark" to "Gelap"),
            Prefs.dynMode
        ) { value ->
            Prefs.dynMode = value
            buildKeyboard()
        })

        content.addView(radioRow(
            "Sudut Tombol",
            listOf(
                "rounded" to "Rounded", "rounder" to "Lebih Rounded",
                "pill" to "Lonjong/Pill", "sharp" to "Lancip"
            ),
            Prefs.corner
        ) { value ->
            Prefs.corner = value
            buildKeyboard()
        })

        content.addView(radioRow(
            "Padding Bawah",
            listOf("none" to "0", "s" to "S", "m" to "M", "l" to "L"),
            Prefs.bottomPad
        ) { value ->
            Prefs.bottomPad = value
            buildKeyboard()
        })

        content.addView(radioRow(
            "Bahasa",
            listOf("id" to "ID", "en" to "EN", "ar" to "AR"),
            Prefs.lang
        ) { value ->
            Prefs.lang = value
            buildKeyboard()
        })

        scroll.addView(content)
        col.addView(scroll)
        // Kembalikan posisi scroll setelah rebuild.
        val saved = settingsScrollY
        if (saved != 0) scroll.post { scroll.scrollTo(0, saved) }
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ -> settingsScrollY = scrollY }
        return col
    }

    // ---------- panel Clipboard ----------

    private fun buildClipboardPanel(): View {
        val col = panelBase("Clipboard")
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val pasteBtn = Button(this).apply {
            text = "Tempel dari Sistem"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            stylePanelButton(this)
            setOnClickListener {
                playClick()
                val text = sysClipboardText()
                if (!text.isNullOrEmpty()) {
                    try {
                        ClipStore.add(text)
                    } catch (_: Exception) {
                    }
                    commitText(text)
                    buildKeyboard()
                }
            }
        }
        actions.addView(pasteBtn)
        val clearBtn = Button(this).apply {
            text = "Hapus"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            stylePanelButton(this)
            setOnClickListener {
                playClick()
                try {
                    ClipStore.clearUnpinned()
                } catch (_: Exception) {
                }
                buildKeyboard()
            }
        }
        actions.addView(clearBtn)
        col.addView(actions)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val clips = try {
            ClipStore.all().take(30)
        } catch (_: Exception) {
            emptyList()
        }
        if (clips.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Belum ada klip."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(palette().keySub)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(16), dp(8), dp(16))
            })
        } else {
            clips.forEachIndexed { index, clip ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
                    )
                }
                val tv = TextView(this).apply {
                    text = clip.text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(palette().keyText)
                    isSingleLine = true
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), 0, dp(8), 0)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    setOnClickListener { playClick(); commitText(clip.text) }
                }
                row.addView(tv)
                val pinBtn = Button(this).apply {
                    text = if (clip.pinned) "📌" else "📍"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT)
                        .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                    stylePanelButton(this, clip.pinned)
                    setOnClickListener {
                        playClick()
                        try {
                            ClipStore.togglePin(index)
                        } catch (_: Exception) {
                        }
                        buildKeyboard()
                    }
                }
                row.addView(pinBtn)
                val delBtn = Button(this).apply {
                    text = "✕"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT)
                        .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                    stylePanelButton(this)
                    setOnClickListener {
                        playClick()
                        try {
                            ClipStore.removeAt(index)
                        } catch (_: Exception) {
                        }
                        buildKeyboard()
                    }
                }
                row.addView(delBtn)
                list.addView(row)
            }
        }
        scroll.addView(list)
        col.addView(scroll)
        return col
    }

    // ---------- panel Instan ----------

    private fun buildInstantPanel(): View {
        val col = panelBase("Instan")
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val grid = GridLayout(this).apply {
            columnCount = 2
            layoutParams = ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        InstantHelper.ITEMS.forEach { (id, label) ->
            val value = try {
                InstantHelper.value(id, Prefs.lang)
            } catch (_: Exception) {
                ""
            }
            val btn = Button(this).apply {
                text = "$label\n$value"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                val params = GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f)
                ).apply {
                    width = 0
                    height = dp(56)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                layoutParams = params
                stylePanelButton(this)
                setOnClickListener {
                    playClick()
                    commitText(value)
                    showLayer(Layer.LETTERS)
                }
            }
            grid.addView(btn)
        }
        scroll.addView(grid)
        col.addView(scroll)
        return col
    }

    // ---------- panel Auto-Text ----------

    private fun buildAutoTextPanel(): View {
        val col = panelBase("Auto-Text")
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val shortcutEdit = EditText(this).apply {
            hint = "Singkatan (mis. ;tks)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette().keyText)
            setHintTextColor(palette().keySub)
            background = keyDrawable(palette().keyBg, curKeyRadiusDp)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
            ).apply { setMargins(dp(4), dp(4), dp(4), dp(2)) }
        }
        content.addView(shortcutEdit)
        val expansionEdit = EditText(this).apply {
            hint = "Kepanjangan"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette().keyText)
            setHintTextColor(palette().keySub)
            background = keyDrawable(palette().keyBg, curKeyRadiusDp)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
            ).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) }
        }
        content.addView(expansionEdit)
        content.addView(panelBtn("Simpan") {
            val raw = shortcutEdit.text?.toString()?.trim() ?: ""
            val expansion = expansionEdit.text?.toString()?.trim() ?: ""
            if (raw.isEmpty() || expansion.isEmpty()) {
                Toast.makeText(this, "Isi singkatan dan kepanjangan", Toast.LENGTH_SHORT).show()
                return@panelBtn
            }
            try {
                val shortcut = AutoTextManager.normalize(raw)
                AutoTextManager.put(shortcut, expansion)
                shortcutEdit.setText("")
                expansionEdit.setText("")
                Toast.makeText(this, "Tersimpan: $shortcut", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal menyimpan: ${e.message}", Toast.LENGTH_SHORT).show()
            }
            buildKeyboard()
        })
        content.addView(panelBtn("Buka Editor Lengkap") {
            openActivity(AutoTextActivity::class.java)
        })
        val entries = try {
            AutoTextManager.all().entries.sortedBy { it.key }
        } catch (_: Exception) {
            emptyList()
        }
        entries.forEach { (shortcut, expansion) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
                )
            }
            val tv = TextView(this).apply {
                text = "$shortcut → $expansion"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(palette().keyText)
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), 0, dp(8), 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { playClick(); commitText(expansion) }
            }
            row.addView(tv)
            val delBtn = Button(this).apply {
                text = "✕"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                layoutParams = LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                stylePanelButton(this)
                setOnClickListener {
                    playClick()
                    try {
                        AutoTextManager.remove(shortcut)
                    } catch (_: Exception) {
                    }
                    buildKeyboard()
                }
            }
            row.addView(delBtn)
            content.addView(row)
        }
        scroll.addView(content)
        col.addView(scroll)
        return col
    }

    // ---------- panel Emoji ----------

    private fun buildEmojiPanel(): View {
        val col = panelBase("Emoji")
        val cats = try {
            EmojiData.cats()
        } catch (_: Exception) {
            emptyList()
        }
        if (cats.none { it.id == activeEmojiCat }) {
            activeEmojiCat = cats.firstOrNull()?.id ?: "histori"
        }
        // Baris kategori — satu baris, HorizontalScrollView, LTR terkunci.
        val catScroll = HorizontalScrollView(this).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)
            )
            isHorizontalScrollBarEnabled = false
        }
        val catRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        cats.forEach { cat ->
            val btn = Button(this).apply {
                text = cat.icon
                contentDescription = cat.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                layoutParams = LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                stylePanelButton(this, cat.id == activeEmojiCat)
                setOnClickListener {
                    playClick()
                    activeEmojiCat = cat.id
                    buildKeyboard()
                }
            }
            catRow.addView(btn)
        }
        // Toggle Edit Favorit.
        val editBtn = Button(this).apply {
            text = if (emojiEditFav) "✏️✓" else "✏️"
            contentDescription = "Edit Favorit"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            layoutParams = LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.MATCH_PARENT)
                .apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            stylePanelButton(this, emojiEditFav)
            setOnClickListener {
                playClick()
                emojiEditFav = !emojiEditFav
                buildKeyboard()
            }
        }
        catRow.addView(editBtn)
        catScroll.addView(catRow)
        col.addView(catScroll)

        if (activeEmojiCat == "histori") {
            col.addView(panelBtn("Hapus Histori") {
                try {
                    Prefs.saveRecent(mutableListOf())
                } catch (_: Exception) {
                }
                buildKeyboard()
            })
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val grid = GridLayout(this).apply {
            columnCount = 8
            layoutParams = ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val emojis: List<String> = when (activeEmojiCat) {
            "histori" -> try {
                Prefs.recentEmojis()
            } catch (_: Exception) {
                emptyList()
            }
            "favorit" -> try {
                Prefs.favEmojis().ifEmpty { EmojiData.FAV_DEFAULT }
            } catch (_: Exception) {
                EmojiData.FAV_DEFAULT
            }
            else -> cats.firstOrNull { it.id == activeEmojiCat }?.emojis ?: emptyList()
        }
        if (emojis.isEmpty()) {
            col.addView(TextView(this).apply {
                text = when (activeEmojiCat) {
                    "histori" -> "Belum ada emoji yang dipakai."
                    "favorit" -> "Belum ada favorit — aktifkan ✏️ lalu ketuk emoji."
                    else -> "Tidak ada emoji."
                }
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(palette().keySub)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(16), dp(8), dp(16))
            })
        } else {
            val favs = try {
                Prefs.favEmojis()
            } catch (_: Exception) {
                mutableListOf<String>()
            }
            emojis.forEach { emoji ->
                val btn = Button(this).apply {
                    text = emoji
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                    val params = GridLayout.LayoutParams(
                        GridLayout.spec(GridLayout.UNDEFINED, 1f),
                        GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    ).apply {
                        width = 0
                        height = dp(44)
                        setMargins(dp(2), dp(2), dp(2), dp(2))
                    }
                    layoutParams = params
                    stylePanelButton(this)
                    setOnClickListener {
                        playClick()
                        when {
                            emojiEditFav && activeEmojiCat == "favorit" -> {
                                val list = Prefs.favEmojis()
                                    .ifEmpty { EmojiData.FAV_DEFAULT }.toMutableList()
                                list.remove(emoji)
                                Prefs.saveFav(list)
                                buildKeyboard()
                            }
                            emojiEditFav && activeEmojiCat != "histori" -> {
                                val list = Prefs.favEmojis()
                                    .ifEmpty { EmojiData.FAV_DEFAULT }.toMutableList()
                                if (list.contains(emoji)) {
                                    list.remove(emoji)
                                    Prefs.saveFav(list)
                                } else if (list.size >= 10) {
                                    Toast.makeText(this@WishtapIME, "Maks 10", Toast.LENGTH_SHORT).show()
                                } else {
                                    list.add(emoji)
                                    Prefs.saveFav(list)
                                    Toast.makeText(this@WishtapIME, "Ditambah ke Favorit", Toast.LENGTH_SHORT).show()
                                }
                                buildKeyboard()
                            }
                            else -> {
                                commitChar(emoji)
                                try {
                                    Prefs.addRecent(emoji)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
                grid.addView(btn)
            }
        }
        scroll.addView(grid)
        col.addView(scroll)
        return col
    }

    // ---------- panel Suara ----------

    private fun buildVoicePanel(): View {
        val col = panelBase("Suara")
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        val status = TextView(this).apply {
            text = "Ketuk untuk berbicara…"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette().keyText)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        voiceStatus = status
        val micBtn = Button(this).apply {
            text = "🎤"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 36f)
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
                .apply { setMargins(dp(8), dp(8), dp(8), dp(8)) }
            stylePanelButton(this)
            setOnClickListener { playClick(); startVoice() }
            setOnLongClickListener {
                // Fallback: buka activity pengenal suara sistem.
                try {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLocaleTag())
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(this@WishtapIME, "Tidak dapat membuka pengenal suara", Toast.LENGTH_SHORT).show()
                }
                true
            }
        }
        body.addView(micBtn)
        body.addView(status)
        col.addView(body)
        return col
    }

    private fun voiceLocaleTag(): String = when (Prefs.lang) {
        "en" -> "en-US"
        "ar" -> "ar-SA"
        else -> "id-ID"
    }

    private fun setVoiceStatus(text: String) {
        voiceStatus?.text = text
    }

    private fun startVoice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            setVoiceStatus("Tidak ada izin mikrofon — izinkan di aplikasi Wishtap")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setVoiceStatus("Pengenalan suara tidak tersedia di perangkat ini")
            return
        }
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {
                setVoiceStatus("Mendengarkan…")
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                setVoiceStatus("Memproses…")
            }
            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Tidak ada izin mikrofon — izinkan di aplikasi Wishtap"
                    SpeechRecognizer.ERROR_NO_MATCH -> "Tidak ada suara yang dikenali"
                    SpeechRecognizer.ERROR_NETWORK -> "Tidak ada koneksi jaringan"
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Jaringan habis waktu"
                    SpeechRecognizer.ERROR_AUDIO -> "Kesalahan audio"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Pengenal suara sedang sibuk"
                    SpeechRecognizer.ERROR_SERVER -> "Kesalahan server pengenal suara"
                    SpeechRecognizer.ERROR_CLIENT -> "Kesalahan klien pengenal suara"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Tidak ada suara yang terdeteksi"
                    else -> "Gagal mengenali suara (kode $error)"
                }
                setVoiceStatus(msg)
            }
            override fun onResults(results: android.os.Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (!text.isNullOrEmpty()) {
                    commitText(text)
                    showLayer(Layer.LETTERS)
                } else {
                    setVoiceStatus("Tidak ada suara yang dikenali")
                }
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        }
        try {
            val rec = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = rec
            rec.setRecognitionListener(listener)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLocaleTag())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            setVoiceStatus("Mendengarkan…")
            rec.startListening(intent)
        } catch (e: Exception) {
            setVoiceStatus("Tidak dapat memulai pengenal suara: ${e.message}")
        }
    }

    // ---------- gesture ----------

    private fun hitTopLetter(downX: Float, downY: Float): Char? {
        val root = rootView ?: return null
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val loc = IntArray(2)
        for ((ch, view) in topLetterKeys) {
            view.getLocationOnScreen(loc)
            val left = (loc[0] - rootLoc[0]).toFloat()
            val top = (loc[1] - rootLoc[1]).toFloat()
            if (downX in left..(left + view.width) && downY in top..(top + view.height)) {
                return ch
            }
        }
        return null
    }

    private fun moveCursorByDx(dx: Float) {
        val conn = ic() ?: return
        val stepPx = dpF(40)
        var steps = (dx / stepPx).toInt()
        if (steps == 0) steps = if (dx > 0) 1 else -1
        val code = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(kotlin.math.abs(steps)) {
            try {
                conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                conn.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            } catch (_: Exception) {
            }
        }
    }

    private fun handleSwipe(dx: Float, dy: Float, downX: Float, downY: Float) {
        val d = resources.displayMetrics.density
        // 1) Geser-angka: swipe bawah pada tombol huruf baris atas (q..p -> 1..0).
        if (Prefs.numMode == "swipenum" && layer == Layer.LETTERS && Prefs.lang != "ar" &&
            dy > 28 * d && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.4f
        ) {
            val digit = hitTopLetter(downX, downY)?.let { swipeNumMap[it] }
            if (digit != null) {
                commitChar(digit)
                return
            }
            // Hit-test gagal: jangan tangani sebagai geser-angka,
            // biarkan gesture jatuh ke pemeriksaan berikutnya.
        }
        // 2) Swipe horizontal di baris bawah -> gerakkan kursor.
        val rootH = rootView?.height ?: 0
        if (downY > rootH * 0.85f && kotlin.math.abs(dx) > kotlin.math.abs(dy) &&
            kotlin.math.abs(dx) > 24 * d
        ) {
            moveCursorByDx(dx)
            return
        }
        // 3) Swipe horizontal pada baris angka -> ganti baris angka <-> baris favorit.
        if (Prefs.numMode == "numrow" && layer == Layer.LETTERS &&
            kotlin.math.abs(dx) > 40 * d && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f
        ) {
            val container = kbContainer
            val root = rootView
            if (container != null && root != null && container.height > 0) {
                val locC = IntArray(2)
                container.getLocationOnScreen(locC)
                val locR = IntArray(2)
                root.getLocationOnScreen(locR)
                val topInRoot = (locC[1] - locR[1]).toFloat()
                val rowH = container.height / 5f
                if (downY in topInRoot..(topInRoot + rowH)) {
                    favRowShown = !favRowShown
                    buildKeyboard()
                    return
                }
            }
        }
        // 4) Swipe kiri -> panel Auto-Text.
        if (dx < -64 * d && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f) {
            showLayer(Layer.AUTOTEXT)
            return
        }
        // 5) Swipe bawah -> panel Clipboard.
        if (dy > 56 * d && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.4f) {
            showLayer(Layer.CLIPBOARD)
            return
        }
    }
}
