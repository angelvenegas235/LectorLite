# Lector Lite (PDF + EPUB, Android 4.0.3+)

## Obtener el APK
**Opción A – Android Studio:** File > Open > carpeta LectorLite, esperar el sync y
Build > Build APK(s). Sale en app/build/outputs/apk/debug/ (usa app-universal-debug.apk
si no sabes la arquitectura de tu teléfono).

**Opción B – sin instalar nada (GitHub):** sube esta carpeta a un repositorio nuevo,
pestaña Actions > "Build APK" > Run workflow. Al terminar, descarga el artefacto
"LectorLite-apk".

## Si JCenter falla
AndroidPdfViewer 2.8.2 se publicó en JCenter. Si no resuelve, en settings.gradle quita
jcenter() y usa en app/build.gradle:
  implementation 'com.github.barteksc:android-pdf-viewer:3.2.0-beta.1'
(requiere AndroidX; el resto del código no cambia).

## Uso
+ agrega PDF/EPUB (se copian a almacenamiento interno) · mantener pulsado = quitar ·
tocar centro del lector = barras · bordes = pasar página · Tema = claro/cálido/oscuro.
