// Disegna le icone della web app da quella dell'app Android: node web/icone.cjs
const { chromium } = require('playwright'), fs = require('fs'), path = require('path');
const xml = fs.readFileSync(path.join(__dirname, '../app/src/main/res/drawable/ic_launcher_foreground.xml'), 'utf8');
const attr = (tag, name) => (tag.match(new RegExp(`android:${name}="([^"]*)"`)) || [])[1];
const shapes = xml.match(/<(path|group|\/group)[^>]*>/g).map((t) => t.startsWith('</') ? '</g>'
  : t.startsWith('<group') ? `<g transform="translate(${attr(t, 'translateX')} ${attr(t, 'translateY')}) scale(${attr(t, 'scaleX')})">`
  : `<path d="${attr(t, 'pathData')}" fill="${attr(t, 'fillColor')}" fill-opacity="${attr(t, 'fillAlpha') ?? 1}" stroke="${attr(t, 'strokeColor') ?? 'none'}" stroke-width="${attr(t, 'strokeWidth') ?? 0}" stroke-linejoin="round"/>`).join('');
(async () => {
  const browser = await chromium.launch();
  for (const size of [180, 192, 512]) {
    const page = await browser.newPage({ viewport: { width: size, height: size } });
    // Si vedono i 72 dp al centro, come su Android.
    await page.setContent(`<body style="margin:0"><svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="18 18 72 72" style="display:block"><path d="M0 0h108v108H0z" fill="#0f5c4c"/>${shapes}</svg>`);
    await page.screenshot({ path: path.join(__dirname, `src/wasmJsMain/resources/icona-${size}.png`) });
  }
  await browser.close();
})();
