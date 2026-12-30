# Paste this into Base44 to build the Wave website

> Copy everything below the line into your Base44 app's builder chat. Before you do, add the
> 15 entities from `base44/entities/` and the two functions from `base44/functions/` (see
> `base44/SETUP.md`). They are the shared backend that the Android app also uses, so the
> website has to use them as well. It must not create its own copies.

---

Build the **Wave** website on the backend that already exists in this app. Wave is a premium,
dark-first music platform for listeners and independent musicians. The Wave Android app
uses the same backend, so accounts, catalogue, playlists, likes and follows are shared.

## Hard rules for the backend (do not break these)

1. **All Wave data goes through the `waveApi` backend function.** Call it with
   `base44.functions.invoke('waveApi', { action: '<name>', ...params })`. The response is
   `{ ok: true, data }`. Do not read or write the Wave entities (WaveProfile, Track, Album,
   Playlist, Like, Follow, SavedAlbum, PlayEvent, MusicianApplication, Report, FeaturedItem,
   ApkRelease, PlatformSettings, ModerationLog, Upload) directly from the frontend. Their
   security rules are admin-only on purpose, and `waveApi` enforces every permission on the
   server.
2. **All file uploads go through the `waveUpload` function** as multipart form data with
   fields `kind` (audio | artwork | avatar | banner | playlist | apk) and `file`. It returns
   `{ ok: true, data: { file_ref } }`. Pass `file_ref` on to `createTrack` (`audio_uri`) or use
   it as an image URL. Do not call UploadFile or UploadPrivateFile from the frontend.
3. **Playback:** never use a stored audio URL. To play tracks, call
   `waveApi { action: 'streamUrls', ids: [...] }` and play the signed URLs it returns.
4. **Never decide roles in the frontend.** Read `waveApi { action: 'me' }` and use
   `is_admin`, `is_owner`, `can_publish` and `wave_role` to show or hide UI. The server
   re-checks everything anyway. There is no admin sign-up anywhere.
5. Show only real data. Show no sample tracks and no invented play counts. When a section has
   no data, show an elegant empty state, such as "No uploads yet. Be the first Wave Musician."
6. Spotify appears only as links ("Open in Spotify") built from a track's or album's
   `spotify_url`. Never embed Spotify as if it were Wave playback.

The full action list is in `base44/API.md` in the GitHub repo. Main actions:
`home, search, suggest, genre, track, artist, album, playlist, followers, following,
streamUrls, recordPlay, me, updateProfile, toggleLike, toggleFollow, toggleSaveAlbum, library,
createPlaylist, updatePlaylist, addToPlaylist, removeFromPlaylist, deletePlaylist,
applyMusician, studio, createTrack, updateTrack, deleteTrack, createAlbum, updateAlbum,
deleteAlbum, report, settings, apkCurrent` plus the admin actions
`adminStats, adminUsers, adminUser, adminSetRole, adminSetStatus, adminSetMusicianSuspended,
adminDeleteUser, adminApplications, adminReviewApplication, adminNoteApplication, adminTracks,
adminSetTrackStatus, adminSetAlbumStatus, adminPlaylists, adminSetPlaylistStatus,
adminReports, adminUpdateReport, adminLogs, adminFeatured, adminFeature,
adminUpdateFeatured, adminUnfeature, adminSettings, adminUpdateSettings, adminApkReleases,
adminCreateApkRelease, adminPublishApk, adminUnpublishApk`.

## Design: match the Wave Android app

- Palette: white background `#FFFFFF`, soft section fill `#F4F6FB`, card fill `#E9EEF8`,
  hairline borders `#E2E6EF`, near-black text `#0B0D14`, muted text `#5A6275`, and one
  electric blue accent `#1F4BFF` (pressed `#1236D6`). Text on blue is white.
- The logo is four rounded pills of different heights spelling **W A V E**, followed by a dot.
  Draw the pills in near-black on white with a blue dot. Recreate it in SVG: pill heights in
  the ratio W 1.73, A 1.0 (a circle), V 2.81 and E 3.62, each pill one unit wide, gaps of
  0.1 units, and a dot of radius 0.25 units.
- Background: plain white. On the player and lyrics screens, use a very light tint of the
  artwork's dominant colour at the top that fades to white.
