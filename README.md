# Aureole TV

The Android TV app for [Aureole](https://github.com/thewind121212/aureole): your own movies and shows on the big screen, driven by the remote.

<img src="docs/screenshots/home.webp" alt="Home: a featured title and the Continue watching row">

## What it does

- **Home**: picks up where you stopped, with rows for classics, top rated titles and streaming services.
- **Library**: movies and shows with filters, posters, seasons and episodes.
- **Player**: plays the file directly when the TV can decode it, and falls back to a converted stream from the server when it cannot. Hold left or right to seek faster, with a preview picture of where you will land.
- **Audio, subtitles and quality**: change them from the remote. The app remembers audio and subtitle languages.
- **Skip intro** and next or previous episode.
- **Search**: an on-screen keyboard made for a remote, over your library and the wider catalog.
- **Sign in with a QR code** from your phone, with nothing to type on the TV.
- **Light on weak TVs**: Kotlin with Android Views and Media3 ExoPlayer, an APK of about 3 MB, Android 6.0 and later.

The app is in Vietnamese. It needs a running Aureole server; it has no films of its own.

## Screenshots

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/player.webp" alt="Player with a preview picture above the seek bar"><br><sub><b>Player</b>: see where you will land before you seek</sub></td>
    <td width="50%"><img src="docs/screenshots/show.webp" alt="Show page with seasons and episodes"><br><sub><b>Show page</b>: seasons, episodes and trailer</sub></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/movies.webp" alt="Movies grid with filters"><br><sub><b>Movies</b>: filter by newest, rating or genre</sub></td>
    <td><img src="docs/screenshots/search.webp" alt="Search with an on-screen keyboard"><br><sub><b>Search</b>: your library and the wider catalog together</sub></td>
  </tr>
  <tr>
    <td colspan="2"><img src="docs/screenshots/shelves.webp" alt="Rows of top rated titles on Home"><br><sub><b>Home rows</b>: the banner follows the title in focus</sub></td>
  </tr>
</table>

<sub>Taken from the running app with a sample account. The film in the player is
<a href="https://durian.blender.org/">Sintel</a>, © Blender Foundation, CC BY 3.0.
Other posters, artwork and logos belong to their owners.</sub>

## Your server

The server address is set when the app is built, so build it with your own:

```sh
docker build -f build.Dockerfile -t aureole-android-build .

docker run --rm -u $(id -u):$(id -g) \
  -e AUREOLE_SERVER_URL=https://aureole.example.com \
  -v "$PWD:/src" -v /tmp/aureole-gradle-cache:/cache/gradle \
  -w /src aureole-android-build:latest \
  gradle --no-daemon testDebugUnitTest assembleRelease
```

The APK lands in `app/build/outputs/apk/release/`. Without a signing key it is
unsigned and Android will not install it. To sign it, put `release.keystore` in
the project root (git ignores it) and pass `KEYSTORE_PASSWORD`, `KEY_ALIAS` and
`KEY_PASSWORD` with `-e`. For a quick try, `assembleDebug` needs no key.

## Install on a TV

Turn on network debugging on the TV, then:

```sh
adb connect <TV_IP>:5555
adb install -r app-release.apk
```

Or copy the APK to a USB stick and open it on the TV.

## Releases

`.github/workflows/release-apk.yml` runs the unit tests and builds the APK on
every push to `main` and every pull request. Pushing a `v*` tag also publishes
a GitHub Release with the APK and its SHA-256.

It reads these repository secrets: `AUREOLE_SERVER_URL`, `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
