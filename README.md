# Wave

**Wave** is an independent music platform for listeners and musicians. It has one backend
and two clients:

| | Where | What |
|---|---|---|
| **Wave Website** | Base44 | The main site, usable in any browser and on iPhone. It hosts the backend: auth, database, storage and server functions. |
| **Wave Android** | this repo (`app/`) | A native Kotlin and Jetpack Compose app, distributed as an APK. |
| **Shared backend** | this repo (`base44/`) | The entity schemas plus the `waveApi` and `waveUpload` server functions. **Both clients use them.** |

One account, one catalogue, one set of playlists, likes and follows works on both the website
and the app.

```
 Android app ──┐                       ┌── Base44 entities (admin-only RLS)
               ├── waveApi / waveUpload ┤
 Website ──────┘   (server-side checks) └── Private audio storage + signed URLs
```

## Repo layout

```
app/                      Android app (Kotlin, Compose, Media3)
  ui/intro/               Launch intro: the logo pills wave, collapse into a slider, then zoom in
  ui/screens/             Home, Search, Library, Player, Artist/Album/Playlist/Track,
                          Profile, Musician application, Studio (upload wizard), Admin
  player/                 Media3 service for background and lock-screen playback
  data/                   API client for the shared backend
base44/
  entities/*.json         15 entity schemas
  functions/waveApi.ts    The platform API (every action, with role checks)
  functions/waveUpload.ts Secure MP3, image and APK uploads
  SETUP.md                Backend setup and owner provisioning
  API.md                  API reference (for the website and the app)
  BASE44_WEBSITE_PROMPT.md  Paste into Base44 to build the website on this backend
.github/workflows/android.yml  Builds the APK on every push, and publishes a Release on tags
```

## Getting started

1. **Backend:** follow `base44/SETUP.md`. Create the entities and the two functions, then set
   the `WAVE_OWNER_EMAIL` secret.
2. **Website:** paste `base44/BASE44_WEBSITE_PROMPT.md` into the Base44 builder.
3. **App config:** in GitHub, open Settings → Secrets and variables → Actions and add:
   - `BASE44_APP_ID` (required)
   - `WAVE_SITE_URL` (required, e.g. `https://wave.base44.app`)
   - optionally `BASE44_API_URL`, `WAVE_FUNCTIONS_URL`
   - optionally, for a stable signing key: `WAVE_KEYSTORE_BASE64`, `WAVE_KEYSTORE_PASSWORD`,
     `WAVE_KEY_ALIAS`, `WAVE_KEY_PASSWORD`
4. **Build:** every push to `main` builds an APK, which you'll find under **Actions → the run →
   Artifacts**. To release, push a tag such as `v1.0.0`. CI attaches the APK to a GitHub
   Release.
5. **Publish the download:** in the website's Admin → Android releases, paste the GitHub
   Release APK link (or upload the APK), set the version and notes, and publish. The
   website's download button then points to it. Until a release is published, it shows
   "Android app coming soon".

To build locally, install Android Studio (or the SDK and Gradle 8.10+), copy
`wave.properties.example` to `wave.properties`, and run `gradle :app:assembleRelease`.

## Audius (free independent music)

Wave also streams free, full-length tracks from **Audius** (https://audius.co), an open music
network for independent artists. Its public API needs no key or sign-up. Wave sends only an
`app_name=WAVE`.
- **Where:** Home → *Trending on Audius*, Search → *From Audius*, and Profile / Library →
  **Audius**, which has Trending by genre, Search, Playlists and artist pages.
- **Playback:** Audius tracks play in Wave's own player with background playback. Only free,
  publicly streamable tracks are shown, so gated or premium Audius tracks are filtered out.
- **Credit:** every Audius item shows the artist and an "Audius" credit, with links back to the
  artist and track on Audius, as Audius asks of apps using its API.
- **Code:** `app/src/main/java/app/wave/android/data/Audius.kt` and
  `ui/screens/AudiusScreen.kt`.

Spotify support (`SPOTIFY.md`) is still in the code but stays hidden unless a
`SPOTIFY_CLIENT_ID` is configured.

## Security model (summary)

- Roles (`listener`, `musician`, `admin`) and the `is_owner` flag live on `WaveProfile`. They
  can only be changed by admin actions inside `waveApi`. Users can never set them.
- The owner is provisioned once from the server-side `WAVE_OWNER_EMAIL` secret, and only
  while no owner exists yet. Only the owner can create or remove admins.
- MP3s are stored in **private** storage. Playback uses 12-hour signed URLs issued only after
  a visibility check. Private tracks stay invisible in search, on profiles and inside public
  playlists, and can't be reached through guessed URLs.
- Spotify is link-out only. Wave never plays, stores or proxies Spotify audio.

## Not yet verified

These can't be confirmed until the backend is live:

- **Endpoints:** the Base44 function URL format, and whether the AppAuth page can read the
  access token. Both are listed in `base44/SETUP.md` → "Things to check".
- **Scale:** search and analytics scan up to a few thousand rows inside the function. That's
  fine for launch, but should move to indexed queries as Wave grows.
