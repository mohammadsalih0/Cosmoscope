package app.cosmoscope.core.gallery

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

// Tree-based (no @Serializable classes): optional fields vary per record in real data, and this
// needs only the runtime library, not the compiler plugin.

internal fun parseJsonObject(body: String): JsonObject {
    val element = try {
        Json.parseToJsonElement(body)
    } catch (e: IllegalArgumentException) {      // SerializationException extends IllegalArgumentException
        throw NasaFormatException("not JSON: ${e.message?.take(80)}")
    }
    return element as? JsonObject ?: throw NasaFormatException("top-level JSON is not an object")
}

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

internal fun JsonObject.str(key: String): String? {
    val p = this[key] as? JsonPrimitive ?: return null
    return if (p.isString) p.content else null
}

internal fun JsonObject.int(key: String): Int? {
    val p = this[key] as? JsonPrimitive ?: return null
    return if (p.isString) null else p.intOrNull
}
