package pe.tikitiki.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Cuándo se detiene la secuencia de toques automáticamente. */
enum class StopMode { NEVER, AFTER_TAPS, AFTER_MINUTES }

/** Un punto en la pantalla. x/y son coordenadas absolutas (px) del centro del punto. */
data class TapPoint(
    val x: Int,
    val y: Int,
    val intervalMs: Long = Profile.DEFAULT_INTERVAL_MS,
)

data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Mi perfil",
    val points: List<TapPoint> = emptyList(),
    val markerSize: Int = 36,
    val opacity: Int = 65,
    val numbered: Boolean = true,
    val ring: Boolean = true,
    val compact: Boolean = true,
    val zone: String = "",
    val sequential: Boolean = true,
    val sameInterval: Boolean = true,
    val intervalMs: Long = DEFAULT_INTERVAL_MS,
    val tapDurationMs: Long = 50,
    val stopMode: StopMode = StopMode.NEVER,
    /** Número de toques o de minutos, según [stopMode]. */
    val stopValue: Int = 100,
    val startDelaySec: Int = 3,
    val manual: Boolean = false,
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
) {
    // Conservar la referencia original hasta que se confirme una edición.
    fun onScreen(w: Int, h: Int): Profile {
        if (w < 2 || h < 2 || (screenWidth == w && screenHeight == h)) return this
        if (screenWidth < 2 || screenHeight < 2) return copy(screenWidth=w,screenHeight=h)
        fun x(v: Int) = kotlin.math.round(v.toDouble()*(w-1)/(screenWidth-1)).toInt()
        fun y(v: Int) = kotlin.math.round(v.toDouble()*(h-1)/(screenHeight-1)).toInt()
        fun scale(s: pe.tikitiki.app.overlay.Shape) = s.copy(pts=s.pts.map {
            pe.tikitiki.app.overlay.XY(x(it.x),y(it.y))
        })
        val z = pe.tikitiki.app.overlay.Zone.decode(zone)
        return copy(screenWidth=w,screenHeight=h,points=points.map { it.copy(x=x(it.x),y=y(it.y)) },
            zone=z.copy(area=z.area?.let(::scale),holes=z.holes.map(::scale)).encode())
    }

    fun stopLabel() = when (stopMode) {
        StopMode.AFTER_TAPS -> "Fin: $stopValue intentos"
        StopMode.AFTER_MINUTES -> "Fin: $stopValue min"
        StopMode.NEVER -> "Parada manual"
    }

    fun intervalFor(index: Int): Long =
        (if (sameInterval) intervalMs else points.getOrNull(index)?.intervalMs ?: intervalMs)
            .coerceAtLeast(MIN_INTERVAL_MS)

    fun effectiveDuration(shortestMs: Long = points.indices.minOfOrNull { intervalFor(it) } ?: intervalMs): Long {
        val half = shortestMs.coerceAtLeast(MIN_INTERVAL_MS)/2
        // En serie el contacto debe terminar antes del siguiente. Uno a uno se espera la confirmación.
        val series = sequential && sameInterval && inSeries(shortestMs)
        if (series) return tapDurationMs.coerceIn(1,minOf(SERIES_CONTACT_MS,half))
        return tapDurationMs.coerceIn(1,if (sequential) maxOf(50L,half) else half)
    }

    fun timingSummary(): String {
        val duration = effectiveDuration()
        val contact = "Contacto de $duration ms"
        if (!sequential || !sameInterval) return contact
        if (inSeries(intervalMs)) return "$contact · un toque cada $intervalMs ms"
        val minimum = maxOf(intervalFor(0),duration+REST_MS)
        return "$contact · al menos $minimum ms entre gestos"
    }

    fun speedSummary(): String = "${speedName(intervalMs)} · ${formatMs(intervalMs)}"

    /** Una sola velocidad para todos los puntos, siempre alternados. */
    fun withSpeed(ms: Long) = copy(sequential=true,sameInterval=true,intervalMs=ms,
        points=points.map { it.copy(intervalMs=ms) })

    /** Lleva los perfiles antiguos a la más parecida de las dos velocidades. */
    fun simplified(): Profile {
        val shortest = if (sameInterval) intervalMs else points.minOfOrNull { it.intervalMs } ?: intervalMs
        return withSpeed(if (inSeries(shortest)) FAST_MS else NORMAL_MS)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("quickDefaults", 2)
        put("manual",manual)
        put("screenWidth",screenWidth)
        put("screenHeight",screenHeight)
        put("markerSize", markerSize)
        put("opacity", opacity)
        put("numbered", numbered)
        put("ring", ring)
        put("compact", compact)
        put("zone", zone)
        put("sequential", sequential)
        put("sameInterval", sameInterval)
        put("intervalMs", intervalMs)
        put("tapDurationMs", tapDurationMs)
        put("stopMode", stopMode.name)
        put("stopValue", stopValue)
        put("startDelaySec", startDelaySec)
        put("points", JSONArray().apply {
            points.forEach { p ->
                put(JSONObject().apply {
                    put("x", p.x)
                    put("y", p.y)
                    put("intervalMs", p.intervalMs)
                })
            }
        })
    }

    companion object {
        fun templateStop(isTest: Boolean) = if (isTest) StopMode.AFTER_TAPS else StopMode.NEVER

        const val FAST_MS = 80L
        // El receptor necesita más de 64 ms libres entre contactos para no perder clics.
        const val SERIES_CONTACT_MS = 10L
        const val NORMAL_MS = 150L
        val SPEEDS = listOf(FAST_MS,NORMAL_MS)
        fun speedName(ms: Long) = if (inSeries(ms)) "Rápida" else "Normal"
        /** Por debajo de 100 ms no da tiempo a confirmar cada toque: se envían en grupos. */
        fun inSeries(ms: Long) = ms < 100L

        const val REST_MS = 96L
        const val MIN_INTERVAL_MS = 40L
        const val MAX_INTERVAL_MS = 60_000L
        const val DEFAULT_INTERVAL_MS = NORMAL_MS
        const val MAX_POINTS = 10

        fun fromJson(o: JSONObject): Profile {
            val arr = o.optJSONArray("points") ?: JSONArray()
            val pts = (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                TapPoint(p.getInt("x"), p.getInt("y"), p.optLong("intervalMs", DEFAULT_INTERVAL_MS))
            }
            val profile = Profile(
                id = o.getString("id"),
                manual = o.optBoolean("manual",false),
                screenWidth = o.optInt("screenWidth",0),
                screenHeight = o.optInt("screenHeight",0),
                name = o.optString("name", "Mi perfil"),
                points = pts,
                markerSize = o.optInt("markerSize", 36).coerceIn(28, 52),
                opacity = o.optInt("opacity", 65).coerceIn(10, 100),
                numbered = o.optBoolean("numbered", true),
                ring = o.optBoolean("ring", true),
                compact = o.optBoolean("compact", true),
                zone = o.optString("zone", ""),
                sequential = o.optBoolean("sequential", false),
                sameInterval = o.optBoolean("sameInterval", true),
                intervalMs = o.optLong("intervalMs", DEFAULT_INTERVAL_MS),
                tapDurationMs = o.optLong("tapDurationMs", 50),
                stopMode = runCatching { StopMode.valueOf(o.optString("stopMode")) }
                    .getOrDefault(StopMode.NEVER),
                stopValue = o.optInt("stopValue", 100),
                startDelaySec = o.optInt("startDelaySec", 3),
            )
            return QuickLayout.migrate(profile, o.optInt("pauseEvery", 0), o.optInt("quickDefaults", 0))
        }

        /** Posición inicial del punto número [index], repartidos en el centro de la pantalla. */
        fun defaultPoint(index: Int, screenW: Int, screenH: Int, intervalMs: Long): TapPoint {
            val cols = 3
            val col = index % cols
            val row = index / cols
            val stepX = screenW / 5
            val stepY = screenH / 9
            val x = screenW / 2 + (col - 1) * stepX
            val y = screenH / 3 + row * stepY
            return TapPoint(x, y, intervalMs)
        }

        fun formatMs(ms: Long): String = when {
            ms >= 60_000 && ms % 60_000 == 0L -> "${ms / 60_000} min"
            ms >= 1000 && ms % 1000 == 0L -> "${ms / 1000} s"
            ms >= 1000 -> String.format(java.util.Locale.US, "%.1f s", ms / 1000.0)
            else -> "$ms ms"
        }
    }
}
