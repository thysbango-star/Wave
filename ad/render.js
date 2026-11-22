// Renders the film: one MP4 per scene (same size/fps/encoder), then concat.
// usage: node render.js [fps=60] [sceneIndex...]
const { chromium } = require('playwright'); const { spawn } = require('child_process'); const fs = require('fs');
const FPS = +(process.argv[2] || 60);
const SCENES = [[0, 4], [4, 8], [8, 14], [14, 20], [20, 25], [25, 30]];
const only = process.argv.slice(3).map(Number);
(async () => {
  fs.mkdirSync('out', { recursive: true });
  const b = await chromium.launch({ args: ['--allow-file-access-from-files'] });
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 } });
  p.on('pageerror', e => console.log('ERR', e.message));
  await p.goto('file://' + __dirname + '/ad.html?render=1'); await p.evaluate(() => window.ready);
  for (let si = 0; si < SCENES.length; si++) {
    if (only.length && !only.includes(si)) continue;
    const [a, z] = SCENES[si], f0 = Math.round(a * FPS), f1 = Math.round(z * FPS);
    // warm-up: scene 4/5 particles snapshot is built lazily; render the frames just before this scene
    if (si >= 3) await p.evaluate(t => window.render(t), a - 0.5);
    const tmp = `out/scene${si + 1}.tmp.mp4`, fin = `out/scene${si + 1}.mp4`;
    const ff = spawn('ffmpeg', ['-loglevel', 'error', '-y', '-f', 'image2pipe', '-framerate', String(FPS), '-c:v', 'mjpeg', '-i', '-',
      '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '17', '-pix_fmt', 'yuv420p', '-r', String(FPS), '-movflags', '+faststart', tmp]);
    const t0 = Date.now();
    for (let f = f0; f < f1; f++) {
      const url = await p.evaluate(t => window.frameJPEG(t), f / FPS);
      const buf = Buffer.from(url.slice(url.indexOf(',') + 1), 'base64');
      if (!ff.stdin.write(buf)) await new Promise(r => ff.stdin.once('drain', r));
    }
    ff.stdin.end(); const code = await new Promise(r => ff.on('close', r));
    if (code === 0) fs.renameSync(tmp, fin);
    console.log(`scene ${si + 1}: ${f1 - f0} frames in ${((Date.now() - t0) / 1000).toFixed(1)}s → ${code === 0 ? fin : 'FAILED'}`);
  }
  await b.close();
})();
