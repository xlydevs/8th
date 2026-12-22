# Changelog

All notable changes to this project are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and the project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Edit playlists from the laptop browser: create them with the + in the
  sidebar, rename or delete them, add songs or albums from the right-click
  menu or by dragging them onto a playlist, reorder songs by dragging,
  remove a song with Delete, and drag playlists to reorder the sidebar.
  Changes are saved on the phone and show up there at once.
- Pair the browser with a QR: the login page shows one next to the PIN.
  Scan it from "Use from computer" → "Scan browser QR" in the app (or
  with the camera) and the browser is paired without typing anything.
- Home tab, now the first one: recently played albums, most played songs,
  recently added albums and albums you haven't played in a while.
- Home in the tablet sidebar.
- Listening stats for any week, month or year, or all time: minutes, top
  songs, artists and albums, a chart, busiest day, usual hour and longest
  streak. Open them from the ⋯ menu.
- More stats: a map of the week by hour, daily average, longest session,
  songs on repeat, first-time listens, decades, how much of your library
  you've played, and places gained or lost in the rankings.
- Favorites, with a heart in the player and in every song's menu.
- Automatic playlists: most played, recently played and recently added.
- Sort albums by name, artist, year or date added; the manual order is kept.
- Sleep timer: 15 to 90 minutes, or when the song ends.
- Import and export, from the ⋯ menu: one `.zip` with your stats, playlists,
  favorites, lyrics and settings and, if you want, all your music, to move
  to another phone or reinstall the app. Importing adds to what you have,
  and songs already on the phone are not copied twice.
- Choose what opens when you start the app: the last tab, home, albums,
  songs or playlists.
- A listening history, kept only on the phone, left out of cloud backups
  and erasable from the stats screen. It starts empty: earlier listening
  can't be recovered.

### Changed

- Opening an album: its cover flies from where you tapped it (grid, home,
  songs, stats, artist or player) to its place in the album, and back when
  you close it.
- Pulling an album down, or the back gesture, moves its cover back with your
  finger instead of sliding the whole page.
- The mini player's cover grows into the player's, and back.
- One look for every menu, dialog and button: menus and settings now use the
  cover's colours instead of grey framed panels, and all buttons share the
  same fill and size, on the phone, on tablets and in the browser.
- New mini player: progress is now a ring around the play button instead of
  a line along the bottom edge, everything is centred with even margins, and
  the card keeps its colour while it opens. To seek, open the player.
- "Play" and "Shuffle" no longer get cut off in the album view: shuffle is
  now an icon.
- Tag edits show at once everywhere (album, player, queue), with no need to
  close the album and open it again.
- Simpler player: the heart is next to the title, lyrics and queue are at the
  bottom, and the rest is in the ⋯ menu.
- The ⋯ menu fits on one screen.

## [1.3.0] - 2026-12-08

### Added

- Delete songs and whole albums from the phone: "Delete from phone" in a
  song's menu and a bin button in the album view. Songs in the music folder
  go after the app's own confirmation; other files also show the system
  prompt.
- Edit a song's or a whole album's tags (title, artist, album, album
  artist, track, year, genre) from "Edit info" in the song menu or the
  album's ⋯ menu. The cover can be a photo from the phone or another
  album's cover, or removed. Tags are written into the files without
  touching the audio (MP3, M4A, FLAC, Ogg, WAV, AIFF; covers in all but WAV
  and AIFF). Opus files can't be edited yet.

### Fixed

- Turning off computer access now also cuts the connections a browser kept
  open; before, they kept answering for up to 20 seconds.
- The glow around the cover is no longer cut off in a straight line, at the
  top of albums and playlists on the phone and at the left in the browser.

## [1.2.0] - 2026-12-06

### Added

- Tablet layout: on screens whose short side is 600 dp or more, 8th uses the
  same layout as the web player on a computer. A sidebar with search, albums,
  now playing and playlists; album, artist, playlist and search
  pages; cover and synced lyrics side by side; the queue as a side panel; and
  a full-width player bar with the system volume. Phones keep their layout.
- Songs tab, in the app, on tablets and in the web player: singles and
  untagged songs, the ones that don't belong to an album with more tracks,
  shown as a grid of covers like the albums.

### Changed

- The queue is no longer a tab: open it from the new button on the mini
  player. The Songs tab takes its place.
- Android Auto works again, rebuilt as a media library: Auto now draws its own
  media UI with tabs for albums, songs, playlists and artists (covers
  included), search, the queue, and shuffle and repeat buttons. The phone
  notification gets the same shuffle and repeat buttons.
- Singles and untagged songs are no longer albums: they leave the album grid,
  artist pages, Android Auto and web search, and count as loose songs.

