#!/usr/bin/env node
/**
 * Compila l'APK Android di TeraD5100 senza Gradle: usa direttamente gli strumenti
 * Android SDK (aapt2, d8, zipalign, apksigner) + JDK (javac, jar, keytool) + ZXing core.
 *
 * Requisiti: Android SDK (platforms;android-35, build-tools;35.0.0) in %ANDROID_SDK_ROOT%
 * oppure %LOCALAPPDATA%\Android\Sdk; JDK 17+; Python 3 con Pillow.
 * Uso: node android/build-apk.mjs   (dalla cartella del progetto)
 * Output: dist/TeraD5100.apk
 */
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const projectDir = path.resolve(__dirname, '..');
const distDir = path.join(projectDir, 'dist');
const workDir = path.join(__dirname, 'build', 'work');
const OUT_NAME = 'TeraD5100.apk';
const KEYSTORE = path.join(__dirname, 'keystore', 'terad5100.jks');
const KS_PASS = 'terad5100';
const KEY_ALIAS = 'terad5100';

function fail(msg) {
  console.error('\nERRORE: ' + msg);
  process.exit(1);
}

function quote(s) {
  const str = String(s);
  if (/^[A-Za-z0-9_./:=+\\-]+$/.test(str)) return str;
  return '"' + str.replace(/"/g, '\\"') + '"';
}

function run(cmd, args, opts = {}) {
  const line = [cmd, ...args].map(quote).join(' ');
  console.log('\n> ' + line);
  const res = spawnSync(line, {
    cwd: opts.cwd ?? __dirname,
    shell: true,
    stdio: 'inherit',
    env: process.env,
  });
  if (res.status !== 0) fail(`Comando fallito (${res.status}): ${line}`);
}

function findJavaHome() {
  if (process.env.JAVA_HOME && fs.existsSync(path.join(process.env.JAVA_HOME, 'bin', 'javac.exe'))) return process.env.JAVA_HOME;
  const probe = spawnSync('where javac', { shell: true, encoding: 'utf8' });
  if (probe.status === 0) {
    const p = probe.stdout.split(/\r?\n/).find((l) => l.trim().toLowerCase().endsWith('javac.exe'));
    if (p) return path.dirname(path.dirname(p.trim()));
  }
  return null;
}

function findSdk() {
  const candidates = [
    process.env.ANDROID_SDK_ROOT,
    process.env.ANDROID_HOME,
    path.join(os.homedir(), 'AppData', 'Local', 'Android', 'Sdk'),
    'C:\\Android\\Sdk',
  ].filter(Boolean);
  for (const dir of candidates) {
    if (fs.existsSync(path.join(dir, 'build-tools')) && fs.existsSync(path.join(dir, 'platforms'))) return dir;
  }
  fail('Android SDK non trovato. Imposta ANDROID_SDK_ROOT o installa platforms;android-35 e build-tools;35.0.0.');
}

function listJava(dir) {
  const out = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...listJava(p));
    else if (entry.name.endsWith('.java')) out.push(p);
  }
  return out;
}

const javaHome = findJavaHome();
if (!javaHome) fail('JDK non trovato (serve javac/keytool/jar). Installa un JDK o imposta JAVA_HOME.');
process.env = { ...process.env, JAVA_HOME: javaHome };
const binJava = path.join(javaHome, 'bin');
const sdk = findSdk();
const buildToolsRoot = path.join(sdk, 'build-tools');
const buildToolsVersion = fs.readdirSync(buildToolsRoot, { withFileTypes: true })
  .filter((d) => d.isDirectory() && fs.existsSync(path.join(buildToolsRoot, d.name, 'aapt2.exe')))
  .map((d) => d.name)
  .sort((a, b) => b.localeCompare(a, undefined, { numeric: true }))[0];
if (!buildToolsVersion) fail('build-tools Android non trovati nello SDK.');
const bt = path.join(buildToolsRoot, buildToolsVersion);
const platformsRoot = path.join(sdk, 'platforms');
const platformVersion = fs.readdirSync(platformsRoot, { withFileTypes: true })
  .filter((d) => fs.existsSync(path.join(platformsRoot, d.name, 'android.jar')))
  .map((d) => d.name)
  .sort((a, b) => b.localeCompare(a, undefined, { numeric: true }))[0];
if (!platformVersion) fail('Platform Android (android.jar) non trovata nello SDK.');
const androidJar = path.join(platformsRoot, platformVersion, 'android.jar');
const zxingJar = path.join(__dirname, 'libs', 'core-3.5.3.jar');
if (!fs.existsSync(zxingJar)) fail('Libreria ZXing mancante: ' + zxingJar);
const python = process.env.PYTHON || 'python';

console.log('SDK:', sdk);
console.log('build-tools:', buildToolsVersion, '| platform:', platformVersion);
console.log('JDK:', javaHome);

