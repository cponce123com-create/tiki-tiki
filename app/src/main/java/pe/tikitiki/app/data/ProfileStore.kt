package pe.tikitiki.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * Guarda los perfiles en SharedPreferences como JSON.
 * Lo comparten la pantalla principal y el servicio de accesibilidad (mismo proceso).
 */
object ProfileStore {
    private const val PREFS = "tikitiki_profiles"
    private const val KEY = "profiles"

    private lateinit var prefs: SharedPreferences
    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _profiles.value = load()
    }

    fun history(): List<String> {
        val array = JSONArray(prefs.getString("sessions", "[]") ?: "[]")
        return List(array.length()) { array.getString(it) }
    }

    fun clearHistory() { prefs.edit().remove("sessions").apply() }

    fun record(s: pe.tikitiki.app.engine.ClickEngine.State) {
        val date = java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date())
        val entry = "$date · ${get(s.profileId ?: "")?.name.orEmpty()}\n${s.taps}/${s.attempts} contactos · ${s.completed} gestos · ${s.failed} fallidos · ${s.unresolved} sin confirmar"
        prefs.edit().putString("sessions", JSONArray(listOf(entry) + history().take(29)).toString()).apply()
    }

    fun get(id: String): Profile? = _profiles.value.firstOrNull { it.id == id }

    @Synchronized
    fun save(profile: Profile) {
        val list = _profiles.value.toMutableList()
        val i = list.indexOfFirst { it.id == profile.id }
        if (i >= 0) list[i] = profile else list.add(profile)
        persist(list)
    }

    @Synchronized
    fun delete(id: String) = persist(_profiles.value.filterNot { it.id == id })

    @Synchronized
    fun duplicate(id: String) {
        val src = get(id) ?: return
        save(src.copy(id = java.util.UUID.randomUUID().toString(), name = "${src.name} (copia)"))
    }

    /** Actualiza solo las posiciones de los puntos (se llama desde el panel flotante). */
    @Synchronized
    fun updatePositions(id: String, positions: List<Pair<Int, Int>>) {
        val p = get(id) ?: return
        val pts = positions.mapIndexed { i, (x, y) ->
            val old = p.points.getOrNull(i)
            TapPoint(x, y, old?.intervalMs ?: p.intervalMs)
        }
        save(p.copy(points = pts))
    }

    private fun persist(list: List<Profile>) {
        _profiles.value = list
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    private fun load(): List<Profile> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Profile.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}