- Keep surfaces flat: one solid fill and one 1px hairline border per surface, with at most one
  soft shadow on floating bars. No glassmorphism, no backdrop blur, no gloss highlights, and
  never a translucent panel on top of another translucent panel.
- Use rounded cards (radius 20–28px) and large artwork. The currently playing row is
  highlighted in electric blue, with animated equaliser bars styled like the logo pills.
- Add a persistent white mini-player that floats above the content, with artwork, title,
  artist, a blue play button and a thin blue progress line. It expands into a full-screen
  player with a large rounded artwork, a like button, a blue slider with elapsed and remaining
  time, shuffle, previous, a solid blue play/pause circle, next and repeat, plus share, queue
  and a lyrics card.
- Desktop: a left sidebar with Home, Search, Library, Studio and Admin, and the player bar at
  the bottom. Mobile: a bottom navigation bar with Home, Search, Library and Profile, and the
  mini-player above it. Mobile, and iPhone Safari in particular, must be excellent.
- Do not copy Spotify's interface. Wave's identity comes from the pill and wave motifs and the
  white and electric blue palette.

## Pages (keep these exact page names, because the app's share links use them)

- **Home** (`/`): greeting, an announcement banner when the `home` action returns
  `announcement`, then Featured, Trending on Wave, Recently uploaded, New releases, Featured
  musicians, Playlists, Recommended, and Recently played when signed in. Add an Android
  download promotion that uses `home.apk`.
- **Discover**: genre chips (from `home.genres`, opening the `genre` action) plus all the
  sections above.
- **Search**: a debounced search with `suggest` suggestions, recent searches stored in
  localStorage, a clear button, filter tabs (All, Songs, Artists, Albums, Playlists, Genres),
  and loading and empty states.
- **Library**: playlists, liked songs, saved albums, followed artists and recently played.
- **Track** (`/Track?id=`), **Artist** (`/Artist?id=`), **Album** (`/Album?id=`) and
  **Playlist** (`/Playlist?id=`): artwork-led pages with play, like, save or follow, share
  (copy link) and report buttons. Artist pages have a banner, avatar, Musician badge, bio,
  genre, follower count, popular tracks, releases and playlists.
- **Profile**: edit display name, username, bio, avatar and banner uploads, and "show my
  favourites publicly". Add a **Become a Wave Musician** button that opens an application
  form (`applyMusician`) and then shows the application status from `me.application`.
- **Studio**: only when `me.can_publish` is true. Sections: Overview with stats and a 28-day
  plays chart from `studio.stats`, Upload Music, My Tracks, Albums, Drafts, Published, Private,
  Statistics and Artist Profile.
  The upload wizard has five steps. Step 1 is audio: pick an MP3, then show the filename, file
  size and upload progress (use XMLHttpRequest to `waveUpload`), with cancel and retry.
  Step 2 is artwork: upload, preview, crop to a square in a canvas before uploading, and
  replace. Step 3 is track info: title, album, genre, description, release date, lyrics, the
  explicit flag and an optional Spotify link. Step 4 is visibility: Public or Private. Step 5
  is publishing: Save Draft, Publish Publicly or Save as Private, plus a required checkbox
  reading "I own this recording or have permission to distribute it on Wave". Read the
  duration from the audio element before calling `createTrack`.
- **Admin**: only when `me.is_admin` is true. Tabs: Overview (all `adminStats` numbers plus a
  12-week growth chart), Users (search, role, suspend or reinstate, suspend musician
  privileges, delete with typed confirmation, and admin promotion only when `me.is_owner`),
  Musician applications (approve or reject with internal notes), Music moderation (all
  tracks, unpublish or take down, remove), Reports (with a "take down while investigating"
  toggle), Homepage curation (feature or unfeature tracks, artists, playlists and albums, and
  reorder them), Platform settings (announcement, uploads on or off, applications open or
  closed, max upload MB, Spotify links on or off, policies), Android releases (upload an APK via
  `waveUpload` kind=apk, or paste the GitHub Release APK link, then set the version, notes and
  release date and publish) and the Moderation log.
