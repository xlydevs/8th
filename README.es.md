<p align="center">
  <img src="8th.jpeg" width="160" alt="Logo de 8th">
</p>

<h1 align="center">8th</h1>

<p align="center"><sub>Versión en inglés: <a href="README.md">README.md</a></sub></p>

<p align="center">
  Reproductor de música local para Android, escrito 100% en Kotlin.<br>
  Sin streaming, sin cuentas: tu música, tal cual está en tu teléfono.
</p>

<p align="center">
  <a href="https://github.com/xlydevs/8th/releases/latest/download/8th.apk">
    <img src="https://img.shields.io/badge/Descargar-APK-red?style=for-the-badge&logo=android&logoColor=white" alt="Descargar APK">
  </a>
</p>

<p align="center"><sub>Al instalar, Android pedirá permiso para "instalar apps desconocidas" (desde el navegador o el gestor de archivos). Es normal: la APK va firmada por el autor y se distribuye fuera de Google Play.</sub></p>

<p align="center">
  <a href="https://github.com/xlydevs/8th/actions/workflows/ci.yml"><img src="https://github.com/xlydevs/8th/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-API%2024%2B-green" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF" alt="Kotlin">
  <img src="https://img.shields.io/badge/License-MIT-yellow" alt="MIT">
</p>

---

## Características

**Biblioteca**
- Vista por álbumes con portadas extraídas de los metadatos, con caché en disco.
- Artistas, incluidas las colaboraciones (`feat.`, `&`, etc.).
- Rejilla adaptativa: 5 columnas en móvil y hasta 16 en tablet o en horizontal. El orden se guarda.
- Carpeta de música (SAF) o archivos sueltos, recordados entre sesiones.

**Búsqueda**
- Canciones, artistas y álbumes en una sola pantalla, insensible a mayúsculas y tildes.
- Los artistas aparecen primero, con su recuento: `X álbumes + N canciones` (N son las canciones fuera de esos álbumes).
- Búsqueda dentro de las letras ya descargadas: escribe una frase y encuentra la canción.

**Artista**
- Ficha con todos sus álbumes y una fila "Fuera de álbumes" para las canciones sueltas.
- Reproducir o reproducir en aleatorio todo lo del artista.

**Reproducción y cola**
- Reproducción en segundo plano con notificación multimedia (Media3 + `MediaSessionService`).
- Cola editable: añadir a continuación o al final, quitar, reordenar y aleatorizar sin cortar la reproducción.
- Playlists propias.

**Letras**
- Sincronizadas, con resaltado de la línea actual y desplazamiento automático.
- Ajuste fino de sincronía (±60 s), importar `.lrc` y edición manual.
- Caché local en `8th_lrc/`: una vez descargadas, funcionan sin conexión.

**Aspecto**
- Tema oscuro con color dinámico tomado de la portada de la canción en reproducción.

**Android Auto**
- Biblioteca, álbumes con carátulas, todas las canciones, cola y "aleatorio total" (`androidx.car.app`).

