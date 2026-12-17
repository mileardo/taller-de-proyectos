package com.mileardo.miboveda

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {

    private lateinit var vault: Vault
    private val handler = Handler(Looper.getMainLooper())
    private var screen = "unlock"
    private var current: Entry? = null
    private var editingNew = false
    private var searchText = ""
    private var backgroundAt = 0L
    private var expectingResult = false
    private var pendingImport: ByteArray? = null

    private val bg = Color.parseColor("#0F172A")
    private val card = Color.parseColor("#1E293B")
    private val cardAlt = Color.parseColor("#16213A")
    private val accent = Color.parseColor("#2DD4BF")
    private val accentDark = Color.parseColor("#0F766E")
    private val textMain = Color.parseColor("#F1F5F9")
    private val textMuted = Color.parseColor("#94A3B8")
    private val danger = Color.parseColor("#F87171")

    private val inactivityLock = Runnable {
        if (vault.isUnlocked()) { lockNow(); toast("Bóveda bloqueada por inactividad") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        vault = Vault(File(filesDir, "boveda.json"))
        if (vault.exists()) showUnlock() else showSetup()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        resetInactivity()
        return super.dispatchTouchEvent(ev)
    }

    private fun resetInactivity() {
        handler.removeCallbacks(inactivityLock)
        if (::vault.isInitialized && vault.isUnlocked())
            handler.postDelayed(inactivityLock, 5 * 60 * 1000L)
    }

    override fun onPause() {
        super.onPause()
        backgroundAt = System.currentTimeMillis()
    }

    override fun onResume() {
        super.onResume()
        if (expectingResult) { expectingResult = false; backgroundAt = 0; return }
        if (::vault.isInitialized && vault.isUnlocked() && backgroundAt > 0 &&
            System.currentTimeMillis() - backgroundAt > 60_000L) {
            lockNow()
            toast("Bóveda bloqueada")
        }
        backgroundAt = 0
        resetInactivity()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (screen) {
            "detail" -> showList()
            "edit" -> if (editingNew || current == null) showList() else showDetail(current!!)
            "list" -> moveTaskToBack(true)
            else -> super.onBackPressed()
        }
    }

    // ---------- helpers de UI ----------
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 14, stroke: Int? = null): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(radius).toFloat()
        d.setColor(color)
        if (stroke != null) d.setStroke(dp(1), stroke)
        return d
    }

    private fun rootScroll(): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(bg)
        scroll.isFillViewport = true
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(28), dp(20), dp(28))
        scroll.addView(col, LinearLayout.LayoutParams(-1, -2))
        return scroll to col
    }

    private fun label(parent: LinearLayout, text: String, size: Float = 15f,
                      color: Int = textMain, bold: Boolean = false, top: Int = 0) {
        val t = TextView(this)
        t.text = text; t.textSize = size; t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(top)
        parent.addView(t, lp)
    }

    private fun input(parent: LinearLayout, hint: String, secret: Boolean = false,
                      multiline: Boolean = false, value: String = ""): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(value)
        e.setTextColor(textMain)
        e.setHintTextColor(textMuted)
        e.textSize = 16f
        e.background = rounded(card, 12, Color.parseColor("#334155"))
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        e.inputType = when {
            secret -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            else -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        if (multiline) { e.minLines = 3; e.gravity = Gravity.TOP }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(8)
        parent.addView(e, lp)
        return e
    }

    private fun button(parent: LinearLayout, text: String, primary: Boolean = true,
                       top: Int = 14, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.textSize = 16f
        b.isAllCaps = false
        b.typeface = Typeface.DEFAULT_BOLD
        b.setTextColor(if (primary) Color.parseColor("#04211C") else textMain)
        b.background = if (primary) rounded(accent, 14) else rounded(card, 14, Color.parseColor("#334155"))
        b.setPadding(dp(16), dp(12), dp(16), dp(12))
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(top)
        parent.addView(b, lp)
        b.setOnClickListener { onClick() }
        return b
    }

    private fun smallButton(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text; b.textSize = 13f; b.isAllCaps = false
        b.setTextColor(accent)
        b.background = rounded(cardAlt, 10, Color.parseColor("#334155"))
        b.setPadding(dp(10), dp(4), dp(10), dp(4))
        b.setOnClickListener { onClick() }
        return b
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun header(parent: LinearLayout, title: String, subtitle: String) {
        label(parent, "🔐", 34f)
        label(parent, title, 28f, textMain, bold = true, top = 6)
        label(parent, subtitle, 15f, textMuted, top = 4)
    }

    // ---------- crear / desbloquear ----------
    private fun showSetup() {
        screen = "setup"
        val (scroll, col) = rootScroll()
        header(col, "Mi Bóveda", "Crea tu contraseña maestra. Es la única llave de tu bóveda: con ella se cifra todo lo que guardes.")
        label(col, "Usa una frase larga que recuerdes, por ejemplo 4 o 5 palabras. Si la olvidas, no hay forma de recuperar tus datos: nadie más la conoce.", 14f, textMuted, top = 14)
        label(col, "Contraseña maestra", 14f, textMuted, bold = true, top = 18)
        val pass = input(col, "Frase maestra (mínimo 8 caracteres)", secret = true)
        label(col, "Repite la contraseña", 14f, textMuted, bold = true, top = 14)
        val pass2 = input(col, "La misma frase otra vez", secret = true)
        button(col, "Crear mi bóveda", top = 22) {
            val p1 = pass.text.toString(); val p2 = pass2.text.toString()
            when {
                p1.length < 8 -> toast("La contraseña maestra debe tener al menos 8 caracteres")
                p1 != p2 -> toast("Las contraseñas no coinciden")
                else -> runBusy("Creando tu bóveda…") {
                    vault.create(p1.toCharArray())
                    runOnUiThread { toast("Bóveda creada"); showList() }
                }
            }
        }
        setContentView(scroll)
    }

    private fun showUnlock() {
        screen = "unlock"
        val (scroll, col) = rootScroll()
        header(col, "Mi Bóveda", "Tu bóveda está bloqueada. Escribe tu contraseña maestra para entrar.")
        label(col, "Contraseña maestra", 14f, textMuted, bold = true, top = 20)
        val pass = input(col, "Tu frase maestra", secret = true)
        button(col, "Desbloquear", top = 22) {
            val p = pass.text.toString()
            if (p.isEmpty()) { toast("Escribe tu contraseña maestra"); return@button }
            runBusy("Desbloqueando…") {
                try {
                    vault.unlock(p.toCharArray())
                    runOnUiThread { showList() }
                } catch (e: Exception) {
                    runOnUiThread { toast("Contraseña incorrecta"); pass.setText("") }
                }
            }
        }
        setContentView(scroll)
    }

    private fun runBusy(msg: String, work: () -> Unit) {
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setMessage(msg).setCancelable(false).create()
        dlg.show()
        Thread {
            try { work() } finally { runOnUiThread { if (dlg.isShowing) dlg.dismiss() } }
        }.start()
    }

    private fun lockNow() {
        vault.lock()
        current = null
        handler.removeCallbacks(inactivityLock)
        showUnlock()
    }

    // ---------- lista ----------
    private fun showList() {
        screen = "list"
        resetInactivity()
        val (scroll, col) = rootScroll()
        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = "🔐 Mi Bóveda"; title.textSize = 24f
        title.setTextColor(textMain); title.typeface = Typeface.DEFAULT_BOLD
        topRow.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        topRow.addView(smallButton("Bloquear") { lockNow() })
        col.addView(topRow)

        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        val lpA = LinearLayout.LayoutParams(-1, -2); lpA.topMargin = dp(12)
        val bExport = smallButton("Exportar respaldo") { startExport() }
        val bImport = smallButton("Importar respaldo") { startImport() }
        actions.addView(bExport, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        actions.addView(bImport, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        col.addView(actions, lpA)

        val search = input(col, "Buscar por nombre, usuario, servidor…", value = searchText)
        val listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        col.addView(listBox)

        fun render() {
            listBox.removeAllViews()
            val q = searchText.trim().lowercase()
            val items = vault.entries
                .filter { e ->
                    q.isEmpty() || e.title.lowercase().contains(q) ||
                        e.values.values.any { it.lowercase().contains(q) } ||
                        (Templates.labels[e.type] ?: "").lowercase().contains(q)
                }
                .sortedBy { it.title.lowercase() }
            if (vault.entries.isEmpty()) {
                label(listBox, "Tu bóveda está vacía.\n\nToca «+ Nuevo registro» y elige el tipo: un login normal, un servidor o proyecto (con IP, puerto y ruta), una base de datos o una nota segura.", 15f, textMuted, top = 24)
            } else if (items.isEmpty()) {
                label(listBox, "Nada coincide con «$searchText».", 15f, textMuted, top = 24)
            }
            for (e in items) {
                val cardView = LinearLayout(this)
                cardView.orientation = LinearLayout.VERTICAL
                cardView.background = rounded(card, 14)
                cardView.setPadding(dp(16), dp(12), dp(16), dp(12))
                val lp = LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(10)
                val icon = when (e.type) {
                    "servidor" -> "🖥️"; "basedatos" -> "🗄️"; "nota" -> "📝"; else -> "🔑"
                }
                label(cardView, "$icon  ${e.title}", 17f, textMain, bold = true)
                val sub = Templates.subtitle(e)
                if (sub.isNotBlank()) label(cardView, sub, 13f, textMuted, top = 2)
                label(cardView, Templates.labels[e.type] ?: e.type, 12f, accent, top = 4)
                cardView.setOnClickListener { showDetail(e) }
                listBox.addView(cardView, lp)
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { searchText = s?.toString() ?: ""; render() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        render()

        button(col, "+ Nuevo registro", top = 20) { pickType() }
        setContentView(scroll)
    }

    private fun pickType() {
        val types = Templates.labels.entries.toList()
        val names = types.map { e ->
            when (e.key) {
                "servidor" -> "🖥️  Servidor / Proyecto (IP, puerto, ruta…)"
                "basedatos" -> "🗄️  Base de datos"
                "nota" -> "📝  Nota segura"
                else -> "🔑  Login (usuario y contraseña)"
            }
        }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("¿Qué vas a guardar?")
            .setItems(names) { _, i ->
                val type = types[i].key
                showEdit(Entry(type = type, title = ""), isNew = true)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---------- detalle ----------
    private fun showDetail(entry: Entry) {
        screen = "detail"
        current = entry
        val (scroll, col) = rootScroll()
        val back = smallButton("← Volver") { showList() }
        col.addView(back, LinearLayout.LayoutParams(-2, -2))
        label(col, entry.title, 26f, textMain, bold = true, top = 16)
        label(col, Templates.labels[entry.type] ?: entry.type, 14f, accent, top = 2)

        for (spec in Templates.fields(entry.type)) {
            val value = entry.values[spec.key]?.trim() ?: ""
            if (value.isEmpty()) continue
            label(col, spec.label, 13f, textMuted, bold = true, top = 18)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val tv = TextView(this)
            tv.textSize = 16f; tv.setTextColor(textMain)
            tv.setTextIsSelectable(true)
            if (spec.secret) tv.text = "••••••••••" else tv.text = value
            row.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
            if (spec.secret) {
                var shown = false
                row.addView(smallButton("Ver") { /* reemplazado abajo */ }.also { btn ->
                    btn.setOnClickListener {
                        shown = !shown
                        tv.text = if (shown) value else "••••••••••"
                        btn.text = if (shown) "Ocultar" else "Ver"
                    }
                })
            }
            val copyBtn = smallButton("Copiar") { copyToClipboard(spec.label, value) }
            val lpC = LinearLayout.LayoutParams(-2, -2); lpC.leftMargin = dp(6)
            row.addView(copyBtn, lpC)
            val lp = LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(4)
            col.addView(row, lp)
        }

        button(col, "Editar", top = 28) { showEdit(entry, isNew = false) }
        val del = button(col, "Eliminar registro", primary = false, top = 10) {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Eliminar «${entry.title}»")
                .setMessage("Se borrará de tu bóveda y no se podrá recuperar. ¿Seguro?")
                .setPositiveButton("Sí, eliminar") { _, _ ->
                    vault.entries.remove(entry)
                    vault.save()
                    toast("Registro eliminado")
                    showList()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        del.setTextColor(danger)
        setContentView(scroll)
    }

    private fun copyToClipboard(labelName: String, value: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(labelName, value))
        toast("$labelName copiado. Se borra del portapapeles en 30 s")
        handler.postDelayed({
            val now = cm.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(this)?.toString()
            if (now == value) cm.setPrimaryClip(ClipData.newPlainText("", ""))
        }, 30_000L)
    }

    // ---------- crear / editar ----------
    private fun showEdit(entry: Entry, isNew: Boolean) {
        screen = "edit"
        editingNew = isNew
        current = entry
        val (scroll, col) = rootScroll()
        col.addView(smallButton("← Volver") {
            if (isNew) showList() else showDetail(entry)
        }, LinearLayout.LayoutParams(-2, -2))
        label(col, if (isNew) "Nuevo registro" else "Editar registro", 24f, textMain, bold = true, top = 14)
        label(col, Templates.labels[entry.type] ?: entry.type, 14f, accent, top = 2)

        label(col, if (entry.type == "nota") "Título" else "Nombre", 14f, textMuted, bold = true, top = 18)
        val titleInput = input(col,
            when (entry.type) {
                "servidor" -> "Ej. VM Debian - SFTP proyecto"
                "nota" -> "Ej. Códigos de recuperación"
                "basedatos" -> "Ej. MySQL del proyecto"
                else -> "Ej. Gmail, Computrabajo…"
            }, value = entry.title)

        val inputs = mutableMapOf<String, EditText>()
        for (spec in Templates.fields(entry.type)) {
            label(col, spec.label, 14f, textMuted, bold = true, top = 16)
            val e = input(col, spec.hint.ifEmpty { spec.label },
                secret = spec.secret, multiline = spec.multiline,
                value = entry.values[spec.key] ?: "")
            inputs[spec.key] = e
            if (spec.secret) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                val lp = LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(8)
                var shown = false
                val showBtn = smallButton("Ver") {}
                showBtn.setOnClickListener {
                    shown = !shown
                    e.inputType = if (shown)
                        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    e.setSelection(e.text.length)
                    showBtn.text = if (shown) "Ocultar" else "Ver"
                }
                val genBtn = smallButton("Generar contraseña") {
                    e.setText(PasswordGenerator.generate(20))
                    toast("Contraseña generada (20 caracteres)")
                }
                row.addView(showBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
                row.addView(genBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
                col.addView(row, lp)
            }
        }

        button(col, "Guardar", top = 26) {
            val title = titleInput.text.toString().trim()
            if (title.isEmpty()) { toast("Ponle un nombre al registro"); return@button }
            entry.title = title
            for ((k, e) in inputs) entry.values[k] = e.text.toString().trim()
            entry.updatedAt = System.currentTimeMillis()
            if (isNew) vault.entries.add(entry)
            vault.save()
            toast("Guardado en tu bóveda")
            showDetail(entry)
        }
        button(col, "Cancelar", primary = false, top = 10) {
            if (isNew) showList() else showDetail(entry)
        }
        setContentView(scroll)
    }

    // ---------- respaldo ----------
    private fun startExport() {
        expectingResult = true
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "mi-boveda-respaldo.json")
        }
        startActivityForResult(intent, REQ_EXPORT)
    }

    private fun startImport() {
        expectingResult = true
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQ_IMPORT)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        try {
            when (requestCode) {
                REQ_EXPORT -> {
                    contentResolver.openOutputStream(uri)?.use { it.write(vault.exportBytes()) }
                    toast("Respaldo cifrado guardado. Guárdalo en un lugar seguro.")
                }
                REQ_IMPORT -> {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("No se pudo leer el archivo")
                    pendingImport = bytes
                    askImportPassword()
                }
            }
        } catch (e: Exception) {
            toast("No se pudo completar: ${e.message}")
        }
    }

    private fun askImportPassword() {
        val edit = EditText(this)
        edit.hint = "Contraseña maestra del respaldo"
        edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        edit.setPadding(dp(20), dp(16), dp(20), dp(16))
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Importar respaldo")
            .setMessage("Escribe la contraseña maestra con la que se creó ese respaldo.")
            .setView(edit)
            .setPositiveButton("Continuar") { _, _ ->
                val bytes = pendingImport ?: return@setPositiveButton
                val p = edit.text.toString()
                runBusy("Leyendo respaldo…") {
                    try {
                        val imported = vault.readBackup(bytes, p.toCharArray())
                        runOnUiThread { confirmImport(imported) }
                    } catch (e: Exception) {
                        runOnUiThread { toast("Contraseña incorrecta o archivo no válido") }
                    }
                }
            }
            .setNegativeButton("Cancelar") { _, _ -> pendingImport = null }
            .show()
    }

    private fun confirmImport(imported: List<Entry>) {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Reemplazar tu bóveda")
            .setMessage("El respaldo trae ${imported.size} registro(s). Al importar, se reemplaza TODO el contenido actual de tu bóveda (${vault.entries.size} registro(s)). Esto no se puede deshacer.\n\n¿Seguro que quieres reemplazarla?")
            .setPositiveButton("Sí, reemplazar") { _, _ ->
                vault.replaceAll(imported)
                pendingImport = null
                toast("Bóveda importada: ${imported.size} registro(s)")
                showList()
            }
            .setNegativeButton("Cancelar") { _, _ -> pendingImport = null }
            .show()
    }

    companion object {
        private const val REQ_EXPORT = 10
        private const val REQ_IMPORT = 11
    }
}
