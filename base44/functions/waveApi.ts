// ─────────────────────────────────────────────────────────────────────────────
// Wave — shared platform API (Base44 backend function)
//
// ONE API for every Wave client: the Base44 website and the Android app.
// All catalogue / social / admin reads and writes go through this function,
// using the service role, after checking the caller's identity and role here,
// on the server. Wave entities are locked to admins at the RLS level so that
// nothing can be read or written around these checks.
//
// Call it with:  POST { "action": "<name>", ...params }
//   Website:  base44.functions.invoke('waveApi', { action: 'home' })
//   Android:  POST {BASE44_API}/api/apps/{APP_ID}/functions/waveApi
//             Authorization: Bearer <user access token>   (optional for public actions)
//
// Response:  { ok: true, data } or { ok: false, error } with an HTTP error status.
//
// Secrets (Base44 dashboard → Settings → Secrets):
//   WAVE_OWNER_EMAIL   the platform owner's sign-in email (one-time owner provisioning)
// ─────────────────────────────────────────────────────────────────────────────

import { createClientFromRequest } from 'npm:@base44/sdk';

const CORS: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, content-type, x-app-id',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};

class ApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}
const fail = (status: number, msg: string): never => {
  throw new ApiError(status, msg);
};
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...CORS, 'Content-Type': 'application/json' } });

const OWNER_EMAIL = (Deno.env.get('WAVE_OWNER_EMAIL') || '').toLowerCase().trim();
const SIGNED_URL_TTL = 12 * 60 * 60; // seconds

type Level = 'public' | 'user' | 'musician' | 'admin' | 'owner';
type Ctx = {
  base44: any;
  db: any;
  user: any | null;
  profile: any | null;
  isAdmin: boolean;
  isOwner: boolean;
  canPublish: boolean;
  settings: any;
};
type Handler = { level: Level; write?: boolean; fn: (ctx: Ctx, p: any) => Promise<unknown> };

// ── small utils ─────────────────────────────────────────────────────────────
const str = (v: unknown, max = 500): string => (typeof v === 'string' ? v.trim().slice(0, max) : '');
const optStr = (v: unknown, max = 500): string | null => {
  const s = str(v, max);
  return s ? s : null;
};
const bool = (v: unknown) => v === true || v === 'true';
const int = (v: unknown, def = 0) => {
  const n = Number(v);
  return Number.isFinite(n) ? Math.round(n) : def;
};
const lower = (s: unknown) => (typeof s === 'string' ? s.toLowerCase() : '');
const now = () => new Date().toISOString();
const isHttpUrl = (s: string | null) => !!s && /^https:\/\/[^\s]+$/i.test(s);
const uniq = <T,>(a: T[]) => Array.from(new Set(a));
const slug = (s: string) =>
  s.toLowerCase().replace(/[^a-z0-9_]+/g, '').slice(0, 20) || 'listener';

async function getMany(entity: any, ids: string[]): Promise<any[]> {
  const out = await Promise.all(uniq(ids.filter(Boolean)).map((id) => entity.get(id).catch(() => null)));
  return out.filter(Boolean);
}
function byIdOrder<T extends { id: string }>(rows: T[], ids: string[]): T[] {
  const m = new Map(rows.map((r) => [r.id, r]));
  return ids.map((id) => m.get(id)).filter(Boolean) as T[];
}

// ── settings ────────────────────────────────────────────────────────────────
const DEFAULT_SETTINGS = {
  key: 'global',
  announcement: '',
  uploads_enabled: true,
  applications_open: true,
  max_upload_mb: 50,
  spotify_links_enabled: true,
  registration_notice: '',
  content_policy: '',
  copyright_policy: '',
};
async function loadSettings(db: any) {
  const rows = await db.PlatformSettings.filter({ key: 'global' }, undefined, 1).catch(() => []);
  return { ...DEFAULT_SETTINGS, ...(rows[0] || {}) };
}

// ── profiles & roles ────────────────────────────────────────────────────────
async function uniqueUsername(db: any, base: string) {
  let candidate = base;
  for (let i = 0; i < 20; i++) {
    const taken = await db.WaveProfile.filter({ username: candidate }, undefined, 1);
    if (!taken.length) return candidate;
    candidate = `${base}${Math.floor(Math.random() * 9000 + 1000)}`;
  }
  return `${base}${Date.now()}`;
}

async function ensureProfile(db: any, user: any) {
  const found = await db.WaveProfile.filter({ user_id: user.id }, undefined, 1);
  let p = found[0];
  if (!p) {
    const email = lower(user.email);
    const username = await uniqueUsername(db, slug(email.split('@')[0] || 'listener'));
    p = await db.WaveProfile.create({
      user_id: user.id,
      email,
      username,
      display_name: str(user.full_name, 60) || username,
      wave_role: 'listener',
      account_status: 'active',
      is_artist: false,
      is_owner: false,
      musician_suspended: false,
      follower_count: 0,
      following_count: 0,
      favourites_public: true,
    });
    // Two first requests can race (e.g. the app loads `me` and `home` together).
    // Keep the oldest profile for this user and remove any duplicate.
    const all = await db.WaveProfile.filter({ user_id: user.id }, 'created_date', 10);
    if (all.length > 1) {
      p = all[0];
      await Promise.all(all.slice(1).map((d: any) => db.WaveProfile.delete(d.id).catch(() => null)));
    }
  }
  // One-time owner provisioning: the account whose email matches the
  // server-side WAVE_OWNER_EMAIL secret becomes owner — only while no owner
  // exists. After that this branch can never fire for anyone else.
  if (OWNER_EMAIL && lower(p.email) === OWNER_EMAIL && !p.is_owner) {
    const owners = await db.WaveProfile.filter({ is_owner: true }, undefined, 1);
    if (!owners.length) {
      const changes = { is_owner: true, wave_role: 'admin', is_artist: true, account_status: 'active' };
      await db.WaveProfile.update(p.id, changes);
      p = { ...p, ...changes };
      await db.ModerationLog.create({ admin_id: p.id, action: 'owner_initialised', target_type: 'user', target_id: p.id, note: 'Owner account provisioned from WAVE_OWNER_EMAIL' });
    }
  }
  return p;
}

async function makeCtx(base44: any): Promise<Ctx> {
  const db = base44.asServiceRole.entities;
  let user = null;
  try {
    user = await base44.auth.me();
  } catch (_) {
    user = null;
  }
  const settings = await loadSettings(db);
  let profile = null;
  if (user && user.id) profile = await ensureProfile(db, user);
  const isOwner = !!profile?.is_owner;
  const isAdmin = !!profile && (isOwner || profile.wave_role === 'admin' || user?.role === 'admin');
  const canPublish =
    !!profile && (isAdmin || (profile.wave_role === 'musician' && !profile.musician_suspended));
  return { base44, db, user, profile, isAdmin, isOwner, canPublish, settings };
}

function requireLevel(ctx: Ctx, level: Level, write: boolean) {
  if (level === 'public') return;
  if (!ctx.profile) fail(401, 'Please sign in to Wave.');
  if (ctx.profile.account_status === 'suspended' && !ctx.isOwner) {
    if (write || level !== 'user') fail(403, 'Your account is suspended.');
  }
  if (level === 'musician' && !ctx.canPublish)
    fail(403, 'Musician Studio is only available to approved Wave Musicians.');
  if (level === 'admin' && !ctx.isAdmin) fail(403, 'Admins only.');
  if (level === 'owner' && !ctx.isOwner) fail(403, 'Only the platform owner can do this.');
}

// ── public shapes (never leak storage URIs, emails or internal notes) ─────
function pubProfile(p: any, extra: any = {}) {
  if (!p) return null;
  return {
    id: p.id,
    username: p.username,
    display_name: p.display_name || p.username,
    avatar_url: p.avatar_url || null,
    banner_url: p.banner_url || null,
    bio: p.bio || '',
    genre: p.genre || null,
    is_musician: !!p.is_artist,
    follower_count: p.follower_count || 0,
    following_count: p.following_count || 0,
    created_date: p.created_date,
    ...extra,
  };
}
function pubTrack(t: any, ctx: Ctx, extra: any = {}) {
  const mine = !!ctx.profile && t.artist_id === ctx.profile.id;
  return {
    id: t.id,
    title: t.title,
    artist_id: t.artist_id,
    artist_name: t.artist_name,
    album_id: t.album_id || null,
    album_title: t.album_title || null,
    genre: t.genre || null,
    description: t.description || '',
    release_date: t.release_date || null,
    lyrics: t.lyrics || '',
    explicit: !!t.explicit,
    artwork_url: t.artwork_url || null,
    duration_sec: t.duration_sec || 0,
    play_count: t.play_count || 0,
    like_count: t.like_count || 0,
    published_at: t.published_at || null,
    spotify_url: ctx.settings.spotify_links_enabled ? t.spotify_url || null : null,
    // status is only revealed to the owner/admins
    status: mine || ctx.isAdmin ? t.status : undefined,
    takedown_reason: mine || ctx.isAdmin ? t.takedown_reason || null : undefined,
    is_owner: mine,
    ...extra,
  };
}
function pubAlbum(a: any, ctx: Ctx, extra: any = {}) {
  const mine = !!ctx.profile && a.artist_id === ctx.profile.id;
  return {
    id: a.id,
    title: a.title,
    type: a.type || 'album',
    artist_id: a.artist_id,
    artist_name: a.artist_name,
    artwork_url: a.artwork_url || null,
    description: a.description || '',
    release_date: a.release_date || null,
    genre: a.genre || null,
    published_at: a.published_at || null,
    track_count: (a.track_ids || []).length,
    spotify_url: ctx.settings.spotify_links_enabled ? a.spotify_url || null : null,
    status: mine || ctx.isAdmin ? a.status : undefined,
    is_owner: mine,
    ...extra,
  };
}
function pubPlaylist(pl: any, ctx: Ctx, extra: any = {}) {
  const mine = !!ctx.profile && pl.owner_id === ctx.profile.id;
  return {
    id: pl.id,
    name: pl.name,
    description: pl.description || '',
    artwork_url: pl.artwork_url || null,
    owner_id: pl.owner_id,
    owner_name: pl.owner_name,
    visibility: pl.visibility,
    track_count: (pl.track_ids || []).length,
    updated_date: pl.updated_date,
    is_owner: mine,
    ...extra,
  };
}

