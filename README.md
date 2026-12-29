# Tiki-Tiki

Autoclicker para Android hecho con Kotlin y Jetpack Compose. Coloca hasta 10 puntos en la pantalla y cada uno toca solo a la velocidad que elijas.

## Tiki-Tiki 2.0

Licencia GPL-3.0-only. Consulta LICENSE. El APK de prueba se instala como pe.tikitiki.app.preview para no borrar los perfiles de 1.x. Android aísla ambas instalaciones. Desactiva el servicio anterior antes de activar el nuevo. Las versiones 1.x no exportan perfiles. Conserva la aplicación anterior mientras recreas tus perfiles en 2.0.

En Inicio puedes elegir una plantilla, editarla y guardarla. Copias exporta los perfiles en JSON sin cifrar a un destino elegido por el usuario. El historial no se exporta. Importar añade copias con nuevos identificadores tras confirmar (máximo 200 perfiles y 2 MiB). Revisa las coordenadas en cada pantalla. Recuperar devuelve la lista anterior al último cambio local y no sobrevive a la desinstalación. Actividad suma sesiones de perfiles desde 2.0 hasta borrar el historial.

## Tiki-Tiki 2.8

Los avisos de mensajes, el teclado y las burbujas ya no cierran el panel: solo una actividad a pantalla completa cuenta como salir de TikTok. Al salir se pausa y se oculta. Al volver reaparece con sus puntos y su contador, y continúa con ▶. Si Android cancela un gesto, el motor espera 700 ms y reintenta hasta cinco veces seguidas.

## Compilación y actualizaciones

Ejecuta `./gradlew test assembleDebug assembleRelease`. Las pruebas de interfaz usan Robolectric. El APK debug de Actions es temporal y puede cambiar de firma. La compilación release queda sin firmar hasta el paso protegido de firma. No publiques claves en Git ni las envíes por chat.

### Asistente de configuración

En una computadora privada con Python 3, JDK 17 y GitHub CLI autenticado como administrador del repositorio, abre la raíz de este proyecto. Para la primera publicación sin clave previa ejecuta `python3 scripts/configurar_firma.py --crear`. En Windows puedes sustituir python3 por py. El asistente crea la clave en tu carpeta personal, fuera del repositorio. Antes de confirmar, guarda una copia privada del archivo y conserva la contraseña por separado. No compartas ninguno por chat. La configuración de GitHub se realiza tras escribir CONFIGURAR. La configuración por sí sola no publica un APK.

Si ya dispones de una clave dedicada con la misma contraseña para el almacén y la clave, utiliza `python3 scripts/configurar_firma.py --archivo /ruta/firma.p12 --alias tiki` sin --crear. Para validar localmente sin enviar nada añade --local. El asistente se niega a sustituir un almacén ya configurado. No uses un almacén con claves de otras aplicaciones.

Cada PR prueba la firma dos veces con un certificado desechable y comprueba el rechazo de una huella distinta. En main se firma el mismo archivo release compilado junto con las pruebas y se publica su suma SHA-256. Conserva la misma clave y aumenta versionCode en cada actualización de Android.

### Configuración manual

Para activar la firma permanente en main, usa una clave privada de publicación propia con contraseña común de almacén y clave. Si ya publicaste una versión estable, conserva su clave. Para una primera publicación puedes crear un PKCS12 fuera del repositorio con `keytool -genkeypair -keystore tiki.p12 -storetype PKCS12 -alias tiki -keyalg RSA -keysize 3072 -validity 10000`. Guarda una copia privada de recuperación. Configura en GitHub Actions los secretos TIKI_KEYSTORE_B64 (archivo en base64), TIKI_STORE_PASSWORD y TIKI_KEY_ALIAS. Define la variable TIKI_CERT_SHA256 con la huella SHA-256 del certificado en minúsculas sin separadores. Se obtiene con `keytool -exportcert -alias tiki -keystore tiki.p12 | sha256sum`.

