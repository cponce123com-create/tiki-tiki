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
                androidx.compose.runtime.LaunchedEffect(connected) {
                    if (!connected) {
                        kotlinx.coroutines.delay(500)
                        enabledInSettings = ClickAccessibilityService.isEnabledInSettings(this@MainActivity)
                    }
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
                        onOpenPermission = { explainAccess() },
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

    private fun explainAccess() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Accesibilidad para Tiki-Tiki")
            .setMessage("Tiki-Tiki identifica la app activa mediante eventos de ventana y muestra un panel para ejecutar los toques y gestos que configures. También permite probar toques dentro de Tiki-Tiki. No lee el contenido de la pantalla ni envía estos datos a terceros. El único destino externo es TikTok. Al salir, los toques se detienen. El servicio queda activo por defecto hasta que pulses Desconectar. Puedes cancelar o desactivar el servicio en Ajustes.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Acepto, abrir Ajustes") { _,_ ->
                ClickAccessibilityService.openAccessibilitySettings(this)
            }.show()
    }

    private fun startProfile(id: String) {
        val service = ClickAccessibilityService.instance ?: return explainAccess()
        val launch = packageManager.getLaunchIntentForPackage(ClickAccessibilityService.TIKTOK)
        if (launch?.component?.packageName != ClickAccessibilityService.TIKTOK) {
            Toast.makeText(this,"No se encontró TikTok. Verifica que esté instalado y habilitado.",Toast.LENGTH_LONG).show()
            return
        }
        if (!service.openPanel(id)) {
            Toast.makeText(this,"Revisa el perfil y Accesibilidad",Toast.LENGTH_LONG).show()
            return
        }
        // Si el sistema bloquea el lanzamiento, permitir que el usuario abra TikTok manualmente.
        fun fallback() {
            if (!service.awaitingTikTok || isFinishing || isDestroyed || !hasWindowFocus()) return
            Toast.makeText(this,"Abre TikTok en los próximos 30 segundos para mostrar el panel.",Toast.LENGTH_LONG).show()
            moveTaskToBack(true)
        }
        try {
            startActivity(launch)
            window.decorView.postDelayed({ fallback() },1500)
        } catch (_: android.content.ActivityNotFoundException) {
            fallback()
        } catch (_: SecurityException) {
            fallback()
        }
    }
}