// ── visibility rules (the heart of private-content protection) ────────────
function canSeeTrack(ctx: Ctx, t: any) {
  if (!t) return false;
  if (t.status === 'published') return true;
  if (ctx.isAdmin) return true;
  return !!ctx.profile && t.artist_id === ctx.profile.id && t.status !== 'deleted';
}
function canSeeAlbum(ctx: Ctx, a: any) {
  if (!a) return false;
  if (a.status === 'published') return true;
  if (ctx.isAdmin) return true;
  return !!ctx.profile && a.artist_id === ctx.profile.id;
}
function canSeePlaylist(ctx: Ctx, pl: any) {
  if (!pl) return false;
  if (pl.visibility === 'public' && pl.status !== 'removed') return true;
  if (ctx.isAdmin) return true;
  return !!ctx.profile && pl.owner_id === ctx.profile.id;
}

async function visibleTracks(ctx: Ctx, ids: string[]) {
  const rows = await getMany(ctx.db.Track, ids);
  return byIdOrder(rows, ids).filter((t) => canSeeTrack(ctx, t));
}

async function likedSet(ctx: Ctx, trackIds: string[]): Promise<Set<string>> {
  if (!ctx.profile || !trackIds.length) return new Set();
  const likes = await ctx.db.Like.filter({ user_id: ctx.profile.id }, '-created_date', 2000);
  const want = new Set(trackIds);
  return new Set(likes.map((l: any) => l.track_id).filter((id: string) => want.has(id)));
}
async function decorateTracks(ctx: Ctx, tracks: any[]) {
  const liked = await likedSet(ctx, tracks.map((t) => t.id));
  return tracks.map((t) => pubTrack(t, ctx, { liked: liked.has(t.id) }));
}

const publishedTracks = (ctx: Ctx, sort = '-published_at', limit = 200) =>
  ctx.db.Track.filter({ status: 'published' }, sort, limit);
const publishedAlbums = (ctx: Ctx, sort = '-published_at', limit = 100) =>
  ctx.db.Album.filter({ status: 'published' }, sort, limit);
const activeArtists = async (ctx: Ctx, limit = 200) =>
  (await ctx.db.WaveProfile.filter({ is_artist: true }, '-follower_count', limit)).filter(
    (p: any) => p.account_status !== 'suspended',
  );

async function log(ctx: Ctx, action: string, target_type: string, target_id: string, note = '') {
  await ctx.db.ModerationLog.create({ admin_id: ctx.profile?.id, admin_name: ctx.profile?.display_name, action, target_type, target_id, note: note.slice(0, 2000) });
}

// ── trending (real plays only, last 7 days) ─────────────────────────────
async function trending(ctx: Ctx, limit = 20) {
  const since = Date.now() - 7 * 24 * 3600 * 1000;
  const events = await ctx.db.PlayEvent.list('-created_date', 5000);
  const counts = new Map<string, number>();
  for (const e of events) {
    if (new Date(e.created_date).getTime() < since) break;
    counts.set(e.track_id, (counts.get(e.track_id) || 0) + 1);
  }
  const ids = [...counts.entries()].sort((a, b) => b[1] - a[1]).slice(0, limit * 2).map(([id]) => id);
  const tracks = (await getMany(ctx.db.Track, ids)).filter((t) => t.status === 'published');
  return byIdOrder(tracks, ids).slice(0, limit).map((t) => ({ ...t, _weekly_plays: counts.get(t.id) || 0 }));
}

async function featured(ctx: Ctx) {
  const items = await ctx.db.FeaturedItem.filter({ active: true }, 'position', 100);
  const of = (type: string) => items.filter((i: any) => i.item_type === type).map((i: any) => i.item_id);
  const [tracks, artists, playlists, albums] = await Promise.all([
    getMany(ctx.db.Track, of('track')),
    getMany(ctx.db.WaveProfile, of('artist')),
    getMany(ctx.db.Playlist, of('playlist')),
    getMany(ctx.db.Album, of('album')),
  ]);
  return {
    tracks: byIdOrder(tracks, of('track')).filter((t) => t.status === 'published'),
    artists: byIdOrder(artists, of('artist')).filter((a) => a.is_artist && a.account_status !== 'suspended'),
    playlists: byIdOrder(playlists, of('playlist')).filter((p) => p.visibility === 'public' && p.status !== 'removed'),
    albums: byIdOrder(albums, of('album')).filter((a) => a.status === 'published'),
  };
}

async function recommended(ctx: Ctx, pool: any[], limit = 20) {
  if (ctx.profile) {
    const likes = await ctx.db.Like.filter({ user_id: ctx.profile.id }, '-created_date', 300);
    const likedIds = new Set(likes.map((l: any) => l.track_id));
    if (likedIds.size) {
      const likedTracks = pool.filter((t) => likedIds.has(t.id));
      const genres = new Set(likedTracks.map((t) => lower(t.genre)).filter(Boolean));
      const artists = new Set(likedTracks.map((t) => t.artist_id));
      const scored = pool
        .filter((t) => !likedIds.has(t.id))
        .map((t) => ({ t, s: (genres.has(lower(t.genre)) ? 2 : 0) + (artists.has(t.artist_id) ? 1 : 0) + Math.log10(1 + (t.play_count || 0)) / 3 }))
        .filter((x) => x.s > 0)
        .sort((a, b) => b.s - a.s)
        .slice(0, limit)
        .map((x) => x.t);
      if (scored.length) return scored;
    }
  }
  return [...pool].sort((a, b) => (b.play_count || 0) - (a.play_count || 0)).slice(0, limit);
}

async function recentlyPlayed(ctx: Ctx, limit = 20) {
  if (!ctx.profile) return [];
  const ev = await ctx.db.PlayEvent.filter({ user_id: ctx.profile.id }, '-created_date', 200);
  const ids = uniq(ev.map((e: any) => e.track_id)).slice(0, limit) as string[];
  return visibleTracks(ctx, ids);
}

async function currentApk(ctx: Ctx) {
  const rows = await ctx.db.ApkRelease.filter({ is_current: true, status: 'published' }, '-created_date', 1);
  const r = rows[0];
  if (!r || !r.file_url) return null;
  return {
    id: r.id,
    version_name: r.version_name,
    version_code: r.version_code || 0,
    file_url: r.file_url,
    file_size: r.file_size || null,
    release_notes: r.release_notes || '',
    release_date: r.release_date || r.created_date,
    min_android: r.min_android || '8.0',
  };
}

// ═════════════════════════════════════════════════════════════════════════
// HANDLERS
// ═════════════════════════════════════════════════════════════════════════
const H: Record<string, Handler> = {};

// ── platform ──────────────────────────────────────────────────────────────
H.settings = {
  level: 'public',
  fn: async (ctx) => {
    const s = ctx.settings;
    return {
      announcement: s.announcement || '',
      uploads_enabled: !!s.uploads_enabled,
      applications_open: !!s.applications_open,
      max_upload_mb: s.max_upload_mb,
      spotify_links_enabled: !!s.spotify_links_enabled,
      content_policy: s.content_policy || '',
      copyright_policy: s.copyright_policy || '',
      apk: await currentApk(ctx),
    };
  },
};
H.apkCurrent = { level: 'public', fn: async (ctx) => currentApk(ctx) };

// ── account ───────────────────────────────────────────────────────────────
H.me = {
  level: 'user',
  fn: async (ctx) => {
    const p = ctx.profile;
    const apps = await ctx.db.MusicianApplication.filter({ user_id: p.id }, '-created_date', 1);
    return {
      ...pubProfile(p),
      email: p.email,
      wave_role: ctx.isAdmin ? 'admin' : p.wave_role,
      account_status: p.account_status,
      is_admin: ctx.isAdmin,
      is_owner: ctx.isOwner,
      can_publish: ctx.canPublish,
      musician_suspended: !!p.musician_suspended,
      favourites_public: p.favourites_public !== false,
      application: apps[0]
        ? { id: apps[0].id, status: apps[0].status, artist_name: apps[0].artist_name, created_date: apps[0].created_date, decision_note: apps[0].decision_note || '' }
        : null,
    };
  },
};

