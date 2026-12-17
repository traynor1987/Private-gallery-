package uk.co.traynor.privategallery.core.security

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import uk.co.traynor.privategallery.core.crypto.EncryptionHeader
import uk.co.traynor.privategallery.core.crypto.VaultCipher
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** In-memory only. Opening Android's picker still permits the normal vault lock. */
internal class RecoverySetupTransfer {
    enum class Operation { SAVE, IMPORT }
    data class Document(val operation: Operation, val uri: Uri)

    private class Display(val identity: String, val header: EncryptionHeader, val ciphertext: ByteArray)
    private var display: Display? = null
    private var picking: Operation? = null
    var document by mutableStateOf<Document?>(null)
        private set

    fun rememberKey(identity: String, secret: CharArray, vaultKey: ByteArray) {
        clear()
        val bytes = ByteArray(secret.size) { secret[it].code.toByte() }
        try {
            val encrypted = ByteArrayOutputStream()
            val header = VaultCipher.encrypt(bytes.inputStream(), encrypted, vaultKey, displayAad(identity))
            display = Display(identity, header, encrypted.toByteArray())
        } finally {
            bytes.fill(0)
        }
    }

    fun revealKey(identity: String, vaultKey: ByteArray): CharArray? {
        val saved = display?.takeIf { it.identity == identity } ?: return null
        val plaintext = object : ByteArrayOutputStream() {
            fun key(): CharArray = CharArray(count) { buf[it].toInt().toChar() }
            fun wipe() = buf.fill(0)
        }
        try {
            VaultCipher.decrypt(saved.ciphertext.inputStream(), plaintext, vaultKey, displayAad(identity), saved.header)
            return plaintext.key()
        } finally {
            plaintext.wipe()
        }
    }

    fun start(operation: Operation) {
        check(display != null && picking == null && document == null)
        picking = operation
    }

    fun returned(operation: Operation, uri: Uri?) {
        if (picking != operation) return
        picking = null
        if (uri?.scheme == "content") document = Document(operation, uri)
    }

    fun take(result: Document): Boolean {
        if (document !== result) return false
        document = null
        return true
    }

    fun clear() {
        display?.ciphertext?.fill(0)
        display?.header?.nonce?.fill(0)
        display = null
        picking = null
        document = null
    }

    private fun displayAad(identity: String) = "novaos:primary-recovery-setup-display:v1:$identity".encodeToByteArray()
}

internal object RecoverySetupInput {
    const val MAX_LENGTH = 1024
    const val FILE_NAME = "NovaOS-Recovery-Key.txt"
    private val keyShape = Regex("[A-Za-z0-9_-]{43}")

    fun parse(raw: String): String? {
        if (raw.length > MAX_LENGTH) return null
        return raw.filterNot(Char::isWhitespace).removePrefix("\uFEFF").removeSuffix("=")
            .takeIf(keyShape::matches)
    }

    fun read(stream: InputStream): String? {
        val buffer = stream.readNBytes(MAX_LENGTH + 1)
        return try {
            if (buffer.size > MAX_LENGTH) null else parse(buffer.decodeToString(throwOnInvalidSequence = true))
        } finally {
            buffer.fill(0)
        }
    }
}
