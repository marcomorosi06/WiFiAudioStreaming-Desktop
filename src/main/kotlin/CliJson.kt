/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

/**
 * The one JSON writer of the command line.
 *
 * With --json every line on stdout is one complete JSON object (JSON Lines),
 * so a script can read the output line by line. Names of devices and of
 * networks come from outside: every character that could break a line or
 * reach a terminal is escaped, and the output is always valid JSON.
 * Messages for people go to stderr, never mixed into stdout.
 *
 * Values: null, Boolean, Number (NaN and infinities become null), String,
 * Enum (its name in lower case), Map (keys as strings), Iterable, Array;
 * anything else as its toString(), as a string.
 */
object CliJson {

    /** The version of the JSON output. It changes only if a field changes meaning. */
    const val SCHEMA = 1

    fun escape(s: String): String = buildString(s.length + 8) {
        for (c in s) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c == '\b' -> append("\\b")
                c == '\u000C' -> append("\\f")
                // Control characters, DEL, C1 controls and the line separators
                // some readers treat as new lines.
                c.code < 0x20 || c.code == 0x7F || c.code in 0x80..0x9F ||
                    c == '\u2028' || c == '\u2029' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
    }

    fun encode(v: Any?): String = when (v) {
        null -> "null"
        is Boolean -> v.toString()
        is Double -> if (v.isNaN() || v.isInfinite()) "null" else v.toString()
        is Float -> if (v.isNaN() || v.isInfinite()) "null" else v.toString()
        is Number -> v.toString()
        is String -> "\"" + escape(v) + "\""
        is Enum<*> -> "\"" + escape(v.name.lowercase()) + "\""
        is Map<*, *> -> v.entries.joinToString(", ", "{", "}") { (k, x) -> "\"" + escape(k.toString()) + "\": " + encode(x) }
        is Iterable<*> -> v.joinToString(", ", "[", "]") { encode(it) }
        is Array<*> -> v.joinToString(", ", "[", "]") { encode(it) }
        is IntArray -> v.joinToString(", ", "[", "]")
        else -> "\"" + escape(v.toString()) + "\""
    }

    fun obj(vararg pairs: Pair<String, Any?>): String =
        pairs.joinToString(", ", "{", "}") { (k, v) -> "\"" + escape(k) + "\": " + encode(v) }

    private val outLock = Any()

    /** One object on one line of stdout, never interleaved with another thread's. */
    fun line(vararg pairs: Pair<String, Any?>) {
        val text = obj(*pairs)
        synchronized(outLock) {
            println(text)
            System.out.flush()
        }
    }
}
