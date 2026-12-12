# Local Wispr

Dictado por voz rápido, ligero y elegante para Android en cualquier aplicación (WhatsApp, Telegram, Gmail, Notas…) — **sin sustituir tu teclado**.

Inspirado en **Wispr Flow** y diseñado desde cero para ser liviano, eficiente y funcionar perfecto en español (y 7 idiomas más) tanto **100% offline** como con **Google Gemini**.

## Qué mejora respecto a soluciones previas

- **Burbuja inteligente (solo al escribir)**: Por defecto, la burbuja flotante aparece **únicamente cuando seleccionas un recuadro de texto** (y nunca sobre campos de contraseña), y desaparece suavemente al salir. También puedes desactivar este comportamiento en *Ajustes* si la prefieres fija.
- **Cambio de idioma real desde Ajustes**: Elige **Español** (por defecto), **Automático**, **Inglés**, **Catalán**, **Francés**, **Alemán**, **Italiano** o **Portugués** directamente en la app — sin gestos ocultos manteniendo pulsada la burbuja. El idioma se propaga correctamente tanto a los modelos locales multilingües (**Whisper**, **Canary**) como a **Google Gemini**.
- **Catálogo de modelos locales óptimos (2026, `sherpa-onnx v2.0.4`)**: Todos los modelos mostrados en la app coinciden exactamente con los archivos oficiales verificados de `k2-fsa/sherpa-onnx`:

| Modelo | Tamaño | Idiomas | Notas |
|---|---:|---|---|
| **Parakeet TDT 0.6B v3** | 464 MB | 25 idiomas (ES, EN, FR, DE, IT, PT…) | ⭐ Recomendado · Rápido y con puntuación automática |
| **Moonshine v2 Español** | 48 MB | Español | ⚡ Ultra ligero · Instantáneo en cualquier móvil |
| **Canary 180M Flash** | 146 MB | ES, EN, DE, FR | 🎯 Equilibrado · Selector de idioma nativo + puntuación |
| **FastConformer Español** | 102 MB | Español | 🚀 Especializado en español · Muy veloz |
| **Whisper Large v3 Turbo** | 537 MB | 99 idiomas (ES, EN, CA…) | 🌍 Máxima cobertura · Idioma configurable |
| **Whisper Base** | 197 MB | 99 idiomas (ES, EN, CA…) | 📦 Compacto · Idioma configurable |
| **Moonshine v2 English** | 106 MB | Inglés | ⚡ Ultra ligero para inglés |

- **100% Google Gemini para Cloud y Pulido IA (sin OpenAI)**:
  - Con una única API Key de [Google AI Studio](https://aistudio.google.com/apikey):
    - **Gemini Transcribe Live 1 (`gemini-transcribe-live-1`)**: Streaming en tiempo real con **Smart Transcription** (estilo Wispr: elimina muletillas, corrige puntuación y autocorrecciones mientras hablas) y diccionario personal.
    - **Gemini REST (`gemini-3.5-flash-lite`)**: Alternativa por lote rápida y económica.
    - **Pulido IA estilo Wispr**: Funciona incluso después de transcribir con un modelo local offline, con estilos *Natural*, *Mensaje casual*, *Profesional* o *Literal* y contexto de pantalla opcional.
  - **Respaldo automático offline**: Si pierdes conexión en modo nube y tienes un modelo local instalado, transcribe el audio grabado automáticamente en local sin perder lo que dictaste.

## Compilar el APK

Requiere JDK 17+ y Android SDK (API 35). El script de Gradle descarga y empaqueta automáticamente las librerías nativas de `sherpa-onnx v2.0.4` (`arm64-v8a`) sin pasos manuales.

```bash
./gradlew assembleDebug
```

El APK generado estará en:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Ejecutar pruebas unitarias:

```bash
./gradlew testDebugUnitTest
```

## Primer uso en tu móvil Android

1. Instala el APK y abre **Local Wispr**.
2. Concede el permiso de **Micrófono** y activa el servicio de **Accesibilidad** (*Local Wispr — Dictado por voz*).
3. Elige tu motor:
   - **Local (Offline)**: Ve a la pestaña **Modelos** y descarga **Parakeet TDT 0.6B v3** (o **Moonshine v2 Español** de 48 MB si quieres algo ultraligero).
   - **Google Gemini (Cloud)**: Ve a **Ajustes** y pega tu API Key de Google AI Studio.
4. Toca la caja de **Prueba rápida** (o cualquier chat de WhatsApp/Telegram) — verás aparecer la burbuja flotante, pulsa una vez para hablar y otra vez (o *Listo ✓*) para insertar el texto.