H.updateProfile = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const changes: any = {};
    if (p.username !== undefined) {
      const u = str(p.username, 30).toLowerCase();
      if (!/^[a-z0-9_]{3,30}$/.test(u)) fail(400, 'Usernames are 3–30 letters, numbers or underscores.');
      if (u !== ctx.profile.username) {
        const taken = await ctx.db.WaveProfile.filter({ username: u }, undefined, 1);
        if (taken.length) fail(409, 'That username is taken.');
      }
      changes.username = u;
    }
    if (p.display_name !== undefined) {
      const d = str(p.display_name, 60);
      if (!d) fail(400, 'Display name is required.');
      changes.display_name = d;
    }
    if (p.bio !== undefined) changes.bio = str(p.bio, 1000);
    if (p.genre !== undefined) changes.genre = optStr(p.genre, 40);
    for (const k of ['avatar_url', 'banner_url']) {
      if (p[k] !== undefined) {
        const v = optStr(p[k], 1000);
        if (v && !isHttpUrl(v)) fail(400, 'Images must be uploaded to Wave first.');
        changes[k] = v;
      }
    }
    if (p.favourites_public !== undefined) changes.favourites_public = bool(p.favourites_public);
    // wave_role / is_owner / account_status / is_artist are NEVER accepted here.
    await ctx.db.WaveProfile.update(ctx.profile.id, changes);
    if (changes.display_name && ctx.profile.is_artist) {
      // keep denormalised artist names fresh
      const mine = await ctx.db.Track.filter({ artist_id: ctx.profile.id }, undefined, 1000);
      await Promise.all(mine.map((t: any) => ctx.db.Track.update(t.id, { artist_name: changes.display_name })));
      const albums = await ctx.db.Album.filter({ artist_id: ctx.profile.id }, undefined, 500);
      await Promise.all(albums.map((a: any) => ctx.db.Album.update(a.id, { artist_name: changes.display_name })));
    }
    return pubProfile({ ...ctx.profile, ...changes });
  },
};

// ── catalogue: home / discover / search ──────────────────────────────────
H.home = {
  level: 'public',
  fn: async (ctx) => {
    const [pool, albums, feat, trend, artists, playlistsRaw, recent] = await Promise.all([
      publishedTracks(ctx, '-published_at', 300),
      publishedAlbums(ctx, '-published_at', 30),
      featured(ctx),
      trending(ctx, 20),
      activeArtists(ctx, 30),
      ctx.db.Playlist.filter({ visibility: 'public' }, '-updated_date', 60),
      recentlyPlayed(ctx, 20),
    ]);
    const rec = await recommended(ctx, pool, 20);
    const allShown = [...pool, ...feat.tracks, ...trend, ...rec, ...recent];
    const liked = await likedSet(ctx, allShown.map((t) => t.id));
    const T = (t: any) => pubTrack(t, ctx, { liked: liked.has(t.id), weekly_plays: t._weekly_plays });
    const publicPlaylists = playlistsRaw.filter((p: any) => p.status !== 'removed' && (p.track_ids || []).length > 0);
    const genres = uniq(pool.map((t: any) => t.genre).filter(Boolean)).slice(0, 24);
    return {
      announcement: ctx.settings.announcement || '',
      featured_tracks: feat.tracks.map(T),
      featured_artists: (feat.artists.length ? feat.artists : artists.slice(0, 12)).map((a: any) => pubProfile(a)),
      featured_playlists: feat.playlists.map((p: any) => pubPlaylist(p, ctx)),
      featured_albums: feat.albums.map((a: any) => pubAlbum(a, ctx)),
      trending: trend.map(T),
      recent: pool.slice(0, 20).map(T),
      new_releases: albums.slice(0, 20).map((a: any) => pubAlbum(a, ctx)),
      playlists: publicPlaylists.slice(0, 20).map((p: any) => pubPlaylist(p, ctx)),
      recommended: rec.map(T),
      recently_played: recent.map(T),
      genres,
      apk: await currentApk(ctx),
    };
  },
};

H.genre = {
  level: 'public',
  fn: async (ctx, p) => {
    const g = lower(str(p.genre, 40));
    const pool = await publishedTracks(ctx, '-published_at', 500);
    const tracks = pool.filter((t: any) => lower(t.genre) === g);
    const albums = (await publishedAlbums(ctx, '-published_at', 200)).filter((a: any) => lower(a.genre) === g);
    return { genre: str(p.genre, 40), tracks: await decorateTracks(ctx, tracks.slice(0, 100)), albums: albums.map((a: any) => pubAlbum(a, ctx)) };
  },
};

H.search = {
  level: 'public',
  fn: async (ctx, p) => {
    const q = lower(str(p.q, 100));
    const type = str(p.type, 20) || 'all';
    if (q.length < 1) return { tracks: [], artists: [], albums: [], playlists: [], genres: [] };
    const words = q.split(/\s+/).filter(Boolean);
    const hit = (...fields: unknown[]) => {
      const hay = fields.map(lower).join(' ');
      return words.every((w) => hay.includes(w));
    };
    const want = (k: string) => type === 'all' || type === k;
    const [pool, albums, artists, playlists] = await Promise.all([
      want('tracks') || want('genres') ? publishedTracks(ctx, '-play_count', 1000) : [],
      want('albums') ? publishedAlbums(ctx, '-published_at', 500) : [],
      want('artists') ? activeArtists(ctx, 500) : [],
      want('playlists') ? ctx.db.Playlist.filter({ visibility: 'public' }, '-updated_date', 500) : [],
    ]);
    const tracks = pool.filter((t: any) => hit(t.title, t.artist_name, t.album_title, t.genre)).slice(0, 50);
    return {
      tracks: await decorateTracks(ctx, tracks),
      artists: artists.filter((a: any) => hit(a.display_name, a.username, a.genre)).slice(0, 20).map((a: any) => pubProfile(a)),
      albums: albums.filter((a: any) => hit(a.title, a.artist_name, a.genre)).slice(0, 20).map((a: any) => pubAlbum(a, ctx)),
      playlists: playlists
        .filter((pl: any) => pl.status !== 'removed' && (pl.track_ids || []).length && hit(pl.name, pl.description, pl.owner_name))
        .slice(0, 20)
        .map((pl: any) => pubPlaylist(pl, ctx)),
      genres: uniq(pool.map((t: any) => t.genre).filter((g: any) => g && lower(g).includes(q))).slice(0, 10),
    };
  },
};

H.suggest = {
  level: 'public',
  fn: async (ctx, p) => {
    const q = lower(str(p.q, 60));
    if (!q) return [];
    const [pool, artists] = await Promise.all([publishedTracks(ctx, '-play_count', 500), activeArtists(ctx, 300)]);
    const out: string[] = [];
    for (const a of artists) if (lower(a.display_name).startsWith(q)) out.push(a.display_name);
    for (const t of pool) if (lower(t.title).startsWith(q)) out.push(t.title);
    for (const t of pool) if (t.genre && lower(t.genre).startsWith(q)) out.push(t.genre);
    return uniq(out).slice(0, 8);
  },
};

// ── catalogue: single items ──────────────────────────────────────────────
H.track = {
  level: 'public',
  fn: async (ctx, p) => {
    const t = await ctx.db.Track.get(str(p.id, 64)).catch(() => null);
    if (!canSeeTrack(ctx, t)) fail(404, 'Track not found.');
    const [artist, album, more] = await Promise.all([
      ctx.db.WaveProfile.get(t.artist_id).catch(() => null),
      t.album_id ? ctx.db.Album.get(t.album_id).catch(() => null) : null,
      ctx.db.Track.filter({ artist_id: t.artist_id, status: 'published' }, '-play_count', 11),
    ]);
    const [track] = await decorateTracks(ctx, [t]);
    return {
      track,
      artist: pubProfile(artist),
      album: album && canSeeAlbum(ctx, album) ? pubAlbum(album, ctx) : null,
      more_by_artist: await decorateTracks(ctx, more.filter((x: any) => x.id !== t.id).slice(0, 10)),
    };
  },
};

H.artist = {
  level: 'public',
  fn: async (ctx, p) => {
    let a = null;
    if (p.id) a = await ctx.db.WaveProfile.get(str(p.id, 64)).catch(() => null);
    else if (p.username) a = (await ctx.db.WaveProfile.filter({ username: lower(str(p.username, 30)) }, undefined, 1))[0];
    if (!a || (a.account_status === 'suspended' && !ctx.isAdmin)) fail(404, 'Profile not found.');
    const self = ctx.profile?.id === a.id;
    const [tracks, albums, playlists, followRow, likes] = await Promise.all([
      a.is_artist ? ctx.db.Track.filter({ artist_id: a.id, status: 'published' }, '-play_count', 100) : [],
      a.is_artist ? ctx.db.Album.filter({ artist_id: a.id, status: 'published' }, '-release_date', 100) : [],
      ctx.db.Playlist.filter({ owner_id: a.id, visibility: 'public' }, '-updated_date', 50),
      ctx.profile ? ctx.db.Follow.filter({ follower_id: ctx.profile.id, artist_id: a.id }, undefined, 1) : [],
      a.favourites_public !== false || self ? ctx.db.Like.filter({ user_id: a.id }, '-created_date', 30) : [],
    ]);
    const favs = await visibleTracks(ctx, likes.map((l: any) => l.track_id));
    return {
      artist: pubProfile(a, { followed: followRow.length > 0, is_self: self }),
      popular: await decorateTracks(ctx, tracks.slice(0, 10)),
      tracks: await decorateTracks(ctx, tracks),
      releases: albums.map((x: any) => pubAlbum(x, ctx)),
      playlists: playlists.filter((x: any) => x.status !== 'removed').map((x: any) => pubPlaylist(x, ctx)),
      favourites: await decorateTracks(ctx, favs.filter((t) => t.status === 'published').slice(0, 20)),
      total_plays: tracks.reduce((s: number, t: any) => s + (t.play_count || 0), 0),
    };
  },
};