Tras configurar, ejecuta Compilar APK en main. Solo se publica si pasan las pruebas y el certificado coincide. Sin clave se conserva el release anterior. Actualiza desde Releases y comprueba la versión antes de instalar. Las compilaciones estables usan el identificador original y no pueden sustituir un APK 1.x con otra firma sin desinstalarlo. La versión de prueba permanece separada.

## Cómo se usa

1. Abre Tiki-Tiki y toca **Activar permiso**. Busca Tiki-Tiki en Accesibilidad y actívalo.
2. Crea un perfil: número de puntos, velocidad, duración del toque, cuándo detener y cuenta regresiva.
3. Toca **Abrir TikTok**. Se abre la aplicación estándar de TikTok.
4. En el panel de TikTok, arrastra los círculos numerados a su lugar y presiona **▶**.
5. Para detener: **■** en el panel o apaga la pantalla.

Las posiciones de los puntos se guardan solas en el perfil.

## Estructura

```
app/src/main/java/pe/tikitiki/app/
├── MainActivity.kt                         Navegación entre inicio y editor
├── accessibility/ClickAccessibilityService.kt   Toca la pantalla (dispatchGesture) y aloja el panel
├── overlay/OverlayController.kt            Panel flotante y puntos arrastrables
├── engine/ClickEngine.kt                   Bucle que decide qué puntos tocan en cada momento
├── data/Profile.kt, ProfileStore.kt        Modelo y guardado de perfiles (JSON en SharedPreferences)
└── ui/HomeScreen.kt, EditorScreen.kt, theme/   Interfaz en Compose
```

### Motor 1.1

Hay dos velocidades de ritmo fijo y los puntos siempre se alternan. **Rápida** solicita un toque cada 80 ms y los envía en grupos de hasta cinco. **Normal** solicita uno cada 150 ms y espera la confirmación de cada toque. En el emulador, Normal registra todos los clics y Rápida alrededor del 95 %, según lo rápido que responda la app de destino. Al actualizar, los perfiles con menos de 100 ms pasan a Rápida y el resto a Normal.

El límite cuenta contactos intentados para evitar reintentos indefinidos. Un rechazo, una cancelación o una respuesta ausente detienen la sesión. Apagar la pantalla impide nuevos envíos. El gesto en curso puede finalizar sin confirmación en el resumen.

En **Zona de prueba** se distinguen contactos de clics breves individuales sin arrastre. Entra en **Diagnóstico y prueba externa** para comparar manualmente con la calculadora o compartir el resumen de la última sesión en memoria. La aplicación no lee el contenido de otras ventanas. Un gesto completado no certifica la acción de otra app.

## Compilar en tu PC

Abre la carpeta en Android Studio y ejecuta, o por consola: `./gradlew assembleDebug`.

## Aviso

Muchas apps y redes sociales prohíben la interacción automatizada en sus términos de uso y pueden limitar cuentas que la usan. Úsalo bajo tu responsabilidad.

### Rotación de figuras

Inicio rápido usa diez puntos por defecto. Al iniciar desde la cuadrícula rápida se activa la siguiente figura válida. La pausa es manual desde el panel. Con tres o más puntos en una figura dentro de una zona rectangular, el panel alterna figuras cada 200 contactos confirmados por Android. Omite las que se superponen al panel o no caben. Arrastra un punto para pasar a manual y pulsa el botón M para volver a las figuras. El contador de la sesión se conserva.

### Versión de prueba 2.5.0

El panel muestra la preparación antes de enviar gestos. El diagnóstico mide la primera confirmación desde que termina la cuenta atrás y calcula los intervalos entre confirmaciones de Android. Se conservan hasta 128 muestras desde la última reanudación. La duración y el margen de seguridad pueden limitar la frecuencia efectiva. Si se retrasa la confirmación, el motor añade hasta 100 ms de margen al siguiente envío secuencial.

