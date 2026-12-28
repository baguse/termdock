package id.my.baguse.termdock.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ConnectionLogEntry(
    val timestamp: String,
    val tag: String,
    val message: String,
)

/**
 * Thread-safe, bounded connection diagnostic log with automatic secret redaction.
 */
object ConnectionLogBuffer {
    private const val MAX_ENTRIES = 200
    private val lock = Any()
    private val entries = ArrayDeque<ConnectionLogEntry>(MAX_ENTRIES)
    private val _logs = MutableStateFlow<List<ConnectionLogEntry>>(emptyList())
    val logs: StateFlow<List<ConnectionLogEntry>> = _logs.asStateFlow()

    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    private val tokenRegex = Regex("""(token|code|secret|password|authorization)=([^\s&]+)""", RegexOption.IGNORE_CASE)

    fun log(tag: String, message: String) {
        val redacted = redact(message)
        val ts = timeFormat.get()?.format(Date()).orEmpty()
        val entry = ConnectionLogEntry(timestamp = ts, tag = tag, message = redacted)
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast(entry)
            if (_logs.subscriptionCount.value > 0) {
                _logs.value = entries.toList()
            }
        }
    }

    fun sync() {
        synchronized(lock) {
            _logs.value = entries.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _logs.value = emptyList()
        }
    }

    fun redact(input: String): String {
        if (input.contains("PRIVATE KEY", ignoreCase = true)) {
            return "[REDACTED PRIVATE KEY]"
        }
        return tokenRegex.replace(input) { mr -> "${mr.groupValues[1]}=[REDACTED]" }
    }
}
