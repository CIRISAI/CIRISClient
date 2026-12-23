"""base tp olderlabel newlabel : a throwaway NODE-ONLY home made with one server build, then opened with another: start, sign-in, same CIRIS ID, note, message and file readable."""
from rig import *; import base64
base, tp = int(sys.argv[1]), int(sys.argv[2]); a = Dev("csb", "a", base, tp, ver=sys.argv[3]); settle(a); reopen(a); assert a.setup("new_id") == 0; a.login(); N = f"note {uuid.uuid4().hex[:6]}"
o = lambda: (a.api("GET", "/v1/setup/owned-nodes")[1] or {}).get("owner"); own = o()
a.tap("destination_chats"); a.tap("btn_community_chats_open_note.self"); until("note", lambda: a.has("input_note"), 30); a.d.input("input_note", N); a.tap("btn_note_save"); time.sleep(4); a.still("b1-note")
st, g = a.api("POST", "/v1/communities", {"name": "Case B group"}); r = g.get("community_id"); until("sent", lambda: a.api("POST", f"/v1/chat/{r}/messages", {"body": "written before " + N})[0] in (200, 201), 60, 2); st, f = a.api("POST", f"/v1/chat/{r}/files", {"name": "b.txt", "data_base64": base64.b64encode(N.encode()).decode()}); fid = (f or {}).get("attestation_id")
def read(tag):
    v = {"note": N in json.dumps(a.api("GET", "/v1/notes")[1]), "message": N in json.dumps(a.api("GET", f"/v1/chat/{r}/messages")[1]), "file": base64.b64decode((a.api("GET", f"/v1/chat/{r}/files/{fid}")[1] or {}).get("data_base64") or "").decode() == N, "owner": o() == own}; a.say(f"{tag}: {v}"); return all(v.values())
def alias(): x = re.sub(r"\x1b\[[0-9;]*m", "", (a.dir / "app.log").read_text(errors="replace")); return sorted(set(re.findall(r"KEYCHAIN FALLBACK.*?alias=(\S+)", x)))
read("made with the older build"); health(a, "before"); close_all(a); a.say(f"storages opened: {alias()}")
a.setver(sys.argv[4]); settle(a); t = time.monotonic(); s = reopen(a); a.say(f"opened with the new wheel: {s} after {time.monotonic()-t:.1f}s"); a.token = None; a.login(); ok = read("opened with the new wheel"); health(a, "after"); a.tap("destination_chats"); a.tap(a.has(r"btn_community_chats_open_note\..*")[0].test_tag); time.sleep(4); a.still("b2-note"); a.say(f"RESULT B (node-only)={ok}; storages {alias()}"); close_all(a)
