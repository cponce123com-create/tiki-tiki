# Tiki-Tiki

Autoclicker para Android hecho con Kotlin y Jetpack Compose. Coloca hasta 10 puntos en la pantalla y cada uno toca solo a la velocidad que elijas.

## Tiki-Tiki 2.0

Licencia GPL-3.0-only. Consulta LICENSE. El APK de prueba se instala como pe.tikitiki.app.preview para no borrar los perfiles de 1.x. Android aísla ambas instalaciones. Desactiva el servicio anterior antes de activar el nuevo. Las versiones 1.x no exportan perfiles. Conserva la aplicación anterior mientras recreas tus perfiles en 2.0.

En Inicio puedes elegir una plantilla, editarla y guardarla. Copias exporta los perfiles en JSON sin cifrar a un destino elegido por el usuario. El historial no se exporta. Importar añade copias con nuevos identificadores tras confirmar (máximo 200 perfiles y 2 MiB). Revisa las coordenadas en cada pantalla. Recuperar devuelve la lista anterior al último cambio local y no sobrevive a la desinstalación. Actividad suma sesiones de perfiles desde 2.0 hasta borrar el historial.

## Compilación y actualizaciones

Ejecuta `./gradlew test assembleDebug assembleRelease`. Las pruebas de interfaz usan Robolectric. El APK debug de Actions es temporal y puede cambiar de firma. La compilación release queda sin firmar hasta el paso protegido de firma. No publiques claves en Git ni las envíes por chat.

Para activar la firma permanente en main, usa una clave privada de publicación propia con contraseña común de almacén y clave. Si ya publicaste una versión estable, conserva su clave. Para una primera publicación puedes crear un PKCS12 fuera del repositorio con `keytool -genkeypair -keystore tiki.p12 -storetype PKCS12 -alias tiki -keyalg RSA -keysize 3072 -validity 10000`. Guarda una copia privada de recuperación. Configura en GitHub Actions los secretos TIKI_KEYSTORE_B64 (archivo en base64), TIKI_STORE_PASSWORD y TIKI_KEY_ALIAS. Define la variable TIKI_CERT_SHA256 con la huella SHA-256 del certificado en minúsculas sin separadores. Se obtiene con `keytool -exportcert -alias tiki -keystore tiki.p12 | sha256sum`.

Tras configurar, ejecuta Compilar APK en main. Solo se publica si pasan las pruebas y el certificado coincide. Sin clave se conserva el release anterior. Actualiza desde Releases y comprueba la versión antes de instalar. Las compilaciones estables usan el identificador original y no pueden sustituir un APK 1.x con otra firma sin desinstalarlo. La versión de prueba permanece separada.

## Cómo se usa

1. Abre Tiki-Tiki y toca **Activar permiso**. Busca Tiki-Tiki en Accesibilidad y actívalo.
2. Crea un perfil: número de puntos, velocidad, duración del toque, cuándo detener y cuenta regresiva.
3. Toca **Iniciar**. Aparece el panel flotante y la app se va al fondo.
4. Abre la app donde quieres tocar, arrastra los círculos numerados a su lugar y presiona **▶**.
5. Para detener: **■** en el panel o **Bajar volumen**.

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

Los perfiles nuevos alternan los puntos por defecto. Para actualizar un perfil existente activa **Secuencial** en su editor. Con intervalo común, la velocidad se reparte entre los puntos. En simultáneo un solo gesto puede contener varios contactos.

El límite cuenta contactos intentados para evitar reintentos indefinidos. Un rechazo, una cancelación o una respuesta ausente detienen la sesión. Bajar volumen impide nuevos envíos. El gesto en curso puede finalizar sin confirmación en el resumen.

En **Zona de prueba** se distinguen contactos de clics breves individuales sin arrastre. Entra en **Diagnóstico y prueba externa** para comparar manualmente con la calculadora o compartir el resumen de la última sesión en memoria. La aplicación no lee el contenido de otras ventanas. Un gesto completado no certifica la acción de otra app.

## Compilar en tu PC

Abre la carpeta en Android Studio y ejecuta, o por consola: `./gradlew assembleDebug`.

## Aviso

Muchas apps y redes sociales prohíben la interacción automatizada en sus términos de uso y pueden limitar cuentas que la usan. Úsalo bajo tu responsabilidad.
