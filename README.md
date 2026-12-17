<div align="center">
  <img src="fastlane/metadata/android/en-US/images/icon.png" alt="Finlist app icon" width="160" height="160" />
  <h1>Finlist</h1>
  <p>A Material Design music player for your Jellyfin server, built on <a href="https://github.com/MetrolistGroup/Metrolist">Metrolist</a>.</p>
  <p>
    <a href="https://github.com/Agroqirax/Finlist/releases"><img src="https://img.shields.io/github/v/release/Agroqirax/Finlist?style=for-the-badge&labelColor=0d1117&color=6750a4" alt="Latest release" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/Agroqirax/Finlist?style=for-the-badge&labelColor=0d1117&color=6750a4" alt="License" /></a>
  </p>
</div>

Finlist is a fork of Metrolist, the YouTube Music client, that plays the music on your own
[Jellyfin](https://jellyfin.org) server instead. It keeps Metrolist's player, library and design, and swaps YouTube
Music for your server: you sign in to Jellyfin, and everything you browse, play and save lives there.

## Features

- Your Jellyfin music library: songs, albums, artists and playlists, with search across the server.
- Direct play of your files. The server only transcodes when the device can't play a format.
- A home screen with recently added music, your most played songs, music to rediscover and your genres, plus
  instant mixes from any song.
- Favourites and playlists stay in sync with the server. Create, edit, reorder and share playlists (sharing needs
  Jellyfin 10.9 or later).
- Downloads and an audio cache for listening offline. Plays are reported to the server, and plays made offline are
  sent once you're back.
- Lyrics from your server or from online lyrics providers, with optional translation.
- Import playlists from Spotify, CSV and M3U files or a pasted song list, matched against your library. A playlist
  exported from Finlist imports exactly on the same server.
- Last.fm and ListenBrainz scrobbling, Discord Rich Presence.
- Casting to Google Cast, FCast and DLNA devices, and Android Auto.
- Listen Together with friends on the same server, and Device Connect between your own devices.
- Listening statistics, a sleep timer, an equalizer, crossfade, and Metrolist's player styles and themes.

## Requirements

- Android 7.0 or later.
- A Jellyfin server with a music library, and an account on it. Finlist signs in to one server and user at a time.

## Download

Finlist is released through this repository's [GitHub releases](https://github.com/Agroqirax/Finlist/releases). Once
installed, it updates itself from inside the app. To follow releases with [Obtainium](https://obtainium.imranr.dev),
add `https://github.com/Agroqirax/Finlist`.

A desktop version for Windows, macOS and Linux builds from the same code. There are no desktop releases yet.

## Privacy

Finlist talks to your Jellyfin server, and to other services only for features you use, such as lyrics providers,
scrobbling or Listen Together. One switch in the privacy settings turns all of those off, so the app only connects
to your server and devices on your local network. [PRIVACY.md](PRIVACY.md) lists what goes where.

## Building

See [docs/development.md](docs/development.md) for setup. A debug build for Android:

```sh
./gradlew :androidApp:assembleStandardDebug
```

[docs/jellyfin-fork.md](docs/jellyfin-fork.md) explains how Finlist differs from Metrolist and how it stays in sync
with it.

## Translations

The app uses Metrolist's translations, which are maintained on
[Weblate](https://hosted.weblate.org/engage/metrolist/). Text that only exists in Finlist is in English for now.

## Credits

Finlist exists because of [Metrolist](https://github.com/MetrolistGroup/Metrolist) and the people who build it. If
you like the app, consider [supporting them](https://github.com/MetrolistGroup/Metrolist#support-the-project).

Finlist is an independent project. It isn't affiliated with or endorsed by the Jellyfin project or MetrolistGroup.

## License

Finlist is licensed under the [GNU General Public License v3.0](LICENSE), like Metrolist.
