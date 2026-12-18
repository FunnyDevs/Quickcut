package com.quickcut.domain.model

/**
 * A web request written as plain text, the way it would look on the wire:
 * the address on the first line, then one "Name: value" header per line, then a blank line and the body.
 */
data class HttpRequestSpec(
    val url: String,
    val headers: List<Pair<String, String>>,
    val body: String,
) {
    companion object {
        fun parse(text: String): HttpRequestSpec {
            val lines = text.replace("\r\n", "\n").lines()
            val first = lines.indexOfFirst { it.isNotBlank() }
            if (first < 0) fail(Message.Key.NEED_ADDRESS)
            val url = lines[first].trim()
            val headers = mutableListOf<Pair<String, String>>()
            var index = first + 1
            while (index < lines.size && lines[index].isNotBlank()) {
                val line = lines[index]
                val colon = line.indexOf(':')
                if (colon <= 0) fail(Message.Key.BAD_HEADER, line.trim())
                headers += line.substring(0, colon).trim() to line.substring(colon + 1).trim()
                index++
            }
            val body = lines.drop(index + 1).joinToString("\n").trim('\n')
            return HttpRequestSpec(url, headers, body)
        }

        /** Plain http is only for the devices of the home network or the phone itself; anything else needs https. */
        fun isAllowed(url: String): Boolean {
            val lower = url.lowercase() // a keyboard may capitalise the first letter
            if (lower.startsWith("https://")) return lower.length > "https://".length
            if (!lower.startsWith("http://")) return false
            val host = runCatching { java.net.URI(lower).host }.getOrNull()?.removeSurrounding("[", "]")?.lowercase() ?: return false
            if (host == "localhost" || host == "::1" || host.endsWith(".local")) return true
            val parts = host.split('.')
            val numbers = parts.mapNotNull { it.toIntOrNull() }
            if (parts.size != 4 || numbers.size != 4 || numbers.any { it !in 0..255 }) return false
            return numbers[0] == 10 || numbers[0] == 127 || (numbers[0] == 192 && numbers[1] == 168) ||
                (numbers[0] == 172 && numbers[1] in 16..31) || (numbers[0] == 169 && numbers[1] == 254)
        }
    }
}

enum class ExtraKind { STRING, INT, LONG, DOUBLE, FLOAT, BOOLEAN }

data class IntentExtra(val kind: ExtraKind, val key: String, val value: String)

/**
 * An Android intent written as text, one field per line: action=, package=, class=, data=, type=, category=
 * (repeatable) and extras as extra.name=value, with extra.int. / long. / double. / float. / bool. for other types.
 */
data class IntentSpec(
    val action: String?,
    val packageName: String?,
    val className: String?,
    val data: String?,
    val mimeType: String?,
    val categories: List<String>,
    val extras: List<IntentExtra>,
) {
    companion object {
        private val kinds = mapOf(
            "int" to ExtraKind.INT, "long" to ExtraKind.LONG, "double" to ExtraKind.DOUBLE,
            "float" to ExtraKind.FLOAT, "bool" to ExtraKind.BOOLEAN,
        )

        fun parse(text: String): IntentSpec {
            var action: String? = null
            var pkg: String? = null
            var cls: String? = null
            var data: String? = null
            var type: String? = null
            val categories = mutableListOf<String>()
            val extras = mutableListOf<IntentExtra>()
            for (raw in text.replace("\r\n", "\n").lines()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val equals = line.indexOf('=')
                if (equals <= 0) fail(Message.Key.BAD_LINE, line)
                val name = line.substring(0, equals).trim()
                val value = line.substring(equals + 1).trim()
                val field = name.lowercase() // a keyboard may capitalise the first letter; the names of extras stay as written
                when {
                    field == "action" -> action = value.ifEmpty { null }
                    field == "package" -> pkg = value.ifEmpty { null }
                    field == "class" -> cls = value.ifEmpty { null }
                    field == "data" -> data = value.ifEmpty { null }
                    field == "type" -> type = value.ifEmpty { null }
                    field == "category" -> if (value.isNotEmpty()) categories += value
                    field.startsWith("extra.") -> {
                        val rest = name.substring("extra.".length)
                        val kind = kinds[rest.substringBefore('.').lowercase()]
                        val key = if (kind != null && rest.contains('.')) rest.substringAfter('.') else rest
                        val chosen = if (kind != null && rest.contains('.')) kind else ExtraKind.STRING
                        if (key.isEmpty()) fail(Message.Key.MISSING_EXTRA_NAME, line)
                        validate(chosen, value, key)
                        extras += IntentExtra(chosen, key, value)
                    }
                    else -> fail(Message.Key.UNKNOWN_FIELD, name)
                }
            }
            if (action == null && cls == null) fail(Message.Key.NEED_ACTION_OR_CLASS)
            if (cls != null && pkg == null) fail(Message.Key.CLASS_NEEDS_PACKAGE)
            return IntentSpec(action, pkg, cls, data, type, categories, extras)
        }

        private fun validate(kind: ExtraKind, value: String, key: String) {
            val ok = when (kind) {
                ExtraKind.STRING -> true
                ExtraKind.INT -> value.toIntOrNull() != null
                ExtraKind.LONG -> value.toLongOrNull() != null
                ExtraKind.DOUBLE -> value.toDoubleOrNull() != null
                ExtraKind.FLOAT -> value.toFloatOrNull() != null
                ExtraKind.BOOLEAN -> value == "true" || value == "false"
            }
            if (!ok) fail(Message.Key.BAD_EXTRA_VALUE, key)
        }
    }
}
