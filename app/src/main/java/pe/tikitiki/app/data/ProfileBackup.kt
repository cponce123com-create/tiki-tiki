package pe.tikitiki.app.data

import org.json.JSONArray
import org.json.JSONObject
import pe.tikitiki.app.overlay.Zone
import java.io.InputStream
import java.util.UUID

object ProfileBackup {
    const val MAX_BYTES = 2_097_152
    fun read(input: InputStream): String {
        val buffer = ByteArray(MAX_BYTES + 1)
        var n = 0
        while (n < buffer.size) {
            val amount = input.read(buffer, n, buffer.size - n)
            if (amount < 0) break
            require(amount > 0)
            n += amount
        }
        require(n in 1..MAX_BYTES)
        return String(buffer, 0, n, Charsets.UTF_8)
    }

    fun encode(list: List<Profile>): String {
        require(list.size in 1..200)
        val data = JSONArray()
        list.forEach { data.put(it.toJson()) }
        val raw = JSONObject().put("format","tiki-tiki").put("version",1)
            .put("profiles",data).toString()
        require(raw.toByteArray().size <= MAX_BYTES)
        return raw
    }

    fun decode(raw: String): List<Profile> {
        require(raw.toByteArray().size <= MAX_BYTES)
        val root = JSONObject(raw)
        require(root.getString("format") == "tiki-tiki" && root.getInt("version") == 1)
        val data = root.getJSONArray("profiles")
        require(data.length() in 1..200)
        return List(data.length()) { i ->
            val obj = data.getJSONObject(i)
            require(obj.getJSONArray("points").length() in 1..Profile.MAX_POINTS)
            val p = Profile.fromJson(obj)
            require((p.screenWidth == 0 && p.screenHeight == 0) ||
                (p.screenWidth in 2..32768 && p.screenHeight in 2..32768))
            require(p.name.isNotBlank() && p.name.length <= 256)
            require(p.intervalMs in 40L..60000L && p.tapDurationMs in 1L..60000L)
            require(p.stopValue in 1..1000000 && p.startDelaySec in 0..60)
            require(obj.getString("stopMode") == p.stopMode.name)
            require(p.points.all { it.x in 0..32768 && it.y in 0..32768 && it.intervalMs in 40L..60000L })
            require(p.zone.length <= 32768)
            val z = Zone.decode(p.zone)
            require(z.holes.size <= 100 && z.holes.all { it.mode == "R" })
            require((z.holes + listOfNotNull(z.area)).all { s ->
                s.pts.all { it.x in 0..32768 && it.y in 0..32768 }
            })
            p.simplified().copy(id = UUID.randomUUID().toString())
        }
    }
}
