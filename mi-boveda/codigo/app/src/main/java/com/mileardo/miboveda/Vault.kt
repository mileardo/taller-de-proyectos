package com.mileardo.miboveda

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class FieldSpec(val key: String, val label: String, val secret: Boolean = false,
                     val multiline: Boolean = false, val hint: String = "")

data class Entry(
    val id: String = UUID.randomUUID().toString(),
    var type: String,
    var title: String,
    val values: MutableMap<String, String> = mutableMapOf(),
    var updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id); o.put("type", type); o.put("title", title); o.put("updatedAt", updatedAt)
        val v = JSONObject()
        for ((k, value) in values) v.put(k, value)
        o.put("values", v)
        return o
    }
    companion object {
        fun fromJson(o: JSONObject): Entry {
            val e = Entry(o.optString("id", UUID.randomUUID().toString()),
                o.optString("type", "login"), o.optString("title", "Sin nombre"),
                mutableMapOf(), o.optLong("updatedAt", 0L))
            val v = o.optJSONObject("values") ?: JSONObject()
            val keys = v.keys()
            while (keys.hasNext()) { val k = keys.next(); e.values[k] = v.optString(k, "") }
            return e
        }
    }
}

object Templates {
    val labels = linkedMapOf(
        "login" to "Login",
        "servidor" to "Servidor / Proyecto",
        "basedatos" to "Base de datos",
        "nota" to "Nota segura"
    )
    fun fields(type: String): List<FieldSpec> = when (type) {
        "servidor" -> listOf(
            FieldSpec("protocolo", "Protocolo", hint = "SFTP, SSH, FTP…"),
            FieldSpec("servidor", "Servidor / IP", hint = "192.168.1.10 o dominio"),
            FieldSpec("puerto", "Puerto", hint = "2222"),
            FieldSpec("usuario", "Usuario"),
            FieldSpec("contrasena", "Contraseña", secret = true),
            FieldSpec("ruta", "Ruta / carpeta", hint = "public_html/tienda"),
            FieldSpec("url", "URL para abrirlo", hint = "http://…"),
            FieldSpec("notas", "Notas", multiline = true)
        )
        "basedatos" -> listOf(
            FieldSpec("host", "Host / servidor"),
            FieldSpec("puerto", "Puerto", hint = "3306"),
            FieldSpec("base", "Nombre de la base"),
            FieldSpec("usuario", "Usuario"),
            FieldSpec("contrasena", "Contraseña", secret = true),
            FieldSpec("notas", "Notas", multiline = true)
        )
        "nota" -> listOf(
            FieldSpec("texto", "Texto", multiline = true)
        )
        else -> listOf(
            FieldSpec("usuario", "Usuario / correo"),
            FieldSpec("contrasena", "Contraseña", secret = true),
            FieldSpec("url", "URL / página"),
            FieldSpec("notas", "Notas", multiline = true)
        )
    }
    fun subtitle(e: Entry): String {
        val v = e.values
        return when (e.type) {
            "servidor" -> listOf(v["protocolo"], v["servidor"], v["puerto"]?.let { if (it.isBlank()) null else "puerto $it" })
                .filter { !it.isNullOrBlank() }.joinToString(" · ")
            "basedatos" -> listOf(v["host"], v["base"]).filter { !it.isNullOrBlank() }.joinToString(" · ")
            "nota" -> (v["texto"] ?: "").lineSequence().firstOrNull()?.take(60) ?: ""
            else -> listOf(v["usuario"], v["url"]).filter { !it.isNullOrBlank() }.joinToString(" · ")
        }
    }
}

/**
 * Bóveda cifrada en un archivo local.
 * Formato JSON: {v, salt, iter, iv, data} — data es AES-256-GCM del JSON interno
 * (que incluye un verificador). La llave se deriva de la contraseña maestra
 * con PBKDF2WithHmacSHA256. La contraseña maestra nunca se guarda.
 */
class Vault(private val file: File) {
    private var key: SecretKeySpec? = null
    private var salt: ByteArray? = null
    private var iterations: Int = DEFAULT_ITERATIONS
    val entries = mutableListOf<Entry>()

    fun exists(): Boolean = file.exists() && file.length() > 0
    fun isUnlocked(): Boolean = key != null

