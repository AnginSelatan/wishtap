package com.james.wishtap

import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

/**
 * AutoTextActivity — editor pintasan Auto-Text (UI programmatic, tanpa XML).
 *
 * Daftar dimuat dari AutoTextManager.all(), diurutkan menurut pintasan.
 * Simpan / hapus / reset hanya memperbarui daftar di layar,
 * Activity tidak pernah dibuat ulang.
 */
class AutoTextActivity : AppCompatActivity() {

    private lateinit var etShortcut: EditText
    private lateinit var etExpansion: EditText
    private lateinit var listContainer: LinearLayout

    fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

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
                    refreshList()
                    Toast.makeText(this, "Impor berhasil", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "File tidak valid", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal mengimpor", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        AutoTextManager.init(this)

        val scrollView = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        scrollView.addView(container)
        setContentView(scrollView)

        container.addView(TextView(this).apply {
            text = "Edit Auto-Text"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        // ---- Form ----
        etShortcut = EditText(this).apply {
            hint = ";contoh"
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        container.addView(etShortcut)

        etExpansion = EditText(this).apply {
            hint = "Teks pengganti"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        container.addView(etExpansion)

        val formRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val btnSave = Button(this).apply {
            text = "Simpan"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { saveEntry() }
        }
        val btnCancel = Button(this).apply {
            text = "Batal"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
            setOnClickListener { clearForm() }
        }
        formRow.addView(btnSave)
        formRow.addView(btnCancel)
        container.addView(formRow)

        // ---- Ekspor / Impor / Reset ----
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val btnExport = Button(this).apply {
            text = "Ekspor"
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { exportLauncher.launch("wishtap-backup.json") }
        }
        val btnImport = Button(this).apply {
            text = "Impor"
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
            setOnClickListener { importLauncher.launch("application/json") }
        }
        val btnReset = Button(this).apply {
            text = "Reset ke bawaan"
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
            setOnClickListener {
                AutoTextManager.resetDefaults()
                clearForm()
                refreshList()
                Toast.makeText(this, "Direset ke bawaan", Toast.LENGTH_SHORT).show()
            }
        }
        actionRow.addView(btnExport)
        actionRow.addView(btnImport)
        actionRow.addView(btnReset)
        container.addView(actionRow)

        // ---- Daftar ----
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16), 0, 0)
        }
        container.addView(listContainer)
        refreshList()

        container.addView(Button(this).apply {
            text = "Kembali"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(24) }
            setOnClickListener { finish() }
        })
    }

    private fun saveEntry() {
        val shortcut = AutoTextManager.normalize(etShortcut.text.toString())
        val text = etExpansion.text.toString().trim()
        if (shortcut.isEmpty() || text.isEmpty()) {
            Toast.makeText(this, "Isi pintasan dan teks", Toast.LENGTH_SHORT).show()
            return
        }
        AutoTextManager.put(shortcut, text)
        clearForm()
        refreshList()
        Toast.makeText(this, "Tersimpan", Toast.LENGTH_SHORT).show()
    }

    private fun clearForm() {
        etShortcut.setText("")
        etExpansion.setText("")
        etShortcut.requestFocus()
    }

    private fun refreshList() {
        listContainer.removeAllViews()
        val entries = AutoTextManager.all().entries.sortedBy { it.key }
        if (entries.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "Belum ada pintasan."
                textSize = 14f
            })
            return
        }
        for ((shortcut, expansion) in entries) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(TextView(this).apply {
                text = shortcut
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            texts.addView(TextView(this).apply {
                text = expansion
                textSize = 13f
            })
            row.addView(texts)
            row.addView(Button(this).apply {
                text = "Edit"
                textSize = 12f
                setOnClickListener {
                    etShortcut.setText(shortcut)
                    etExpansion.setText(expansion)
                    etExpansion.requestFocus()
                }
            })
            row.addView(Button(this).apply {
                text = "Hapus"
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(4) }
                setOnClickListener {
                    AutoTextManager.remove(shortcut)
                    refreshList()
                    Toast.makeText(this@AutoTextActivity, "Dihapus", Toast.LENGTH_SHORT).show()
                }
            })
            listContainer.addView(row)
        }
    }
}
