package com.zeusvault.core.session

import com.zeusvault.core.crypto.HardwareKeys
import com.zeusvault.core.crypto.b64
import com.zeusvault.core.crypto.unb64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AmbientDue(
    val key: String,
    val title: String,
    val brandKey: String?,
    val date: String,
    val amountPaise: Long?,
    val leadDays: Int,
    val status: String,
    val payKind: String,
    val last4: String?,
    val upiId: String?,
    val sourceId: Long,
    val source: String,
)

data class AmbientSource(val label: String, val brandKey: String?, val paise: Long)

/**
 * The small cache the widgets, lock screen and reminder alarms read while the vault is locked:
 * up to a few dues, the month's totals per payment source, and the first name and photo for the
 * lock screen. No account or card numbers. Encrypted with its own Keystore key.
 */
data class AmbientData(
    val firstName: String = "",
    val photo: ByteArray? = null,
    val slot: String = "main",
    val dues: List<AmbientDue> = emptyList(),
    val month: String = "",
    val spentPaise: Long = 0,
    val dueThisMonthPaise: Long = 0,
    val sources: List<AmbientSource> = emptyList(),
    val lastSixMonths: List<Long> = emptyList(),
    val updatedAt: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("firstName", firstName)
        photo?.let { put("photo", it.b64()) }
        put("slot", slot)
        put("month", month)
        put("spent", spentPaise)
        put("dueMonth", dueThisMonthPaise)
        put("updatedAt", updatedAt)
        put("six", JSONArray(lastSixMonths))
        put("sources", JSONArray().apply { sources.forEach { put(JSONObject().put("l", it.label).put("b", it.brandKey ?: "").put("p", it.paise)) } })
        put("dues", JSONArray().apply {
            dues.forEach { d ->
                put(JSONObject().put("k", d.key).put("t", d.title).put("b", d.brandKey ?: "").put("d", d.date).put("a", d.amountPaise ?: -1)
                    .put("l", d.leadDays).put("s", d.status).put("pk", d.payKind).put("c", d.last4 ?: "").put("u", d.upiId ?: "")
                    .put("id", d.sourceId).put("src", d.source))
            }
        })
    }

    companion object {
        fun fromJson(o: JSONObject): AmbientData {
            fun str(o: JSONObject, k: String) = o.optString(k).takeIf { it.isNotEmpty() }
            val six = o.optJSONArray("six")?.let { a -> (0 until a.length()).map { a.getLong(it) } } ?: emptyList()
            val sources = o.optJSONArray("sources")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { AmbientSource(it.getString("l"), str(it, "b"), it.getLong("p")) } } } ?: emptyList()
            val dues = o.optJSONArray("dues")?.let { a ->
                (0 until a.length()).map { i ->
                    val d = a.getJSONObject(i)
                    AmbientDue(d.getString("k"), d.getString("t"), str(d, "b"), d.getString("d"), d.getLong("a").takeIf { it >= 0 }, d.getInt("l"), d.getString("s"), d.getString("pk"), str(d, "c"), str(d, "u"), d.optLong("id"), d.optString("src"))
                }
            } ?: emptyList()
            return AmbientData(o.optString("firstName"), str(o, "photo")?.unb64(), o.optString("slot", "main"), dues, o.optString("month"), o.optLong("spent"), o.optLong("dueMonth"), sources, six, o.optLong("updatedAt"))
        }
    }
}

class AmbientStore(private val dir: File, private val hw: HardwareKeys) {
    private val file get() = File(dir, "ambient.bin")

    @Synchronized
    fun read(): AmbientData = runCatching {
        if (!file.exists()) return AmbientData()
        val plain = hw.ambientOpen(file.readBytes()) ?: return AmbientData()
        AmbientData.fromJson(JSONObject(String(plain)))
    }.getOrDefault(AmbientData())

    @Synchronized
    fun write(d: AmbientData) {
        dir.mkdirs()
        val tmp = File(dir, "ambient.tmp")
        tmp.writeBytes(hw.ambientSeal(d.toJson().toString().toByteArray()))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    @Synchronized
    fun update(f: (AmbientData) -> AmbientData) = write(f(read()))

    fun clear() { file.delete() }
}
