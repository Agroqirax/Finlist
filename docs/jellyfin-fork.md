# Jellyfin fork

Finlist is a fork of Metrolist that plays music from a Jellyfin server instead of YouTube Music. It is never
contributed upstream. `upstream/main` is merged into `main` regularly, so the fork is built to keep those merges
small. This page covers the rules for fork code, the product decisions behind them, and the upstream sync procedure.

## Product decisions

The cleanup plan in `FINLIST_SPEC.md` is still bringing the app in line with some of these, notably the releases
and the updater.

- Jellyfin is the only music source. The UI never mentions YouTube. YouTube Music code stays in the tree, dormant.
- Signing in is required: Jellyfin has no anonymous mode. It is the last onboarding step, which replaces upstream's
  finish page (and its YouTube login) until an account exists (`JellyfinOnboardingSignIn`). After signing out, the
  same page is shown on its own, without step numbers. Once signed in, the app works from cache and downloads
  when the server is unreachable. An expired or revoked token shows upstream's expired-session dialog. Signing out
  stops playback, clears credentials and returns to the sign-in gate (Android restarts the app to get there). The
  library stays on disk, scoped to server and user.
- One server and user at a time.
- Direct play. The server transcodes only when the device can't decode the file. No quality settings.
- Search uses the server only, like upstream. Playlist import searches the server for the title, then for the title
  without featuring credits and version labels. Upstream's matcher checks title, artist and duration; when it finds
  nothing, it tries again with version labels (" - 2011 Remaster", "(Mono)", "Radio Edit") removed from both sides
  (`JellyfinImportMatching`). Imports read Jellyfin item links and ids, which Finlist's exports write; YouTube links
  aren't looked up.
- Collabs: Finlist shows every artist the server lists and doesn't split artist strings. Picard writes a collab as
  one display string in the standard artist tag ("Sia feat. David Guetta"), which Jellyfin makes one artist of, and
  as separate values in `ARTISTS`. In m4a files Jellyfin reads only the first of those values, so its library option
  to prefer `ARTISTS` drops the guest. A server-side fix depends on how the files are tagged, not on Finlist.
- Listen Together uses upstream's relay. Item ids on the wire carry a hash of the server id
  (`JellyfinListenTogether`), so guests on another server leave the room.
