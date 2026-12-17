# Finlist privacy

Finlist is a music player for your own Jellyfin server. It has no ads, no analytics and no account of its own. Crash
reporting is turned off. Settings, history and downloads stay on your device unless you back them up yourself.

## Your Jellyfin server

Finlist signs in to the server you enter and keeps the server's access token on your device. It sends the server
what a Jellyfin client normally sends: your searches, what you play and for how long, favourites, playlists and
downloads. Signing out ends the session on the server and removes the token from the device.

## Other services

These services receive data only for the features listed. Each one is run by a third party under its own privacy
policy. To turn all of them off at once, use Settings › Privacy › Only connect to my Jellyfin server. Finlist then
contacts only your server and devices on your local network, such as the ones you cast to.

| When | Service | What it receives |
| --- | --- | --- |
| By default, when you open lyrics | The lyrics providers listed in Settings › Lyrics | Title, artist, album and length of the song. Turn off providers in that list to stop it. |
| By default, when an update check runs | GitHub | A request for Finlist's latest release. Turn it off in the update settings. |
| If you connect Last.fm or ListenBrainz | Last.fm, ListenBrainz | The songs you play, to record them in your profile |
| If you turn on Discord status | Discord | The song you are playing, to show on your profile |
| If you turn on AI lyrics translation | The AI provider you choose | The lyrics to translate, sent with your API key |
| If you turn on Canvas, animated covers or Apple Music artist images | Spotify, Apple Music | Title, artist and album, to find matching artwork |
| If you use Listen Together | The Listen Together server you pick (by default The Meowery, a community server shared with Metrolist) | Your display name, the room and what the room plays |
| If you use song recognition | Shazam | A fingerprint of the recorded audio, not the recording itself |
| If you import a playlist from a link | Spotify, Apple Music, Deezer, Tidal or Amazon Music | The link, to read the playlist's song list |
| If you search AutoEq in the equalizer | GitHub | Requests for AutoEq's headphone list and the profile you pick |
| If you tap Upload on a crash report | paste.crdroid.net | The crash log, which you can read first |
| If you pick a downloadable font | Google Fonts | A request for the font file |
| If you cast | The device you cast to | The address of the song's stream on your server |

Finlist is a fork of [Metrolist](https://github.com/MetrolistGroup/Metrolist). Questions and issues go to
[Finlist's issue tracker](https://github.com/Agroqirax/Finlist/issues).