La cuadrícula evalúa diferentes cantidades de filas. El motor comprueba el espacio del marcador y las exclusiones antes de iniciar. Las rotaciones automáticas no reescriben el perfil. Los puntos arrastrados conservan el modo manual. Los perfiles con dimensiones de referencia adaptan puntos y zonas a la pantalla. Revisa los perfiles antiguos sin dimensiones antes de usarlos en otra pantalla.

### Versión de prueba 2.6.0

Inicio muestra una vista previa de los puntos antes de abrir el panel. Perfiles reúne las configuraciones guardadas y el editor. Herramientas incluye las pruebas, las copias y el historial. En el panel compacto puedes pulsar el contador para pausar, el símbolo de la figura para cambiarla y el cuadrado para detener la sesión. La barra indica el avance del ciclo de 200 contactos cuando hay una figura activa.

Las métricas usan una ventana de hasta 128 intervalos. Durante la ejecución el resumen se actualiza como máximo una vez cada dos segundos y se recalcula al pausar o finalizar. El contador sigue contando cada contacto confirmado por Android.

### 2.7.0 · Sesiones por aplicación

Activa el servicio tras leer el aviso, selecciona un perfil y confirma una app para esa sesión. Pulsa ▶ en el destino. El panel se cierra al detectar otra app, apagar la pantalla o pulsar ✕. Herramientas permite mantener el servicio conectado tras cerrar el panel. Desde 2.7.3 se conserva el permiso de forma predeterminada. La pausa conserva la sesión. Al llegar al límite programado, usa ✕ para cerrar el panel.

No uses Tiki-Tiki en apps financieras. Los eventos de ventana pueden retrasarse o faltar y los gestos ya enviados pueden terminar. La desconexión no garantiza que otra app admita tener instalado un automatizador. No se filtran teclas físicas. La lista de actividades de inicio se consulta localmente para elegir destino y no se guarda. Se desactiva la copia automática de Android. Usa Copias para exportar tus perfiles.

Antes de publicar en Play, validar en Android 16 y en un dispositivo físico, revisar las políticas vigentes, completar la declaración de Accesibilidad con vídeo del consentimiento, política de privacidad y ficha de seguridad de datos. No declarar la app como herramienta de discapacidad. El APK de prueba no es una versión firmada para producción.

### 2.7.1 · Acceso directo a TikTok

Solo se consulta com.zhiliaoapp.musically. No se genera una lista de aplicaciones. Los eventos de cambio de ventana permiten detectar la salida de TikTok sin leer el contenido de las ventanas. La zona de prueba propia sigue disponible. Se espera una ventana de TikTok estable antes de añadir el panel. Si Android bloquea la apertura, abre TikTok manualmente en 30 segundos. Si la espera vence, vuelve a intentarlo. Los gestos solo empiezan al pulsar ▶. Al salir de TikTok se cierra la sesión. La desconexión automática de Accesibilidad sigue activada por defecto en Herramientas.

### 2.7.2 · LIVE izquierda

La zona rápida va del 2 al 67 % del ancho y del 33 al 67 % del alto. El tercio derecho queda libre de puntos automáticos. Se reubica la cuadrícula rápida centrada original y se respetan los perfiles manuales y personalizados. Las plantillas y las copias importadas pueden conservar posiciones anteriores. Revisa la zona antes de iniciar si cambia la disposición del LIVE.

En Inicio se puede abrir la ficha del sistema para revisar las restricciones. Android controla la instalación y el acceso a Accesibilidad. El acceso directo no concede permisos ni modifica los ajustes.

### 2.7.3 · Detener y volver a empezar en TikTok

■ detiene la ronda y deja disponibles los puntos y el botón ▶ sin desconectar Accesibilidad. ▶ empieza una ronda nueva desde cero. La pausa conserva el contador y el progreso. ✕ cierra el panel. Herramientas → Mantener Accesibilidad activa controla si se conserva el servicio al cerrar, salir de TikTok o apagar la pantalla. El botón Desconectar de Inicio apaga el servicio de forma explícita.
