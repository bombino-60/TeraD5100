#!/usr/bin/env node
/**
 * Mini server HTTP per scaricare l'APK TeraD5100 dal telefono sulla stessa rete Wi-Fi del PC.
 *
 * Uso:  node tools/serve-apk.mjs [--port 8080] [--apk percorso\TeraD5100.apk]   (dalla cartella del progetto)
 * Poi dal browser del telefono:  http://<IP-del-PC>:8080/
 */
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(__dirname, '..');
const args = process.argv.slice(2);
function argValue(name, def) {
  const i = args.indexOf(name);
  return i >= 0 && i + 1 < args.length ? args[i + 1] : def;
}
const PORT = parseInt(argValue('--port', '8080'), 10);
const APK = path.resolve(argValue('--apk', path.join(root, 'dist', 'TeraD5100.apk')));
const APK_NAME = 'TeraD5100.apk';
const PDF = path.join(root, 'dist', 'TeraD5100-comandi-pistola.pdf');
const PDF_NAME = 'TeraD5100-comandi-pistola.pdf';

function localAddresses() {
  const list = [];
  for (const [name, addrs] of Object.entries(os.networkInterfaces())) {
    for (const a of addrs || []) {
      if (a.family === 'IPv4' && !a.internal) list.push({ name, address: a.address });
    }
  }
  return list;
}

