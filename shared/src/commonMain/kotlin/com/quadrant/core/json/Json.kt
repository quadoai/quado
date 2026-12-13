package com.quadrant.core.json

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Phase A (iPhone port): the shared code used org.json, which only exists on the JVM (Android ships
// its own copy, the desktop pulls in the Maven one). These two classes keep org.json's calls and its
// behaviour (opt* fallbacks, put(key, null) removes, numbers, escaping), so the shared code only
// changed its imports, and every platform, the iPhone included, now reads and writes JSON the same
// way. Parsing goes through kotlinx-serialization; writing is done here, in org.json's style.

class JSONException(message: String) : RuntimeException(message)

class JSONObject() {
    internal val map = LinkedHashMap<String, Any?>()

    constructor(source: String) : this() {
        val el = parse(source)
        if (el !is JsonObject) throw JSONException("A JSONObject text must begin with '{'")
        el.forEach { (k, v) -> map[k] = fromElement(v) }
    }

    constructor(source: Map<*, *>) : this() {
        source.forEach { (k, v) -> if (k != null && v != null) map[k.toString()] = wrap(v) }
    }

    fun length(): Int = map.size
    fun has(key: String): Boolean = map.containsKey(key)
    fun isNull(key: String): Boolean = map[key].let { it == null || it === NULL }
    fun keys(): Iterator<String> = map.keys.toList().iterator()
    fun keySet(): Set<String> = map.keys
    fun names(): JSONArray? = if (map.isEmpty()) null else JSONArray(map.keys.toList())
    fun remove(key: String): Any? = map.remove(key)

    fun opt(key: String): Any? = map[key]
    fun get(key: String): Any = map[key] ?: throw JSONException("JSONObject[\"$key\"] not found.")

    /** org.json: put(key, null) removes the key. */
    fun put(key: String, value: Any?): JSONObject {
        if (value == null) map.remove(key) else map[key] = wrap(value)
        return this
    }

    fun putOpt(key: String, value: Any?): JSONObject {
        if (value != null) put(key, value)
        return this
    }

    fun optString(key: String): String = optString(key, "")
    fun optString(key: String, fallback: String): String {
        val o = map[key]
        return if (o == null || o === NULL) fallback else o.toString()
    }

    fun optBoolean(key: String): Boolean = optBoolean(key, false)
    fun optBoolean(key: String, fallback: Boolean): Boolean = asBoolean(map[key]) ?: fallback

    fun optInt(key: String): Int = optInt(key, 0)
    fun optInt(key: String, fallback: Int): Int = asNumber(map[key])?.toInt() ?: fallback

    fun optLong(key: String): Long = optLong(key, 0L)
    fun optLong(key: String, fallback: Long): Long = asLong(map[key]) ?: fallback

    fun optDouble(key: String): Double = optDouble(key, Double.NaN)
    fun optDouble(key: String, fallback: Double): Double = asNumber(map[key])?.toDouble() ?: fallback

    fun optJSONArray(key: String): JSONArray? = map[key] as? JSONArray
    fun optJSONObject(key: String): JSONObject? = map[key] as? JSONObject

    fun getString(key: String): String = get(key) as? String ?: throw JSONException("JSONObject[\"$key\"] is not a string.")
    fun getBoolean(key: String): Boolean = asBoolean(get(key)) ?: throw JSONException("JSONObject[\"$key\"] is not a Boolean.")
    fun getInt(key: String): Int = asNumber(get(key))?.toInt() ?: throw JSONException("JSONObject[\"$key\"] is not an int.")
    fun getLong(key: String): Long = asLong(get(key)) ?: throw JSONException("JSONObject[\"$key\"] is not a long.")
    fun getDouble(key: String): Double = asNumber(get(key))?.toDouble() ?: throw JSONException("JSONObject[\"$key\"] is not a double.")
    fun getJSONArray(key: String): JSONArray = get(key) as? JSONArray ?: throw JSONException("JSONObject[\"$key\"] is not a JSONArray.")
    fun getJSONObject(key: String): JSONObject = get(key) as? JSONObject ?: throw JSONException("JSONObject[\"$key\"] is not a JSONObject.")

    override fun toString(): String = StringBuilder().also { write(this, it, 0, 0) }.toString()
    fun toString(indentFactor: Int): String = StringBuilder().also { write(this, it, indentFactor, 0) }.toString()

    override fun equals(other: Any?): Boolean = other is JSONObject && other.map == map
    override fun hashCode(): Int = map.hashCode()

    companion object {
        /** org.json's null: a value that is there but empty. Compares equal to Kotlin null. */
        @kotlin.native.ObjCName("jsonNull") // NULL is a C macro: the iPhone header can't use it
        val NULL: Any = JsonNullValue

        fun quote(s: String): String = StringBuilder().also { writeString(s, it) }.toString()
    }
}

class JSONArray() : Iterable<Any?> {
    internal val list = ArrayList<Any?>()

    constructor(source: String) : this() {
        val el = parse(source)
        if (el !is JsonArray) throw JSONException("A JSONArray text must start with '['")
        el.forEach { list.add(fromElement(it)) }
    }

    constructor(source: Collection<*>) : this() {
        source.forEach { list.add(wrap(it)) }
    }

    override fun iterator(): Iterator<Any?> = list.toList().iterator()

    fun length(): Int = list.size
    fun isNull(index: Int): Boolean = opt(index).let { it == null || it === JSONObject.NULL }
    fun opt(index: Int): Any? = list.getOrNull(index)
    fun get(index: Int): Any = opt(index) ?: throw JSONException("JSONArray[$index] not found.")
    fun remove(index: Int): Any? = if (index in list.indices) list.removeAt(index) else null

    fun put(value: Any?): JSONArray {
        list.add(wrap(value))
        return this
    }

    fun put(index: Int, value: Any?): JSONArray {
        if (index < 0) throw JSONException("JSONArray[$index] not found.")
        while (list.size < index) list.add(JSONObject.NULL)
        if (index < list.size) list[index] = wrap(value) else list.add(wrap(value))
        return this
    }

    fun optString(index: Int): String = optString(index, "")
    fun optString(index: Int, fallback: String): String {
        val o = opt(index)
        return if (o == null || o === JSONObject.NULL) fallback else o.toString()
    }

    fun optBoolean(index: Int, fallback: Boolean = false): Boolean = asBoolean(opt(index)) ?: fallback
    fun optInt(index: Int, fallback: Int = 0): Int = asNumber(opt(index))?.toInt() ?: fallback
    fun optLong(index: Int, fallback: Long = 0L): Long = asLong(opt(index)) ?: fallback
    fun optDouble(index: Int, fallback: Double = Double.NaN): Double = asNumber(opt(index))?.toDouble() ?: fallback
    fun optJSONArray(index: Int): JSONArray? = opt(index) as? JSONArray
    fun optJSONObject(index: Int): JSONObject? = opt(index) as? JSONObject

    fun getString(index: Int): String = get(index) as? String ?: throw JSONException("JSONArray[$index] is not a String.")
    fun getInt(index: Int): Int = asNumber(get(index))?.toInt() ?: throw JSONException("JSONArray[$index] is not a number.")
    fun getLong(index: Int): Long = asLong(get(index)) ?: throw JSONException("JSONArray[$index] is not a number.")
    fun getBoolean(index: Int): Boolean = asBoolean(get(index)) ?: throw JSONException("JSONArray[$index] is not a boolean.")
    fun getJSONArray(index: Int): JSONArray = get(index) as? JSONArray ?: throw JSONException("JSONArray[$index] is not a JSONArray.")
    fun getJSONObject(index: Int): JSONObject = get(index) as? JSONObject ?: throw JSONException("JSONArray[$index] is not a JSONObject.")

    override fun toString(): String = StringBuilder().also { write(this, it, 0, 0) }.toString()
    fun toString(indentFactor: Int): String = StringBuilder().also { write(this, it, indentFactor, 0) }.toString()

    override fun equals(other: Any?): Boolean = other is JSONArray && other.list == list
    override fun hashCode(): Int = list.hashCode()
}

private object JsonNullValue {
    override fun toString(): String = "null"
    @Suppress("CovariantEquals")
    override fun equals(other: Any?): Boolean = other == null || other === this
    override fun hashCode(): Int = 0
}

private val parser = Json { isLenient = true }

private fun parse(source: String): JsonElement =
    try {
        parser.parseToJsonElement(source)
    } catch (e: Exception) {
        throw JSONException(e.message ?: "Malformed JSON")
    }

private fun fromElement(e: JsonElement): Any? = when (e) {
    is JsonNull -> JSONObject.NULL
    is JsonObject -> JSONObject().also { o -> e.forEach { (k, v) -> o.map[k] = fromElement(v) } }
    is JsonArray -> JSONArray().also { a -> e.forEach { a.list.add(fromElement(it)) } }
    is JsonPrimitive -> when {
        e.isString -> e.content
        e.content == "true" -> true
        e.content == "false" -> false
        else -> e.content.toIntOrNull() ?: e.content.toLongOrNull() ?: e.content.toDoubleOrNull() ?: e.content
    }
}

/** What org.json's wrap does for the values the shared code puts in. */
private fun wrap(v: Any?): Any? = when (v) {
    null -> JSONObject.NULL
    is JSONObject, is JSONArray, is String, is Boolean, is Int, is Long, is Double -> v
    is Float -> v.toDouble()
    is Short -> v.toInt()
    is Byte -> v.toInt()
    is Char -> v.toString()
    is Map<*, *> -> JSONObject(v)
    is Collection<*> -> JSONArray(v)
    is Array<*> -> JSONArray(v.toList())
    is Enum<*> -> v.name
    else -> if (v === JSONObject.NULL) v else v.toString()
}

private fun asBoolean(o: Any?): Boolean? = when (o) {
    is Boolean -> o
    is String -> when {
        o.equals("true", ignoreCase = true) -> true
        o.equals("false", ignoreCase = true) -> false
        else -> null
    }
    else -> null
}

private fun asNumber(o: Any?): Number? = when (o) {
    is Number -> o
    is String -> o.trim().let { it.toLongOrNull() ?: it.toDoubleOrNull() }
    else -> null
}

private fun asLong(o: Any?): Long? = when (o) {
    is Int -> o.toLong()
    is Long -> o
    is Number -> o.toDouble().toLong()
    is String -> o.trim().let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
    else -> null
}

private fun write(value: Any?, sb: StringBuilder, indent: Int, level: Int) {
    when (value) {
        null -> sb.append("null")
        is JSONObject -> {
            if (value.map.isEmpty()) { sb.append("{}"); return }
            sb.append('{')
            var first = true
            for ((k, v) in value.map) {
                if (!first) sb.append(',')
                first = false
                if (indent > 0) { sb.append('\n'); repeat((level + 1) * indent) { sb.append(' ') } }
                writeString(k, sb)
                sb.append(':')
                if (indent > 0) sb.append(' ')
                write(v, sb, indent, level + 1)
            }
            if (indent > 0) { sb.append('\n'); repeat(level * indent) { sb.append(' ') } }
            sb.append('}')
        }
        is JSONArray -> {
            if (value.list.isEmpty()) { sb.append("[]"); return }
            sb.append('[')
            var first = true
            for (v in value.list) {
                if (!first) sb.append(',')
                first = false
                if (indent > 0) { sb.append('\n'); repeat((level + 1) * indent) { sb.append(' ') } }
                write(v, sb, indent, level + 1)
            }
            if (indent > 0) { sb.append('\n'); repeat(level * indent) { sb.append(' ') } }
            sb.append(']')
        }
        is String -> writeString(value, sb)
        is Boolean, is Int, is Long -> sb.append(value.toString())
        is Double -> sb.append(numberText(value))
        is Number -> sb.append(numberText(value.toDouble()))
        else -> if (value === JSONObject.NULL) sb.append("null") else writeString(value.toString(), sb)
    }
}

/** org.json writes 2.0 as "2" and 1.50 as "1.5". */
private fun numberText(d: Double): String {
    if (d.isNaN() || d.isInfinite()) throw JSONException("JSON does not allow non-finite numbers.")
    if (d == kotlin.math.floor(d) && kotlin.math.abs(d) < 1e15) return d.toLong().toString()
    var s = d.toString()
    if (s.indexOf('.') > 0 && s.indexOf('e') < 0 && s.indexOf('E') < 0) {
        s = s.trimEnd('0')
        if (s.endsWith('.')) s = s.dropLast(1)
    }
    return s
}

/** org.json's quote(): escapes quotes, backslashes, control characters and "</". */
private fun writeString(s: String, sb: StringBuilder) {
    sb.append('"')
    var prev = ' '
    for (c in s) {
        when {
            c == '"' || c == '\\' -> sb.append('\\').append(c)
            c == '/' -> { if (prev == '<') sb.append('\\'); sb.append(c) }
            c == '\b' -> sb.append("\\b")
            c == '\t' -> sb.append("\\t")
            c == '\n' -> sb.append("\\n")
            c == '\u000C' -> sb.append("\\f")
            c == '\r' -> sb.append("\\r")
            c < ' ' || (c in '\u0080'..'\u009f') || (c in ' '..'⃿') ->
                sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> sb.append(c)
        }
        prev = c
    }
    sb.append('"')
}
