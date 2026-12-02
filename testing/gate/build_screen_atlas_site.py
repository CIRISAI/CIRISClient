"""Turn an atlas capture into a browsable page for the UX team.

The atlas is a flat directory of PNGs; what a designer needs is the SHAPE — which
surface sits under which group, what a person passes through to reach it, and
what is missing. `nav_map` already derives that hierarchy, and `screen_atlas`
records each screen's chain alongside its picture, so the tree here is rebuilt
from the capture rather than hand-maintained. Rename a nav group in Kotlin and
this page follows on the next run; nothing to update by hand.

Screens the tree cannot reach (login, wizards, in-flow surfaces) are listed
rather than dropped: "we did not photograph this" is information, and a blank
where a screen should be is the kind of gap a redesign needs to see.
"""

from __future__ import annotations

import argparse
import json
import shutil
from pathlib import Path

#: Turn `nav_group_commons-layers` / `nav_epistemic_agent_settings` into words a
#: designer reads, not tags an engineer greps.
def label(tag: str) -> str:
    for prefix in ("nav_group_", "nav_epistemic_", "nav_instrument_", "circle_", "tab_"):
        if tag.startswith(prefix):
            tag = tag[len(prefix):]
    return tag.replace("-", " ").replace("_", " ").title()


def tree(screens: list[dict]) -> dict:
    """group -> parent (or '') -> [screen records], in nav order."""
    out: dict[str, dict[str, list[dict]]] = {}
    for rec in screens:
        chain = rec.get("chain") or []
        group = label(chain[0]) if chain else "Unrouted"
        parent = label(chain[1]) if len(chain) > 1 else ""
        out.setdefault(group, {}).setdefault(parent, []).append(rec)
    return out