- Android is the main target. Desktop must keep compiling and working. iOS is unsupported.
- Public releases go to this repository's GitHub releases, and the in-app updater reads them. It installs only an
  APK named `Finlist.apk` (or one of upstream's names).
- "Only connect to my Jellyfin server" (Privacy settings, off by default) turns off every feature that reaches
  another service. Features check `JellyfinServerOnly` before they fetch, and `whileServerOnly` in `Settings` pins
  their settings off while keeping the stored value. Lyrics fall back to the server alone. The settings rows are
  greyed out with a reason (`JellyfinServerOnlySettings`). As a fallback, the shared HTTP client refuses and logs any
  host other than the server, the server being signed in to, and LAN or loopback addresses; casting and Device
  Connect keep working. Clients outside `SharedHttp` (Media3 streams from the server, Google Cast, WebView logins)
  aren't covered by the fallback, only by the feature checks. When an upstream merge adds a feature that calls a new
  service, give it a check or a pin, and add its setting to `JellyfinServerOnlySettings`.
- Fork strings are English only for now, but translatable.
- The Android `applicationId` is `com.metrolist.jellyfin`. It can't change without users reinstalling.

## Where fork code lives

| Path | Holds |
| --- | --- |
| `shared/src/commonMain/kotlin/com/metrolist/shared/jellyfin/` | Backend, API, mapping, session, shared UI (`ui/`) |
| `shared/src/{androidMain,jvmSharedMain,desktopMain,iosMain}/kotlin/com/metrolist/shared/jellyfin/` | Platform parts: certificates, decoders, local-network access |
| `androidApp/src/main/kotlin/com/metrolist/android/jellyfin/` | Android-only glue: sign-out, Android Auto, local-network permission |
| `desktopApp/src/jvmMain/kotlin/com/metrolist/desktop/jellyfin/` | Desktop-only glue |
| `shared/src/commonMain/composeResources/values/strings_jellyfin.xml` | Fork strings (English) |
| `shared/jellyfin-rebrand.gradle.kts` | Build-time copy of the string catalogs with "Metrolist" renamed to "Finlist" and the overrides applied |
| `shared/jellyfin-string-overrides.xml` | Jellyfin wording for upstream strings that describe YouTube Music |
| `scripts/jellyfin-strings/` | The string audit and its list of reviewed strings |
| `scripts/jellyfin-icons/` | Redraws the icons from upstream's artwork |

The core seam is `GlobalYouTubeRepository.instance`. It is typed `MusicBackend` and returns `JellyfinBackend`.
`MusicBackend` copies the members of upstream's `YouTubeRepository` that the app calls, with the same signatures,
so the call sites stay untouched. When upstream starts calling a new member, the build fails until it is added to
`MusicBackend` and implemented in `JellyfinBackend`.

## Rules for fork code

- Put logic in fork files. An upstream file gets only a hook: one call, one condition or one changed value.
- Prefer one central seam that upstream code already passes through over edits at each call site. Seams in use:
  the repository instance, `JellyfinSettingsFilter` and `JellyfinServerOnlySettings` (settings rows),
  `pinnedWithoutYouTube` and `whileServerOnly` (settings values), the rebrand task (strings), `SharedHttp` (HTTP
  clients, certificate trust and the Jellyfin-only fallback), and `JellyfinFork` (feature switches).
- Mark each hook with `// jellyfin-fork` or `// jellyfin-fork: <reason>`. Don't mark `import` lines: imports of fork
  packages show up in `git grep 'shared\.jellyfin'` anyway.
- Hide YouTube-only features. Don't delete them.
- Don't edit the string catalogs to say Finlist or Jellyfin. The rebrand task renames a build-time copy. New fork
  text goes in `strings_jellyfin.xml`. When an upstream string names YouTube Music, override its text in
  `jellyfin-string-overrides.xml` instead of swapping keys in Kotlin; the call site stays upstream's. Locales drop
  overridden keys and show the English override. Strings that must keep crediting upstream go in the task's
  `upstreamKeys`. Never edit `values-*/strings.xml`: upstream's Weblate owns them.
- Every HTTP client must derive from `SharedHttp`, so LAN http and pinned self-signed certificates work everywhere.

## Upstream sync

1. Check what's coming and whether it touches the icons:

   ```sh
   git fetch upstream
   git log --oneline HEAD..upstream/main | wc -l
   base=$(git merge-base HEAD upstream/main)
   git diff --stat "$base" upstream/main -- androidApp/src/main/res/drawable androidApp/src/main/res/drawable-nodpi \
     androidApp/src/main/res/mipmap-anydpi-v26 androidApp/src/main/res/mipmap-xhdpi/tv_banner.png \
     androidApp/src/main/res/values/colors.xml assets/app-icons assets/ic_launcher-playstore.png \
     desktopApp/src/desktopMain/resources/logo.icns
   ```

   The paths are the `INPUTS` of `scripts/jellyfin-icons/run.py`.

2. Merge (don't rebase): `git merge upstream/main`.
3. Resolve conflicts. In each conflicted file, `git grep -n jellyfin-fork -- <file>` lists the hooks. Take upstream's
   version, then re-apply each hook. If upstream rewrote the code around a hook, find the new equivalent spot or a
   better seam instead of forcing the old edit back in. `README.md` and the English fastlane `title.txt`,
   `short_description.txt` and `full_description.txt` are Finlist's own: keep ours (`git checkout --ours <file>`) and
   carry over only facts that still apply, such as a new feature.
4. If step 1 listed icon files, run `python3 scripts/jellyfin-icons/run.py` (about six minutes on one core) and check
   `build/jellyfin-icons/launchers.png`.
5. Look for new code that bypasses the fork's guards:
   - YouTube text: `python3 scripts/jellyfin-strings/audit.py`. Override each string it reports, or add it to
     `reviewed.txt` with the reason Finlist never shows it. The build fails if an override's key is gone or its
     format arguments no longer match upstream's.
   - HTTP: `git grep -nE 'OkHttpClient\(\)|DefaultHttpDataSource\.Factory\(\)' -- '*.kt'` and check any new hit
     outside YouTube-only code.
   - Backup and restore: new preferences or Speed Dial data that could bring YouTube-only state back.
6. Build and check, one Gradle run at a time:

   ```sh
   ./gradlew :androidApp:assembleStandardDebug
   ./gradlew :androidApp:ktlintCheck :shared:ktlintCheck
   ./gradlew :desktopApp:compileKotlinJvm
   ```

   Don't combine them. `:shared:ktlintCheck` compiles `:shared` for desktop as well, and a desktop compile in the
   same run then runs the 4 GB daemon out of memory and stalls for hours.
7. Run the smoke test below on a device.

## Smoke test

Each item covers a way the fork has broken before.

- Fresh install: the last onboarding step signs in (step numbers unchanged), Finish opens the app, and Home loads
  without a refresh. Sign out: the same sign-in page appears on its own.
- Search, play, skip, seek. Like a song, then check it is a favourite on the server.
- Download a song, go offline, and play it.
- A server on plain http on the LAN, and one with a pinned self-signed certificate: playback and artwork.
- Cast to a Google Cast or DLNA device.
- Turn on "Only connect to my Jellyfin server": lyrics still load from the server, recognition and streaming imports
  are gone, scrobbling and Discord settings are greyed out, and the log shows no blocked hosts while you browse.
- Import a CSV playlist; titles with "(feat. …)" and "- Remastered" suffixes match.
- Create, edit and share a server playlist.
- Back up and restore: no YouTube-only playlists or settings come back.
- Sign out, then sign in again as the same user: the library returns.
- No screen mentions YouTube.

## Jellyfin limitations

Some upstream features assume things Jellyfin can't do. Handle each on purpose: work around it, degrade it, or hide
the feature.

- Search matches item names only. A combined "title artist" query finds nothing.
- There are no recommendations. Home uses recently added, most played, rediscover, genres and instant mix.
- Nothing is marked explicit, so the explicit filters are hidden.
- Lyrics come from the files or a server plugin; the external providers stay as fallbacks.
- Changing playlist covers and descriptions on the server needs an administrator, and sharing needs Jellyfin 10.9 or
  later.