H.album = {
  level: 'public',
  fn: async (ctx, p) => {
    const a = await ctx.db.Album.get(str(p.id, 64)).catch(() => null);
    if (!canSeeAlbum(ctx, a)) fail(404, 'Album not found.');
    const tracks = await visibleTracks(ctx, a.track_ids || []);
    const saved = ctx.profile ? await ctx.db.SavedAlbum.filter({ user_id: ctx.profile.id, album_id: a.id }, undefined, 1) : [];
    return {
      album: pubAlbum(a, ctx, { saved: saved.length > 0, track_count: tracks.length }),
      tracks: await decorateTracks(ctx, tracks),
      total_duration_sec: tracks.reduce((s, t) => s + (t.duration_sec || 0), 0),
    };
  },
};

H.playlist = {
  level: 'public',
  fn: async (ctx, p) => {
    const pl = await ctx.db.Playlist.get(str(p.id, 64)).catch(() => null);
    if (!canSeePlaylist(ctx, pl)) fail(404, 'Playlist not found.');
    // Each track is checked against the VIEWER's rights — a private track in a
    // public playlist is invisible (and unplayable) to everyone but its owner.
    const tracks = await visibleTracks(ctx, pl.track_ids || []);
    return {
      playlist: pubPlaylist(pl, ctx, { track_count: tracks.length }),
      tracks: await decorateTracks(ctx, tracks),
      total_duration_sec: tracks.reduce((s, t) => s + (t.duration_sec || 0), 0),
    };
  },
};

H.followers = {
  level: 'public',
  fn: async (ctx, p) => {
    const rows = await ctx.db.Follow.filter({ artist_id: str(p.id, 64) }, '-created_date', 500);
    const ps = await getMany(ctx.db.WaveProfile, rows.map((r: any) => r.follower_id));
    return ps.filter((x) => x.account_status !== 'suspended').map((x) => pubProfile(x));
  },
};
H.following = {
  level: 'public',
  fn: async (ctx, p) => {
    const rows = await ctx.db.Follow.filter({ follower_id: str(p.id, 64) }, '-created_date', 500);
    const ps = await getMany(ctx.db.WaveProfile, rows.map((r: any) => r.artist_id));
    return ps.filter((x) => x.account_status !== 'suspended').map((x) => pubProfile(x));
  },
};

// ── playback ──────────────────────────────────────────────────────────────
// Audio files live in PRIVATE storage. The only way to play one is a
// short-lived signed URL issued here after a permission check — so guessed
// URLs, unpublished tracks and private tracks can never be streamed.
H.streamUrls = {
  level: 'public',
  fn: async (ctx, p) => {
    const ids = (Array.isArray(p.ids) ? p.ids : []).map((x: unknown) => str(x, 64)).slice(0, 200);
    const tracks = await visibleTracks(ctx, ids);
    const out: Record<string, { url: string; expires_at: string }> = {};
    await Promise.all(
      tracks.map(async (t) => {
        if (!t.audio_uri) return;
        const r = await ctx.base44.asServiceRole.integrations.Core.CreateFileSignedUrl({ file_uri: t.audio_uri, expires_in: SIGNED_URL_TTL });
        if (r?.signed_url) out[t.id] = { url: r.signed_url, expires_at: new Date(Date.now() + SIGNED_URL_TTL * 1000).toISOString() };
      }),
    );
    return out;
  },
};

H.recordPlay = {
  level: 'public',
  fn: async (ctx, p) => {
    const t = await ctx.db.Track.get(str(p.id, 64)).catch(() => null);
    if (!canSeeTrack(ctx, t)) fail(404, 'Track not found.');
    if (ctx.profile) {
      const last = await ctx.db.PlayEvent.filter({ user_id: ctx.profile.id }, '-created_date', 1);
      if (last[0] && last[0].track_id === t.id && Date.now() - new Date(last[0].created_date).getTime() < 30_000) return { counted: false };
    }
    await ctx.db.PlayEvent.create({ track_id: t.id, artist_id: t.artist_id, user_id: ctx.profile?.id || null, client: str(p.client, 20) || 'web' });
    await ctx.db.Track.update(t.id, { play_count: (t.play_count || 0) + 1 });
    return { counted: true };
  },
};

// ── social ────────────────────────────────────────────────────────────────
H.toggleLike = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const t = await ctx.db.Track.get(str(p.id, 64)).catch(() => null);
    if (!canSeeTrack(ctx, t)) fail(404, 'Track not found.');
    const rows = await ctx.db.Like.filter({ user_id: ctx.profile.id, track_id: t.id }, undefined, 5);
    let liked: boolean;
    if (rows.length) {
      await Promise.all(rows.map((r: any) => ctx.db.Like.delete(r.id)));
      liked = false;
    } else {
      await ctx.db.Like.create({ user_id: ctx.profile.id, track_id: t.id });
      liked = true;
    }
    const like_count = Math.max(0, (t.like_count || 0) + (liked ? 1 : -rows.length));
    await ctx.db.Track.update(t.id, { like_count });
    return { liked, like_count };
  },
};

H.toggleFollow = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const a = await ctx.db.WaveProfile.get(str(p.id, 64)).catch(() => null);
    if (!a || a.account_status === 'suspended') fail(404, 'Profile not found.');
    if (a.id === ctx.profile.id) fail(400, "You can't follow yourself.");
    const rows = await ctx.db.Follow.filter({ follower_id: ctx.profile.id, artist_id: a.id }, undefined, 5);
    let followed: boolean;
    if (rows.length) {
      await Promise.all(rows.map((r: any) => ctx.db.Follow.delete(r.id)));
      followed = false;
    } else {
      await ctx.db.Follow.create({ follower_id: ctx.profile.id, artist_id: a.id });
      followed = true;
    }
    const delta = followed ? 1 : -rows.length;
    const follower_count = Math.max(0, (a.follower_count || 0) + delta);
    await ctx.db.WaveProfile.update(a.id, { follower_count });
    await ctx.db.WaveProfile.update(ctx.profile.id, { following_count: Math.max(0, (ctx.profile.following_count || 0) + delta) });
    return { followed, follower_count };
  },
};

H.toggleSaveAlbum = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const a = await ctx.db.Album.get(str(p.id, 64)).catch(() => null);
    if (!canSeeAlbum(ctx, a)) fail(404, 'Album not found.');
    const rows = await ctx.db.SavedAlbum.filter({ user_id: ctx.profile.id, album_id: a.id }, undefined, 5);
    if (rows.length) {
      await Promise.all(rows.map((r: any) => ctx.db.SavedAlbum.delete(r.id)));
      return { saved: false };
    }
    await ctx.db.SavedAlbum.create({ user_id: ctx.profile.id, album_id: a.id });
    return { saved: true };
  },
};

H.library = {
  level: 'user',
  fn: async (ctx) => {
    const me = ctx.profile.id;
    const [playlists, likes, saved, follows, recent] = await Promise.all([
      ctx.db.Playlist.filter({ owner_id: me }, '-updated_date', 200),
      ctx.db.Like.filter({ user_id: me }, '-created_date', 1000),
      ctx.db.SavedAlbum.filter({ user_id: me }, '-created_date', 300),
      ctx.db.Follow.filter({ follower_id: me }, '-created_date', 500),
      recentlyPlayed(ctx, 30),
    ]);
    const [liked, albums, artists] = await Promise.all([
      visibleTracks(ctx, likes.map((l: any) => l.track_id)),
      getMany(ctx.db.Album, saved.map((s: any) => s.album_id)),
      getMany(ctx.db.WaveProfile, follows.map((f: any) => f.artist_id)),
    ]);
    return {
      playlists: playlists.filter((x: any) => x.status !== 'removed').map((x: any) => pubPlaylist(x, ctx)),
      liked_tracks: liked.map((t) => pubTrack(t, ctx, { liked: true })),
      saved_albums: albums.filter((a) => canSeeAlbum(ctx, a)).map((a) => pubAlbum(a, ctx, { saved: true })),
      following: artists.filter((a) => a.account_status !== 'suspended').map((a) => pubProfile(a, { followed: true })),
      recently_played: await decorateTracks(ctx, recent),
    };
  },
};

