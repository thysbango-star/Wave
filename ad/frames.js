// usage: node frames.js 1.2 3.5 ... → writes check_<t>.jpg
const { chromium } = require('playwright'); const fs = require('fs');
(async () => {
  const b = await chromium.launch({ args: ['--allow-file-access-from-files'] });
  const p = await b.newPage({ viewport: { width: 1080, height: 1920 } });
  p.on('console', m => console.log('page:', m.text())); p.on('pageerror', e => console.log('ERR', e.message));
  await p.goto('file://' + __dirname + '/ad.html?render=1'); await p.evaluate(() => window.ready);
  for (const t of process.argv.slice(2).map(Number)) {
    // play through previous moments so cached snapshots (particles) match a linear render
    const url = await p.evaluate(t => window.frameJPEG(t), t);
    fs.writeFileSync(`check_${t}.jpg`, Buffer.from(url.split(',')[1], 'base64'));
  }
  await b.close();
})();
