# CHRONO PLAY

A native Android music discovery and playback app by Chronodisrup. Black and electric-orange design, powered by AndroidX Media3.

## Music sources

- **Audius (primary):** live trending, latest releases, search and provider stream endpoint.
- **Internet Archive (secondary):** search across audio items, filtered to recognised Creative Commons / public-domain licence URLs. Search results are only shown when a compatible audio file is present.
- **On-device library:** scans the user's existing Android audio collection after the user grants audio-library permission.

The app does not scrape Spotify or claim Spotify catalogue access. YouTube and SoundCloud are not presented as official streaming providers in this build.

## Playback and downloads

- Resolve a provider stream before handing it to Media3.
- Check the resolved response status and audio content type; reject HTML/error pages instead of sending them to the player.
- Background playback through a MediaSessionService with lock-screen / notification controls.
- Audius downloads are exposed only when the provider marks the track downloadable.
- Internet Archive downloads are limited to the recognised Creative Commons / public-domain results returned by the catalogue adapter.
- Downloaded files are published into `Music/CHRONO PLAY` through Android MediaStore.
- Existing device audio is listed in Your Library; Android audio permission is requested at runtime.

## Build

Requirements: Android Studio, Android SDK 35, JDK 17 and Gradle 8.11.1.

```bash
gradle --no-daemon assembleDebug
```

The GitHub Actions workflow builds a debug APK on pushes to `main` and uploads it as the `chrono-play-debug` artifact.

## Provider references

- [Audius API documentation](https://docs.audius.co/api/)
- [Internet Archive Metadata API](https://doc-tools.readthedocs.io/en/ia-test-gsod/md-read.html)
- [Internet Archive metadata and licence fields](https://internetarchive.readthedocs.io/en/stable/metadata.html)

## Branding

- Background: `#090909`
- Surface: `#141414`
- Accent: `#FF5A36`
- Application ID: `com.chronodisrup.chronoplay`