// ── playlists ─────────────────────────────────────────────────────────────
async function ownPlaylist(ctx: Ctx, id: string) {
  const pl = await ctx.db.Playlist.get(str(id, 64)).catch(() => null);
  if (!pl || (pl.owner_id !== ctx.profile.id && !ctx.isAdmin)) fail(404, 'Playlist not found.');
  return pl;
}
H.createPlaylist = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const name = str(p.name, 100);
    if (!name) fail(400, 'Give your playlist a name.');
    const artwork = optStr(p.artwork_url, 1000);
    if (artwork && !isHttpUrl(artwork)) fail(400, 'Invalid artwork.');
    const initial = (Array.isArray(p.track_ids) ? p.track_ids : []).map((x: unknown) => str(x, 64));
    const ok = (await visibleTracks(ctx, initial)).map((t) => t.id);
    const pl = await ctx.db.Playlist.create({
      name,
      description: str(p.description, 1000),
      artwork_url: artwork,
      owner_id: ctx.profile.id,
      owner_name: ctx.profile.display_name,
      visibility: p.visibility === 'public' ? 'public' : 'private',
      status: 'active',
      track_ids: ok,
    });
    return pubPlaylist(pl, ctx);
  },
};
H.updatePlaylist = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const pl = await ownPlaylist(ctx, p.id);
    const c: any = {};
    if (p.name !== undefined) {
      c.name = str(p.name, 100);
      if (!c.name) fail(400, 'Name is required.');
    }
    if (p.description !== undefined) c.description = str(p.description, 1000);
    if (p.visibility !== undefined) c.visibility = p.visibility === 'public' ? 'public' : 'private';
    if (p.artwork_url !== undefined) {
      c.artwork_url = optStr(p.artwork_url, 1000);
      if (c.artwork_url && !isHttpUrl(c.artwork_url)) fail(400, 'Invalid artwork.');
    }
    if (Array.isArray(p.track_ids)) {
      // reorder / bulk edit: only keep tracks this user may see
      const ids = p.track_ids.map((x: unknown) => str(x, 64)).slice(0, 2000);
      c.track_ids = (await visibleTracks(ctx, ids)).map((t) => t.id);
      // preserve tracks that exist but the editor can't currently see (e.g. taken down)
      const hidden = (pl.track_ids || []).filter((id: string) => ids.includes(id) && !c.track_ids.includes(id));
      if (hidden.length) c.track_ids = ids.filter((id: string) => c.track_ids.includes(id) || hidden.includes(id));
    }
    await ctx.db.Playlist.update(pl.id, c);
    return pubPlaylist({ ...pl, ...c }, ctx);
  },
};
H.addToPlaylist = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const pl = await ownPlaylist(ctx, p.id);
    const ids = (Array.isArray(p.track_ids) ? p.track_ids : [p.track_id]).map((x: unknown) => str(x, 64));
    const ok = (await visibleTracks(ctx, ids)).map((t) => t.id);
    if (!ok.length) fail(404, 'Track not found.');
    const track_ids = [...(pl.track_ids || []), ...ok.filter((id) => !(pl.track_ids || []).includes(id))];
    await ctx.db.Playlist.update(pl.id, { track_ids });
    return pubPlaylist({ ...pl, track_ids }, ctx);
  },
};
H.removeFromPlaylist = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const pl = await ownPlaylist(ctx, p.id);
    const rm = str(p.track_id, 64);
    const track_ids = (pl.track_ids || []).filter((id: string) => id !== rm);
    await ctx.db.Playlist.update(pl.id, { track_ids });
    return pubPlaylist({ ...pl, track_ids }, ctx);
  },
};
H.deletePlaylist = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    const pl = await ownPlaylist(ctx, p.id);
    await ctx.db.Playlist.delete(pl.id);
    return { deleted: true };
  },
};

// ── musician applications ────────────────────────────────────────────────
H.applyMusician = {
  level: 'user',
  write: true,
  fn: async (ctx, p) => {
    if (!ctx.settings.applications_open) fail(403, 'Musician applications are closed right now.');
    if (ctx.canPublish) fail(400, 'You already have Musician access.');
    const pending = await ctx.db.MusicianApplication.filter({ user_id: ctx.profile.id, status: 'pending' }, undefined, 1);
    if (pending.length) fail(409, 'Your application is already being reviewed.');
    const artist_name = str(p.artist_name, 60);
    if (!artist_name) fail(400, 'Artist name is required.');
    if (!bool(p.rights_ack)) fail(400, 'Please confirm you will only upload music you own or are licensed to distribute.');
    const a = await ctx.db.MusicianApplication.create({
      user_id: ctx.profile.id,
      email: ctx.profile.email,
      username: ctx.profile.username,
      artist_name,
      genre: str(p.genre, 40),
      bio: str(p.bio, 2000),
      links: str(p.links, 1000),
      sample_url: optStr(p.sample_url, 1000),
      message: str(p.message, 2000),
      status: 'pending',
      rights_ack: true,
    });
    return { id: a.id, status: a.status };
  },
};

// ── Musician Studio ──────────────────────────────────────────────────────
async function verifyUpload(ctx: Ctx, uri: string, kind: string) {
  const rows = await ctx.db.Upload.filter({ file_ref: uri }, undefined, 1);
  const u = rows[0];
  if (!u || u.kind !== kind || (u.owner_id !== ctx.profile.id && !ctx.isAdmin)) fail(400, 'Upload not found — please upload the file again.');
  return u;
}
const modeToStatus = (m: unknown) => (m === 'public' ? 'published' : m === 'private' ? 'private' : 'draft');

