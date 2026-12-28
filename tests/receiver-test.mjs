#!/usr/bin/env node
/**
 * Test di integrazione del ricevitore Windows (TeraD5100-Ricevitore.exe):
 * avvia l'exe, verifica discovery UDP, handshake TCP, scan, batch, ping
 * e la modalita' USB-COM (COM virtuale: endpoint seriale TCP + named pipe).
 *
 * Uso: node tests/receiver-test.mjs [--no-spawn] [--port 54320]
 * (il test parte sempre con --no-hid: non deve digitare nella finestra attiva del PC)
 */
import { spawn } from 'node:child_process';
import dgram from 'node:dgram';
import net from 'node:net';
import path from 'node:path';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(__dirname, '..');
const exe = path.join(root, 'dist', 'TeraD5100-Ricevitore.exe');
const args = process.argv.slice(2);
const noSpawn = args.includes('--no-spawn');
const portIdx = args.indexOf('--port');
const PORT = portIdx >= 0 ? parseInt(args[portIdx + 1], 10) : 51700;
const COM_PORT = PORT + 2;          // endpoint seriale TCP del COM virtuale
const PIPE = 'TeraD5100-COM-TEST';

function sleep(ms) { return new Promise((r) => setTimeout(r, ms)); }
const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond, detail: detail || '' });
  console.log((cond ? 'OK   ' : 'FAIL ') + name + (detail ? ' — ' + detail : ''));
}

function udpDiscover(timeoutMs = 1200) {
  return new Promise((resolve) => {
    const sock = dgram.createSocket('udp4');
    const found = [];
    sock.on('message', (msg, rinfo) => {
      try { found.push({ ...JSON.parse(msg.toString('utf8')), from: rinfo.address }); } catch { /* ignore */ }
    });
    sock.bind(() => {
      sock.setBroadcast(true);
      const msg = Buffer.from('TERAD5100_DISCOVER');
      sock.send(msg, PORT + 1, '127.0.0.1', () => {});
      setTimeout(() => { try { sock.close(); } catch {} resolve(found); }, timeoutMs);
    });
  });
}

function openClient() {
  return new Promise((resolve, reject) => {
    const sock = net.connect({ host: '127.0.0.1', port: PORT });
    let buf = '';
    const queue = [];
    const waiters = [];
    sock.on('data', (d) => {
      buf += d.toString('utf8');
      let idx;
      while ((idx = buf.indexOf('\n')) >= 0) {
        const line = buf.slice(0, idx).trim();
        buf = buf.slice(idx + 1);
        if (!line) continue;
        let obj; try { obj = JSON.parse(line); } catch { continue; }
        if (waiters.length) waiters.shift()(obj); else queue.push(obj);
      }
    });
    sock.on('error', reject);
    sock.on('connect', () => {
      resolve({
        send(obj) { sock.write(JSON.stringify(obj) + '\n'); },
        next(timeoutMs = 3000) {
          return new Promise((res, rej) => {
            if (queue.length) return res(queue.shift());
            const t = setTimeout(() => rej(new Error('timeout in attesa di messaggio')), timeoutMs);
            waiters.push((o) => { clearTimeout(t); res(o); });
          });
        },
        close() { sock.end(); sock.destroy(); },
      });
    });
  });
}

/** Client "seriale": si collega a un endpoint (TCP o named pipe) e accumula i byte ricevuti. */
function openSink(target) {
  return new Promise((resolve, reject) => {
    const sock = typeof target === 'number' ? net.connect({ host: '127.0.0.1', port: target }) : net.connect(target);
    const chunks = [];
    sock.on('data', (d) => chunks.push(d));
    sock.on('error', reject);
    sock.on('connect', () => resolve({
      text() { return Buffer.concat(chunks).toString('utf8'); },
      hex() { return Buffer.concat(chunks).toString('hex'); },
      clear() { chunks.length = 0; },
      close() { try { sock.destroy(); } catch {} },
    }));
  });
}

