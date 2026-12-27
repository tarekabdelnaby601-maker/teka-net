package com.tarek.tekanet.data.local

import com.tarek.tekanet.data.model.DeviceSettings
import org.json.JSONArray
import org.json.JSONObject

/**
 * Settings are stored in Firestore as a map. To keep a copy on the phone (the VPN has to
 * decide while offline) the same map is encoded as JSON, so there is one parser for both.
 */
object SettingsCodec {

    fun encode(settings: DeviceSettings): String = toJson(settings.toMap()).toString()

    fun decode(payload: String): DeviceSettings =
        decodeOrNull(payload) ?: DeviceSettings()

    /**
     * The same parse, but a payload that cannot be read stays unknown instead of becoming
     * an empty document. An empty document is every rule off, and deriving from it tore the
     * tunnel down on a corrupt cache.
     */
    fun decodeOrNull(payload: String): DeviceSettings? =
        runCatching { DeviceSettings.fromMap(fromJson(JSONObject(payload))) }.getOrNull()

    private fun toJson(value: Any?): Any = when (value) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject().apply {
            value.forEach { (key, item) -> if (key is String) put(key, toJson(item)) }
        }
        is List<*> -> JSONArray().apply { value.forEach { put(toJson(it)) } }
        else -> value
    }

    private fun fromJson(json: JSONObject): Map<String, Any?> {
        val result = mutableMapOf<String, Any?>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = when (val value = json.opt(key)) {
                is JSONObject -> fromJson(value)
                is JSONArray -> (0 until value.length()).map { index ->
                    when (val item = value.opt(index)) {
                        is JSONObject -> fromJson(item)
                        is JSONArray -> emptyList<Any?>()
                        JSONObject.NULL -> null
                        else -> item
                    }
                }
                JSONObject.NULL -> null
                else -> value
            }
        }
        return result
    }
}
