# Spotify in Wave

Wave connects to Spotify with the **Authorization Code with PKCE** flow. There's no client
secret in the app or the website. Wave only **reads**: it lets you search Spotify and shows
your Liked Songs and playlists. Anything you pick **opens and plays in the Spotify app**.
Wave never plays, stores or proxies Spotify audio, and Spotify playback stays separate from
Wave's own player.

## 1. Create the Spotify app

1. Go to <https://developer.spotify.com/dashboard>, log in, and click **Create app**.
2. Name it "Wave" and give it a short description. Tick **Web API** and, for the Android
   app, also **Android**. The Android package is `app.wave.android`.
3. Add the **Redirect URI** exactly as written:

   | Client | Redirect URI |
   |---|---|
   | Android app | `http://127.0.0.1:43823/callback` |
   | Website (Base44, later) | `https://YOUR-WAVE-SITE/SpotifyCallback` |

   Spotify requires HTTPS redirects, except loopback addresses (`http://127.0.0.1:PORT/…`).
   `localhost`, wildcards and custom `app://` schemes aren't allowed. The Android app uses
   the loopback form. While you sign in, Wave listens on 127.0.0.1 on your own phone, takes
   the code from Spotify, and the page sends you back to the app. With PKCE, Spotify accepts
   any port for a loopback URI as long as the path (`/callback`) matches.
4. Save, then copy the **Client ID**. You don't need the Client Secret.

## 2. Plug in the Client ID

- **Android app:** in GitHub, open Settings → Secrets and variables → Actions → New
  repository secret, and add:
  - `SPOTIFY_CLIENT_ID`: your Client ID.
  - `SPOTIFY_REDIRECT_URI`: optional. It only needs setting if you use the HTTPS bounce
    below.

  Push to `main`, or re-run the workflow. The next `Wave.apk` will have Spotify switched on.
  The way in is **Profile → Spotify**, or the **Spotify** chip in Library.
- **Website:** paste the "Spotify" section from `base44/BASE44_WEBSITE_PROMPT.md` into
  Base44, and put the Client ID in the site's config. A Client ID isn't secret.

## 3. Spotify's access rules (important)

Spotify tightened Web API access in 2025–2026. A new app starts on the **Personal** tier
(formerly Development Mode):

- It's meant for personal, non-commercial use.
- The app owner needs **Spotify Premium**.
- Only a small number of Spotify accounts can connect, and each one has to be **added by
  email** on the app's **User Management** page in the dashboard. Anyone else gets a "Spotify
  refused access" message in Wave.
- Search returns at most **10 results per type**. Playlist songs are only returned for
  playlists the user **owns**. Followed playlists show with an "Open in Spotify" button
  instead.

Opening Spotify to every Wave user means applying for the **Business** tier
(<https://developer.spotify.com/business/apply>), which requires a registered business and
verification. Until then, treat Spotify in Wave as a feature for you and a few testers.

Branding: Spotify content in Wave is labelled "Spotify" and always links back to Spotify, as
Spotify's design guidelines ask. Before a public launch, swap the text badge for Spotify's
official logo assets from <https://developer.spotify.com/documentation/design>.

## Optional: HTTPS redirect through the website

Once the Wave website exists, you can use an HTTPS bounce instead of loopback:

1. Register `https://YOUR-WAVE-SITE/SpotifyAppCallback` in the Spotify dashboard.
2. Set the GitHub secret `SPOTIFY_REDIRECT_URI` to that same URL and rebuild.
3. Make sure the website has the **SpotifyAppCallback** page from the Base44 prompt. It
   forwards `?code=…&state=…` to `wave-spotify-login://callback`, and the app finishes
   sign-in as usual.

## How the flow works (Android)

`app/src/main/java/app/wave/android/data/Spotify.kt`:

1. `beginLogin()` makes a random `code_verifier` (86 characters) and its S256
   `code_challenge`, plus a random `state`. It saves the verifier and state in the app's
   private storage, which survives Android killing the app while you're in the browser. It
   then opens `accounts.spotify.com/authorize` in a Chrome Custom Tab. The scopes requested
   are `user-read-private user-library-read playlist-read-private
   playlist-read-collaborative`.
2. Spotify redirects to `http://127.0.0.1:<port>/callback?code=…&state=…`. Wave's
   short-lived listener on the phone receives it, shows a "Spotify connected" page, and
   links back to the app with `wave://spotify-done`.
3. Wave checks that `state` matches, then sends a form-encoded POST to `/api/token` with
   `grant_type=authorization_code`, `code`, `redirect_uri`, `client_id` and
   `code_verifier`.
4. The access token (1 hour) and refresh token are stored in the app's private storage. Wave
   refreshes automatically with `grant_type=refresh_token` and retries once after a 401.
   If the refresh fails, it asks you to connect again.
5. **Rate limits:** if Spotify returns 429 with reason `QUOTA_EXCEEDED`, Wave stops calling
   Spotify for an hour and never retries automatically. Any other 429 waits for the
   `Retry-After` time and retries up to three times. Responses are cached for 60 seconds
   to stay within quota.
6. The calls Wave makes are `GET /me`, `GET /search` (limit 10), `GET /me/tracks`,
   `GET /me/playlists` and `GET /playlists/{id}/items`.