async function main() {
  if (!fs.existsSync(exe)) { console.error('EXE mancante: ' + exe); process.exit(1); }
  let proc = null;
  if (!noSpawn) {
    // --no-hid: il test non deve digitare nella finestra attiva del PC
    proc = spawn(exe, ['--port', String(PORT), '--udp-port', String(PORT + 1), '--com-tcp', String(COM_PORT), '--pipe', PIPE, '--no-hid'], { detached: false, stdio: 'ignore' });
    await sleep(1800);
  }
  try {
    // 1. discovery UDP
    const found = await udpDiscover();
    const reply = found.find((f) => f.app === 'TeraD5100-Ricevitore' && f.port === PORT);
    check('UDP discovery: risposta del ricevitore', !!reply, JSON.stringify(reply || found));
    check('UDP discovery: porta corretta', reply && reply.port === PORT, reply && String(reply.port));

    // 2. handshake
    const c = await openClient();
    c.send({ v: 1, type: 'hello', role: 'scanner', model: 'Tera D5100', fw: '02.1.04', device: 'Test Node' });
    const welcome = await c.next();
    check('TCP welcome', welcome.type === 'welcome' && welcome.receiver === 'TeraD5100-Ricevitore', JSON.stringify(welcome));
    check('TCP welcome: hid', welcome.hid === false, 'hid=' + welcome.hid + ' (atteso false con --no-hid)');

    // 2b. piu' dispositivi collegati insieme (telefono + tablet + ...): il primo NON viene disconnesso
    const c2 = await openClient();
    c2.send({ v: 1, type: 'hello', role: 'scanner', model: 'Tera D5100', fw: '02.1.04', device: 'Test Node 2' });
    const welcome2 = await c2.next();
    check('secondo dispositivo: welcome', welcome2.type === 'welcome', JSON.stringify(welcome2));
    c.send({ v: 1, type: 'ping' });
    const pKeep = await c.next(2000);
    check('multi-dispositivo: il primo resta collegato (pong)', pKeep.type === 'pong', JSON.stringify(pKeep));
    c2.send({ v: 1, type: 'ping' });
    const pKeep2 = await c2.next(2000);
    check('multi-dispositivo: il secondo risponde (pong)', pKeep2.type === 'pong', JSON.stringify(pKeep2));

    // 3. scan in modalita' wireless (2.4G -> solo display perche' --no-hid)
    c.send({ v: 1, type: 'scan', id: 't1', format: 'CODE_128', raw: 'HELLO-123', wire: 'HELLO-123\r\n', wireHex: '48 45 4C 4C 4F 2D 31 32 33 0D 0A', source: 'realtime', iface: '2.4g', ts: Date.now() });
    const a1 = await c.next();
    check('ack scan (2.4G)', a1.type === 'ack' && a1.id === 't1' && a1.ok === true && /solo display/.test(a1.outcome || ''), JSON.stringify(a1));

    // 4. comando con escape
    c.send({ v: 1, type: 'scan', id: 't2', format: 'MANUAL', raw: 'X', wire: 'jX\u001d\t\n', wireHex: '', source: 'command', command: 'test' });
    const a2 = await c.next();
    check('ack comando con caratteri di controllo', a2.type === 'ack' && a2.id === 't2' && a2.ok === true, JSON.stringify(a2));

    // 5. batch wireless
    c.send({ v: 1, type: 'batch', id: 'b1', source: 'memory', iface: '2.4g', ts: Date.now(), items: [
      { format: 'CODE_128', raw: 'MEM-1', wire: 'MEM-1\r\n', ts: Date.now() },
      { format: 'EAN_13', raw: '8001234567890', wire: '8001234567890\r\n', ts: Date.now() },
    ] });
    const a3 = await c.next();
    check('ack batch', a3.type === 'ack' && a3.id === 'b1' && a3.count === 2, JSON.stringify(a3));

    // 6. ping
    c.send({ v: 1, type: 'ping' });
    const p = await c.next();
    check('pong', p.type === 'pong', JSON.stringify(p));

    // 7. status
    c.send({ v: 1, type: 'status', mode: 'storage', records: 2, battery: 96, iface: 'usb-com' });
    c.send({ v: 1, type: 'ping' });
    const p2 = await c.next();
    check('ping dopo status', p2.type === 'pong', JSON.stringify(p2));

    // ============ MODALITA' USB-COM: COM virtuale ============
    const com = await openSink(COM_PORT);
    const pipe = await openSink('\\\\.\\pipe\\' + PIPE);
    await sleep(300);

    // 8. scan USB-COM -> byte sul COM virtuale (TCP), NON su HID
    c.send({ v: 1, type: 'scan', id: 'c1', format: 'CODE_128', raw: 'COM-TEST-1', wire: 'COM-TEST-1\r\n', source: 'realtime', iface: 'usb-com', ts: Date.now() });
    const a4 = await c.next();
    await sleep(300);
    check('ack scan USB-COM', a4.type === 'ack' && a4.id === 'c1' && a4.ok === true, JSON.stringify(a4));
    check('USB-COM: esito sul COM virtuale', /USB-COM/.test(a4.outcome || '') && a4.typed === false, a4.outcome);
    check('USB-COM: byte esatti sul COM TCP', com.text() === 'COM-TEST-1\r\n', JSON.stringify(com.text()));
    check('USB-COM: byte esatti sul named pipe', pipe.text() === 'COM-TEST-1\r\n', JSON.stringify(pipe.text()));

    // 9. caratteri di controllo e terminatore personalizzato (GS 0x1D) sul COM
    com.clear();
    c.send({ v: 1, type: 'scan', id: 'c2', format: 'CODE_128', raw: 'A\u001dB', wire: 'A\u001dB\t\n', source: 'realtime', iface: 'usb-com', ts: Date.now() });
    const a5 = await c.next();
    await sleep(250);
    check('USB-COM: GS e TAB/LF intatti sul COM', com.text() === 'A\u001dB\t\n', JSON.stringify(com.text()) + ' hex=' + com.hex());
    check('USB-COM: ack c2', a5.id === 'c2' && a5.ok === true, JSON.stringify(a5));

    // 10. il codice in modalita' 2.4G NON finisce sul COM
    com.clear();
    c.send({ v: 1, type: 'scan', id: 'c3', format: 'CODE_128', raw: 'WIRELESS', wire: 'WIRELESS\r\n', source: 'realtime', iface: '2.4g', ts: Date.now() });
    const a6 = await c.next();
    await sleep(250);
    check('2.4G: nessun byte sul COM virtuale', com.text() === '', JSON.stringify(com.text()));
    check('2.4G: esito solo display', /solo display/.test(a6.outcome || ''), a6.outcome);

    // 11. batch (Carica tutti i codici) in modalita' USB-COM: record in sequenza sul COM
    com.clear();
    c.send({ v: 1, type: 'batch', id: 'c4', source: 'memory', iface: 'usb-com', ts: Date.now(), items: [
      { format: 'CODE_128', raw: 'MEM-A', wire: 'MEM-A\r\n', ts: Date.now() },
      { format: 'EAN_13', raw: '8001234567890', wire: '8001234567890\r\n', ts: Date.now() },
    ] });
    const a7 = await c.next();
    await sleep(300);
    check('USB-COM: batch di 2 record sul COM', com.text() === 'MEM-A\r\n8001234567890\r\n', JSON.stringify(com.text()));
    check('USB-COM: ack batch', a7.id === 'c4' && a7.ok === true && a7.count === 2, JSON.stringify(a7));

    com.close();
    pipe.close();
    c2.close();
    c.close();
  } finally {
    if (proc) { try { proc.kill(); } catch {} }
  }
  const failed = results.filter((r) => !r.ok);
  console.log('\nTest ricevitore: ' + (results.length - failed.length) + ' superati, ' + failed.length + ' falliti');
  process.exit(failed.length ? 1 : 0);
}

main().catch((e) => { console.error(e); process.exit(1); });
