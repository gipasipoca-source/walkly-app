// Fa girare i .face nel simulatore di hassan-xsf/watchfaces (site/viewer). node sim.js <viewer> <cartella> <scenario> [chiave ...]
const { chromium } = require('playwright'), http = require('http'), fs = require('fs'), path = require('path');
const [viewer, dir, scenario, ...keys] = process.argv.slice(2);
const SC = {
  base: { dTime: '10:09', dDate: '2026-12-31', dBattery: 76, dSteps: 6420, dHr: 72, dCal: 312, dSpo2: 98, dSleep: 63, dTemp: 11, dWeather: 1 },
  gen: { dTime: '10:09', dDate: '2027-01-01', dBattery: 76, dSteps: 6420, dHr: 72, dCal: 312, dSpo2: 98, dSleep: 63, dTemp: 11, dWeather: 1 },
  lun: { dTime: '10:09', dDate: '2026-05-04', dBattery: 76, dSteps: 6420, dHr: 72, dCal: 312, dSpo2: 98, dSleep: 63, dTemp: 11, dWeather: 1 },
  max: { dTime: '23:58', dDate: '2026-09-30', dBattery: 100, dSteps: 28888, dHr: 188, dCal: 2888, dSpo2: 100, dSleep: 100, dTemp: -10, dWeather: 8 },
  empty: { dTime: '01:01', dDate: '2026-05-03', dBattery: 5, dSteps: 0, dHr: 0, dCal: 0, dSpo2: 0, dSleep: 0, dTemp: 0, dWeather: 0 },
  quarto: { dTime: '12:45', dDate: '2026-08-15', dBattery: 60, dSteps: 500, dHr: 80, dCal: 40, dSpo2: 96, dSleep: 60, dTemp: 33, dWeather: 0 },
  mezza: { dTime: '00:33', dDate: '2026-03-10', dBattery: 15, dSteps: 12, dHr: 55, dCal: 3, dSpo2: 95, dSleep: 90, dTemp: 3, dWeather: 18 },
  dusk: { dTime: '16:35', dDate: '2026-02-04', dBattery: 40, dSteps: 9000, dHr: 61, dCal: 200, dSpo2: 97, dSleep: 70, dTemp: 7, dWeather: 14 },
};
(async () => {
  const srv = http.createServer((q, r) => { const f = path.join(viewer, path.basename(q.url.split('?')[0]) || 'index.html');
    if (!fs.existsSync(f)) { r.writeHead(404); return r.end(); } let b = fs.readFileSync(f);
    if (f.endsWith('index.html')) b = b.toString().replace('healthOxygenSpO2:', `healthPressureIndex: num('dHr') ? 32 : 0, ...(num('dSleep') === 70 ? { healthSleepDuration: 7, healthSleepDurationMinute: 5 } : num('dSleep') ? { healthSleepDuration: num('dSleep') * .109 } : { healthSleepDuration: 0x7FFFFFFF / 256 }), ...(num('dSteps') > 999 ? { healthStepKiloMeter: num('dSteps') / 1400, healthExerciseDuration: 42 } : {}), weatherCurrentSunRiseHour: 7, weatherCurrentSunRiseMinute: 41, weatherCurrentSunSetHour: 16, weatherCurrentSunSetMinute: 48, healthOxygenSpO2:`).replace(/healthStress: 32,|healthSleepScore: num\("dSleep"\),/g, '');
    r.writeHead(200, { 'content-type': f.endsWith('html') ? 'text/html' : f.endsWith('js') ? 'text/javascript' : 'application/octet-stream' }); r.end(b); }).listen(0);
  const b = await chromium.launch(), p = await b.newPage(); await p.goto(`http://127.0.0.1:${srv.address().port}/`); await p.waitForFunction('SHIM.length > 0');
  await p.evaluate(s => { document.getElementById('dLive').checked = false; for (const k in s) document.getElementById(k).value = s[k]; if (s.dBattery === 100) { dCharge.checked = true; dDnd.checked = true; } }, SC[scenario]);
  for (const k of keys.length ? keys : fs.readdirSync(dir).filter(f => f.endsWith('.face')).map(f => f.split('_')[0])) {
    const data = fs.readFileSync(`${dir}/${k}_redmiwatch6.face`).toString('base64');
    await p.evaluate(async ([d, n]) => { await openFace(Uint8Array.from(atob(d), c => c.charCodeAt(0)).buffer, n); }, [data, k + '_redmiwatch6.face']);
    await p.waitForTimeout(900);
    const o = await p.evaluate(() => ({ url: document.getElementById('screen').toDataURL(), log: document.getElementById('log').innerText, sw: document.getElementById('switchCheck').textContent, objs: document.getElementById('objs').textContent }));
    fs.writeFileSync(`${dir}/${scenario === 'base' ? k : 'x_' + scenario + '_' + k}.png`, Buffer.from(o.url.split(',')[1], 'base64')); console.log(k, o.objs, o.sw, o.log.replace(/\n/g, ' | '));
  }
  await b.close(); srv.close();
})();
