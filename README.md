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

### Motor 1.1

Los perfiles nuevos alternan los puntos por defecto. Para actualizar un perfil existente activa **Secuencial** en su editor. Con intervalo común, la velocidad se reparte entre los puntos. En simultáneo un solo gesto puede contener varios contactos.

El límite cuenta contactos intentados para evitar reintentos indefinidos. Un rechazo, una cancelación o una respuesta ausente detienen la sesión. Bajar volumen impide nuevos envíos. El gesto en curso puede finalizar sin confirmación en el resumen.

En **Zona de prueba** se distinguen contactos de clics breves individuales sin arrastre. Entra en **Diagnóstico y prueba externa** para comparar manualmente con la calculadora o compartir el resumen de la última sesión en memoria. La aplicación no lee el contenido de otras ventanas. Un gesto completado no certifica la acción de otra app.

## Compilar en tu PC

Abre la carpeta en Android Studio y ejecuta, o por consola: `./gradlew assembleDebug`.

## Aviso

Muchas apps y redes sociales prohíben la interacción automatizada en sus términos de uso y pueden limitar cuentas que la usan. Úsalo bajo tu responsabilidad.
