#!/usr/bin/env python3
"""Build Digest Desk APK without Gradle: fetch build-tools + platform from dl.google.com,
then aapt2 -> javac -> d8 -> zipalign -> apksigner."""
import os, sys, subprocess, urllib.request, zipfile, xml.etree.ElementTree as ET, glob, shutil, secrets
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CACHE = os.path.join(ROOT, '.sdk'); OUT = os.path.join(ROOT, 'out')
BT, PLAT = 'build-tools;35.0.0', 'platforms;android-35'
REPO = 'https://dl.google.com/android/repository/'
def run(cmd, **kw):
    print('+', ' '.join(cmd)); subprocess.run(cmd, check=True, **kw)
def fetch(url, dest):
    if os.path.exists(dest): return dest
    print('download', url)
    with urllib.request.urlopen(url, timeout=300) as r, open(dest + '.part', 'wb') as f: shutil.copyfileobj(r, f)
    os.rename(dest + '.part', dest); return dest
def pkg_url(xml, path):
    root = ET.fromstring(xml)
    for rp in root.iter():
        if not rp.tag.endswith('remotePackage') or rp.get('path') != path: continue
        for ar in rp.iter():
            if not ar.tag.endswith('archive'): continue
            host = [c.text for c in ar.iter() if c.tag.endswith('host-os')]
            if host and host[0] != 'linux': continue
            url = [c.text for c in ar.iter() if c.tag.endswith('url')]
            if url: return url[0]
    raise SystemExit('package not found: ' + path)
def unpack(zpath, dest):
    if os.path.isdir(dest): return dest
    with zipfile.ZipFile(zpath) as z: z.extractall(dest + '.tmp')
    os.rename(dest + '.tmp', dest)
    for f in glob.glob(dest + '/**/*', recursive=True):
        if os.path.isfile(f) and (os.path.basename(f) in ('aapt2', 'd8', 'zipalign', 'apksigner') or f.endswith('.so')): os.chmod(f, 0o755)
    return dest
os.makedirs(CACHE, exist_ok=True); shutil.rmtree(OUT, ignore_errors=True); os.makedirs(OUT)
xml = urllib.request.urlopen(REPO + 'repository2-3.xml', timeout=120).read()
bt = unpack(fetch(REPO + pkg_url(xml, BT), os.path.join(CACHE, 'bt.zip')), os.path.join(CACHE, 'bt'))
pl = unpack(fetch(REPO + pkg_url(xml, PLAT), os.path.join(CACHE, 'pl.zip')), os.path.join(CACHE, 'pl'))
find = lambda base, name: [p for p in glob.glob(base + '/**/' + name, recursive=True) if os.path.isfile(p)][0]
aapt2, d8, zipalign, apksigner = (find(bt, n) for n in ('aapt2', 'd8', 'zipalign', 'apksigner'))
android_jar = find(pl, 'android.jar')
res_zip = os.path.join(OUT, 'res.zip'); gen = os.path.join(OUT, 'gen'); cls = os.path.join(OUT, 'classes'); dex = os.path.join(OUT, 'dex')
for d in (gen, cls, dex): os.makedirs(d)
run([aapt2, 'compile', '--dir', os.path.join(ROOT, 'res'), '-o', res_zip])
base = os.path.join(OUT, 'base.apk')
run([aapt2, 'link', '-o', base, '-I', android_jar, '--manifest', os.path.join(ROOT, 'AndroidManifest.xml'),
     '--min-sdk-version', '26', '--target-sdk-version', '35', '--version-code', '1', '--version-name', '1.0',
     '--java', gen, res_zip])
srcs = glob.glob(os.path.join(ROOT, 'src', '**', '*.java'), recursive=True) + glob.glob(os.path.join(gen, '**', '*.java'), recursive=True)
run(['javac', '--release', '11', '-classpath', android_jar, '-d', cls] + srcs)
run([d8, '--release', '--min-api', '26', '--lib', android_jar, '--output', dex] + glob.glob(os.path.join(cls, '**', '*.class'), recursive=True))
with zipfile.ZipFile(base, 'a') as z: z.write(os.path.join(dex, 'classes.dex'), 'classes.dex')
aligned = os.path.join(OUT, 'aligned.apk'); run([zipalign, '-f', '-p', '4', base, aligned])
ks = os.path.join(ROOT, 'desk-signing.p12'); pw_file = os.path.join(ROOT, 'desk-signing.pass')
if not os.path.exists(ks):
    pw = secrets.token_urlsafe(18); open(pw_file, 'w').write(pw)
    run(['keytool', '-genkeypair', '-keystore', ks, '-storetype', 'PKCS12', '-alias', 'desk', '-keyalg', 'RSA', '-keysize', '3072',
         '-validity', '20000', '-storepass', pw, '-keypass', pw, '-dname', 'CN=Digest Desk, O=Ofir Paz'])
pw = open(pw_file).read().strip()
final = os.path.join(OUT, 'DigestDesk.apk')
run([apksigner, 'sign', '--ks', ks, '--ks-key-alias', 'desk', '--ks-pass', 'pass:' + pw, '--out', final, aligned])
run([apksigner, 'verify', '--verbose', '--print-certs', final])
run([aapt2, 'dump', 'badging', final])
print('APK:', final, os.path.getsize(final), 'bytes')