async function ownTrack(ctx: Ctx, id: string) {
  const t = await ctx.db.Track.get(str(id, 64)).catch(() => null);
  if (!t || (t.artist_id !== ctx.profile.id && !ctx.isAdmin)) fail(404, 'Track not found.');
  return t;
}
async function ownAlbum(ctx: Ctx, id: string) {
  const a = await ctx.db.Album.get(str(id, 64)).catch(() => null);
  if (!a || (a.artist_id !== ctx.profile.id && !ctx.isAdmin)) fail(404, 'Album not found.');
  return a;
}
function trackFields(p: any) {
  const c: any = {};
  if (p.title !== undefined) c.title = str(p.title, 120);
  if (p.genre !== undefined) c.genre = optStr(p.genre, 40);
  if (p.description !== undefined) c.description = str(p.description, 3000);
  if (p.release_date !== undefined) c.release_date = optStr(p.release_date, 10);
  if (p.lyrics !== undefined) c.lyrics = str(p.lyrics, 20000);
  if (p.explicit !== undefined) c.explicit = bool(p.explicit);
  if (p.spotify_url !== undefined) {
    c.spotify_url = optStr(p.spotify_url, 300);
    if (c.spotify_url && !/^https:\/\/open\.spotify\.com\//.test(c.spotify_url)) fail(400, 'Spotify links must start with https://open.spotify.com/');
  }
  if (p.artwork_url !== undefined) {
    c.artwork_url = optStr(p.artwork_url, 1000);
    if (c.artwork_url && !isHttpUrl(c.artwork_url)) fail(400, 'Invalid artwork.');
  }
  return c;
}
async function attachToAlbum(ctx: Ctx, track: any, albumId: string | null) {
  // remove from previous album
  if (track.album_id && track.album_id !== albumId) {
    const old = await ctx.db.Album.get(track.album_id).catch(() => null);
    if (old) await ctx.db.Album.update(old.id, { track_ids: (old.track_ids || []).filter((x: string) => x !== track.id) });
  }
  if (!albumId) return { album_id: null, album_title: null };
  const a = await ownAlbum(ctx, albumId);
  if (a.artist_id !== track.artist_id) fail(400, 'That album belongs to another artist.');
  if (!(a.track_ids || []).includes(track.id)) await ctx.db.Album.update(a.id, { track_ids: [...(a.track_ids || []), track.id] });
  return { album_id: a.id, album_title: a.title };
}

H.studio = {
  level: 'musician',
  fn: async (ctx) => {
    const me = ctx.profile.id;
    const [tracks, albums, plays] = await Promise.all([
      ctx.db.Track.filter({ artist_id: me }, '-created_date', 1000),
      ctx.db.Album.filter({ artist_id: me }, '-created_date', 300),
      ctx.db.PlayEvent.filter({ artist_id: me }, '-created_date', 5000),
    ]);
    const live = tracks.filter((t: any) => t.status !== 'deleted');
    // plays per day, last 28 days (real PlayEvents only)
    const days: { date: string; plays: number }[] = [];
    const today = new Date();
    for (let i = 27; i >= 0; i--) {
      const d = new Date(today.getTime() - i * 86400000).toISOString().slice(0, 10);
      days.push({ date: d, plays: 0 });
    }
    const idx = new Map(days.map((d, i) => [d.date, i]));
    for (const e of plays) {
      const k = String(e.created_date).slice(0, 10);
      const i = idx.get(k);
      if (i !== undefined) days[i].plays++;
    }
    return {
      artist: pubProfile(ctx.profile),
      tracks: live.map((t: any) => pubTrack(t, ctx)),
      albums: albums.map((a: any) => pubAlbum(a, ctx, { track_ids: a.track_ids || [] })),
      stats: {
        total_plays: live.reduce((s: number, t: any) => s + (t.play_count || 0), 0),
        total_likes: live.reduce((s: number, t: any) => s + (t.like_count || 0), 0),
        followers: ctx.profile.follower_count || 0,
        published: live.filter((t: any) => t.status === 'published').length,
        private: live.filter((t: any) => t.status === 'private').length,
        drafts: live.filter((t: any) => t.status === 'draft').length,
        taken_down: live.filter((t: any) => t.status === 'taken_down').length,
        plays_28d: days,
        top_tracks: [...live].sort((a: any, b: any) => (b.play_count || 0) - (a.play_count || 0)).slice(0, 5).map((t: any) => pubTrack(t, ctx)),
      },
      limits: { uploads_enabled: !!ctx.settings.uploads_enabled, max_upload_mb: ctx.settings.max_upload_mb },
    };
  },
};

H.createTrack = {
  level: 'musician',
  write: true,
  fn: async (ctx, p) => {
    if (!ctx.settings.uploads_enabled && !ctx.isAdmin) fail(403, 'Uploads are paused right now.');
    if (!bool(p.rights_confirmed)) fail(400, 'Please confirm you own or have permission to distribute this audio.');
    const audio_uri = str(p.audio_uri, 1000);
    if (!audio_uri) fail(400, 'Upload an MP3 first.');
    const up = await verifyUpload(ctx, audio_uri, 'audio');
    const c = trackFields(p);
    if (!c.title) fail(400, 'Song title is required.');
    const status = modeToStatus(p.mode);
    const t = await ctx.db.Track.create({
      ...c,
      artist_id: ctx.profile.id,
      artist_name: ctx.profile.display_name,
      owner_email: ctx.profile.email,
      audio_uri,
      file_size: up.size || int(p.file_size),
      duration_sec: Math.max(0, int(p.duration_sec)),
      status,
      published_at: status === 'published' ? now() : null,
      play_count: 0,
      like_count: 0,
      rights_confirmed: true,
      rights_confirmed_at: now(),
    });
    if (!ctx.profile.is_artist) await ctx.db.WaveProfile.update(ctx.profile.id, { is_artist: true });
    await ctx.db.Upload.update(up.id, { used_by: t.id });
    if (p.album_id) {
      const a = await attachToAlbum(ctx, t, str(p.album_id, 64));
      await ctx.db.Track.update(t.id, a);
      Object.assign(t, a);
    }
    return pubTrack(t, ctx);
  },
};

H.updateTrack = {
  level: 'musician',
  write: true,
  fn: async (ctx, p) => {
    const t = await ownTrack(ctx, p.id);
    if (t.status === 'taken_down' && !ctx.isAdmin) fail(403, 'This track was taken down by Wave moderation. Contact support.');
    const c = trackFields(p);
    if (c.title !== undefined && !c.title) fail(400, 'Song title is required.');
    if (p.audio_uri) {
      const up = await verifyUpload(ctx, str(p.audio_uri, 1000), 'audio');
      c.audio_uri = up.file_ref;
      c.file_size = up.size || 0;
      if (p.duration_sec !== undefined) c.duration_sec = Math.max(0, int(p.duration_sec));
    }
    if (p.mode !== undefined) {
      c.status = modeToStatus(p.mode);
      if (c.status === 'published' && !t.published_at) c.published_at = now();
    }
    if (p.album_id !== undefined) Object.assign(c, await attachToAlbum(ctx, t, optStr(p.album_id, 64)));
    await ctx.db.Track.update(t.id, c);
    return pubTrack({ ...t, ...c }, ctx);
  },
};

H.deleteTrack = {
  level: 'musician',
  write: true,
  fn: async (ctx, p) => {
    const t = await ownTrack(ctx, p.id);
    await attachToAlbum(ctx, t, null);
    await ctx.db.Track.delete(t.id);
    if (ctx.isAdmin && t.artist_id !== ctx.profile.id) await log(ctx, 'track_deleted', 'track', t.id, str(p.reason, 1000));
    return { deleted: true };
  },
};

H.createAlbum = {
  level: 'musician',
  write: true,
  fn: async (ctx, p) => {
    const title = str(p.title, 120);
    if (!title) fail(400, 'Title is required.');
    const art = optStr(p.artwork_url, 1000);
    if (art && !isHttpUrl(art)) fail(400, 'Invalid artwork.');
    const status = modeToStatus(p.mode);
    const a = await ctx.db.Album.create({
      title,
      type: ['single', 'ep', 'album'].includes(p.type) ? p.type : 'album',
      artist_id: ctx.profile.id,
      artist_name: ctx.profile.display_name,
      artwork_url: art,
      description: str(p.description, 3000),
      release_date: optStr(p.release_date, 10),
      genre: optStr(p.genre, 40),
      status,
      published_at: status === 'published' ? now() : null,
      track_ids: [],
    });
    return pubAlbum(a, ctx, { track_ids: [] });
  },
};

H.updateAlbum = {
  level: 'musician',
  write: true,
  fn: async (ctx, p) => {
    const a = await ownAlbum(ctx, p.id);
    if (a.status === 'taken_down' && !ctx.isAdmin) fail(403, 'This release was taken down by Wave moderation.');
    const c: any = {};
    if (p.title !== undefined) c.title = str(p.title, 120);
    if (p.type !== undefined && ['single', 'ep', 'album'].includes(p.type)) c.type = p.type;
    if (p.description !== undefined) c.description = str(p.description, 3000);
    if (p.release_date !== undefined) c.release_date = optStr(p.release_date, 10);
    if (p.genre !== undefined) c.genre = optStr(p.genre, 40);
    if (p.artwork_url !== undefined) {
      c.artwork_url = optStr(p.artwork_url, 1000);
      if (c.artwork_url && !isHttpUrl(c.artwork_url)) fail(400, 'Invalid artwork.');
    }
    if (p.mode !== undefined) {
      c.status = modeToStatus(p.mode);
      if (c.status === 'published' && !a.published_at) c.published_at = now();
    }
    if (Array.isArray(p.track_ids)) {
      const ids = p.track_ids.map((x: unknown) => str(x, 64));
      const tracks = await getMany(ctx.db.Track, ids);
      const ownIds = new Set(tracks.filter((t) => t.artist_id === a.artist_id).map((t) => t.id));
      c.track_ids = ids.filter((id: string) => ownIds.has(id));
      for (const t of tracks) if (ownIds.has(t.id) && t.album_id !== a.id) await ctx.db.Track.update(t.id, { album_id: a.id, album_title: c.title || a.title });
      for (const id of a.track_ids || []) if (!c.track_ids.includes(id)) await ctx.db.Track.update(id, { album_id: null, album_title: null }).catch(() => null);
    }
    if (c.title) for (const id of c.track_ids || a.track_ids || []) await ctx.db.Track.update(id, { album_title: c.title }).catch(() => null);
    await ctx.db.Album.update(a.id, c);
    return pubAlbum({ ...a, ...c }, ctx, { track_ids: c.track_ids || a.track_ids || [] });
  },
};

H.deleteAlbum = {
  level: 'musician',
  write: true,
  fn: async (ctx, p) => {
    const a = await ownAlbum(ctx, p.id);
    for (const id of a.track_ids || []) await ctx.db.Track.update(id, { album_id: null, album_title: null }).catch(() => null);
    await ctx.db.Album.delete(a.id);
    return { deleted: true };
  },
};

// ── reports ───────────────────────────────────────────────────────────────
H.report = {
  level: 'public',
  write: true,
  fn: async (ctx, p) => {
    const target_type = ['track', 'artist', 'user', 'playlist', 'album'].includes(p.target_type) ? p.target_type : fail(400, 'Unknown report target.');
    const reason = ['copyright', 'abuse', 'spam', 'explicit_unlabelled', 'impersonation', 'other'].includes(p.reason) ? p.reason : 'other';
    const contact_email = optStr(p.contact_email, 200) || ctx.profile?.email || null;
    if (!contact_email) fail(400, 'Please give a contact email so we can follow up.');
    if (reason === 'copyright' && !bool(p.good_faith)) fail(400, 'Copyright reports need a good-faith statement.');
    const r = await ctx.db.Report.create({
      reporter_id: ctx.profile?.id || null,
      contact_email,
      target_type,
      target_id: str(p.target_id, 64),
      reason,
      details: str(p.details, 5000),
      rights_owner: str(p.rights_owner, 200),
      original_work: str(p.original_work, 1000),
      good_faith: bool(p.good_faith),
      status: 'open',
    });
    return { id: r.id, status: 'open' };
  },
};

// ═════════════════════════════════════════════════════════════════════════
// ADMIN
// ═════════════════════════════════════════════════════════════════════════
const countOf = async (entity: any, q: any = {}) => (await entity.filter(q, undefined, 10000)).length;

H.adminStats = {
  level: 'admin',
  fn: async (ctx) => {
    const db = ctx.db;
    const [profiles, tracks, likes, follows, playlists, pendingApps, openReports, plays] = await Promise.all([
      db.WaveProfile.list('-created_date', 10000),
      db.Track.list('-created_date', 10000),
      countOf(db.Like),
      countOf(db.Follow),
      countOf(db.Playlist),
      countOf(db.MusicianApplication, { status: 'pending' }),
      countOf(db.Report, { status: 'open' }),
      db.PlayEvent.list('-created_date', 10000),
    ]);
    const weeks: { week: string; users: number; tracks: number; plays: number }[] = [];
    const weekStart = (d: Date) => {
      const x = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
      x.setUTCDate(x.getUTCDate() - ((x.getUTCDay() + 6) % 7));
      return x.toISOString().slice(0, 10);
    };
    for (let i = 11; i >= 0; i--) weeks.push({ week: weekStart(new Date(Date.now() - i * 7 * 86400000)), users: 0, tracks: 0, plays: 0 });
    const wi = new Map(weeks.map((w, i) => [w.week, i]));
    const bump = (rows: any[], k: 'users' | 'tracks' | 'plays') => {
      for (const r of rows) {
        const i = wi.get(weekStart(new Date(r.created_date)));
        if (i !== undefined) weeks[i][k]++;
      }
    };
    bump(profiles, 'users');
    bump(tracks, 'tracks');
    bump(plays, 'plays');
    return {
      total_users: profiles.length,
      listeners: profiles.filter((p: any) => p.wave_role === 'listener').length,
      musicians: profiles.filter((p: any) => p.wave_role === 'musician').length,
      admins: profiles.filter((p: any) => p.wave_role === 'admin' || p.is_owner).length,
      suspended: profiles.filter((p: any) => p.account_status === 'suspended').length,
      pending_applications: pendingApps,
      open_reports: openReports,
      uploaded_tracks: tracks.length,
      public_tracks: tracks.filter((t: any) => t.status === 'published').length,
      private_tracks: tracks.filter((t: any) => t.status === 'private').length,
      draft_tracks: tracks.filter((t: any) => t.status === 'draft').length,
      taken_down_tracks: tracks.filter((t: any) => t.status === 'taken_down').length,
      plays: tracks.reduce((s: number, t: any) => s + (t.play_count || 0), 0),
      likes,
      follows,
      playlists,
      growth: weeks,
    };
  },
};

const adminProfile = (p: any) => ({
  ...pubProfile(p),
  email: p.email,
  wave_role: p.is_owner ? 'admin' : p.wave_role,
  account_status: p.account_status,
  is_owner: !!p.is_owner,
  musician_suspended: !!p.musician_suspended,
  suspension_reason: p.suspension_reason || '',
});

H.adminUsers = {
  level: 'admin',
  fn: async (ctx, p) => {
    const q = lower(str(p.q, 100));
    const all = await ctx.db.WaveProfile.list('-created_date', 5000);
    return all
      .filter((u: any) => !p.role || (p.role === 'admin' ? u.wave_role === 'admin' || u.is_owner : u.wave_role === p.role))
      .filter((u: any) => !p.status || u.account_status === p.status)
      .filter((u: any) => !q || [u.email, u.username, u.display_name].map(lower).join(' ').includes(q))
      .slice(0, int(p.limit, 200))
      .map(adminProfile);
  },
};

H.adminUser = {
  level: 'admin',
  fn: async (ctx, p) => {
    const u = await ctx.db.WaveProfile.get(str(p.id, 64)).catch(() => null);
    if (!u) fail(404, 'User not found.');
    const [tracks, apps, reportsAbout, playlists, logs] = await Promise.all([
      ctx.db.Track.filter({ artist_id: u.id }, '-created_date', 500),
      ctx.db.MusicianApplication.filter({ user_id: u.id }, '-created_date', 20),
      ctx.db.Report.filter({ target_id: u.id }, '-created_date', 50),
      ctx.db.Playlist.filter({ owner_id: u.id }, '-updated_date', 100),
      ctx.db.ModerationLog.filter({ target_id: u.id }, '-created_date', 50),
    ]);
    return {
      user: adminProfile(u),
      tracks: tracks.map((t: any) => pubTrack(t, ctx)),
      applications: apps,
      reports: reportsAbout,
      playlists: playlists.map((x: any) => pubPlaylist(x, ctx)),
      logs,
    };
  },
};

H.adminSetRole = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const u = await ctx.db.WaveProfile.get(str(p.id, 64)).catch(() => null);
    if (!u) fail(404, 'User not found.');
    const role = ['listener', 'musician', 'admin'].includes(p.role) ? p.role : fail(400, 'Unknown role.');
    if (u.is_owner) fail(403, "The owner's role can't be changed.");
    // Only the owner can create, promote, demote or remove administrators.
    if ((role === 'admin' || u.wave_role === 'admin') && !ctx.isOwner) fail(403, 'Only the platform owner can manage administrators.');
    const c: any = { wave_role: role };
    if (role === 'musician' || role === 'admin') {
      c.is_artist = role === 'musician' ? true : !!u.is_artist;
      c.musician_suspended = false;
    }
    if (role === 'listener') c.is_artist = false;
    await ctx.db.WaveProfile.update(u.id, c);
    await log(ctx, `role_${role}`, 'user', u.id, str(p.note, 1000));
    return adminProfile({ ...u, ...c });
  },
};

