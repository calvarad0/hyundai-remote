package dev.calvarado.tvremote

import android.content.Context
import androidx.core.content.edit
import androidx.core.util.AtomicFile
import dev.calvarado.tvremote.protocol.ClientIdentity
import java.io.File
import java.io.IOException

data class PairedTv(val name: String, val host: String, val fingerprint: String)

/** What this phone keeps about its TVs: the one in use, the others it paired with and the identity they know it by. */
class PairedTvStore(context: Context) {
    private val preferences = context.getSharedPreferences("paired_tv", Context.MODE_PRIVATE)

    /** The paired TVs that are not in use: name to "fingerprint host". */
    private val others = context.getSharedPreferences("other_tvs", Context.MODE_PRIVATE)
    private val identityFile = File(context.noBackupFilesDir, "identity")

    /** Creating it takes a noticeable moment, so the first use must be off the main thread. */
    val identity: ClientIdentity by lazy {
        if (identityFile.exists()) {
            ClientIdentity.load(identityFile.readBytes())
        } else {
            // Whole or not at all: a broken file would be unreadable forever.
            ClientIdentity.generate().also { writeIdentity(it.toByteArray()) }
        }
    }

    private fun writeIdentity(bytes: ByteArray) {
        val file = AtomicFile(identityFile)
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    var tv: PairedTv?
        get() = preferences.getString("host", null)?.let {
            PairedTv(preferences.getString("name", null) ?: it, it, preferences.getString("fingerprint", null).orEmpty())
        }
        set(value) = preferences.edit {
            clear()
            if (value != null) {
                putString("name", value.name)
                putString("host", value.host)
                putString("fingerprint", value.fingerprint)
            }
        }

    fun remember(tv: PairedTv) = others.edit { putString(tv.name, "${tv.fingerprint} ${tv.host}") }

    fun forget(tv: PairedTv) = others.edit { others().filter { it.fingerprint == tv.fingerprint }.forEach { remove(it.name) } }

    /** The pairing for [found]: by name because its address may change, or by address when the user typed it now or then. */
    fun known(found: FoundTv): PairedTv? = others().run {
        find { it.name == found.name }?.copy(host = found.host)
            ?: find { it.host == found.host && (found.name == found.host || it.name == it.host) }
    }

    private fun others(): List<PairedTv> = others.all.map { (name, value) ->
        val (fingerprint, host) = (value as String).split(' ', limit = 2)
        PairedTv(name, host, fingerprint)
    }
}
