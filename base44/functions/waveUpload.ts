// ─────────────────────────────────────────────────────────────────────────────
// Wave — secure upload endpoint (Base44 backend function)
//
// multipart/form-data:  kind=<audio|artwork|avatar|banner|playlist|apk>  file=<binary>
//
//   audio     Musicians/Admins. MP3 only. Stored in PRIVATE storage → returns
//             { file_ref } (a private file URI). It can only ever be played via
//             a signed URL issued by waveApi.streamUrls after a permission check.
//   artwork / avatar / banner / playlist
//             Any signed-in user (artwork: musicians). JPEG/PNG/WebP, ≤ 10 MB.
//             Public storage → returns { file_ref: <https url> }.
//   apk       Admins only. Android package (ZIP magic). Public storage.
//
// Every upload is recorded in the Upload entity with its owner, so waveApi can
// verify that a track only references audio its own musician uploaded.
// ─────────────────────────────────────────────────────────────────────────────

import { createClientFromRequest } from 'npm:@base44/sdk';

const CORS: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, content-type, x-app-id',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...CORS, 'Content-Type': 'application/json' } });

const IMAGE_MAX = 10 * 1024 * 1024;
const APK_MAX = 300 * 1024 * 1024;

function isMp3(b: Uint8Array) {
  if (b.length < 4) return false;
  if (b[0] === 0x49 && b[1] === 0x44 && b[2] === 0x33) return true; // "ID3"
  return b[0] === 0xff && (b[1] & 0xe0) === 0xe0; // MPEG frame sync
}
function imageType(b: Uint8Array): string | null {
  if (b[0] === 0xff && b[1] === 0xd8 && b[2] === 0xff) return 'image/jpeg';
  if (b[0] === 0x89 && b[1] === 0x50 && b[2] === 0x4e && b[3] === 0x47) return 'image/png';
  if (b[0] === 0x52 && b[1] === 0x49 && b[2] === 0x46 && b[3] === 0x46 && b[8] === 0x57 && b[9] === 0x45 && b[10] === 0x42 && b[11] === 0x50) return 'image/webp';
  return null;
}
const isZip = (b: Uint8Array) => b[0] === 0x50 && b[1] === 0x4b && b[2] === 0x03 && b[3] === 0x04;

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response(null, { headers: CORS });
  if (req.method !== 'POST') return json({ ok: false, error: 'Use POST' }, 405);
  try {
    const base44 = createClientFromRequest(req);
    const db = base44.asServiceRole.entities;

    let user = null;
    try {
      user = await base44.auth.me();
    } catch (_) {
      user = null;
    }
    if (!user) return json({ ok: false, error: 'Please sign in to Wave.' }, 401);

    const profile = (await db.WaveProfile.filter({ user_id: user.id }, undefined, 1))[0];
    if (!profile) return json({ ok: false, error: 'Open Wave once to finish setting up your account.' }, 403);
    if (profile.account_status === 'suspended') return json({ ok: false, error: 'Your account is suspended.' }, 403);
    const isAdmin = !!profile.is_owner || profile.wave_role === 'admin' || user.role === 'admin';
    const canPublish = isAdmin || (profile.wave_role === 'musician' && !profile.musician_suspended);

    const settingsRow = (await db.PlatformSettings.filter({ key: 'global' }, undefined, 1).catch(() => []))[0] || {};
    const maxAudioMb = Number(settingsRow.max_upload_mb) || 50;
    const uploadsEnabled = settingsRow.uploads_enabled !== false;

    const form = await req.formData();
    const kind = String(form.get('kind') || '');
    const file = form.get('file');
    if (!(file instanceof File)) return json({ ok: false, error: 'No file received.' }, 400);
    const head = new Uint8Array(await file.slice(0, 16).arrayBuffer());

    let file_ref = '';
    let mime = file.type || 'application/octet-stream';

    if (kind === 'audio') {
      if (!canPublish) return json({ ok: false, error: 'Only approved Wave Musicians can upload music.' }, 403);
      if (!uploadsEnabled && !isAdmin) return json({ ok: false, error: 'Uploads are paused right now.' }, 403);
      if (file.size > maxAudioMb * 1024 * 1024) return json({ ok: false, error: `MP3s can be up to ${maxAudioMb} MB.` }, 413);
      if (!/\.mp3$/i.test(file.name) || !isMp3(head)) return json({ ok: false, error: 'That file is not a valid MP3.' }, 415);
      mime = 'audio/mpeg';
      const r = await base44.asServiceRole.integrations.Core.UploadPrivateFile({ file });
      file_ref = r.file_uri;
    } else if (['artwork', 'avatar', 'banner', 'playlist'].includes(kind)) {
      if (kind === 'artwork' && !canPublish) return json({ ok: false, error: 'Only Musicians can upload release artwork.' }, 403);
      if (file.size > IMAGE_MAX) return json({ ok: false, error: 'Images can be up to 10 MB.' }, 413);
      const t = imageType(head);
      if (!t) return json({ ok: false, error: 'Use a JPEG, PNG or WebP image.' }, 415);
      mime = t;
      const r = await base44.asServiceRole.integrations.Core.UploadFile({ file });
      file_ref = r.file_url;
    } else if (kind === 'apk') {
      if (!isAdmin) return json({ ok: false, error: 'Admins only.' }, 403);
      if (file.size > APK_MAX) return json({ ok: false, error: 'APK is too large.' }, 413);
      if (!/\.apk$/i.test(file.name) || !isZip(head)) return json({ ok: false, error: 'That is not a valid APK file.' }, 415);
      mime = 'application/vnd.android.package-archive';
      const r = await base44.asServiceRole.integrations.Core.UploadFile({ file });
      file_ref = r.file_url;
    } else {
      return json({ ok: false, error: 'Unknown upload kind.' }, 400);
    }

    if (!file_ref) return json({ ok: false, error: 'Storage did not accept the file. Please retry.' }, 502);

    const rec = await db.Upload.create({
      owner_id: profile.id,
      kind,
      file_ref,
      file_name: file.name.slice(0, 200),
      size: file.size,
      mime,
    });
    return json({ ok: true, data: { id: rec.id, kind, file_ref, file_name: file.name, size: file.size } });
  } catch (e) {
    console.error('waveUpload error', e);
    return json({ ok: false, error: 'Upload failed. Please retry.' }, 500);
  }
});
