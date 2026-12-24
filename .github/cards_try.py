"""Runs on the hosted runner: compiles the app, runs the named tests (or a part of all), and says in lines that start with "TRY|" what came of it."""
import json, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from pathlib import Path
part = sys.argv[1]; root = Path.cwd(); want = json.loads((root / '.github/cards_try.json').read_text())
def say(x):
    for l in x.split('\n'): print('TRY|' + l, flush=True)
env = {**os.environ, 'TRY_JSON': str(root / '.github/cards_try.json'), 'TRY_PART': part, 'JAVA_TOOL_OPTIONS': '-Xmx2g -XX:MaxMetaspaceSize=1g'}
def gradle(what, *tasks, heap='7g'):
    t = time.time(); lines = []
    p = subprocess.Popen(['./gradlew', '--no-daemon', '-I', str(root / '.github/cards_try.init.gradle'), *tasks, '-Pkotlin.compiler.execution.strategy=in-process',
                          f'-Dorg.gradle.jvmargs=-Xmx{heap} -XX:MaxMetaspaceSize=2g -XX:+UseParallelGC'], cwd=root / 'client', env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors='replace')
    for l in p.stdout: print(l, end='', flush=True); lines.append(l.rstrip('\n'))
    rc = p.wait(); say(f'{what}: rc={rc}, {time.time() - t:.0f} s')
    if rc:
        bad = [l.replace(f'file://{root}/', '').replace(f'{root}/', '') for l in lines if re.match(r'e: |.*error:', l)]
        say('\n'.join(bad[:60]) if bad else '\n'.join(lines[-60:]))
    return rc
if part == 'android':
    rc = gradle('android and desktop', ':shared:compileKotlinDesktop', ':shared:compileDebugKotlinAndroid', ':androidApp:compileDebugKotlin')
    if not rc:
        r = subprocess.run([sys.executable, '-I', 'packaging/check_method_size.py', '--top', '6'], capture_output=True, text=True); rc = r.returncode; say(r.stdout + r.stderr)
    say(f'rc={rc}'); sys.exit(0)
rc = gradle('app and tests', ':shared:desktopTest')
if rc: say(f'rc={rc}'); sys.exit(0)
n = bad = skipped = 0; seen = []; out = []
for x in sorted((root / 'client/shared/build/test-results/desktopTest').glob('*.xml')):
    s = ET.parse(x).getroot(); seen.append((s.get('name').split('.')[-1], float(s.get('time') or 0))); wrong = 0
    for c in s.iter('testcase'):
        n += 1; skipped += c.find('skipped') is not None
        f = c.find('failure') if c.find('failure') is not None else c.find('error')
        if f is None: continue
        bad += 1; wrong += 1
        text = [l for l in (f.text or '').split('\n') if l.strip() and not re.search(r'at (java\.|jdk\.|junit\.|org\.junit|org\.gradle|kotlin\.|kotlinx\.|sun\.|com\.sun)', l)]
        out.append(f'✗ {c.get("name")}({c.get("classname")})\n   ' + '\n   '.join(l[:500] for l in text[:14]))
    if wrong:                                       # what the class wrote, for the whole log
        for tag in ('system-out', 'system-err'):
            e = s.find(tag); lines = ((e.text if e is not None else '') or '').split('\n')
            print(f'── {tag} of {s.get("name")}, the last {min(len(lines), 400)} lines ──'); print('\n'.join(lines[-400:]))
say(f'{len(seen)} test class(es)' + (': ' + ', '.join(f'{a} {b:.0f} s' if b >= 20 else a for a, b in seen)[:3000] if '/' not in part else ', the slowest: ' + ', '.join(f'{a} {b:.0f} s' for a, b in sorted(seen, key=lambda x: -x[1])[:5])))
missed = [g for g in want['tests'] if '/' not in part and not any(re.fullmatch(re.escape(g).replace(r'\*', '.*').replace(r'\?', '.'), k) for k, _ in seen)]
if missed: say('no test class is called: ' + ' '.join(missed))
say(f'OK ({n} tests, {skipped} skipped)' if not bad else f'Tests run: {n},  Failures: {bad}, skipped: {skipped}')
for o in out[:60]: say(o)
say(f'rc={1 if bad or not n else 0}')
