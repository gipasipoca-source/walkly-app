// Disegna icons.png: una riga di icone 256x256. node icons.js <cartella>
const { chromium } = require('playwright'); const fs = require('fs'); const dir = process.argv[2];
const p = d => `<path d="${d}" fill="#fff"/>`;
const l = (d, w = 2.2, c = '#fff') => `<path d="${d}" fill="none" stroke="${c}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round"/>`;
const cloud = (c, t = '') => `<path transform="${t}" fill="${c}" d="M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96z"/>`;
const sun = (x, y, r, c = '#FFC02E') => { let s = `<circle cx="${x}" cy="${y}" r="${r}" fill="${c}"/>`; for (let i = 0; i < 8; i++) { const a = i * Math.PI / 4, q = [r * 1.45, r * 1.95]; s += l(`M${x + Math.cos(a) * q[0]} ${y + Math.sin(a) * q[0]}L${x + Math.cos(a) * q[1]} ${y + Math.sin(a) * q[1]}`, r * .32, c); } return s; };
const moon = (t = '') => `<path transform="${t}" fill="#CFDcFF" d="M20.5 14.6A9 9 0 0 1 9.4 3.5a.6.6 0 0 0-.8-.7A10 10 0 1 0 21.2 15.4a.6.6 0 0 0-.7-.8z"/>`;
const up = 'translate(1.2 -1.6) scale(.9)', W = '#E8EDF5', G = '#AEB8C6', B = '#4DB5FF';
const I = {
  heart: p('M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z'),
  flame: `<path fill-rule="evenodd" fill="#fff" d="M13.5.67s.74 2.65.74 4.8c0 2.06-1.35 3.73-3.41 3.73-2.07 0-3.63-1.67-3.63-3.73l.03-.36C5.21 7.51 4 10.62 4 14c0 4.42 3.58 8 8 8s8-3.58 8-8C20 8.61 17.41 3.8 13.5.67zM11.71 19c-1.78 0-3.22-1.4-3.22-3.14 0-1.62 1.05-2.76 2.81-3.12 1.77-.36 3.6-1.21 4.62-2.58.39 1.29.59 2.65.59 4.04 0 2.65-2.15 4.8-4.8 4.8z"/>`,
  drop: p('M12 2c-5.33 4.55-8 8.48-8 11.8 0 4.98 3.8 8.2 8 8.2s8-3.22 8-8.2c0-3.32-2.67-7.25-8-11.8z'),
  walk: p('M13.5 5.5c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zM9.8 8.9L7 23h2.1l1.8-8 2.1 2v6h2v-7.5l-2.1-2 .6-3C14.8 12 16.8 13 19 13v-2c-1.9 0-3.5-1-4.3-2.4l-1-1.6c-.4-.6-1-1-1.7-1-.3 0-.5.1-.8.1L6 8.3V13h2V9.6l1.8-.7'),
  bed: p('M20.5 14.6A9 9 0 0 1 9.4 3.5a.6.6 0 0 0-.8-.7A10 10 0 1 0 21.2 15.4a.6.6 0 0 0-.7-.8z'),
  stand: `<circle cx="12" cy="3.6" r="2.6" fill="#fff"/>` + l('M5.5 8.6 9.5 9.6h5L18.5 8.6', 2.5) + p('M8.6 9h6.8l-.5 6.2-.9 7.3h-1.7L12 16.6l-.3 5.9H10l-.9-7.3z'),
  stress: l('M2 7.5c2.5-3 4.2-3 6.7 0s4.2 3 6.7 0 4.2-3 6.6 0M2 13c2.5-3 4.2-3 6.7 0s4.2 3 6.7 0 4.2-3 6.6 0M2 18.5c2.5-3 4.2-3 6.7 0s4.2 3 6.7 0 4.2-3 6.6 0', 2.4),
  o2: `<path fill-rule="evenodd" fill="#fff" d="M9 5a7 7 0 1 0 0 14A7 7 0 0 0 9 5zm0 3a4 4 0 1 1 0 8 4 4 0 0 1 0-8z"/>` + l('M17.6 15.4c.3-1.5 3.6-1.6 3.6.4 0 1.500-3.600 2.400-3.700 4.700h3.900', 1.9),
  bt: p('M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29 4.3-4.29zM13 5.83l1.88 1.88L13 9.59V5.83zm1.88 10.46L13 18.17v-3.76l1.88 1.88z'),
  dnd: `<path fill-rule="evenodd" fill="#fff" d="M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM7 10.700h10v2.600H7z"/>`,
  bolt: p('M7 2v11h3v9l7-12h-4l4-8z'),
  clock: `<circle cx="12" cy="13.5" r="8.2" fill="none" stroke="#fff" stroke-width="2.4"/>` + l('M12 9v4.8l3 2M9.500 2h5', 2.4),
  rise: l('M2 19.500h20M6.500 15.500a5.500 5.500 0 0 1 11 0M12 7V2.500M9 5l3-3 3 3M3 11l1.600 1.400M21 11l-1.600 1.400', 2),
  set: l('M2 19.500h20M6.500 15.500a5.500 5.500 0 0 1 11 0M12 2v5M9 4.500l3 3 3-3M3 11l1.600 1.400M21 11l-1.600 1.400', 2),
  wx_sun: sun(12, 12, 5.4), wx_moon: moon('translate(1.4 1) scale(.92)'),
  wx_partly: sun(8.6, 8.6, 3.9) + cloud(W, 'translate(4.6 6.6) scale(.8)'),
  wx_pmoon: moon('translate(1 -.5) scale(.66)') + cloud(W, 'translate(4.6 6.6) scale(.8)'),
  wx_cloud: cloud(G, 'translate(7.4 1.4) scale(.66)') + cloud(W, 'translate(.6 4.6) scale(.86)'),
  wx_rain: cloud(W, up) + l('M7 18.800l-1.300 3.200M12.500 18.800l-1.300 3.200M18 18.800l-1.300 3.200', 1.9, B),
  wx_storm: cloud(G, up) + `<path fill="#FFC02E" d="M12.600 12.500l-4.200 6h3l-1.200 5 5-6.700h-3.200l2.200-4.300z"/>`,
  wx_snow: cloud(W, up) + [[6.500, 19.800], [12, 21.800], [17.500, 19.800]].map(([x, y]) => `<circle cx="${x}" cy="${y}" r="1.500" fill="#BFE3FF"/>`).join(''),
  wx_fog: l('M4 7h12M8 11.500h13M3 16h14M9 20.500h11', 2.300, G),
};
(async () => { const b = await chromium.launch(), n = Object.keys(I).length, g = await b.newPage({ viewport: { width: 256 * n, height: 256 } });
  await g.setContent('<style>body{margin:0;display:flex}svg{width:256px;height:256px;flex:none;overflow:hidden}</style>' + Object.values(I).map(s => `<svg viewBox="-.5 -.5 25 25">${s}</svg>`).join(''));
  await g.screenshot({ path: dir + '/icons.png', omitBackground: true }); fs.writeFileSync(dir + '/icons.txt', Object.keys(I).join('\n') + '\n'); await b.close(); })();
