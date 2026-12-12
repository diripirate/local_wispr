# Local Wispr

Dictado por voz rápido, ligero y elegante para Android en cualquier aplicación (WhatsApp, Telegram, Gmail, Outlook, Notas…) — **sin sustituir tu teclado**.

Inspirado en **Wispr Flow**, diseñado desde cero para ser liviano, eficiente y funcionar perfecto en español (y 7 idiomas más) tanto **100% offline** como con **Google Gemini**.

## Características principales

- **Burbuja inteligente y personalizable**:
  - Aparece **únicamente cuando seleccionas un recuadro de texto** (y nunca sobre contraseñas), ocultándose automáticamente al salir.
  - Personalizable en vivo desde *Ajustes*: **forma** (redonda o cuadrada con esquinas redondeadas), **icono** (micrófono o logo de la app), **tamaño** (`36–72 dp`) y **transparencia / opacidad** (`25–100%`).
- **Dos modos de escritura (Al detener / Al hacer pausas)**:
  - **Al detener el dictado**: graba y escribe todo junto al volver a tocar el botón o *Listo ✓*.
  - **Al hacer pausas**: va transcribiendo e insertando cada frase automáticamente al detectar una pausa (configurable: `0,8 s`, `1,2 s` o `1,8 s`) mientras sigues hablando.
- **Estilo de escritura Normal o Informal (por aplicación)**:
  - **Normal**: puntuación estándar con signos de apertura (`¡`, `¿`) y punto final.
  - **Informal**: elimina `¡` y `¿` (conservando `!` y `?` de cierre) y quita **solo el último punto final** del mensaje (manteniendo los puntos entre frases).
  - Reglas independientes por app para **mensajería y correo** (WhatsApp, Telegram, Signal, Threema, Instagram, Messenger, Discord, Slack, Teams, SMS, Gmail, Outlook, Proton Mail, Samsung Email, Thunderbird, Spark) más un estilo **por defecto** para el resto.
- **Portapapeles opcional**: activa *"Copiar todo al portapapeles"* si quieres que cada transcripción también se copie automáticamente.
- **Cambio de idioma real desde la app**: Español (por defecto), Automático, Inglés, Catalán, Francés, Alemán, Italiano y Portugués — aplicado tanto a modelos locales (**Whisper**, **Canary**) como a **Google Gemini**.
- **Catálogo verificado de modelos locales óptimos (2026, `sherpa-onnx v2.0.4`)**:

| Modelo | Tamaño | Idiomas | Notas |
|---|---:|---|---|
| **Parakeet TDT 0.6B v3** | 464 MB | 25 idiomas (ES, EN, FR, DE, IT, PT…) | ⭐ Recomendado · Rápido y con puntuación automática |
| **Moonshine v2 Español** | 48 MB | Español | ⚡ Ultra ligero · Instantáneo en cualquier móvil |
| **Canary 180M Flash** | 146 MB | ES, EN, DE, FR | 🎯 Equilibrado · Selector de idioma nativo + puntuación |
| **FastConformer Español** | 102 MB | Español | 🚀 Especializado en español · Muy veloz |
| **Whisper Large v3 Turbo** | 537 MB | 99 idiomas (ES, EN, CA…) | 🌍 Máxima cobertura · Idioma configurable |
| **Whisper Base** | 197 MB | 99 idiomas (ES, EN, CA…) | 📦 Compacto · Idioma configurable |
| **Moonshine v2 English** | 106 MB | Inglés | ⚡ Ultra ligero para inglés |

- **Cloud y Pulido IA 100% con Google Gemini (cero OpenAI)**:
  - Con una única API Key de [Google AI Studio](https://aistudio.google.com/apikey): **Gemini Transcribe Live 1** (`gemini-transcribe-live-1`) en tiempo real con *Smart Transcription*, modo REST con **Gemini 3.5 Flash-Lite** (`gemini-3.5-flash-lite`), pulido estilo Wispr (incluso sobre transcripción local), diccionario personal y respaldo automático offline.

---

## Instalación en Android

Descarga la última versión de **`local-wispr.apk`** desde la sección de [Releases](https://github.com/diripirate/local_wispr/releases).

> **Nota sobre Google Play Protect y Android 13+**: Como esta es una aplicación open-source instalada fuera de Google Play que utiliza el permiso de **Micrófono** y el **Servicio de Accesibilidad** (para detectar campos de texto e insertar lo que dictas), la *Protección antifraude mejorada* de Google Play Protect suele mostrar el aviso **«Aplicación peligrosa bloqueada»** sin botón para continuar al instalarla desde el navegador o *Mis Archivos*. El código es 100% abierto y auditable en este repositorio.

### Opción A — Instalar directamente desde el móvil (sin ordenador)

1. **Desactiva Play Protect solo durante la instalación**:
   - Abre **Google Play Store** → toca tu **foto de perfil** (arriba a la derecha) → **Play Protect**.
   - Toca el icono de **Ajustes (⚙)** arriba a la derecha y desactiva temporalmente **«Analizar las apps con Play Protect»**.
   - *(En móviles Samsung, si tienes activo «Bloqueador automático» en Ajustes → Seguridad y privacidad, desactívalo también un momento).*
2. **Instala `local-wispr.apk`** abriéndolo desde *Descargas / Mis Archivos* (concede *"Instalar apps desconocidas"* si Android lo pide).
3. **Vuelve a activar Google Play Protect** inmediatamente después de instalar.
4. **Habilita el Servicio de Accesibilidad (Android 13+)**:
   - Si al intentar activar Accesibilidad Android muestra **«Ajuste restringido»**:
     1. Ve a **Ajustes del teléfono → Aplicaciones → Local Wispr**.
     2. Toca el menú de los **tres puntos (`⋮`)** arriba a la derecha → **«Permitir ajustes restringidos»** y confirma con tu huella/PIN.
     3. Vuelve a **Ajustes → Accesibilidad → Aplicaciones instaladas → Local Wispr** y actívalo.

### Opción B — Instalar desde un ordenador por cable USB (ADB)

Si tienes `adb` en tu PC, esta opción evita tanto el bloqueo de Play Protect como el paso de *"Ajustes restringidos"*:

```bash
adb install -r local-wispr.apk
```

### Actualizaciones futuras

A partir de las compilaciones firmadas con el keystore persistente del repositorio, podrás instalar las nuevas versiones de `local-wispr.apk` **encima de la anterior sin desinstalar** (conservando tus modelos descargados, ajustes y reglas por app). *(Si tenías instalada una compilación inicial anterior firmada con clave temporal, desinstálala una única vez antes de instalar esta).*

---

## Primer uso

1. Abre **Local Wispr**, concede el permiso de **Micrófono** y activa el servicio de **Accesibilidad**.
2. Elige tu motor:
   - **Local (Offline)**: en la pestaña **Modelos**, descarga **Parakeet TDT 0.6B v3** (o **Moonshine v2 Español** de 48 MB).
   - **Google Gemini (Cloud)**: en **Ajustes**, pega tu API Key de Google AI Studio.
3. Toca cualquier campo de texto (WhatsApp, Gmail, o la caja de *Prueba rápida*): aparecerá la burbuja flotante. Pulsa para dictar y vuelve a pulsar (o *Listo ✓*) para terminar.

## Compilar desde el código fuente

Requiere JDK 17+ y Android SDK (API 35). Gradle descarga automáticamente las librerías nativas `arm64-v8a` de `sherpa-onnx v2.0.4`.

```bash
./gradlew testDebugUnitTest   # ejecutar pruebas unitarias
./gradlew assembleRelease     # generar APK optimizado (~31 MB)
```
