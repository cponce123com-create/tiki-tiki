package pe.tikitiki.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.tikitiki.app.accessibility.ClickAccessibilityService
import pe.tikitiki.app.data.ProfileStore
import pe.tikitiki.app.ui.EditorScreen
import pe.tikitiki.app.ui.HomeScreen
import pe.tikitiki.app.ui.TestScreen
import pe.tikitiki.app.ui.theme.TikiTikiTheme

class MainActivity : ComponentActivity() {

    private var requested by mutableStateOf<String?>(null)

    private fun receiveEditor(source: android.content.Intent?) {
        val id = source?.getStringExtra("editProfile") ?: return
        source.removeExtra("editProfile")
        if (ProfileStore.get(id) != null) requested = id
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        receiveEditor(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileStore.init(this)
        receiveEditor(intent)
        enableEdgeToEdge()

        setContent {
            TikiTikiTheme {
                val profiles by ProfileStore.profiles.collectAsStateWithLifecycle()
                val connected by ClickAccessibilityService.connected.collectAsStateWithLifecycle()
                var enabledInSettings by rememberSaveable {
                    mutableStateOf(ClickAccessibilityService.isEnabledInSettings(this))
                }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    enabledInSettings = ClickAccessibilityService.isEnabledInSettings(this@MainActivity)
                }
                val permissionOk = connected

                // null = pantalla principal; "" = perfil nuevo; id = editar perfil existente.
                var editing by rememberSaveable { mutableStateOf<String?>(null) }
                var testing by rememberSaveable { mutableStateOf(false) }

                androidx.compose.runtime.LaunchedEffect(requested) {
                    requested?.let {
                        testing = false
                        editing = it
                        requested = null
                    }
                }
                if (testing) {
                    BackHandler { testing = false }
                    TestScreen(onBack = { testing = false })
                } else if (editing != null) {
                    BackHandler { editing = null }
                    EditorScreen(
                        initial = editing?.takeIf { it.isNotEmpty() }?.let {
                            if (it.startsWith("{")) pe.tikitiki.app.data.Profile.fromJson(org.json.JSONObject(it))
                            else ProfileStore.get(it)
                        },
                        onSave = { profile ->
                            ProfileStore.save(profile)
                            editing = null
                        },
                        onBack = { editing = null },
                    )
                } else {
                    HomeScreen(
                        profiles = profiles,
                        permissionOk = permissionOk,
                        enabledInSettings = enabledInSettings,
                        onOpenPermission = { ClickAccessibilityService.openAccessibilitySettings(this) },
                        onTemplate = { editing = it.toJson().toString() },
                        onNew = { editing = "" },
                        onEdit = { editing = it.id },
                        onDuplicate = { ProfileStore.duplicate(it.id) },
                        onDelete = { ProfileStore.delete(it.id) },
                        onStart = { profile -> startProfile(profile.id) },
                        onTest = { testing = true },
                    )
                }
            }
        }
    }

    private fun startProfile(id: String) {
        val service = ClickAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, "Primero activa el permiso de accesibilidad", Toast.LENGTH_LONG).show()
            ClickAccessibilityService.openAccessibilitySettings(this)
            return
        }
        if (service.openPanel(id)) {
            Toast.makeText(
                this,
                "Panel listo. Abre la app donde quieres tocar y presiona ▶",
                Toast.LENGTH_LONG
            ).show()
            moveTaskToBack(true)
        }
    }
}
