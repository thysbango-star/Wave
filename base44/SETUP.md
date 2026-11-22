# Wave backend setup (Base44)

The Base44 app is Wave's single backend. The website runs inside Base44, and the Android app
in this repo calls the same backend functions over HTTPS.

## 1. Entities

Create each entity in `base44/entities/` in the Base44 dashboard (Data → Entities → New, or
ask the Base44 builder to "create these entities exactly as defined" and paste the JSON).

Set **every Wave entity's security rules to admin-only** for create, read, update and delete
(this matches the `rls` block in each file). Normal users never touch these tables directly.
All access goes through `waveApi`, which uses the service role after checking permissions.
This is what keeps private tracks private and stops anyone giving themselves a role.

## 2. Functions

Create two backend functions (Code → Functions) and paste in the files:

| Function | File |
|---|---|
| `waveApi` | `base44/functions/waveApi.ts` |
| `waveUpload` | `base44/functions/waveUpload.ts` |

## 3. Owner account (one-time provisioning)

1. In the Base44 dashboard, open Settings → Secrets and add `WAVE_OWNER_EMAIL` = the email you
   will sign in with.
2. Sign in to the Wave website (or the app) with that email.
3. On the first `waveApi` call, your profile becomes **owner + admin**. That happens only when
   no owner exists yet, so the step can never be reused by anyone else. There is no admin
   sign-up page, and the owner flag can't be set from any client.
4. After that, you can remove or change the secret. The owner flag is already stored.

As owner, you are the only person who can promote or demote administrators
(`adminSetRole` with `role: "admin"`).

## 4. Website

Paste `base44/BASE44_WEBSITE_PROMPT.md` into the Base44 builder. Make sure the **AppAuth**
page exists, because the Android app's sign-in depends on it.

## 5. Values the Android app needs

Put these in the repo's GitHub Actions secrets (Settings → Secrets and variables → Actions),
or in `wave.properties` for local builds:

| Key | Where to find it | Example |
|---|---|---|
| `BASE44_APP_ID` | the id in your Base44 app's URL and dashboard | `68f1c0ffee…` |
| `WAVE_SITE_URL` | your published Wave website URL, with no trailing slash | `https://wave.base44.app` |
| `BASE44_API_URL` | optional, default `https://base44.app` | |
| `WAVE_FUNCTIONS_URL` | optional override for the functions base URL (see below) | |

By default the app calls `{BASE44_API_URL}/api/apps/{BASE44_APP_ID}/functions/{name}`. That
is the URL the Base44 SDK uses for `functions.invoke`. If your app exposes functions at a
different URL (check the function's "Endpoint" in the Base44 dashboard), set
`WAVE_FUNCTIONS_URL` to everything before `/waveApi`.

## Things to check once in your Base44 dashboard

These depend on Base44 platform behaviour that couldn't be tested from here:

- [ ] **Security rules:** confirm the admin-only rules are active on all 15 entities.
- [ ] **Function endpoint URL:** confirm it matches the default above, or set `WAVE_FUNCTIONS_URL`.
- [ ] **Access token:** confirm the AppAuth page finds it (`base44_access_token` in localStorage).
- [ ] **Google sign-in:** enable it in Base44 auth settings if you want "Continue with Google".
- [ ] **Upload size:** Base44's upload size limit is at least your `max_upload_mb` setting (default 50 MB).
- [ ] **Large lists:** list limits. Search and analytics currently scan up to a few thousand rows
  in the function, which is fine at launch. Move them to indexed queries once the catalogue
  grows past that.