H.adminSetStatus = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const u = await ctx.db.WaveProfile.get(str(p.id, 64)).catch(() => null);
    if (!u) fail(404, 'User not found.');
    if (u.is_owner) fail(403, 'The owner account cannot be suspended.');
    if (u.wave_role === 'admin' && !ctx.isOwner) fail(403, 'Only the owner can suspend an administrator.');
    const status = p.status === 'suspended' ? 'suspended' : 'active';
    const c = { account_status: status, suspension_reason: status === 'suspended' ? str(p.reason, 1000) : '' };
    await ctx.db.WaveProfile.update(u.id, c);
    await log(ctx, status === 'suspended' ? 'account_suspended' : 'account_reinstated', 'user', u.id, str(p.reason, 1000));
    return adminProfile({ ...u, ...c });
  },
};

H.adminSetMusicianSuspended = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const u = await ctx.db.WaveProfile.get(str(p.id, 64)).catch(() => null);
    if (!u) fail(404, 'User not found.');
    if (u.is_owner) fail(403, 'Not allowed on the owner account.');
    const s = bool(p.suspended);
    await ctx.db.WaveProfile.update(u.id, { musician_suspended: s });
    await log(ctx, s ? 'musician_suspended' : 'musician_restored', 'user', u.id, str(p.reason, 1000));
    return adminProfile({ ...u, musician_suspended: s });
  },
};

H.adminDeleteUser = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const u = await ctx.db.WaveProfile.get(str(p.id, 64)).catch(() => null);
    if (!u) fail(404, 'User not found.');
    if (u.is_owner) fail(403, 'The owner account cannot be deleted.');
    if (u.wave_role === 'admin' && !ctx.isOwner) fail(403, 'Only the owner can delete an administrator.');
    if (str(p.confirm, 100) !== u.username) fail(400, 'Type the username to confirm deletion.');
    const db = ctx.db;
    const del = async (entity: any, q: any) => {
      const rows = await entity.filter(q, undefined, 5000);
      await Promise.all(rows.map((r: any) => entity.delete(r.id).catch(() => null)));
    };
    await Promise.all([
      del(db.Track, { artist_id: u.id }),
      del(db.Album, { artist_id: u.id }),
      del(db.Playlist, { owner_id: u.id }),
      del(db.Like, { user_id: u.id }),
      del(db.Follow, { follower_id: u.id }),
      del(db.Follow, { artist_id: u.id }),
      del(db.SavedAlbum, { user_id: u.id }),
    ]);
    await db.WaveProfile.delete(u.id);
    try {
      await db.User.delete(u.user_id);
    } catch (_) {
      /* the sign-in record may need removing from the Base44 dashboard */
    }
    await log(ctx, 'account_deleted', 'user', u.id, `${u.email} — ${str(p.reason, 900)}`);
    return { deleted: true };
  },
};

H.adminApplications = {
  level: 'admin',
  fn: async (ctx, p) => {
    const q = p.status ? { status: str(p.status, 20) } : {};
    const apps = await ctx.db.MusicianApplication.filter(q, '-created_date', 500);
    const profiles = await getMany(ctx.db.WaveProfile, apps.map((a: any) => a.user_id));
    const pm = new Map(profiles.map((x) => [x.id, x]));
    return apps.map((a: any) => ({ ...a, profile: pm.get(a.user_id) ? adminProfile(pm.get(a.user_id)) : null }));
  },
};

H.adminReviewApplication = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const a = await ctx.db.MusicianApplication.get(str(p.id, 64)).catch(() => null);
    if (!a) fail(404, 'Application not found.');
    const decision = p.decision === 'approve' ? 'approved' : p.decision === 'reject' ? 'rejected' : fail(400, 'Decision must be approve or reject.');
    await ctx.db.MusicianApplication.update(a.id, {
      status: decision,
      admin_notes: str(p.notes, 5000) || a.admin_notes || '',
      decision_note: str(p.decision_note, 1000),
      reviewed_by: ctx.profile.id,
      reviewed_at: now(),
    });
    if (decision === 'approved') {
      const u = await ctx.db.WaveProfile.get(a.user_id).catch(() => null);
      if (u && u.wave_role !== 'admin' && !u.is_owner) {
        await ctx.db.WaveProfile.update(u.id, {
          wave_role: 'musician',
          is_artist: true,
          musician_suspended: false,
          display_name: a.artist_name || u.display_name,
          genre: a.genre || u.genre || null,
          bio: u.bio || a.bio || '',
        });
      }
    }
    await log(ctx, `application_${decision}`, 'application', a.id, str(p.notes, 1000));
    return { id: a.id, status: decision };
  },
};

H.adminNoteApplication = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const a = await ctx.db.MusicianApplication.get(str(p.id, 64)).catch(() => null);
    if (!a) fail(404, 'Application not found.');
    await ctx.db.MusicianApplication.update(a.id, { admin_notes: str(p.notes, 5000) });
    return { ok: true };
  },
};

H.adminTracks = {
  level: 'admin',
  fn: async (ctx, p) => {
    const q = lower(str(p.q, 100));
    const filter = p.status ? { status: str(p.status, 20) } : {};
    const rows = await ctx.db.Track.filter(filter, '-created_date', 3000);
    return rows
      .filter((t: any) => !q || [t.title, t.artist_name, t.genre, t.owner_email].map(lower).join(' ').includes(q))
      .slice(0, int(p.limit, 300))
      .map((t: any) => pubTrack(t, ctx, { owner_email: t.owner_email }));
  },
};

