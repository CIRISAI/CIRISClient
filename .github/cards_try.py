"""Runs on the hosted runner: compiles the app, runs the named tests (or a part of all), and says in lines that start with "TRY|" what came of it."""
import datetime, json, os, re, subprocess, sys, threading, time
import xml.etree.ElementTree as ET
from pathlib import Path
part = sys.argv[1]; root = Path.cwd(); want = json.loads((root / '.github/cards_try.json').read_text())
def say(x):
    for l in x.split('\n'): print('TRY|' + l, flush=True)
env = {**os.environ, 'TRY_JSON': str(root / '.github/cards_try.json'), 'TRY_PART': part, 'JAVA_TOOL_OPTIONS': '-Xmx2g -XX:MaxMetaspaceSize=1g'}
STILL = 240                                       # a test that stands at the same place this long (seconds) hangs; the slowest whole class takes about two minutes
def stacks(pid):
    """The threads of a test process: {name: [frames]}."""
    r = subprocess.run(['jstack', pid], capture_output=True, text=True, errors='replace'); th = {}; name = None
    for l in r.stdout.split('\n'):
        m = re.match(r'"([^"]+)"', l)
        if m: name = m.group(1); th[name] = []
        elif name and l.strip(): th[name].append(l.strip())
        elif not l.strip(): name = None
    return th
def watch(p):
    """Looks every 30 s where each test process stands. One that stands in the same test for STILL seconds is named with its stacks and ended, so that the run says which test it was."""
    at = {}
    while p.poll() is None:
        time.sleep(30)
        try:
            ps = subprocess.run(['ps', '-eo', 'pid,args'], capture_output=True, text=True).stdout.split('\n')
            for pid in [l.split()[0] for l in ps if 'GradleWorkerMain' in l and 'java' in l.split()[1]]:
                th = stacks(pid)
                test = next((re.sub(r'\(.*', '', f)[3:] for f in reversed(th.get('Test worker', [])) if f.startswith('at ai.ciris.')), None)
                if test is None: at.pop(pid, None); continue
                if at.get(pid, ('',))[0] != test: at[pid] = (test, time.time()); continue
                if time.time() - at[pid][1] < STILL: continue
                say(f'STANDS STILL for {time.time() - at[pid][1]:.0f} s, ended: {test}')
                for n, f in th.items():
                    if n in ('Test worker', 'AWT-EventQueue-0') or any('ai.ciris' in x for x in f): say(f'  "{n}"\n    ' + '\n    '.join(x[:200] for x in f[:45]))
                subprocess.run(['kill', '-9', pid]); at.pop(pid, None)
        except Exception as e: print('watch:', e, flush=True)
def gradle(what, *tasks, heap='7g'):
    t = time.time(); lines = []
    p = subprocess.Popen(['./gradlew', '--no-daemon', '-I', str(root / '.github/cards_try.init.gradle'), *tasks, '-Pkotlin.compiler.execution.strategy=in-process',
                          f'-Dorg.gradle.jvmargs=-Xmx{heap} -XX:MaxMetaspaceSize=2g -XX:+UseParallelGC'], cwd=root / 'client', env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors='replace')
    threading.Thread(target=watch, args=(p,), daemon=True).start()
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
n = bad = skipped = 0; seen = []; out = []; ran = []
for x in sorted((root / 'client/shared/build/test-results/desktopTest').glob('*.xml')):
    s = ET.parse(x).getroot(); seen.append((s.get('name').split('.')[-1], float(s.get('time') or 0))); wrong = 0
    said = (s.findtext('system-out') or ''); at = datetime.datetime.fromisoformat((s.get('timestamp') or '2000-01-01T00:00:00').replace('Z', '')).timestamp()
    ran.append((at, at + seen[-1][1], seen[-1][0], said.count('agent answered 429'), [l for l in said.split('\n') if '[AgentRateGovernor] held' in l]))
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
ran.sort(); hms = lambda x: datetime.datetime.fromtimestamp(x).strftime('%H:%M:%S')
if any(b - a >= 120 for a, b, *_ in ran):           # a class of minutes: were its requests held back because an earlier class of the same process met a limit?
    say('ran in this order (start, seconds, class; 429 = its server refused a request for its number, held = a request waited for that):')
    say('\n'.join(f'  {hms(a)} {b - a:4.0f} {c}' + (f'  429 ×{k}' if k else '') + (f'  held ×{len(h)}: {h[0][:150]}' if h else '') for a, b, c, k, h in ran))
missed = [g for g in want['tests'] if '/' not in part and not any(re.fullmatch(re.escape(g).replace(r'\*', '.*').replace(r'\?', '.'), k) for k, _ in seen)]
if missed: say('no test class is called: ' + ' '.join(missed))
say(f'OK ({n} tests, {skipped} skipped)' if not bad else f'Tests run: {n},  Failures: {bad}, skipped: {skipped}')
for o in out[:60]: say(o)
say(f'rc={1 if bad or not n else 0}')