### Fixed

- Android Auto didn't list or open 8th: it was registered as a template app
  without a category, which Auto ignores for music.
- The "playing" highlight in lists no longer stays on the first song played.
- Dialogs and notices no longer stretch across the whole screen on tablets.

## [1.1.0] - 2026-12-04

### Added

- Custom playlist covers: tap the cover in a playlist (or use its ··· menu)
  to pick an image from the gallery; "Quitar portada" goes back to the
  automatic one.
- Add songs from inside a playlist: a searchable picker of the whole library
  where you tick several songs and add them at once.
- Settings sheet behind the header's ··· button: grid columns and crossfade
  are set right there instead of in separate pop-ups.

### Changed

- Every ··· menu (songs, queue, playlist) now opens an action sheet from the
  bottom with the song or playlist on top and large rows, instead of a small
  drop-down. "Añadir a playlist" shows each playlist with its cover.
- New look for the header (separate round buttons), the tabs (pills, the
  active one solid white) and the mini player (tinted with the cover colour,
  solid play button). Dialogs get bold titles and a short explanation.
- The Playlists tab is now a grid of large covers (a 2×2 mosaic of album
  covers when there is no custom one) with the name and song count below.
- The playlist sheet matches the album sheet: backdrop and accent from its
  cover, a large header that folds into a compact bar, and flat rows.
- The queue now matches the album sheet, both in the full player and in the
  main screen's Queue tab: flat rows with the duration, played songs dimmed,
  and long-press to reorder in both. The full player's queue drops its
  header and shows only the list, over the playing song's cover colours.

### Fixed

- Playlist covers and the mini player could stay without artwork after the
  library finished loading covers.
- "Reproducir" was cut off in the album sheet on narrow screens.

## [1.0.2] - 2026-12-02

### Added

- New-version notice: on launch the app checks GitHub Releases and, if there
  is a newer version, offers to download and install it.
- Tapping the song title or the album name in the full player opens the
  album sheet.
- Picking a song in search hides the keyboard and opens the full player.
- Desktop web remote: the phone serves a web player over WiFi (HTTP server
  with PIN pairing) for browsing the library, album art, lyrics and playback
  sync from a computer.

### Changed

- The app version now comes from the release tag.
- UI pass on the Android app and the web UI, towards a flatter, quieter look:
  solid primary actions, fewer borders and shadows, flat rows, and lyrics
  editing in the app's own dialog.
- Modern row menu button (⋯) across songs, queue and playlists.
- Redesigned album sheet: large cover that shrinks into a compact bar as
  you scroll, track numbers and durations, and the album's colour behind.

### Fixed

- The file picker no longer opens when a folder is empty; a message is shown
  instead.
- Mini player let the list show through.
- Low-contrast subtitles in the queue sheet.
- Search hint was cut off.
- Web layout lost its sidebar and overflowed the player bar under 720 px.
- Lint error in the remote logo.
- Lock screen showed 16:9 covers with side bands, and covers
  lost resolution; the session now uses the file's embedded art cropped
  square at up to 1200 px.
- Double-tapping a menu button made the menu flicker open and closed.
- Dynamic colour often fell back to the same orange; it now picks the most
  common vivid colour of the cover, or a neutral one for grey covers.
- Stutter when opening the full player while the colour changes.

## [1.0.0] - 2026-10-19

First public release.

### Added

- Local music library grouped by albums (cover art from tags, cached on disk)
  and artists, including features (`feat.`, `&`).
- Adaptive album grid and saved sort order.
- Search across songs, artists and albums, insensitive to case and accents,
  with search inside downloaded lyrics.
- Artist pages with "Outside albums" for loose songs.
- Background playback with a media notification (Media3 `MediaSessionService`).
- Editable queue: add next or last, remove, reorder and shuffle.
- Custom playlists.
- Synced lyrics with the current line highlighted, fine sync adjustment
  (±60 s), `.lrc` import and manual editing, and an offline lyrics cache.
- Dark theme with dynamic colour taken from the playing song's cover.
- Android Auto: library, albums, all songs, queue and "shuffle all".
- Signed release workflow that publishes the APK to GitHub Releases.

[Unreleased]: https://github.com/xlydevs/8th/compare/v1.3.0...HEAD
[1.3.0]: https://github.com/xlydevs/8th/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/xlydevs/8th/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/xlydevs/8th/compare/v1.0.2...v1.1.0
[1.0.2]: https://github.com/xlydevs/8th/compare/v1.0.0...v1.0.2
[1.0.0]: https://github.com/xlydevs/8th/releases/tag/v1.0.0
