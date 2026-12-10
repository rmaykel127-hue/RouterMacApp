package com.maykel.routermac.device

import android.content.Context
import com.maykel.routermac.network.DeviceRecord
import com.maykel.routermac.network.stableIdentity
import org.json.JSONArray
import org.json.JSONObject

data class DeviceHistoryEntry(
    val identity: String,
    val name: String?,
    val ipAddress: String,
    val macAddress: String?,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
)

/** Local, bounded observation history. Missing from a scan is never recorded as disconnected. */
class DeviceHistoryStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun record(devices: List<DeviceRecord>, observedAt: Long = System.currentTimeMillis()): Set<String> {
        val records = read().associateByTo(linkedMapOf()) { it.identity }
        val newIdentities = linkedSetOf<String>()
        devices.forEach { device ->
            // An IP can be reassigned, so devices without a valid MAC are not persisted
            // as stable identities and cannot be incorrectly labeled "new" later.
            val identity = device.stableIdentity() ?: return@forEach
            val previous = records[identity]
            if (previous == null) newIdentities += identity
            records[identity] = DeviceHistoryEntry(
                identity = identity,
                name = device.name ?: previous?.name,
                ipAddress = device.ipAddress,
                macAddress = device.macAddress ?: previous?.macAddress,
                firstSeenAt = previous?.firstSeenAt ?: observedAt,
                lastSeenAt = observedAt,
            )
        }
        val bounded = records.values.sortedByDescending { it.lastSeenAt }.take(MAX_ENTRIES)
        write(bounded)
        return newIdentities
    }

    @Synchronized
    fun history(): List<DeviceHistoryEntry> = read().sortedByDescending { it.lastSeenAt }

    @Synchronized
    fun clear() {
        preferences.edit().remove(KEY_HISTORY).apply()
    }

    private fun read(): List<DeviceHistoryEntry> = runCatching {
        val json = JSONArray(preferences.getString(KEY_HISTORY, "[]"))
        (0 until json.length()).mapNotNull { index ->
            val item = json.optJSONObject(index) ?: return@mapNotNull null
            val identity = item.optString("identity").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val ip = item.optString("ipAddress").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            DeviceHistoryEntry(
                identity = identity,
                name = item.optString("name").takeUnless { it.isBlank() || it == "null" },
                ipAddress = ip,
                macAddress = item.optString("macAddress").takeUnless { it.isBlank() || it == "null" },
                firstSeenAt = item.optLong("firstSeenAt"),
                lastSeenAt = item.optLong("lastSeenAt"),
            )
        }
    }.getOrDefault(emptyList())

    private fun write(entries: List<DeviceHistoryEntry>) {
        val json = JSONArray()
        entries.forEach { entry ->
            json.put(
                JSONObject()
                    .put("identity", entry.identity)
                    .put("name", entry.name)
                    .put("ipAddress", entry.ipAddress)
                    .put("macAddress", entry.macAddress)
                    .put("firstSeenAt", entry.firstSeenAt)
                    .put("lastSeenAt", entry.lastSeenAt),
            )
        }
        preferences.edit().putString(KEY_HISTORY, json.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "local_device_history"
        private const val KEY_HISTORY = "observed_devices"
        private const val MAX_ENTRIES = 200
    }
}
