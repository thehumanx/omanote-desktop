package com.iambishistha.omanote.platform

import android.content.SharedPreferences
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

/**
 * The desktop's SharedPreferences: one properties file per store, beside the database. Values are
 * stored as text with a one-letter type tag, so a Boolean reads back as a Boolean.
 */
class FilePreferences(private val file: File) : SharedPreferences {
    private val props = Properties().apply { if (file.exists()) runCatching { file.inputStream().use { load(it) } } }

    private fun raw(key: String): Pair<Char, String>? = props.getProperty(key)?.takeIf { it.length >= 2 && it[1] == ':' }?.let { it[0] to it.substring(2) }

    @Synchronized override fun getString(key: String, defValue: String?) = raw(key)?.takeIf { it.first == 's' }?.second ?: defValue
    @Synchronized override fun getBoolean(key: String, defValue: Boolean) = raw(key)?.takeIf { it.first == 'b' }?.second?.toBooleanStrictOrNull() ?: defValue
    @Synchronized override fun getInt(key: String, defValue: Int) = raw(key)?.takeIf { it.first == 'i' }?.second?.toIntOrNull() ?: defValue
    @Synchronized override fun getLong(key: String, defValue: Long) = raw(key)?.takeIf { it.first == 'l' }?.second?.toLongOrNull() ?: defValue
    @Synchronized override fun getFloat(key: String, defValue: Float) = raw(key)?.takeIf { it.first == 'f' }?.second?.toFloatOrNull() ?: defValue
    @Synchronized override fun contains(key: String) = props.containsKey(key)
    override val all: Map<String, *> @Synchronized get() = props.stringPropertyNames().associateWith { k ->
        val (t, v) = raw(k) ?: return@associateWith null
        when (t) { 'b' -> v.toBoolean(); 'i' -> v.toIntOrNull(); 'l' -> v.toLongOrNull(); 'f' -> v.toFloatOrNull(); else -> v }
    }

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = LinkedHashMap<String, String?>()
        private var clearAll = false
        override fun putString(key: String, value: String?) = apply { changes[key] = value?.let { "s:$it" } }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = "b:$value" }
        override fun putInt(key: String, value: Int) = apply { changes[key] = "i:$value" }
        override fun putLong(key: String, value: Long) = apply { changes[key] = "l:$value" }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = "f:$value" }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun clear() = apply { clearAll = true }
        override fun apply() { commit() }
        override fun commit(): Boolean = synchronized(this@FilePreferences) {
            if (clearAll) props.clear()
            for ((k, v) in changes) if (v == null) props.remove(k) else props.setProperty(k, v)
            runCatching {
                file.parentFile?.mkdirs()
                // Written beside it, then swapped in: a full disk or a power cut leaves the old settings, not half a file.
                val next = File(file.path + ".new")
                FileOutputStream(next).use { props.store(it, null); it.fd.sync() }
                Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.isSuccess
        }
    }
}
