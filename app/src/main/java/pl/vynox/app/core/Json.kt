package pl.vynox.app.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Odpowiedzi InnerTube i innych API czytamy ścieżkami kluczy: brak pola daje null, a nie wyjątek

/** Element pod ścieżką kluczy obiektów. */
internal fun JsonElement?.at(vararg keys: String): JsonElement? = keys.fold(this) { element, key -> (element as? JsonObject)?.get(key) }

internal fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonElement?.array(): List<JsonElement> = (this as? JsonArray).orEmpty()

/** Wszystkie wartości pod kluczem [key] w całym drzewie, w kolejności dokumentu (odporne na przestawione kontenery). */
internal fun JsonElement?.findAll(key: String): Sequence<JsonElement> = sequence {
    when (val element = this@findAll) {
        is JsonObject -> element.forEach { (name, value) ->
            if (name == key) yield(value)
            yieldAll(value.findAll(key))
        }
        is JsonArray -> element.forEach { yieldAll(it.findAll(key)) }
        else -> Unit
    }
}

