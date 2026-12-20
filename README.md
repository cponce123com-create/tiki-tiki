# Tiki-Tiki

Autoclicker para Android hecho con Kotlin y Jetpack Compose. Coloca hasta 10 puntos en la pantalla y cada uno toca solo a la velocidad que elijas.

## Descargar el APK

Cada cambio en `main` se compila solo con GitHub Actions. El APK queda en
**Releases → "Tiki-Tiki · última versión"** → `tiki-tiki.apk`.
Ábrelo desde el celular e instálalo (Android te pedirá permitir "instalar apps desconocidas").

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

### Decisiones técnicas

- **Un solo bucle para todos los puntos.** Android cancela un gesto en curso si llega otro, así que los puntos que coinciden se envían juntos en un mismo gesto (un trazo por punto).
- **El panel usa `TYPE_ACCESSIBILITY_OVERLAY`**, así no hace falta el permiso extra de "mostrar sobre otras apps".
- **Intervalo mínimo de 40 ms.** Por debajo de eso los gestos se encolan y el sistema pierde precisión.
- **Mientras corre, los puntos se vuelven "atravesables"** (`FLAG_NOT_TOUCHABLE`) para que el toque llegue a la app de abajo.

## Compilar en tu PC

Abre la carpeta en Android Studio y ejecuta, o por consola: `./gradlew assembleDebug`.

## Aviso

Muchas apps y redes sociales prohíben la interacción automatizada en sus términos de uso y pueden limitar cuentas que la usan. Úsalo bajo tu responsabilidad.
