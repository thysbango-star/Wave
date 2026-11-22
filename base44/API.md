# Wave Platform API

One backend, many clients. The website (Base44) and the Android app call the same two
Base44 backend functions.

```
POST {FUNCTIONS_BASE}/waveApi      JSON  { "action": "<name>", ...params }
POST {FUNCTIONS_BASE}/waveUpload   multipart  kind=<…> file=<binary>

FUNCTIONS_BASE (default) = https://base44.app/api/apps/{BASE44_APP_ID}/functions
Authorization: Bearer <Base44 user access token>   (omit for anonymous public reads)
```

Responses look like `{ "ok": true, "data": … }` on success. Errors look like
`{ "ok": false, "error": "message" }` with HTTP 400 (bad input), 401 (sign-in needed),
403 (not allowed), 404 (not found or not visible to you), 409 (conflict) or 413/415 (bad upload).

**Access levels:**
- **public**: anyone, signed in or not.
- **user**: any signed-in user. Suspended users can still read but not write.
- **musician**: approved Musicians whose privileges aren't suspended, plus admins.
- **admin**: admins.
- **owner**: the platform owner.

**Visibility rule used everywhere:** a track, album or playlist is returned only if it is
published or public, or the caller owns it, or the caller is an admin. Hidden items come back
as 404, as if they didn't exist. Playlist contents are filtered against the *viewer's*
rights, so a private track in a public playlist is invisible to everyone except its owner.

## Public

| action | params | returns |
|---|---|---|
| `settings` | | announcement, feature flags, policies, `apk` |
| `apkCurrent` | | current published APK or `null` |
| `home` | | `featured_*`, `trending`, `recent`, `new_releases`, `playlists`, `recommended`, `recently_played`, `genres`, `announcement`, `apk` |
| `genre` | `genre` | `tracks`, `albums` |
| `search` | `q`, `type` (`all`\|`tracks`\|`artists`\|`albums`\|`playlists`\|`genres`) | `tracks`, `artists`, `albums`, `playlists`, `genres` |
| `suggest` | `q` | `string[]` |
| `track` | `id` | `track`, `artist`, `album`, `more_by_artist` |
| `artist` | `id` or `username` | `artist`, `popular`, `tracks`, `releases`, `playlists`, `favourites`, `total_plays` |
| `album` | `id` | `album`, `tracks`, `total_duration_sec` |
| `playlist` | `id` | `playlist`, `tracks`, `total_duration_sec` |
| `followers` / `following` | `id` (profile) | profiles |
| `streamUrls` | `ids: string[]` (max 200) | `{ [trackId]: { url, expires_at } }`. Signed, 12 h. Ids you can't see are left out. |
| `recordPlay` | `id`, `client` | `{ counted }`. A repeat of the same track within 30 s isn't counted. |
| `report` | `target_type`, `target_id`, `reason`, `details`, `contact_email`, `good_faith`, `rights_owner`, `original_work` | `{ id }` |

## Signed-in users

| action | params |
|---|---|
| `me` | returns the profile plus `email`, `wave_role`, `is_admin`, `is_owner`, `can_publish`, `account_status`, `application` |
| `updateProfile` | `username`, `display_name`, `bio`, `genre`, `avatar_url`, `banner_url`, `favourites_public` (role fields are ignored) |
| `toggleLike` | `id` (track) returns `{ liked, like_count }` |
| `toggleFollow` | `id` (profile) returns `{ followed, follower_count }` |
| `toggleSaveAlbum` | `id` returns `{ saved }` |
| `library` | returns `playlists`, `liked_tracks`, `saved_albums`, `following`, `recently_played` |
| `createPlaylist` | `name`, `description`, `visibility`, `artwork_url`, `track_ids` |
| `updatePlaylist` | `id` plus any of `name`, `description`, `visibility`, `artwork_url`, `track_ids` (the new order) |
| `addToPlaylist` | `id`, `track_id` or `track_ids` |
| `removeFromPlaylist` | `id`, `track_id` |
| `deletePlaylist` | `id` |
| `applyMusician` | `artist_name`, `genre`, `bio`, `links`, `sample_url`, `message`, `rights_ack: true` |

## Musicians

| action | params |
|---|---|
| `studio` | returns `artist`, `tracks` (all statuses), `albums`, `stats` (including `plays_28d`, `top_tracks`) and `limits` |
| `createTrack` | `audio_uri` (from `waveUpload` kind=audio), `title`, `genre`, `description`, `release_date`, `lyrics`, `explicit`, `artwork_url`, `duration_sec`, `album_id`, `spotify_url`, `mode` (`draft`\|`public`\|`private`), `rights_confirmed: true` |
| `updateTrack` | `id` plus any of the fields above (including `mode` and a new `audio_uri`) |
| `deleteTrack` | `id` |
| `createAlbum` | `title`, `type` (`single`\|`ep`\|`album`), `artwork_url`, `description`, `release_date`, `genre`, `mode` |
| `updateAlbum` | `id` plus fields, and `track_ids` (the new order) |
| `deleteAlbum` | `id` |

Track `status` values: `draft`, `published` (public), `private` and `taken_down` (by moderation).

## Admin

`adminStats`, `adminUsers {q, role, status}`, `adminUser {id}`,
`adminSetRole {id, role}` (making or removing an admin requires the **owner**),
`adminSetStatus {id, status, reason}`, `adminSetMusicianSuspended {id, suspended}`,
`adminDeleteUser {id, confirm: username}`, `adminApplications {status}`,
`adminReviewApplication {id, decision: approve|reject, notes, decision_note}`,
`adminNoteApplication {id, notes}`, `adminTracks {q, status}`,
`adminSetTrackStatus {id, status, reason}`, `adminSetAlbumStatus`, `adminPlaylists`,
`adminSetPlaylistStatus {id, status: removed|active}`, `adminReports {status}`,
`adminUpdateReport {id, status, notes, action_taken, takedown}`, `adminLogs`,
`adminFeatured`, `adminFeature {item_type, item_id, section, position}`,
`adminUpdateFeatured`, `adminUnfeature {id}`, `adminSettings`, `adminUpdateSettings`,
`adminApkReleases`, `adminCreateApkRelease {version_name, version_code, file_url, file_size, release_notes, release_date, publish}`,
`adminPublishApk {id}` and `adminUnpublishApk {id}`.

## Uploads (`waveUpload`)

| kind | who | rules | `file_ref` |
|---|---|---|---|
| `audio` | musicians | `.mp3` with an ID3 or MPEG frame header, up to `max_upload_mb` | private file URI |
| `artwork` | musicians | JPEG, PNG or WebP, up to 10 MB | public URL |
| `avatar`, `banner`, `playlist` | users | JPEG, PNG or WebP, up to 10 MB | public URL |
| `apk` | admins | `.apk` with a ZIP header, up to 300 MB | public URL |

## Sign-in for non-browser clients

The Android app opens `{WAVE_SITE_URL}/AppAuth` in a Chrome Custom Tab. That page uses
Base44's own sign-in, which supports email and password, Google, verification and password
reset. Once the user is signed in, it redirects to `wave://auth?token=…`. The app stores the
token and sends it as `Authorization: Bearer`. Signing out clears it locally.