    fun create(master: CharArray) {
        salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        iterations = DEFAULT_ITERATIONS
        key = derive(master, salt!!, iterations)
        entries.clear()
        save()
    }

    /** Lanza excepción si la contraseña es incorrecta o el archivo está dañado. */
    fun unlock(master: CharArray) {
        val parsed = parse(file.readBytes(), master)
        salt = parsed.salt; iterations = parsed.iterations; key = parsed.key
        entries.clear(); entries.addAll(parsed.entries)
    }

    fun lock() {
        key = null
        entries.clear()
    }

    fun save() {
        val k = key ?: throw IllegalStateException("Bóveda bloqueada")
        val s = salt ?: throw IllegalStateException("Sin sal")
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(encrypt(k, s, iterations, entries))
        if (!tmp.renameTo(file)) { file.writeBytes(tmp.readBytes()); tmp.delete() }
    }

    /** Bytes cifrados actuales, para exportar respaldo. */
    fun exportBytes(): ByteArray {
        save()
        return file.readBytes()
    }

    /** Valida un respaldo con su contraseña y devuelve sus registros sin tocar la bóveda actual. */
    fun readBackup(bytes: ByteArray, master: CharArray): List<Entry> =
        parse(bytes, master).entries

    /** Reemplaza el contenido con registros importados, recifrados con la maestra actual. */
    fun replaceAll(imported: List<Entry>) {
        entries.clear(); entries.addAll(imported)
        save()
    }

    private class Parsed(val salt: ByteArray, val iterations: Int,
                         val key: SecretKeySpec, val entries: List<Entry>)

    private fun parse(bytes: ByteArray, master: CharArray): Parsed {
        val outer = JSONObject(String(bytes, Charsets.UTF_8))
        val salt = Base64.decode(outer.getString("salt"), Base64.NO_WRAP)
        val iter = outer.getInt("iter")
        val iv = Base64.decode(outer.getString("iv"), Base64.NO_WRAP)
        val data = Base64.decode(outer.getString("data"), Base64.NO_WRAP)
        val key = derive(master, salt, iter)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(data) // AEADBadTagException si la maestra es incorrecta
        val inner = JSONObject(String(plain, Charsets.UTF_8))
        require(inner.optString("verifier") == VERIFIER) { "Verificador inválido" }
        val arr = inner.optJSONArray("entries") ?: JSONArray()
        val list = mutableListOf<Entry>()
        for (i in 0 until arr.length()) list.add(Entry.fromJson(arr.getJSONObject(i)))
        return Parsed(salt, iter, key, list)
    }

    private fun encrypt(key: SecretKeySpec, salt: ByteArray, iter: Int, entries: List<Entry>): ByteArray {
        val inner = JSONObject()
        inner.put("verifier", VERIFIER)
        val arr = JSONArray()
        for (e in entries) arr.put(e.toJson())
        inner.put("entries", arr)
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val data = cipher.doFinal(inner.toString().toByteArray(Charsets.UTF_8))
        val outer = JSONObject()
        outer.put("v", 1)
        outer.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
        outer.put("iter", iter)
        outer.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
        outer.put("data", Base64.encodeToString(data, Base64.NO_WRAP))
        return outer.toString().toByteArray(Charsets.UTF_8)
    }

    private fun derive(master: CharArray, salt: ByteArray, iter: Int): SecretKeySpec {
        val spec = PBEKeySpec(master, salt, iter, 256)
        try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally { spec.clearPassword() }
    }

    companion object {
        const val DEFAULT_ITERATIONS = 310_000
        private const val VERIFIER = "mi-boveda-v1"
    }
}

object PasswordGenerator {
    private val lower = "abcdefghijkmnpqrstuvwxyz"
    private val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private val digits = "23456789"
    private val symbols = "!@#\$%^&*()-_=+[]{};:,.?"
    fun generate(length: Int = 20): String {
        val rnd = SecureRandom()
        val all = lower + upper + digits + symbols
        val chars = mutableListOf(
            lower[rnd.nextInt(lower.length)], upper[rnd.nextInt(upper.length)],
            digits[rnd.nextInt(digits.length)], symbols[rnd.nextInt(symbols.length)]
        )
        while (chars.size < length) chars.add(all[rnd.nextInt(all.length)])
        chars.shuffle(rnd)
        return chars.joinToString("")
    }
}