**Descargas de YouTube**
- Pega un enlace de YouTube o YouTube Music (canción o lista) y se guarda en MP3 en tu carpeta de música, con etiquetas y portada. Usa [yt-dlp](https://github.com/yt-dlp/yt-dlp) y ffmpeg en el propio teléfono.
- Las descargas siguen en segundo plano, con una notificación de progreso. También se pueden lanzar desde el ordenador.
- Descarga solo lo que tengas derecho a guardar.

**Mando desde el ordenador** (en desarrollo)
- El teléfono sirve un reproductor web por WiFi, con emparejamiento por PIN. Desde el ordenador puedes ver la biblioteca, las letras y controlar la reproducción.

## Instalar

1. Pulsa **Download APK** (arriba) o [baja `8th.apk`](https://github.com/xlydevs/8th/releases/latest/download/8th.apk) directamente. Sin cuenta y sin Play Store.
2. Android pide permiso para instalar apps desde el navegador o el gestor de archivos ("Instalar apps desconocidas"). Dáselo solo a esa app y abre el archivo descargado.
3. Instala y abre 8th. Elige tu carpeta de música (o archivos sueltos) y permite las notificaciones para que la reproducción siga en segundo plano.

Necesita Android 7.0 o superior y un teléfono arm64. Cuando hay una versión nueva, la app avisa al abrirse y puede descargarla e instalarla.

### O pega esto en tu agente de IA

```text
Instala 8th en mi teléfono Android, desde https://github.com/xlydevs/8th/releases/latest/download/8th.apk.
- Si el teléfono está conectado por USB y adb funciona: baja el APK y ejecuta `adb install -r 8th.apk`.
- Si no: abre ese enlace en el teléfono, permite "instalar apps desconocidas" para el navegador, instálalo y dime que lo abra.
Necesita Android 7.0 o superior en un teléfono arm64. No instales nada más ni cambies otros ajustes.
```

## Uso

- **Biblioteca**: carátulas de las etiquetas, álbumes, artistas y una cuadrícula cuyo orden puedes cambiar y se guarda.
- **Búsqueda**: canciones, artistas y álbumes a la vez, sin importar tildes; también busca dentro de las letras ya descargadas.
- **Reproductor**: fondo con notificación multimedia, cola editable, aleatorio, listas y letras sincronizadas que puedes desfasar hasta ±60 s o importar desde `.lrc`.
- **Android Auto**: biblioteca, álbumes, todas las canciones, cola y aleatorio en la pantalla del coche.
- **YouTube**: pega un enlace de canción o lista y se guarda en MP3 con etiquetas y portada, en segundo plano.
- **Mando**: el teléfono sirve un reproductor web por WiFi con PIN (en desarrollo).

## Privacidad

- Tu música no sale del dispositivo. No hay cuentas ni analítica propia.
- Para buscar letras, la app envía artista y título a [lrclib.net](https://lrclib.net), `music.163.com` y [lyrics.ovh](https://lyrics.ovh). Puedes trabajar sin ellas: las letras guardadas siguen disponibles.
- El descargador solo habla con YouTube, y solo para los enlaces que pegas.
- Al abrirse, la app pregunta a GitHub por la última versión publicada para avisarte si hay una nueva. No envía nada sobre ti ni tu biblioteca.

## Stack

`Kotlin` · `Jetpack Compose` · `Media3 (ExoPlayer + MediaSession)` · `androidx.car.app` · `Coroutines` · `OkHttp` · `yt-dlp (youtubedl-android)`

## Estructura

```
app/src/main/kotlin/com/xly/u_8th/
├── data/        # Biblioteca (MediaStore/SAF), artistas, preferencias,
│                # caché de portadas, letras (.lrc) y su búsqueda
├── domain/      # Modelos (Song, Playlist, LoopMode)
├── playback/    # Servicio Media3, cola, conexión del reproductor,
│                # estado compartido con Android Auto
├── auto/        # Android Auto: CarAppService y pantallas de plantillas
├── download/    # Cola YouTube → MP3 (yt-dlp, ffmpeg, aria2c)
├── ui/          # Compose: tema, componentes, pantallas y ViewModel
└── util/        # Normalización de búsqueda, formato, hash estable
```

## Requisitos

- Android 7.0 (API 24) o superior.
- Un móvil arm64 (la APK publicada es solo arm64; las debug también sirven para el emulador x86_64).
- JDK 17 y el Android SDK.

## Compilar

```sh
./gradlew :app:installDebug       # compilar e instalar en el dispositivo
./gradlew :app:testDebugUnitTest  # pruebas unitarias
./gradlew :app:lintDebug          # lint
```

### Probar Android Auto (Desktop Head Unit)

1. En el teléfono, activa el modo desarrollador de Android Auto (toca 10 veces "Versión").
2. En Android Auto: ⋮ › Ajustes de desarrollador › activa "Fuentes desconocidas".
3. ⋮ › "Iniciar servidor de unidad principal".
4. En el equipo:

```sh
adb forward tcp:5277 tcp:5277
"$ANDROID_HOME/extras/google/auto/desktop-head-unit"
```

## Licencia

MIT. Ver [LICENSE](LICENSE).