H.adminSetTrackStatus = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const t = await ctx.db.Track.get(str(p.id, 64)).catch(() => null);
    if (!t) fail(404, 'Track not found.');
    const status = ['taken_down', 'published', 'private', 'draft'].includes(p.status) ? p.status : fail(400, 'Unknown status.');
    const c: any = { status, takedown_reason: status === 'taken_down' ? str(p.reason, 1000) : '' };
    if (status === 'published' && !t.published_at) c.published_at = now();
    await ctx.db.Track.update(t.id, c);
    await log(ctx, `track_${status}`, 'track', t.id, str(p.reason, 1000));
    return pubTrack({ ...t, ...c }, ctx);
  },
};

H.adminSetAlbumStatus = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const a = await ctx.db.Album.get(str(p.id, 64)).catch(() => null);
    if (!a) fail(404, 'Album not found.');
    const status = ['taken_down', 'published', 'private', 'draft'].includes(p.status) ? p.status : fail(400, 'Unknown status.');
    await ctx.db.Album.update(a.id, { status });
    await log(ctx, `album_${status}`, 'album', a.id, str(p.reason, 1000));
    return pubAlbum({ ...a, status }, ctx);
  },
};

H.adminPlaylists = {
  level: 'admin',
  fn: async (ctx, p) => {
    const q = lower(str(p.q, 100));
    const rows = await ctx.db.Playlist.list('-updated_date', 2000);
    return rows.filter((x: any) => !q || [x.name, x.owner_name].map(lower).join(' ').includes(q)).slice(0, 300).map((x: any) => ({ ...pubPlaylist(x, ctx), status: x.status || 'active' }));
  },
};
H.adminSetPlaylistStatus = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const pl = await ctx.db.Playlist.get(str(p.id, 64)).catch(() => null);
    if (!pl) fail(404, 'Playlist not found.');
    const status = p.status === 'removed' ? 'removed' : 'active';
    await ctx.db.Playlist.update(pl.id, { status });
    await log(ctx, `playlist_${status}`, 'playlist', pl.id, str(p.reason, 1000));
    return { id: pl.id, status };
  },
};

H.adminReports = {
  level: 'admin',
  fn: async (ctx, p) => {
    const q = p.status ? { status: str(p.status, 20) } : {};
    return ctx.db.Report.filter(q, '-created_date', 500);
  },
};
H.adminUpdateReport = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const r = await ctx.db.Report.get(str(p.id, 64)).catch(() => null);
    if (!r) fail(404, 'Report not found.');
    const status = ['open', 'investigating', 'resolved', 'dismissed'].includes(p.status) ? p.status : r.status;
    const c = { status, admin_notes: str(p.notes, 5000) || r.admin_notes || '', action_taken: str(p.action_taken, 1000) || r.action_taken || '', handled_by: ctx.profile.id, handled_at: now() };
    await ctx.db.Report.update(r.id, c);
    // "take down while investigating"
    if (bool(p.takedown) && r.target_type === 'track') {
      await ctx.db.Track.update(r.target_id, { status: 'taken_down', takedown_reason: `Under review (report ${r.id})` }).catch(() => null);
      await log(ctx, 'track_taken_down', 'track', r.target_id, `Report ${r.id}`);
    }
    await log(ctx, `report_${status}`, 'report', r.id, c.admin_notes);
    return { ...r, ...c };
  },
};

H.adminLogs = { level: 'admin', fn: async (ctx) => ctx.db.ModerationLog.list('-created_date', 500) };

H.adminFeatured = {
  level: 'admin',
  fn: async (ctx) => {
    const items = await ctx.db.FeaturedItem.list('position', 300);
    const resolve = async (i: any) => {
      const ent = { track: ctx.db.Track, artist: ctx.db.WaveProfile, playlist: ctx.db.Playlist, album: ctx.db.Album }[i.item_type as string];
      const x = ent ? await ent.get(i.item_id).catch(() => null) : null;
      return { ...i, label: x ? x.title || x.name || x.display_name : '(removed)', artwork_url: x ? x.artwork_url || x.avatar_url || null : null };
    };
    return Promise.all(items.map(resolve));
  },
};
H.adminFeature = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const item_type = ['track', 'artist', 'playlist', 'album'].includes(p.item_type) ? p.item_type : fail(400, 'Unknown type.');
    const item_id = str(p.item_id, 64);
    const ent = { track: ctx.db.Track, artist: ctx.db.WaveProfile, playlist: ctx.db.Playlist, album: ctx.db.Album }[item_type as 'track'];
    const x = await ent.get(item_id).catch(() => null);
    if (!x) fail(404, 'Item not found.');
    const ok = item_type === 'track' || item_type === 'album' ? x.status === 'published' : item_type === 'playlist' ? x.visibility === 'public' : x.is_artist;
    if (!ok) fail(400, 'Only public content can be featured.');
    const f = await ctx.db.FeaturedItem.create({ item_type, item_id, section: str(p.section, 40) || 'featured', position: int(p.position, 100), active: true });
    await log(ctx, 'featured_add', item_type, item_id);
    return f;
  },
};
H.adminUpdateFeatured = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const c: any = {};
    if (p.position !== undefined) c.position = int(p.position);
    if (p.active !== undefined) c.active = bool(p.active);
    if (p.section !== undefined) c.section = str(p.section, 40);
    await ctx.db.FeaturedItem.update(str(p.id, 64), c);
    return { ok: true };
  },
};
H.adminUnfeature = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    await ctx.db.FeaturedItem.delete(str(p.id, 64));
    await log(ctx, 'featured_remove', 'featured', str(p.id, 64));
    return { ok: true };
  },
};

H.adminSettings = { level: 'admin', fn: async (ctx) => ctx.settings };
H.adminUpdateSettings = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const c: any = {};
    for (const k of ['announcement', 'registration_notice', 'content_policy', 'copyright_policy']) if (p[k] !== undefined) c[k] = str(p[k], 20000);
    for (const k of ['uploads_enabled', 'applications_open', 'spotify_links_enabled']) if (p[k] !== undefined) c[k] = bool(p[k]);
    if (p.max_upload_mb !== undefined) c.max_upload_mb = Math.min(500, Math.max(1, int(p.max_upload_mb, 50)));
    const rows = await ctx.db.PlatformSettings.filter({ key: 'global' }, undefined, 1);
    if (rows[0]) await ctx.db.PlatformSettings.update(rows[0].id, c);
    else await ctx.db.PlatformSettings.create({ ...DEFAULT_SETTINGS, ...c });
    await log(ctx, 'settings_updated', 'settings', 'global', Object.keys(c).join(', '));
    return { ...ctx.settings, ...c };
  },
};

// ── APK releases ─────────────────────────────────────────────────────────
H.adminApkReleases = { level: 'admin', fn: async (ctx) => ctx.db.ApkRelease.list('-created_date', 100) };
H.adminCreateApkRelease = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const version_name = str(p.version_name, 30);
    if (!version_name) fail(400, 'Version number is required.');
    const file_url = str(p.file_url, 1000);
    // Either a file uploaded through waveUpload (kind=apk) or an https link to
    // a real APK (e.g. the GitHub Release asset built by CI).
    if (!isHttpUrl(file_url)) fail(400, 'Upload the APK or paste an https link to it.');
    const r = await ctx.db.ApkRelease.create({
      version_name,
      version_code: int(p.version_code),
      file_url,
      file_size: int(p.file_size) || null,
      release_notes: str(p.release_notes, 10000),
      release_date: optStr(p.release_date, 10) || now().slice(0, 10),
      min_android: str(p.min_android, 10) || '8.0',
      status: 'draft',
      is_current: false,
    });
    if (bool(p.publish)) await publishApk(ctx, r.id);
    await log(ctx, 'apk_created', 'apk', r.id, version_name);
    return r;
  },
};
async function publishApk(ctx: Ctx, id: string) {
  const rows = await ctx.db.ApkRelease.filter({ is_current: true }, undefined, 50);
  await Promise.all(rows.filter((r: any) => r.id !== id).map((r: any) => ctx.db.ApkRelease.update(r.id, { is_current: false, status: 'superseded' })));
  await ctx.db.ApkRelease.update(id, { is_current: true, status: 'published', published_at: now() });
}
H.adminPublishApk = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    const r = await ctx.db.ApkRelease.get(str(p.id, 64)).catch(() => null);
    if (!r) fail(404, 'Release not found.');
    await publishApk(ctx, r.id);
    await log(ctx, 'apk_published', 'apk', r.id, r.version_name);
    return { ok: true };
  },
};
H.adminUnpublishApk = {
  level: 'admin',
  write: true,
  fn: async (ctx, p) => {
    await ctx.db.ApkRelease.update(str(p.id, 64), { is_current: false, status: 'draft' });
    return { ok: true };
  },
};

// ═════════════════════════════════════════════════════════════════════════
Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response(null, { headers: CORS });
  if (req.method !== 'POST') return json({ ok: false, error: 'Use POST' }, 405);
  try {
    const base44 = createClientFromRequest(req);
    const body = await req.json().catch(() => ({}));
    const action = typeof body?.action === 'string' ? body.action : '';
    const h = Object.prototype.hasOwnProperty.call(H, action) ? H[action] : null;
    if (!h) return json({ ok: false, error: `Unknown action "${action}"` }, 404);
    const ctx = await makeCtx(base44);
    requireLevel(ctx, h.level, !!h.write);
    const data = await h.fn(ctx, body);
    return json({ ok: true, data });
  } catch (e) {
    const status = e instanceof ApiError ? e.status : 500;
    if (status === 500) console.error('waveApi error', e);
    return json({ ok: false, error: status === 500 ? 'Something went wrong on Wave’s side.' : (e as Error).message }, status);
  }
});