- **Download** (Android): states "**Wave is currently available for Android.**" Use the
  `apkCurrent` action for the version, file size, release notes and download button. When it
  returns null, show "Android app coming soon" with the button disabled. Add installation
  steps (download, allow installs from your browser, open the APK) and this message for Apple
  users: "Wave for iPhone isn't available yet. You can still enjoy Wave directly in your
  browser." Put the Android download link in the header, a homepage promotion and the footer.
- **Report** and **Copyright**: a form that calls `report`, with a good-faith checkbox for
  copyright claims.
- **AppAuth** (important, because the Android app signs in through it): this page requires
  login. If the user is not signed in, call `base44.auth.redirectToLogin(window.location.href)`.
  Once they are signed in, read the access token the Base44 SDK stores
  (`localStorage.getItem('base44_access_token')`, or the `access_token` URL parameter if
  present) and redirect to `wave://auth?token=<urlencoded token>`. Show a small "Returning
  to the Wave app…" screen with the Wave logo and an "Open Wave" button that links to the same
  URL.

## Player behaviour

- One global audio element in the layout, so playback continues across page navigation.
- Queue, shuffle, repeat (off, all, one), seek and volume.
- Media Session API metadata and action handlers, so lock-screen and background controls work
  on supported browsers.
- Call `recordPlay` once per track start.
- Before playing a queue, call `streamUrls` for its ids. Signed URLs last 12 hours, so request
  them again if playback fails with a 403.

## Spotify (link-out only, Authorization Code with PKCE)

Add an optional "Connect Spotify" feature on the Profile and Library pages. Wave only reads
Spotify data. Items always open in Spotify: link to the item's `external_urls.spotify`, and
show an "Open in Spotify" label with the Spotify name on every Spotify item. Never play
Spotify audio in Wave's player, and never call it Wave playback. There is no client secret
anywhere.

- Config: `SPOTIFY_CLIENT_ID` (public). Redirect URI: `https://<this site>/SpotifyCallback`,
  registered in the Spotify dashboard exactly as written.
- **Connect:**
  1. Generate a random `code_verifier` of 64 random bytes, base64url-encoded with no padding.
  2. Make `code_challenge` = base64url(SHA-256(verifier)) using `crypto.subtle`, plus a random
     `state`.
  3. Store the verifier and state in `sessionStorage`.
  4. Redirect to `https://accounts.spotify.com/authorize` with `client_id`,
     `response_type=code`, `redirect_uri`, `state`,
     `scope=user-read-private user-library-read playlist-read-private playlist-read-collaborative`,
     `code_challenge_method=S256` and `code_challenge`.
- **SpotifyCallback page:**
  1. Check that `state` matches the stored value.
  2. POST form-encoded to `https://accounts.spotify.com/api/token` with
     `grant_type=authorization_code`, `code`, `redirect_uri`, `client_id` and `code_verifier`.
  3. Store `access_token`, `refresh_token` and the expiry time in localStorage (they belong
     to this browser only).
  4. Remove the verifier and go back to the page the user came from.
- **Refresh:** before each call, if the token expires within 60 seconds, POST
  `grant_type=refresh_token`, `refresh_token` and `client_id`. Keep any new
  `refresh_token` Spotify returns. On a 401, refresh once and retry.
- **Calls:** send `Authorization: Bearer <token>` to these endpoints:
  - `GET https://api.spotify.com/v1/me`
  - `GET /v1/search?q=…&type=track,album,playlist&limit=10` (10 is the maximum)
  - `GET /v1/me/tracks?limit=50`
  - `GET /v1/me/playlists?limit=50`
  - `GET /v1/playlists/{id}/items`. This only returns songs for playlists the user owns;
    otherwise, show "Open in Spotify".
- **UI:** a Spotify tab with Search, Liked Songs and Playlists, a "Disconnect" button that
  clears the stored tokens, and clear errors. A 403 should say "This Spotify account isn't on
  Wave's Spotify allow-list yet". A 429 should say "Spotify is busy, try again shortly".
- **SpotifyAppCallback page** (used only if the Android app is set to an HTTPS redirect):
  immediately redirect to `wave-spotify-login://callback` + `window.location.search`. Show
  "Returning to the Wave app…" with an "Open Wave" button that links to the same URL.