// 0. Catalogo comandi + icone
run(python, [path.join(projectDir, 'tools', 'gen_catalog.py')], { cwd: projectDir });
run(python, [path.join('tools', 'make_icons.py')], { cwd: __dirname });

fs.rmSync(workDir, { recursive: true, force: true });
fs.mkdirSync(path.join(workDir, 'gen'), { recursive: true });
fs.mkdirSync(path.join(workDir, 'classes'), { recursive: true });
fs.mkdirSync(path.join(workDir, 'dex'), { recursive: true });
fs.mkdirSync(distDir, { recursive: true });
fs.mkdirSync(path.dirname(KEYSTORE), { recursive: true });

// 1. Risorse con aapt2
run(path.join(bt, 'aapt2.exe'), ['compile', '--dir', 'res', '-o', path.join(workDir, 'res.zip')], { cwd: __dirname });
run(path.join(bt, 'aapt2.exe'), [
  'link',
  '-o', path.join(workDir, 'base.apk'),
  '-I', androidJar,
  '--manifest', path.join(__dirname, 'AndroidManifest.xml'),
  '--java', path.join(workDir, 'gen'),
  '--min-sdk-version', '24',
  '--target-sdk-version', '35',
  path.join(workDir, 'res.zip'),
], { cwd: __dirname });

// 2. Sorgenti Java + R.java
const sources = [
  ...listJava(path.join(__dirname, 'src')),
  ...listJava(path.join(workDir, 'gen')),
];
run(path.join(binJava, 'javac.exe'), [
  '-encoding', 'UTF-8',
  '--release', '8',
  '-Xlint:-options',
  '-classpath', [androidJar, zxingJar].join(path.delimiter),
  '-d', path.join(workDir, 'classes'),
  ...sources,
], { cwd: __dirname });

// 3. Classi -> jar -> dex con d8
run(path.join(binJava, 'jar.exe'), [
  '--create',
  '--file', path.join(workDir, 'classes.jar'),
  '-C', path.join(workDir, 'classes'),
  '.',
], { cwd: __dirname });
run(path.join(bt, 'd8.bat'), [
  '--release',
  '--lib', androidJar,
  '--min-api', '24',
  '--output', path.join(workDir, 'dex'),
  path.join(workDir, 'classes.jar'),
  zxingJar,
], { cwd: __dirname });
const dexPath = path.join(workDir, 'dex', 'classes.dex');
if (!fs.existsSync(dexPath)) fail('d8 non ha prodotto classes.dex');

// 4. Assemblaggio APK (resources.arsc e classes.dex non compressi)
run(python, [
  path.join(__dirname, 'tools', 'repack_apk.py'),
  path.join(workDir, 'base.apk'),
  dexPath,
  path.join(workDir, 'unaligned.apk'),
], { cwd: __dirname });

// 5. Allineamento e firma
run(path.join(bt, 'zipalign.exe'), [
  '-f', '-p', '4',
  path.join(workDir, 'unaligned.apk'),
  path.join(workDir, 'aligned.apk'),
], { cwd: __dirname });

if (!fs.existsSync(KEYSTORE)) {
  console.log('\nCreazione keystore di firma locale (solo per installazione diretta, non per Play Store)...');
  run(path.join(binJava, 'keytool.exe'), [
    '-genkeypair', '-v',
    '-keystore', KEYSTORE,
    '-storepass', KS_PASS,
    '-keypass', KS_PASS,
    '-alias', KEY_ALIAS,
    '-keyalg', 'RSA',
    '-keysize', '2048',
    '-validity', '10000',
    '-dname', 'CN=TeraD5100 Emulator, OU=Scanner, O=TeraD5100, L=Italia, C=IT',
  ], { cwd: __dirname });
}

const signedApk = path.join(workDir, OUT_NAME);
run(path.join(bt, 'apksigner.bat'), [
  'sign',
  '--ks', KEYSTORE,
  '--ks-key-alias', KEY_ALIAS,
  '--ks-pass', `pass:${KS_PASS}`,
  '--key-pass', `pass:${KS_PASS}`,
  '--out', signedApk,
  path.join(workDir, 'aligned.apk'),
], { cwd: __dirname });

run(path.join(bt, 'apksigner.bat'), ['verify', '--verbose', '--print-certs', signedApk], { cwd: __dirname });

const finalApk = path.join(distDir, OUT_NAME);
fs.copyFileSync(signedApk, finalApk);
run(path.join(bt, 'aapt2.exe'), ['dump', 'badging', finalApk], { cwd: __dirname });

const sizeKb = Math.round(fs.statSync(finalApk).size / 1024);
console.log(`\nAPK generato: ${finalApk} (${sizeKb} KB)`);