PAGE = """<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>CIRIS Screen Atlas</title>
<style>
:root{
  --bg:#f6f7f9; --panel:#fff; --ink:#15181d; --muted:#666e7a; --line:#e3e6ea;
  --accent:#2f6df6; --miss:#c2410c; --missbg:#fff4ed;
  color-scheme:light;
}
:root[data-theme="dark"], :root:not([data-theme="light"]){}
@media (prefers-color-scheme: dark){ :root:not([data-theme="light"]){
  --bg:#12141a; --panel:#181b22; --ink:#e8eaee; --muted:#98a0ad; --line:#272b34;
  --accent:#6f9bff; --miss:#ff9a6b; --missbg:#2a1a12; color-scheme:dark;
}}
:root[data-theme="dark"]{
  --bg:#12141a; --panel:#181b22; --ink:#e8eaee; --muted:#98a0ad; --line:#272b34;
  --accent:#6f9bff; --miss:#ff9a6b; --missbg:#2a1a12; color-scheme:dark;
}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--ink);
  font:14px/1.5 ui-sans-serif,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
header{padding:18px 20px;border-bottom:1px solid var(--line);background:var(--panel);
  display:flex;gap:16px;align-items:baseline;flex-wrap:wrap;position:sticky;top:0;z-index:5}
h1{font-size:16px;margin:0;letter-spacing:-.01em}
.meta{color:var(--muted);font-size:12.5px}
.wrap{display:grid;grid-template-columns:290px 1fr;gap:0;min-height:calc(100vh - 62px)}
@media (max-width:820px){.wrap{grid-template-columns:1fr}
  nav{border-right:0!important;border-bottom:1px solid var(--line)}}
nav{border-right:1px solid var(--line);background:var(--panel);padding:14px 10px;
  max-height:calc(100vh - 62px);overflow:auto;position:sticky;top:62px}
main{padding:20px;min-width:0}
input[type=search]{width:100%;padding:8px 10px;border:1px solid var(--line);border-radius:8px;
  background:var(--bg);color:var(--ink);margin-bottom:10px;font-size:13px}
details{margin:2px 0}
summary{cursor:pointer;padding:5px 8px;border-radius:7px;font-weight:600;font-size:13px;
  list-style:none;display:flex;justify-content:space-between;gap:8px}
summary::-webkit-details-marker{display:none}
summary:hover{background:var(--bg)}
summary .n{color:var(--muted);font-weight:400;font-size:12px}
.sub{font-weight:600;color:var(--muted);font-size:11.5px;text-transform:uppercase;
  letter-spacing:.05em;padding:8px 8px 3px}
a.item{display:block;padding:5px 8px 5px 14px;border-radius:7px;color:var(--ink);
  text-decoration:none;font-size:13px}
a.item:hover{background:var(--bg)}
a.item.on{background:var(--accent);color:#fff}
a.item.missing{color:var(--miss)}
a.item.on.missing{color:#fff}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));gap:16px}
.card{background:var(--panel);border:1px solid var(--line);border-radius:12px;overflow:hidden;
  cursor:pointer;display:flex;flex-direction:column}
.card:hover{border-color:var(--accent)}
.card img{width:100%;display:block;aspect-ratio:16/10;object-fit:cover;object-position:top center;
  background:var(--bg)}
.card .cap{padding:9px 11px;border-top:1px solid var(--line)}
.card .cap b{font-size:13px;display:block}
.card .cap span{color:var(--muted);font-size:11.5px}
.gap{aspect-ratio:16/10;display:flex;align-items:center;justify-content:center;
  background:var(--missbg);color:var(--miss);font-size:12px;text-align:center;padding:12px}
.detail{background:var(--panel);border:1px solid var(--line);border-radius:12px;padding:18px}
.detail img{max-width:100%;border:1px solid var(--line);border-radius:8px;display:block;margin:12px 0}
.chain{display:flex;gap:6px;flex-wrap:wrap;margin:10px 0}
.hop{background:var(--bg);border:1px solid var(--line);border-radius:999px;
  padding:3px 10px;font-size:12px;color:var(--muted)}
.hop.last{color:var(--ink);border-color:var(--accent)}
button.back{background:none;border:1px solid var(--line);border-radius:8px;padding:6px 12px;
  cursor:pointer;color:var(--ink);font-size:13px;margin-bottom:14px}
code{background:var(--bg);padding:1px 6px;border-radius:5px;font-size:12px}
.note{color:var(--muted);font-size:12.5px;margin:14px 0 0}
.tabs{display:flex;gap:4px;margin-bottom:16px;flex-wrap:wrap}
.tab{padding:7px 14px;border:1px solid var(--line);background:var(--panel);
  border-radius:999px;cursor:pointer;font-size:13px;color:var(--ink)}
.tab.on{background:var(--accent);color:#fff;border-color:var(--accent)}
.ia{background:var(--panel);border:1px solid var(--line);border-radius:12px;padding:6px 4px}
.ia .grp{padding:12px 14px 6px;font-weight:700;font-size:13px;letter-spacing:.04em;
  text-transform:uppercase;color:var(--accent)}
.ia .row{display:flex;align-items:center;gap:8px;padding:5px 14px;font-size:13.5px;
  border-left:2px solid transparent;cursor:pointer}
.ia .row:hover{background:var(--bg)}
.ia .row.kid{padding-left:40px;border-left-color:var(--line)}
.ia .row.kid::before{content:"└";color:var(--muted);margin-left:-14px;margin-right:4px}
.ia .row .nm{font-weight:500}
.ia .row.noshot .nm{color:var(--miss)}
.tag{font-size:10.5px;padding:2px 7px;border-radius:999px;border:1px solid var(--line);
  color:var(--muted);white-space:nowrap}
.tag.cross{border-color:var(--accent);color:var(--accent)}
.tag.orphan{border-color:var(--miss);color:var(--miss)}
.why{display:grid;gap:14px}
.doc{background:var(--panel);border:1px solid var(--line);border-radius:12px;padding:16px 18px}
.doc h3{margin:0 0 4px;font-size:14.5px}
.doc .where{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:11.5px;
  color:var(--muted);margin-bottom:9px;word-break:break-all}
.doc p{margin:7px 0;font-size:13.5px;line-height:1.55}
.doc .mu{color:var(--muted)}
.rings{display:grid;gap:9px;margin:14px 0 4px}
.ring{display:flex;gap:12px;align-items:flex-start;background:var(--bg);
  border:1px solid var(--line);border-radius:10px;padding:11px 13px}
.ring .n{flex:0 0 26px;height:26px;border-radius:50%;background:var(--accent);color:#fff;
  display:flex;align-items:center;justify-content:center;font-size:13px;font-weight:700}
.ring b{font-size:14px}
.ring code{display:block;font-size:11px;color:var(--muted);margin:1px 0 4px}
.ring p{margin:0;font-size:13px;color:var(--muted);max-width:66ch}
.figs{display:flex;gap:10px;flex-wrap:wrap;margin:10px 0 2px}
.fig{background:var(--bg);border:1px solid var(--line);border-radius:9px;padding:9px 13px}
.fig b{display:block;font-size:19px;line-height:1.2}
.fig span{font-size:11.5px;color:var(--muted)}
.watch{margin-left:auto;font:500 13px/1 system-ui;color:var(--accent);text-decoration:none;
      border:1px solid var(--line);border-radius:6px;padding:7px 10px;background:var(--panel)}
.watch:hover{text-decoration:underline}
/* CSD/5 hero: what every screen below is held to. */
.hero{border-bottom:1px solid var(--line);background:var(--panel);padding-block:26px 22px;
  padding-inline:max(20px,calc((100% - 1180px)/2))}
.hero .eb{font-size:11.5px;font-weight:600;letter-spacing:.08em;text-transform:uppercase;
  color:var(--accent);margin:0 0 6px}
.hero h2{font-size:clamp(22px,3.2vw,30px);line-height:1.15;margin:0 0 10px;
  letter-spacing:-.02em;text-wrap:balance}
.hero .lede{font-size:15px;line-height:1.55;max-width:68ch;margin:0 0 18px;color:var(--ink)}
.flow{display:grid;grid-template-columns:repeat(3,minmax(0,1fr)) auto minmax(0,1.1fr) auto minmax(0,1fr);
  gap:10px;align-items:stretch;margin:0 0 18px}
.flow .in,.flow .card5,.flow .out{border:1px solid var(--line);border-radius:10px;padding:10px 12px;
  background:var(--bg)}
.flow .card5{border-color:var(--accent)}
.flow b{display:block;font-size:13px;margin-bottom:2px}
.flow span{display:block;font-size:12px;color:var(--muted);line-height:1.4}
.flow .ar{align-self:center;color:var(--muted);font-size:18px}
@media (max-width:900px){.flow{grid-template-columns:1fr 1fr 1fr}.flow .ar{display:none}
  .flow .card5,.flow .out{grid-column:span 3}}
@media (max-width:520px){.flow{grid-template-columns:1fr}.flow .card5,.flow .out{grid-column:auto}}
.laws{display:grid;grid-template-columns:repeat(auto-fill,minmax(230px,1fr));gap:8px 18px;
  margin:0 0 16px;padding:0;list-style:none}
.laws li{font-size:13px;line-height:1.45;color:var(--muted)}
.laws li b{color:var(--ink);font-weight:600}
.laws li code{font-size:11px;margin-right:4px}
.proof{border:1px solid var(--line);border-radius:10px;background:var(--bg);padding:12px 14px;
  margin:0 0 14px;max-width:90ch}
.proof h3{font-size:13.5px;margin:0 0 6px}
.proof p{font-size:13px;line-height:1.5;margin:0 0 6px;color:var(--muted)}
.proof p.yet{color:var(--ink);margin:0}
.hero .not{font-size:12.5px;color:var(--muted);max-width:90ch;margin:0 0 12px}
.hero .links{display:flex;gap:8px;flex-wrap:wrap}
.hero .links a{font-size:12.5px;color:var(--accent);text-decoration:none;border:1px solid var(--line);
  border-radius:6px;padding:5px 9px}
.hero .links a:hover,.hero .links a:focus-visible{text-decoration:underline}
</style></head><body>
<header>
  <h1>CIRIS Screen Atlas</h1>
  <span class="meta" id="meta">loading…</span>
  <!-- The explainer sits beside the atlas at the published root. The link used
       to be hand-added to the generated page after every run, which meant one
       regeneration would silently drop the front door; it is emitted here so it
       survives. -->
  <a class="watch" href="circles.html" title="The plain-words explainer, animated (3¾ min)">▶ Watch the explainer</a>
</header>
<!-- CSD/5 hero. Kept in build_screen_atlas_site.py so a regeneration keeps it. -->
<section class="hero" aria-labelledby="hero-h">
  <p class="eb">CSD/5 &middot; draft standard, proposed</p>
  <h2 id="hero-h">A screen is a function of its inputs.</h2>
  <p class="lede">Every screen in this atlas has a card. Under CSD/5 the card writes down what the
    screen depends on, what it draws from that, and what the person can do there. A checker then
    walks every state those declarations allow and tests twelve laws in each one. If a card can
    reach a state where the screen would mislead, the check fails. The standard is new: one card
    (Commons) has its model today, and the calls card is in draft. The rest are being moved over.</p>
  <div class="flow" role="list" aria-label="How a screen is decided">
    <div class="in" role="listitem"><b>Where it sits</b><span>Circle, window size, node or agent. Fixed for a run.</span></div>
    <div class="in" role="listitem"><b>What you entered</b><span>What the person typed, picked or opened on this screen.</span></div>
    <div class="in" role="listitem"><b>What the node said</b><span>Not asked, asked, no answer, or an answer. A refusal is an answer.</span></div>
    <div class="ar" aria-hidden="true">&rarr;</div>
    <div class="card5" role="listitem"><b>The card</b><span>Declares the inputs, the view and the acts, from 24 shared building blocks.</span></div>
    <div class="ar" aria-hidden="true">&rarr;</div>
    <div class="out" role="listitem"><b>The screen</b><span>Exactly one state per block, with every control tagged by a name derived from the card.</span></div>
  </div>
  <ul class="laws" aria-label="Some of the twelve laws">
    <li><code>L3</code><b>An honest zero.</b> A failed read is never drawn as &ldquo;nothing here&rdquo;.</li>
    <li><code>L4</code><b>An honest number.</b> No default 0 shown as the node&rsquo;s figure.</li>
    <li><code>L5</code><b>A reasoned refusal.</b> A disabled button says why.</li>
    <li><code>L6</code><b>Confirm only when it matters.</b> A write that widens or can&rsquo;t be undone is confirmed. Leaving never is.</li>
    <li><code>L7</code><b>The preview is the action.</b> What you were shown is what gets sent.</li>
    <li><code>L12</code><b>Shown is sent.</b> Nothing goes out that wasn&rsquo;t on screen when you pressed.</li>
  </ul>
  <div class="proof" aria-labelledby="proof-h">
    <h3 id="proof-h">What&rsquo;s proven underneath, and what isn&rsquo;t yet</h3>
    <p>What a CIRIS screen may show is defined as a function of the signed records a device holds.
      The constitution&rsquo;s models check that function: nothing is offered that the rules would refuse,
      and nothing waits or widens without saying so. What a node concludes from those records is the
      same in every order they arrive, which is proven in Lean.</p>
    <p>Each card reads its writes and confirmations from the constitution&rsquo;s table of state changes,
      and each card&rsquo;s own model is checked against that table.</p>
    <p class="yet"><b>Not yet:</b> the step that ties every state of a card to that function is not built,
      and the app&rsquo;s code is not proven to match its card.</p>
  </div>
  <p class="not">What it is not: a proof about the app&rsquo;s code. The checker reads the card. The tie to the code is
    the derived tags, which are also what the five-platform test flows press. Where a card and the code
    still differ, the card lists the gap in the open. It is not a usability or native-language review either.</p>
  <div class="links">
    <a href="https://github.com/CIRISAI/CIRISClient/blob/main/FSD/CSD5.md">Read the standard</a>
    <a href="https://github.com/CIRISAI/CIRISClient/blob/main/FSD/CSD5_GUIDE.md">How to write a card</a>
    <a href="https://github.com/CIRISAI/CIRISClient/blob/main/packaging/csd5/ui_primitives.json">The building blocks and laws</a>
    <a href="https://github.com/CIRISAI/CIRISClient/tree/main/FSD/CSD">All cards</a>
  </div>
</section>
<div class="wrap">
  <nav><input type="search" id="q" placeholder="Filter screens…"><div id="tree"></div></nav>
  <main>
    <div class="tabs">
      <div class="tab on" data-view="start">Start here</div>
      <div class="tab" data-view="screens">Screens</div>
      <div class="tab" data-view="ia">How the routes relate</div>
      <div class="tab" data-view="why">Why it is shaped this way</div>
    </div>
    <div id="main"></div>
  </main>
</div>
<script>
const LBL = t => t.replace(/^(nav_(group|epistemic|instrument)_|circle_|tab_)/,'')
  .replace(/^btn_my_things$/,'my things').replace(/[-_]/g,' ')
  .replace(/\\b\\w/g, c => c.toUpperCase());
let DATA = null, CURRENT = null;

fetch('atlas.json').then(r => r.json()).then(d => { DATA = d; boot(); })
  .catch(e => { document.getElementById('main').textContent = 'Could not load atlas.json: ' + e; });

function boot(){
  const ok = DATA.screens.filter(s => s.ok).length;
  const routable = DATA.routable || DATA.screens.length;
  document.getElementById('meta').textContent =
    `${ok}/${routable} screens · mode ${DATA.mode} · ${DATA.jar || ''}`;
  document.querySelectorAll('.tab').forEach(t => t.onclick = () => {
    document.querySelectorAll('.tab').forEach(x => x.classList.toggle('on', x === t));
    const v = t.dataset.view;
    if (v === 'ia') renderIA(); else if (v === 'why') renderWhy();
    else if (v === 'start') renderStart();
    else renderGrid(DATA.screens, 'All screens');
  });
  renderTree(); renderStart();
  document.getElementById('q').addEventListener('input', e => {
    const term = e.target.value.toLowerCase();
    renderTree(term);
    if (term) renderGrid(DATA.screens.filter(s => s.screen.toLowerCase().includes(term)),
                         `Matching “${term}”`);
  });
}

function groups(){
  const g = {};
  for (const s of DATA.screens){
    const c = s.chain || [];
    const grp = c.length ? LBL(c[0]) : 'Unrouted';
    const par = c.length > 1 ? LBL(c[1]) : '';
    ((g[grp] = g[grp] || {})[par] = g[grp][par] || []).push(s);
  }
  return g;
}

function renderTree(filter){
  const host = document.getElementById('tree'); host.innerHTML = '';
  const g = groups();
  for (const [grp, parents] of Object.entries(g).sort()){
    const all = Object.values(parents).flat()
      .filter(s => !filter || s.screen.toLowerCase().includes(filter));
    if (!all.length) continue;
    const d = document.createElement('details'); d.open = !!filter || true;
    d.innerHTML = `<summary>${grp}<span class="n">${all.length}</span></summary>`;
    for (const [par, list] of Object.entries(parents).sort()){
      const shown = list.filter(s => !filter || s.screen.toLowerCase().includes(filter));
      if (!shown.length) continue;
      if (par){ const h = document.createElement('div'); h.className='sub'; h.textContent=par; d.appendChild(h); }
      for (const s of shown.sort((a,b)=>a.screen.localeCompare(b.screen))){
        const a = document.createElement('a');
        a.className = 'item' + (s.ok ? '' : ' missing') + (CURRENT===s.screen ? ' on' : '');
        a.textContent = s.screen; a.href = '#' + s.screen;
        a.onclick = ev => { ev.preventDefault(); show(s); };
        d.appendChild(a);
      }
    }
    host.appendChild(d);
  }
}

function renderGrid(list, title){
  CURRENT = null;
  const m = document.getElementById('main');
  m.innerHTML = `<h2 style="font-size:15px;margin:0 0 14px">${title} <span class="meta">(${list.length})</span></h2>`;
  const grid = document.createElement('div'); grid.className = 'grid';
  for (const s of list.sort((a,b)=>a.screen.localeCompare(b.screen))){
    const card = document.createElement('div'); card.className = 'card';
    card.onclick = () => show(s);
    card.innerHTML = (s.ok
        ? `<img loading="lazy" src="shots/${s.shot}" alt="${s.screen}">`
        : `<div class="gap">${s.flow_only ? 'no nav route' : 'not captured'}<br><small>${(s.detail||'').slice(0,70)}</small></div>`)
      + `<div class="cap"><b>${s.screen}</b><span>${(s.chain||[]).map(LBL).join(' › ')}</span></div>`;
    grid.appendChild(card);
  }
  m.appendChild(grid);
  const prov = document.createElement('p'); prov.className = 'note';
  prov.innerHTML = `<b>How these were captured.</b> Desktop build <code>${DATA.jar||'?'}</code>
    driven through its test-automation server against a live CIRIS agent running the
    <b>mock LLM</b>, in <code>${DATA.mode}</code> mode — the mode that shows the Agent,
    Node, Safety and Manage groups. Captured ${DATA.captured_at||'—'}.
    Screens are photographed only when the app confirms it actually navigated, so a
    gap below is a real gap, not a mislabelled duplicate.`;
  m.appendChild(prov);
  if (DATA.flow_only && DATA.flow_only.length){
    const n = document.createElement('p'); n.className = 'note';
    n.innerHTML = '<b>Not in the nav tree</b> (reached only inside a flow, so not captured here): '
      + DATA.flow_only.map(x => `<code>${x}</code>`).join(' ');
    m.appendChild(n);
  }
  renderTree(document.getElementById('q').value.toLowerCase());
}

const shotFor = name => (DATA.screens.find(x => x.screen === name) || {});

function selectTab(v){
  document.querySelectorAll('.tab').forEach(x => x.classList.toggle('on', x.dataset.view === v));
}

function addRow(box, name, S, kid){
  const r = S[name] || {}; const shot = shotFor(name);
  const row = document.createElement('div');
  row.className = 'row' + (kid ? ' kid' : '') + (shot.ok ? '' : ' noshot');
  let tags = '';
  if (r.agent_only) tags += '<span class="tag">agent build</span>';
  if (r.tab) tags += `<span class="tag">${r.tab} · ${(r.circles || []).length} circle${(r.circles || []).length === 1 ? '' : 's'}</span>`;
  if (!r.tab && !r.instrument) tags += '<span class="tag orphan">flow</span>';
  row.innerHTML = `<span class="nm">${name}</span>${tags}`;
  if (shot.ok) row.onclick = () => { selectTab('screens'); show(shot); };
  box.appendChild(row);
}

function renderIA(){
  const st = DATA.structure; const m = document.getElementById('main');
  if (!st || !st.circles){ m.innerHTML = '<p class="note">No structure in this manifest.</p>'; return; }
  const S = st.surfaces;
  m.innerHTML = `<h2 style="font-size:15px;margin:0 0 6px">One tree: five circles × seven tabs, and five instruments</h2>
    <p class="note" style="margin:0 0 14px">Since wave 1 a surface lives in exactly one place: a tab, for the
    circles it applies to, or under an instrument behind My things. A cell with one card shows that
    card directly; with several, a list; with none, the honest sentence for that circle.</p>`;
  const box = document.createElement('div'); box.className = 'ia';
  const grid = document.createElement('div');
  grid.style.cssText = 'display:grid;grid-template-columns:120px repeat(' + st.tabs.length + ',minmax(120px,1fr));gap:4px;font-size:12px;overflow-x:auto';
  const cell = (html, cls) => { const d = document.createElement('div'); d.className = cls || ''; d.style.cssText = 'padding:6px 8px;border:1px solid var(--line);border-radius:6px;min-height:34px'; d.innerHTML = html; return d; };
  grid.appendChild(cell('<b>circle</b>'));
  for (const t of st.tabs) grid.appendChild(cell('<b>' + t + '</b>'));
  for (const c of st.circles){
    grid.appendChild(cell('<b>' + LBL('circle_' + c) + '</b>'));
    for (const t of st.tabs){
      const names = Object.entries(S).filter(([n, r]) => r.tab === t && (r.circles || []).includes(c)).map(([n]) => n).sort();
      const inner = names.length ? names.map(n => { const sh = shotFor(n); return `<a href="#${n}" data-n="${n}" style="display:block;color:${sh.ok ? 'var(--accent)' : 'var(--muted)'}">${n}${S[n].agent_only ? ' <span class="tag">agent</span>' : ''}</a>`; }).join('') : '<span class="muted">— honest empty</span>';
      const d = cell(inner);
      d.querySelectorAll('a').forEach(a => a.onclick = ev => { ev.preventDefault(); const sh = shotFor(a.dataset.n); if (sh.ok){ selectTab('screens'); show(sh); } });
      grid.appendChild(d);
    }
  }
  box.appendChild(grid);
  const h = document.createElement('div'); h.className = 'grp'; h.textContent = 'my things · ' + st.instruments.length + ' instruments'; box.appendChild(h);
  for (const i of st.instruments){
    const names = Object.entries(S).filter(([n, r]) => r.instrument === i).map(([n]) => n);
    const row = document.createElement('div'); row.className = 'row';
    row.innerHTML = `<span class="nm">${LBL('nav_instrument_' + i)}</span><span class="tag">${names.length} surface${names.length === 1 ? '' : 's'}</span>`;
    box.appendChild(row);
    for (const n of names) addRow(box, n, S, true);
  }
  if (st.unplaced && st.unplaced.length){
    const u = document.createElement('div'); u.className = 'grp'; u.textContent = 'flows, not placed · ' + st.unplaced.length; box.appendChild(u);
    for (const n of st.unplaced) addRow(box, n, S, false);
  }
  m.appendChild(box);
  const p = document.createElement('p'); p.className = 'note';
  p.innerHTML = 'A name in grey has no screenshot: a surface this capture could not photograph (an agent-only surface on a node capture, or a flow).';
  m.appendChild(p);
}

function renderStart(){
  const m = document.getElementById('main'); const e = DATA.explainer;
  if (!e){ m.innerHTML = '<p class="note">No explainer in this manifest.</p>'; return; }
  m.innerHTML = `<h2 style="font-size:19px;margin:0 0 4px;letter-spacing:-.01em">
      What this is for</h2>
    <p class="note" style="margin:0 0 18px;max-width:64ch">Read this before the
    screenshots. It is the shortest path from what CIRIS believes to what the
    interface has to do about it.</p>`;
  const wrap = document.createElement('div'); wrap.className = 'why';
  for (const sec of e.sections){
    const el = document.createElement('div'); el.className = 'doc';
    let html = `<h3 style="font-size:16px;margin-bottom:8px">${sec.h}</h3>`;
    for (const para of sec.body) html += `<p style="max-width:72ch">${para}</p>`;
    if (sec.circles){
      html += '<div class="rings">';
      e.circles.forEach((c, i) => {
        html += `<div class="ring"><span class="n">${i+1}</span>
          <div><b>${c[0]}</b><code>${c[1]}</code><p>${c[2]}</p></div></div>`;
      });
      html += '</div>';
    }
    el.innerHTML = html; wrap.appendChild(el);
  }
  m.appendChild(wrap);

  const h = document.createElement('h2');
  h.style.cssText = 'font-size:15px;margin:26px 0 4px';
  h.textContent = 'Questions a designer asked, answered by name';
  m.appendChild(h);
  const p2 = document.createElement('p'); p2.className = 'note';
  p2.style.cssText = 'margin:0 0 12px;max-width:72ch';
  p2.innerHTML = 'This page was tested by having it rewritten for a five-year-old, '
    + 'then reconstructed by readers who saw only that. Nearly everything survived — '
    + 'the ideas are not hard. These are the places where the reconstruction hit a wall '
    + 'because a real mechanism had never been named.';
  m.appendChild(p2);
  const w2 = document.createElement('div'); w2.className = 'why';
  for (const pair of e.answered){
    const el = document.createElement('div'); el.className = 'doc';
    el.innerHTML = `<h3>${pair[0]}</h3><p style="max-width:72ch">${pair[1]}</p>`;
    w2.appendChild(el);
  }
  m.appendChild(w2);
}

function renderWhy(){
  const m = document.getElementById('main'); const ns = DATA.namespaces || {};
  m.innerHTML = `<h2 style="font-size:15px;margin:0 0 6px">Why it is shaped this way</h2>
    <p class="note" style="margin:0 0 4px">The shape is not an engineering convention.
    It follows from three commitments — everyone is equal, privacy is appropriate flow
    rather than secrecy, and what you can see depends on the attestations in play.
    Each one rules out a familiar UI move.</p>`;

  const wrap = document.createElement('div'); wrap.className='why'; wrap.style.marginTop='16px';
  for (const d of (DATA.principles || [])){
    const el = document.createElement('div'); el.className='doc';
    el.innerHTML = `<h3>${d.title}</h3>
      <div class="where"><a href="${d.url}" target="_blank" rel="noopener">${d.source}</a></div>
      <blockquote style="margin:8px 0;padding-left:12px;border-left:3px solid var(--accent);
        font-size:13.5px;line-height:1.55">${d.quote}</blockquote>
      <p>${d.gist}</p>
      <p class="mu"><b>What this forces in the UI:</b> ${d.ui}</p>`;
    wrap.appendChild(el);
  }
  m.appendChild(wrap);

  if (DATA.design_rules && DATA.design_rules.length){
    const h = document.createElement('h2');
    h.style.cssText='font-size:15px;margin:24px 0 6px';
    h.textContent = 'Rules a redesign must not break';
    m.appendChild(h);
    const w = document.createElement('div'); w.className='why';
    for (const r of DATA.design_rules){
      const el = document.createElement('div'); el.className='doc';
      el.innerHTML = `<h3>${r[0]}</h3><p>${r[1]}</p>`;
      w.appendChild(el);
    }
    m.appendChild(w);
  }

  if (ns.families){
    const h = document.createElement('h2');
    h.style.cssText='font-size:15px;margin:24px 0 6px';
    h.textContent = 'The vocabulary the UI names its fields from';
    m.appendChild(h);
    const f = document.createElement('div'); f.className = 'figs';
    f.innerHTML = `<div class="fig"><b>${ns.families}</b><span>namespace families</span></div>
      <div class="fig"><b>${ns.components}</b><span>owning components (${ns.components_normative} normative)</span></div>
      <div class="fig"><b>${ns.cc_version}</b><span>Constitution version</span></div>`;
    m.appendChild(f);
    const note = document.createElement('p'); note.className = 'note';
    note.innerHTML = `A field is named by its constitutional family, because the family is the `
      + `<b>information type</b> — one of the five parameters that decide whether a flow is `
      + `appropriate. Counts are read from <code>manifests/namespace_registry.json</code>, `
      + `generated from <code>${ns.source || ''}</code>; the Constitution says to take them from `
      + `there and never from a number restated in prose.`;
    m.appendChild(note);
  }

  if (DATA.lineage && DATA.lineage.length){
    const h = document.createElement('h2');
    h.style.cssText='font-size:15px;margin:24px 0 6px';
    h.textContent = 'Where it is written down';
    m.appendChild(h);
    const p2 = document.createElement('p'); p2.className='note';
    p2.style.margin='0 0 12px';
    p2.textContent = 'The specifications that carry the commitments above into the build. '
      + 'Useful when you need the exact wording; not the reason itself.';
    m.appendChild(p2);
    const w = document.createElement('div'); w.className='why';
    for (const d of DATA.lineage){
      const el = document.createElement('div'); el.className='doc';
      el.innerHTML = `<h3>${d.title}</h3><div class="where">${d.where}</div>
        <p>${d.says}</p><p class="mu"><b>For the UI:</b> ${d.means_for_ui}</p>`;
      w.appendChild(el);
    }
    m.appendChild(w);
  }

  if (DATA.observations && DATA.observations.length){
    const h = document.createElement('h2');
    h.style.cssText = 'font-size:15px;margin:24px 0 6px';
    h.textContent = 'What the atlas found in the nav itself';
    m.appendChild(h);
    const w2 = document.createElement('div'); w2.className = 'why';
    for (const pair of DATA.observations){
      const el = document.createElement('div'); el.className='doc';
      el.innerHTML = `<h3>${pair[0]}</h3><p>${pair[1]}</p>`;
      w2.appendChild(el);
    }
    m.appendChild(w2);
  }
}

function show(s){
  CURRENT = s.screen;
  const m = document.getElementById('main');
  m.innerHTML = '';
  const back = document.createElement('button');
  back.className = 'back'; back.textContent = '← All screens';
  back.onclick = () => renderGrid(DATA.screens, 'All screens');
  m.appendChild(back);
  const d = document.createElement('div'); d.className = 'detail';
  const chain = (s.chain||[]).map((h,i,a) =>
    `<span class="hop${i===a.length-1?' last':''}">${LBL(h)}</span>`).join('');
  d.innerHTML = `<h2 style="margin:0;font-size:17px">${s.screen}</h2>
    <div class="chain">${chain || '<span class="hop">no nav route</span>'}</div>`
    + (s.ok ? `<img src="shots/${s.shot}" alt="${s.screen}">`
            : `<div class="gap" style="border-radius:8px;margin:12px 0">not captured — ${s.detail||''}</div>`)
    + (s.resolved && s.ok && s.resolved.toLowerCase() !== s.screen.toLowerCase()
        ? `<p class="note" style="color:var(--miss)"><b>Mismatch:</b> the app reported
           <code>${s.resolved}</code> here, not <code>${s.screen}</code>.</p>` : '')
    + `<p class="meta">${s.ok ? `${s.tags} test tags on screen` : ''}
       ${s.detail && s.ok ? ' · resolved as <code>'+s.detail+'</code>' : ''}</p>`;
  m.appendChild(d);
  renderTree(document.getElementById('q').value.toLowerCase());
}
</script></body></html>
"""


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--atlas", required=True, type=Path, help="screen_atlas output dir")
    ap.add_argument("--out", required=True, type=Path, help="site directory to write")
    args = ap.parse_args()

    manifest = json.loads((args.atlas / "atlas.json").read_text(encoding="utf-8"))
    # The SHAPE and the REASONS ride along with the pictures, so the page can
    # explain an arrangement instead of merely listing it.
    from testing.gate import atlas_context, nav_map
    manifest["structure"] = nav_map.structure()
    manifest["namespaces"] = atlas_context.namespaces()
    from testing.gate import atlas_explainer
    manifest["explainer"] = {
        "circles": atlas_explainer.CIRCLES,
        "sections": atlas_explainer.SECTIONS,
        "answered": atlas_explainer.ANSWERED,
    }
    manifest["principles"] = atlas_context.PRINCIPLES
    manifest["design_rules"] = atlas_context.DESIGN_RULES
    manifest["lineage"] = atlas_context.LINEAGE
    manifest["observations"] = atlas_context.OBSERVATIONS
    args.out.mkdir(parents=True, exist_ok=True)
    shots_out = args.out / "shots"
    if shots_out.exists():
        shutil.rmtree(shots_out)
    shutil.copytree(args.atlas / "shots", shots_out)
    (args.out / "atlas.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    (args.out / "index.html").write_text(PAGE, encoding="utf-8")

    kept = len(list(shots_out.glob("*.png")))
    print(f"site -> {args.out}  ({kept} shots, {manifest['captured']}/{manifest['total']} captured)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
