#!/usr/bin/env node
/**
 * Esegue tutti i test di TeraD5100:
 *  1) test JVM del motore (TeraEngine, Settings, catalogo, EscapeChart, persistenza JSON);
 *  1b) test decodifica 2D (BarcodeDecoder + ZXing) con Data Matrix GS1 e QR GS1 generati al volo;
 *  2) test di integrazione del ricevitore Windows su una porta dedicata (54320), con --no-hid
 *     per non digitare nella finestra attiva del PC.
 *
 * Uso: node tests/run-tests.mjs   (dalla cartella del progetto)
 */
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(__dirname, '..');
const outDir = path.join(root, 'build', 'testclasses');

function listJava(dir) {
  const out = [];
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) out.push(...listJava(p));
    else if (e.name.endsWith('.java')) out.push(p);
  }
  return out;
}

function run(cmd, args, label) {
  console.log('\n=== ' + label + ' ===');
  const r = spawnSync(cmd, args, { stdio: 'inherit', cwd: root });
  if (r.error) { console.error(r.error.message); return false; }
  return r.status === 0;
}

// 0) catalogo aggiornato
if (!run('python', [path.join(root, 'tools', 'gen_catalog.py')], 'Catalogo comandi')) process.exit(1);

// 1) test motore su JVM
fs.rmSync(outDir, { recursive: true, force: true });
fs.mkdirSync(outDir, { recursive: true });
const coreSources = listJava(path.join(root, 'android', 'src', 'it', 'terad5100', 'core'));
const zxingJar = path.join(root, 'android', 'libs', 'core-3.5.3.jar');
const barcodeDecoder = path.join(root, 'android', 'src', 'it', 'terad5100', 'BarcodeDecoder.java');
const sensitiveScanner = path.join(root, 'android', 'src', 'it', 'terad5100', 'SensitiveScanner.java');
let ok = run('javac', ['-encoding', 'UTF-8', '-d', outDir, ...coreSources, path.join(root, 'tests', 'EngineTest.java')], 'Compilazione test motore (JVM)');
if (ok) ok = run('java', ['-Dfile.encoding=UTF-8', '-cp', outDir, 'EngineTest'], 'Test motore TeraEngine');
if (!ok) process.exit(1);

// 1a) test interpretazione GS1/UDI (prodotto, lotto, scadenza) dei codici farmaceutici
ok = run('javac', ['-encoding', 'UTF-8', '-cp', outDir, '-d', outDir, path.join(root, 'tests', 'Gs1ParserTest.java')], 'Compilazione test GS1/UDI');
if (ok) ok = run('java', ['-Dfile.encoding=UTF-8', '-cp', outDir, 'Gs1ParserTest'], 'Test interpretazione GS1/UDI (prodotto, lotto, scadenza)');
if (!ok) process.exit(1);

// 1a-bis) test client HTTP foto verso CRI Magazzino
ok = run('javac', ['-encoding', 'UTF-8', '-cp', outDir, '-d', outDir,
  path.join(root, 'android', 'src', 'it', 'terad5100', 'MagazzinoClient.java'),
  path.join(root, 'tests', 'PhotoClientTest.java')], 'Compilazione test client foto Magazzino');
if (ok) ok = run('java', ['-Dfile.encoding=UTF-8', '-cp', outDir, 'it.terad5100.PhotoClientTest'], 'Test client foto Magazzino (TeraD5100 -> CRI Magazzino)');
if (!ok) process.exit(1);

// 1b) test della pipeline fotocamera -> ZXing -> motore con Data Matrix GS1 e QR GS1 generati al volo
ok = run('javac', ['-encoding', 'UTF-8', '-cp', zxingJar, '-d', outDir, ...coreSources, barcodeDecoder, sensitiveScanner, path.join(root, 'tests', 'DecoderTest.java')], 'Compilazione test decoder (JVM + ZXing)');
if (ok) ok = run('java', ['-Dfile.encoding=UTF-8', '-cp', outDir + path.delimiter + zxingJar, 'it.terad5100.DecoderTest'], 'Test decoder 2D (Data Matrix GS1, QR GS1, rotazione)');
if (!ok) process.exit(1);

// 2) test integrazione ricevitore (porta dedicata, senza HID)
const testPort = 54320; // porta fuori dagli intervalli riservati da Hyper-V/WSL (UDP 51795-51894 su alcuni PC)
ok = run('node', [path.join(root, 'tests', 'receiver-test.mjs'), '--port', String(testPort)], 'Test integrazione ricevitore (porta ' + testPort + ', --no-hid)');
if (!ok) process.exit(1);

console.log('\nTutti i test sono stati superati.');


