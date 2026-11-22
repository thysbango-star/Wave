# Wave — "Find Your Wave" 30s launch film

- `ad.html` is the whole film as one deterministic timeline (`render(t)`), at 1080×1920. Open it
  in a browser to preview it with play, replay and scrub. Change the end-card URL in `CONFIG.url`.
- `soundtrack.py` synthesises the original score from scratch (120 BPM, A minor, no samples),
  with every cue synced to the animation.
- `render.js` renders one MP4 per scene at 60 fps through Playwright and ffmpeg.

Re-render the film:

```bash
python3 soundtrack.py                        # → out/wave_ad_audio.wav
NODE_PATH=$(npm root -g) node render.js 60   # all scenes; or e.g. `node render.js 60 5` for scene 6 only
cd out && printf "file 'scene%d.mp4'\n" 1 2 3 4 5 6 > list.txt \
  && ffmpeg -f concat -safe 0 -i list.txt -c copy video_only.mp4 \
  && ffmpeg -i video_only.mp4 -i wave_ad_audio.wav -map 0:v -map 1:a -c:v copy -c:a aac -b:a 256k Wave_Launch_Ad_30s.mp4
```
