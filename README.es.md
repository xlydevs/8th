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

**Inicio**
- Sigue donde lo dejaste: los últimos álbumes que has escuchado, lo que más pones, lo que acabas de añadir y los álbumes que ponías mucho y llevan tiempo parados.
- Se va llenando según escuchas; las secciones vacías no salen.

**Estadísticas**
- Minutos, canciones, artistas y álbumes de cualquier semana, mes o año, o de siempre. Puedes verlas cuando quieras y volver a periodos anteriores.
- Gráfico de barras que se puede tocar, tu top 50 con los puestos que sube o baja cada uno, tu día con más música y tu racha más larga.
- Mapa de la semana por horas, media diaria, sesión más larga, canciones en bucle, lo que sonó por primera vez, décadas y cuánto de tu biblioteca has escuchado.

**Biblioteca**
- Vista por álbumes con portadas extraídas de los metadatos, con caché en disco.
- Artistas, incluidas las colaboraciones (`feat.`, `&`, etc.), desde la búsqueda o una canción.
- Pestaña Canciones con los singles y las canciones sin etiquetar, una carátula por canción como los álbumes. No salen como álbumes, y las de tus álbumes no se repiten ahí.
- Rejilla adaptativa: 5 columnas en móvil y hasta 16 en horizontal. Se ordena por nombre, artista, año o fecha en que se añadió, o colocando las portadas a mano; el orden se guarda.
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
- Cola editable: añadir a continuación o al final, quitar, reordenar y aleatorizar sin cortar la reproducción. Se abre con el botón del mini reproductor.
- Playlists propias, además de Favoritos (el corazón del reproductor o del menú de una canción) y tres automáticas: más escuchadas, escuchadas hace poco y añadidas hace poco.
- Temporizador de apagado: de 15 a 90 minutos, o al acabar la canción.
- Importar y exportar (menú ⋯): un solo `.zip` con estadísticas, listas, favoritos, letras y ajustes y, si quieres, toda tu música, para cambiar de teléfono o reinstalar.

**Letras**
- Sincronizadas, con resaltado de la línea actual y desplazamiento automático.
- Ajuste fino de sincronía (±60 s), importar `.lrc` y edición manual.
- Caché local en `8th_lrc/`: una vez descargadas, funcionan sin conexión.

**Aspecto**
- Tema oscuro con color dinámico tomado de la portada de la canción en reproducción.
- En tablet, la misma disposición que el reproductor web del ordenador: barra lateral con búsqueda y playlists, páginas de álbum, artista y playlist, la letra junto a la portada, la cola en un panel lateral y la barra de reproducción abajo.

**Android Auto**
- Pestañas de álbumes y canciones (con carátulas), playlists y artistas, más búsqueda, cola, aleatorio y repetir, con la interfaz multimedia del propio coche (`MediaLibraryService` de Media3).
- Voz: "pon <canción> en 8th" la reproduce con su álbum.
- Instalada fuera de Play Store solo aparece tras activar "Fuentes desconocidas" en los ajustes de desarrollador de Android Auto (se desbloquean tocando 10 veces la versión).

**Mando desde el ordenador** (en desarrollo)
- El teléfono sirve un reproductor web por WiFi, con emparejamiento por PIN. Desde el ordenador puedes ver la biblioteca, las letras y controlar la reproducción.

## Instalar

1. Pulsa **Download APK** (arriba) o [baja `8th.apk`](https://github.com/xlydevs/8th/releases/latest/download/8th.apk) directamente. Sin cuenta y sin Play Store.
2. Android pide permiso para instalar apps desde el navegador o el gestor de archivos ("Instalar apps desconocidas"). Dáselo solo a esa app y abre el archivo descargado.
3. Instala y abre 8th. Elige tu carpeta de música (o archivos sueltos) y permite las notificaciones para que la reproducción siga en segundo plano.

Necesita Android 7.0 o superior. Cuando hay una versión nueva, la app avisa al abrirse y puede descargarla e instalarla.

### O pega esto en tu agente de IA

```text
Instala 8th en mi teléfono Android, desde https://github.com/xlydevs/8th/releases/latest/download/8th.apk.
- Si el teléfono está conectado por USB y adb funciona: baja el APK y ejecuta `adb install -r 8th.apk`.
- Si no: abre ese enlace en el teléfono, permite "instalar apps desconocidas" para el navegador, instálalo y dime que lo abra.
Necesita Android 7.0 o superior. No instales nada más ni cambies otros ajustes.
```

## Uso

- **Inicio**: música reciente, la más escuchada y la olvidada. En el menú ⋯ eliges qué pestaña se abre al entrar y están las estadísticas.
- **Biblioteca**: carátulas de las etiquetas, álbumes, artistas y una cuadrícula que se ordena desde el menú ⋯.
- **Búsqueda**: canciones, artistas y álbumes a la vez, sin importar tildes; también busca dentro de las letras ya descargadas.
- **Reproductor**: fondo con notificación multimedia, cola editable, aleatorio, favoritos, listas, temporizador (en el menú ⋯) y letras sincronizadas que puedes desfasar hasta ±60 s o importar desde `.lrc`.
- **Android Auto**: álbumes, canciones, playlists y artistas con carátulas, búsqueda, cola, aleatorio y repetir en la pantalla del coche.
- **Mando**: el teléfono sirve un reproductor web por WiFi con PIN (en desarrollo).

## Privacidad

- Tu música no sale del dispositivo. No hay cuentas ni analítica propia.
- Lo que escuchas se guarda en un archivo del teléfono, solo para Inicio, las listas automáticas y las estadísticas. No entra en la copia de seguridad en la nube de Android y se puede borrar desde las estadísticas. Solo sale del teléfono si tú exportas una copia; ese archivo no va cifrado.
- Para buscar letras, la app envía artista y título a [lrclib.net](https://lrclib.net), `music.163.com` y [lyrics.ovh](https://lyrics.ovh). Puedes trabajar sin ellas: las letras guardadas siguen disponibles.
- Al abrirse, la app pregunta a GitHub por la última versión publicada para avisarte si hay una nueva. No envía nada sobre ti ni tu biblioteca.

## Stack

`Kotlin` · `Jetpack Compose` · `Media3 (ExoPlayer + MediaLibraryService)` · `Coroutines` · `OkHttp` · `jaudiotagger`

## Estructura

```
app/src/main/kotlin/com/xly/u_8th/
├── data/        # Biblioteca (MediaStore/SAF), artistas, preferencias,
│                # caché de portadas, historial de escuchas,
│                # letras (.lrc) y su búsqueda
├── domain/      # Modelos (Song, Playlist, LoopMode), estadísticas
│                # y listas automáticas
├── playback/    # Servicio Media3, cola, conexión del reproductor,
│                # estado compartido con Android Auto
├── auto/        # Android Auto: CarAppService y pantallas de plantillas
├── ui/          # Compose: tema, componentes, pantallas y ViewModel
└── util/        # Normalización de búsqueda, formato, hash estable
```

## Requisitos

- Android 7.0 (API 24) o superior.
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
