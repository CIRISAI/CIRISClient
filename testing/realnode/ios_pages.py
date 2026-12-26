"""ios_pages.py <out dir> [port]: every main page of the app in the iOS simulator is opened once, with a picture after each press, and after each the
question whether the app is still there. The app is up already, in test mode and owned (docs/local-ios.md, "Every main page opens"). The chat's menus, a
reply and Details are pressed where there is a chat. Never pressed: what iOS draws itself (its keyboard, its permission questions, the file and photo
pickers), and nothing that sends, deletes or changes. Exit 1 where the app ended or a page that has to be there wasn't."""
import json, pathlib, re, subprocess, sys, time, urllib.error, urllib.request
out, port = pathlib.Path(sys.argv[1]), int((sys.argv[2:] or ["9091"])[0]); out.mkdir(parents=True, exist_ok=True)
seen, missing, n = [], [], 0


class Ended(Exception):
    """The app no longer answers."""


def ask(path, body=None):
    q = urllib.request.Request(f"http://127.0.0.1:{port}{path}", None if body is None else json.dumps(body).encode(), {"Content-Type": "application/json"})
    for left in (2, 1, 0):
        try:
            with urllib.request.urlopen(q, timeout=15) as r: return json.load(r)
        except urllib.error.HTTPError as e: return {"success": False, "error": e.read()[:200].decode("utf-8", "replace")}
        except OSError as e:
            if not left: raise Ended(str(e)[:120]) from e
            time.sleep(1)


def tags(): t = ask("/tree"); return {e["testTag"]: e for e in (t.get("elements", t) if isinstance(t, dict) else t)}
def like(pattern): return sorted(t for t in tags() if re.fullmatch(pattern, t))
def shot(name):
    global n; n += 1; time.sleep(1.5)
    subprocess.run(["xcrun", "simctl", "io", "booted", "screenshot", str(out / f"{n:02d}-{re.sub(r'[^a-z0-9_]+', '-', name.lower())[:48]}.png")], capture_output=True)
    print(f"{n:02d} {name}: {ask('/state').get('screen')}", flush=True)


def press(pattern, name, must=True, wait=12):
    """Presses the first tag like [pattern], scrolling the page once to look for it. The tag, or None."""
    end = time.monotonic() + wait
    while not (t := like(pattern)) and time.monotonic() < end: time.sleep(.5)
    if not t:
        if must: missing.append(f"{name} ({pattern})"); print(f"   NOT THERE: {name} ({pattern})", flush=True)
        return None
    a = ask("/click", {"testTag": t[0]})
    for _ in range(6):                                                                                                        # below the fold
        if a.get("success"): break
        ask("/scroll", {"testTag": t[0], "amount": 900}); time.sleep(1); a = ask("/click", {"testTag": t[0]})
    shot(name)
    if not a.get("success"): missing.append(f"{name}: {a.get('error')}")
    seen.append(name); return t[0]


def home(tag):
    """The page behind an entry of the bar. A chat has no bar, so back from there first."""
    for _ in range(4):
        if tag in tags() or not press("btn_nav_back", "back", must=False, wait=3): break
        time.sleep(1)
    return press(tag, tag.removeprefix("destination_"))


def entries(destination, prefix):
    """Each row of Me or More, and each card behind it."""
    home(destination)
    for row in like(prefix + r"\w+"):
        home(destination)
        if not press(re.escape(row), row): continue
        for card in like(r"nav_epistemic_\w+"):                  # each from the bar anew: some pages' back goes to another page
            if card not in tags(): home(destination); press(re.escape(row), row)
            press(re.escape(card), f"{row}-{card.removeprefix('nav_epistemic_')}")


def chat():
    m = next(iter(like(r"card_menu_.+")), None)
    if m:
        press(re.escape(m), "chat-message-menu"); items = like(r"mi_chat_\w+_.+"); print("   the message's menu:", sorted({re.sub(r"_[^_]{12,}$", "", i) for i in items}), flush=True)
        r = next((i for i in items if "reply" in i), None)
        if r: press(re.escape(r), "chat-reply"); press("btn_chat_reply_cancel", "chat-reply-cancelled", must=False)
        press(re.escape(m), "chat-message-menu-again"); d = next((i for i in like(r"mi_chat_\w+_.+") if "details" in i), None)
        if d: press(re.escape(d), "chat-details"); press(r"btn_\w*details\w*close|btn_chat_details_close", "chat-details-closed", must=False)
    if press("btn_chat_more", "chat-menu", must=False): press("btn_chat_more", "chat-menu-closed", must=False)


try:
    home("destination_chats")
    for kind, tag in (("pair", r"btn_community_chats_open_pair\..+"), ("group", r"btn_community_chats_open_room\..+"), ("notes", r"btn_community_chats_open_note\..+"), ("assistant", "btn_community_chats_open_agent")):
        if press(tag, f"chat-{kind}", must=kind == "pair", wait=6):
            time.sleep(6); shot(f"chat-{kind}-after-its-data")
            if kind in ("pair", "group"): chat()
        home("destination_chats")
    home("destination_people"); press(r"btn_contacts_open_group\..+", "group-page", must=False, wait=4)
    home("destination_files")
    entries("destination_me", "nav_me_"); entries("destination_more", "nav_more_")
    home("destination_chats")
    if press(r"btn_community_chats_open_pair\..+", "chat-again") and press("btn_chat_call", "call", must=False): time.sleep(8); shot("call-later"); press("btn_call_leave|btn_call_cancel|btn_nav_back", "call-left", must=False)
    home("destination_chats"); ended = None
except Ended as e:
    ended = str(e); print(f"RESULT THE APP HAS ENDED after {seen[-1] if seen else 'nothing'}: {e}", flush=True)
print(f"RESULT {n} pictures in {out}; {len(seen)} presses; the app {'has ended' if ended else 'is there'}; not there: {missing or 'nothing'}")
print("NOT PRESSED: the keyboard, the permission questions, the file and photo pickers and the share sheet, which iOS draws itself")
sys.exit(bool(ended or missing))