function esc(s) {
  return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function page(req) {
  const addrs = localAddresses();
  const wifi = addrs.find((a) => /wi-?fi|wlan|wireless/i.test(a.name)) || addrs[0];
  const host = req.headers.host || (wifi ? wifi.address + ':' + PORT : 'localhost:' + PORT);
  const base = 'http://' + host;
  let stat = null;
  try { stat = fs.statSync(APK); } catch { /* apk mancante */ }
  let pdfStat = null;
  try { pdfStat = fs.statSync(PDF); } catch { /* pdf mancante */ }
  const sizeKb = stat ? Math.round(stat.size / 1024) : 0;
  const date = stat ? stat.mtime.toLocaleString('it-IT') : '—';
  const otherAddresses = addrs.filter((a) => !wifi || a.address !== wifi.address)
    .map((a) => `<a href="http://${esc(a.address)}:${PORT}/">http://${esc(a.address)}:${PORT}/</a> (${esc(a.name)})`).join(' · ');
  return `<!DOCTYPE html>
<html lang="it"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>TeraD5100e — Scarica l'app</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; }
  body { margin: 0; background: #0a1020; color: #e8eef9; font-family: system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif; line-height: 1.45; }
  main { max-width: 560px; margin: 0 auto; padding: 22px 18px 40px; }
  h1 { font-size: 30px; margin: 6px 0 2px; font-weight: 800; letter-spacing: -.3px; }
  h1 .t { color: #f26a2e; }
  .sub { color: #93a0b8; font-size: 14px; margin-bottom: 18px; }
  .card { background: #121b30; border: 1px solid #243252; border-radius: 16px; padding: 16px; margin: 12px 0; }
  .btn { display: block; text-align: center; background: #f26a2e; color: #fff; text-decoration: none; font-weight: 800; font-size: 18px; padding: 16px 12px; border-radius: 14px; margin: 4px 0 10px; }
  .btn:active { background: #d9561f; }
  .meta { color: #93a0b8; font-size: 13px; text-align: center; }
  .url { background: #060d1a; border: 1px solid #8f3a12; border-radius: 10px; padding: 10px 12px; font-family: ui-monospace, Consolas, monospace; color: #f5b841; word-break: break-all; margin: 8px 0; }
  h2 { font-size: 13px; letter-spacing: .08em; text-transform: uppercase; color: #93a0b8; margin: 0 0 8px; }
  ol { margin: 0; padding-left: 20px; font-size: 14.5px; }
  li { margin: 6px 0; }
  code { font-family: ui-monospace, Consolas, monospace; background: #0b1322; border: 1px solid #243252; padding: 1px 6px; border-radius: 6px; font-size: 13px; color: #f5b841; }
  .ok { color: #34d399; font-weight: 700; }
  .warn { color: #f5b841; font-size: 13px; }
  a { color: #60a5fa; }
</style></head>
<body><main>
  <h1><span class="t">Tera</span>D5100e</h1>
  <div class="sub">Emulatore del lettore Tera D5100 — app Android (APK)</div>

  <div class="card">
    <a class="btn" href="/${APK_NAME}" download="${APK_NAME}">⬇ Scarica ${APK_NAME}</a>
    <div class="meta">${sizeKb} KB · aggiornato ${esc(date)} · package <code>it.terad5100</code> · Android 7.0+</div>
    <div class="meta" style="margin-top:8px">${stat ? '<span class="ok">APK disponibile</span>' : '<span style="color:#f87171">APK non trovato sul server</span>'}</div>
  </div>

  <div class="card">
    <a class="btn" style="background:#2f4a78" href="/${PDF_NAME}" download="${PDF_NAME}">📄 Comandi per la pistola (PDF)</a>
    <div class="meta">Codici a barre da scansionare con la pistola reale per ottenere lo stesso output dell'emulatore${pdfStat ? ' · ' + Math.round(pdfStat.size / 1024) + ' KB' : ''}</div>
  </div>

  <div class="card">
    <h2>Come installarla sul telefono</h2>
    <ol>
      <li>Collega il telefono alla <b>stessa rete Wi-Fi del PC</b> (quella del ricevitore).</li>
      <li>Apri questa pagina dal browser del telefono e tocca <b>Scarica ${APK_NAME}</b>.</li>
      <li>Apri il file scaricato (notifiche o Download); se richiesto, consenti l'installazione da origini sconosciute per il browser.</li>
      <li>Apri <b>TeraD5100e</b> e concedi il permesso <b>Fotocamera</b>.</li>
      <li>Avvia <code>TeraD5100-Ricevitore.exe</code> sul PC: l'app trova il ricevitore da sola. In alternativa tocca la riga <i>Non collegato</i> e inserisci IP del PC e porta <code>51700</code>.</li>
      <li>Tocca <b>GRILLETTO</b>, inquadra un codice: letto, elaborato e trasmesso al PC (tastiera HID o COM virtuale con <code>%%SpecCodeAE</code>).</li>
    </ol>
  </div>

  <div class="card">
    <h2>Indirizzi di questo PC</h2>
    <div class="url">${esc(base)}/</div>
    ${otherAddresses ? `<div class="meta" style="text-align:left">Altri indirizzi: ${otherAddresses}</div>` : ''}
    <p class="warn" style="margin:10px 0 0">L'indirizzo del PC può cambiare se il router assegna un IP diverso: in tal caso usa l'indirizzo mostrato qui dal PC.</p>
  </div>
</main></body></html>`;
}

const server = http.createServer((req, res) => {
  const t = new Date().toISOString();
  const ip = (req.socket.remoteAddress || '').replace('::ffff:', '');
  const url = (req.url || '/').split('?')[0];
  if (req.method !== 'GET' && req.method !== 'HEAD') {
    res.writeHead(405, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Metodo non consentito');
    console.log(t, ip, req.method, url, 405);
    return;
  }
  if (url === '/' || url === '/index.html') {
    const html = page(req);
    res.writeHead(200, {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      'Content-Length': Buffer.byteLength(html),
    });
    res.end(req.method === 'HEAD' ? undefined : html);
    console.log(t, ip, req.method, url, 200, 'pagina');
    return;
  }
  if (url === '/' + APK_NAME || url === '/TeraD5100.apk') {
    let stat;
    try { stat = fs.statSync(APK); } catch {
      res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
      res.end('APK non trovato');
      console.log(t, ip, req.method, url, 404);
      return;
    }
    res.writeHead(200, {
      'Content-Type': 'application/vnd.android.package-archive',
      'Content-Length': stat.size,
      'Content-Disposition': `attachment; filename="${APK_NAME}"`,
      'Cache-Control': 'no-store',
    });
    if (req.method === 'HEAD') {
      res.end();
    } else {
      const stream = fs.createReadStream(APK);
      stream.on('error', () => { try { res.destroy(); } catch { /* ignore */ } });
      stream.pipe(res);
    }
    console.log(t, ip, req.method, url, 200, stat.size + ' byte');
    return;
  }
  if (url === '/' + PDF_NAME) {
    let stat;
    try { stat = fs.statSync(PDF); } catch {
      res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
      res.end('PDF non trovato');
      return;
    }
    res.writeHead(200, {
      'Content-Type': 'application/pdf',
      'Content-Length': stat.size,
      'Content-Disposition': `attachment; filename="${PDF_NAME}"`,
      'Cache-Control': 'no-store',
    });
    if (req.method === 'HEAD') res.end();
    else fs.createReadStream(PDF).pipe(res);
    console.log(t, ip, req.method, url, 200, stat.size + ' byte');
    return;
  }
  if (url === '/health') {
    res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('ok');
    return;
  }
  res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
  res.end('Non trovato');
  console.log(t, ip, req.method, url, 404);
});

if (!fs.existsSync(APK)) console.error('ATTENZIONE: APK non trovato in ' + APK);
server.listen(PORT, '0.0.0.0', () => {
  console.log('TeraD5100e APK server su porta ' + PORT + ' — APK: ' + APK);
  for (const a of localAddresses()) console.log('  http://' + a.address + ':' + PORT + '/  (' + a.name + ')');
});
