package com.f1tracker.data.live

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject

/**
 * Applies the partial updates of the official live timing feed to the per-topic JSON state.
 *
 * Rules:
 * - an object update merges recursively into an object target;
 * - an object update whose keys are non-negative integers ("0", "3") addresses the indices of
 *   an array target: existing entries are merged, index == size appends, larger indices pad
 *   the array with JSON null;
 * - a `_deleted` key lists keys (or indices) to remove from the target;
 * - arrays and primitives in an update replace the target value;
 * - `_kf` key-frame markers are ignored.
 *
 * Targets are mutated in place where possible; the returned element is the merged value and must
 * be stored back by the caller because a replacement can occur.
 */
object LiveJsonMerge {

    private const val DELETED_KEY = "_deleted"
    private const val KEY_FRAME_KEY = "_kf"

    /** Merges [update] into [target] and returns the resulting element. */
    fun merge(target: JsonElement?, update: JsonElement?): JsonElement {
        if (update == null || update.isJsonNull) return JsonNull.INSTANCE
        if (!update.isJsonObject) return update.deepCopy()

        val patch = update.asJsonObject
        return when {
            target != null && target.isJsonArray -> mergeIntoArray(target.asJsonArray, patch)
            target != null && target.isJsonObject -> mergeIntoObject(target.asJsonObject, patch)
            else -> mergeIntoObject(JsonObject(), patch)
        }
    }

    private fun mergeIntoObject(target: JsonObject, patch: JsonObject): JsonObject {
        for ((key, value) in patch.entrySet()) {
            when (key) {
                KEY_FRAME_KEY -> Unit
                DELETED_KEY -> deleteKeys(target, value)
                else -> target.add(key, merge(target.get(key), value))
            }
        }
        return target
    }

    private fun mergeIntoArray(target: JsonArray, patch: JsonObject): JsonElement {
        val indexed = patch.entrySet().filter { it.key != KEY_FRAME_KEY && it.key != DELETED_KEY }
        if (indexed.any { it.key.toIntOrNull()?.takeIf { index -> index >= 0 } == null }) {
            // Keys that are not indices mean the topic changed shape; the update replaces the array.
            return mergeIntoObject(JsonObject(), patch)
        }

        for ((key, value) in indexed.sortedBy { it.key.toInt() }) {
            val index = key.toInt()
            while (target.size() < index) target.add(JsonNull.INSTANCE)
            if (index == target.size()) {
                target.add(merge(null, value))
            } else {
                target.set(index, merge(target.get(index), value))
            }
        }

        patch.get(DELETED_KEY)?.let { deleteIndices(target, it) }
        return target
    }

    private fun deleteKeys(target: JsonObject, keys: JsonElement) {
        keysOf(keys).forEach { target.remove(it) }
    }

    private fun deleteIndices(target: JsonArray, keys: JsonElement) {
        keysOf(keys).mapNotNull { it.toIntOrNull() }
            .filter { it in 0 until target.size() }
            .sortedDescending()
            .forEach { target.remove(it) }
    }

    private fun keysOf(element: JsonElement): List<String> = when {
        element.isJsonArray -> element.asJsonArray.mapNotNull { item ->
            if (item.isJsonPrimitive) item.asString else null
        }
        element.isJsonObject -> element.asJsonObject.keySet().toList()
        element.isJsonPrimitive -> listOf(element.asString)
        else -> emptyList()
    }
}

/**
 * Holds the JSON state of every subscribed topic. Not thread-safe; callers synchronise access.
 */
class LiveTopicStore {

    private val topics = LinkedHashMap<String, JsonElement>()

    /** Replaces the whole state with a Subscribe result (topic name to topic object). */
    fun applySnapshot(snapshot: JsonObject) {
        topics.clear()
        for ((topic, value) in snapshot.entrySet()) {
            if (!value.isJsonNull) topics[topic] = value.deepCopy()
        }
    }

    /** Merges a `feed` update for [topic] into the state. */
    fun applyUpdate(topic: String, update: JsonElement) {
        topics[topic] = LiveJsonMerge.merge(topics[topic], update)
    }

    /** Returns the current state of [topic], or null when it has never been received. */
    operator fun get(topic: String): JsonElement? = topics[topic]

    /** Returns the current state of [topic] as an object, or null for other shapes. */
    fun obj(topic: String): JsonObject? = topics[topic]?.takeIf { it.isJsonObject }?.asJsonObject

    /** Names of the topics currently held. */
    val topicNames: Set<String> get() = topics.keys

    /** Removes every topic. */
    fun clear() = topics.clear()
}
