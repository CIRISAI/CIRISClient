"""The marketing scenes' footage and photographs: fetched, checked and converted into a cache outside the repository.

    python3 -m testing.gate.marketing_media check                 # the manifest alone, no network
    python3 -m testing.gate.marketing_media fetch                 # everything, ready for the app
    python3 -m testing.gate.marketing_media fetch call_man        # one item (and what it is made from)

THE MANIFEST is marketing_media.json, beside this file: each item's page, file, sha256, licence, creator, what it is
for and how it is converted. The media files are never committed: this repository is public.

WHAT IS REFUSED, each by name, before anything is converted:
  - a page whose licence is no longer the one the manifest records. Mixkit marks every page `data-license="..."`:
    `videoFree` is the free licence, `videoRestricted` is not for marketing. Commons answers the licence over its API.
  - a file whose sha256 is not the manifest's;
  - a converted photograph that still carries metadata (two of the originals say where they were taken).

WHAT IS MADE. A camera's or a screen's clip is Y4M 4:2:0 with even sides and a microphone's is s16le mono 48 kHz WAV,
the formats the app plays in test mode (calls/media/SuppliedMediaClips.kt). A clip of a person is cut, scaled and
looped (`play`: the parts, in order) and nothing else. A photograph is a JPEG at a size a phone would send.

Stdlib only. ffmpeg is the one the recorders use: $CIRIS_FFMPEG, PATH, or the imageio-ffmpeg wheel of
testing/gate/ffmpeg-requirements.txt. Requests carry a generic User-Agent.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import wave
from pathlib import Path
from typing import Callable, Optional, Sequence

ROOT = Path(__file__).resolve().parents[2]
MANIFEST = Path(__file__).resolve().with_name("marketing_media.json")
CACHE_ENV = "CIRIS_MARKETING_MEDIA"
USER_AGENT = "media-fetch/1.0 (python-urllib)"
MAX_BYTES = 60 * 1024 * 1024
HEX64 = re.compile(r"^[0-9a-f]{64}$")
#: Where an item may come from: the hosts of its page and of its file, and the licence each source's items must have.
SOURCES = {
    "mixkit": {"page": "mixkit.co", "file": "assets.mixkit.co", "license": "Mixkit Stock Video Free License"},
    "commons": {"page": "commons.wikimedia.org", "file": "upload.wikimedia.org", "license": "CC0 1.0"},
}
FIELDS = ("id", "for", "source", "page", "url", "sha256", "license", "license_url", "checked", "creator", "convert")
EXT = {"y4m": "y4m", "jpeg": "jpg", "wav": "wav"}


class MediaError(RuntimeError):
    """A media item that cannot be used; the message names it and says why."""


# ─── the manifest ────────────────────────────────────────────────────────────

def load(path: Path = MANIFEST) -> dict:
    return json.loads(Path(path).read_text(encoding="utf-8"))


def _even(size) -> bool:
    return (isinstance(size, list) and len(size) == 2
            and all(isinstance(n, int) and n > 0 and n % 2 == 0 for n in size))


def problems(doc: dict) -> list[str]:
    """What is wrong with the manifest, without the network. Empty when nothing is."""
    out, ids = [], []
    for it in doc.get("items") or []:
        name = it.get("id") or "an item with no id"
        ids.append(name)
        missing = [f for f in FIELDS if f not in it]      # `creator` is null where the source names none
        if missing:
            out.append(f"{name}: no {', '.join(missing)}")
            continue
        src = SOURCES.get(it["source"])
        if src is None:
            out.append(f"{name}: source {it['source']!r} is none of {sorted(SOURCES)}")
            continue
        for field, host in (("page", src["page"]), ("url", src["file"])):
            u = urllib.parse.urlsplit(it[field])
            if u.scheme != "https" or u.hostname != host:
                out.append(f"{name}: {field} is not on https://{host}")
        if it["license"] != src["license"]:
            out.append(f"{name}: licence {it['license']!r} is not {src['license']!r}")
        if not HEX64.match(str(it["sha256"])):
            out.append(f"{name}: sha256 is not 64 lower-case hex")
        if not re.match(r"^\d{4}-\d{2}-\d{2}$", str(it["checked"])):
            out.append(f"{name}: checked is not a date")
        c = it["convert"]
        if c.get("to") == "y4m":
            parts = c.get("play")
            if not _even(c.get("size")) or not c.get("fps"):
                out.append(f"{name}: a clip has a `size` with even sides and an `fps`")
            if not parts or not all(isinstance(p, list) and len(p) == 2 and 0 <= p[0] < p[1] for p in parts):
                out.append(f"{name}: `play` is a list of [from, to] seconds")
            extra = sorted(set(c) - {"to", "size", "fps", "play"})
            if extra:
                out.append(f"{name}: a clip of a person is cut, scaled and looped, and nothing else: not {extra}")
        elif c.get("to") != "jpeg" or not c.get("long_side"):
            out.append(f"{name}: converts to y4m, or to jpeg with a `long_side`")
    for it in doc.get("made") or []:
        name, m = it.get("id"), it.get("make") or {}
        ids.append(name)
        if not it.get("for"):
            out.append(f"{name}: no for")
        photos = {i["id"] for i in doc.get("items") or [] if (i.get("convert") or {}).get("to") == "jpeg"}
        if m.get("to") == "wav":
            if set(m) != {"to", "silence_s"}:
                out.append(f"{name}: the only sound made here is silence")
        elif m.get("to") == "y4m":
            unknown = sorted(set(m.get("from") or ["?"]) - photos)
            if unknown:
                out.append(f"{name}: made from {unknown}, no photograph of the manifest")
            if not _even(m.get("size")):
                out.append(f"{name}: `size` has even sides")
        else:
            out.append(f"{name}: makes a y4m or a wav")
    twice = sorted({i for i in ids if ids.count(i) > 1})
    if twice:
        out.append(f"named twice: {twice}")
    return out


# ─── the source ──────────────────────────────────────────────────────────────

def _get(url: str) -> bytes:
    """One request, a second after the one before. A source that says 429 is asked again, after the wait it names
    (at most two minutes) or a minute, four times at most, and then left alone: a runner shares its address."""
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    for again in (True, True, True, True, False):
        time.sleep(1.0)
        try:
            with urllib.request.urlopen(req, timeout=120) as r:  # noqa: S310 — https on the hosts `problems` allows
                data = r.read(MAX_BYTES + 1)
            break
        except urllib.error.HTTPError as e:
            wait = str(e.headers.get("Retry-After") or "60")
            if e.code != 429 or not again or not wait.isdigit() or int(wait) > 120:
                raise MediaError(f"{url}: HTTP {e.code} {e.reason}") from None
            time.sleep(int(wait))
    if len(data) > MAX_BYTES:
        raise MediaError(f"{url}: larger than {MAX_BYTES} bytes")
    return data


def check_license(item: dict, get: Callable[[str], bytes] = _get) -> None:
    """The licence the source states now, against the manifest's. Raises unless it is the free one."""
    name = item["id"]
    if item["source"] == "mixkit":
        said = sorted(set(re.findall(rb'data-license="([^"]*)"', get(item["page"]))))
        marks = [s.decode("ascii", "replace") for s in said]
        if marks != ["videoFree"]:
            raise MediaError(f"{name}: {item['page']} marks its licence {marks or 'nowhere'}, not videoFree: not used")
        return
    title = urllib.parse.unquote(item["page"].split("/wiki/", 1)[1])
    query = urllib.parse.urlencode({"action": "query", "format": "json", "prop": "imageinfo", "titles": title,
                                    "iiprop": "extmetadata", "iiextmetadatafilter": "LicenseShortName"})
    pages = (json.loads(get(f"https://commons.wikimedia.org/w/api.php?{query}")).get("query") or {}).get("pages") or {}
    got = [((i.get("extmetadata") or {}).get("LicenseShortName") or {}).get("value")
           for p in pages.values() for i in p.get("imageinfo") or []]
    if got != ["CC0"]:
        raise MediaError(f"{name}: Commons states the licence {got or 'nowhere'}, not CC0: not used")


def download(item: dict, into: Path, get: Callable[[str], bytes] = _get) -> Path:
    """The item's file, with its sha256 checked. One already there with the right sha256 is kept."""
    p = into / (item["id"] + Path(urllib.parse.urlsplit(item["url"]).path).suffix)
    if p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest() == item["sha256"]:
        return p
    check_license(item, get)
    data = get(item["url"])
    sha = hashlib.sha256(data).hexdigest()
    if sha != item["sha256"]:
        raise MediaError(f"{item['id']}: {item['url']} has sha256 {sha}, not the manifest's {item['sha256']}: not used")
    into.mkdir(parents=True, exist_ok=True)
    p.write_bytes(data)
    return p


# ─── the conversion ──────────────────────────────────────────────────────────

def ffmpeg_exe() -> str:
    from testing.gate.capture_parts import find_tool  # noqa: PLC0415
    exe = find_tool("ffmpeg")
    if exe is None:
        try:
            import imageio_ffmpeg  # noqa: PLC0415
            exe = imageio_ffmpeg.get_ffmpeg_exe()
        except (ImportError, RuntimeError):
            raise MediaError("no ffmpeg: pip install --require-hashes --only-binary :all: -r "
                             "testing/gate/ffmpeg-requirements.txt, or set CIRIS_FFMPEG") from None
    return exe


def clip_args(c: dict, src: Path) -> list[str]:
    """ffmpeg's arguments for a clip of a person: its parts cut, scaled, and put one after another."""
    w, h = c["size"]
    args: list[str] = []
    for a, b in c["play"]:
        args += ["-ss", f"{a}", "-to", f"{b}", "-i", str(src)]
    n = len(c["play"])
    each = "".join(f"[{i}:v]fps={c['fps']},scale={w}:{h}:flags=lanczos,setsar=1[v{i}];" for i in range(n))
    return args + ["-filter_complex", each + "".join(f"[v{i}]" for i in range(n)) + f"concat=n={n}:v=1[out]",
                   "-map", "[out]", "-an", "-pix_fmt", "yuv420p", "-f", "yuv4mpegpipe"]


def photo_args(c: dict, src: Path) -> list[str]:
    side = int(c["long_side"])
    return ["-i", str(src), "-vf", f"scale='if(gte(iw,ih),{side},-2)':'if(gte(iw,ih),-2,{side})':flags=lanczos",
            "-map_metadata", "-1", "-frames:v", "1", "-q:v", "3", "-f", "mjpeg"]


def slideshow_args(m: dict, photos: Sequence[Path]) -> list[str]:
    """The photographs one after another, each filling the picture, one fading into the next: a hard cut in a shared
    screen flickers between the two pictures until the next keyframe (CIRISClient#399)."""
    (w, h), each, fade = m["size"], float(m["each_s"]), float(m["fade_s"])
    args: list[str] = []
    for p in photos:
        args += ["-loop", "1", "-framerate", str(m["fps"]), "-t", f"{each + fade}", "-i", str(p)]
    flt = "".join(f"[{i}:v]scale={w}:{h}:force_original_aspect_ratio=increase:flags=lanczos,crop={w}:{h},setsar=1,"
                  f"format=yuv420p[v{i}];" for i in range(len(photos)))
    last = "v0"
    for i in range(1, len(photos)):
        flt += f"[{last}][v{i}]xfade=transition=fade:duration={fade}:offset={each * i}[x{i}];"
        last = f"x{i}"
    return args + ["-filter_complex", flt.rstrip(";"), "-map", f"[{last}]", "-an", "-pix_fmt", "yuv420p",
                   "-f", "yuv4mpegpipe"]


def jpeg_metadata(data: bytes) -> list[str]:
    """The segments of a JPEG that can hold what the camera wrote (Exif, XMP, IPTC, a comment). [] for none."""
    if data[:2] != b"\xff\xd8":
        raise MediaError("not a JPEG")
    out, i = [], 2
    while i + 4 <= len(data) and data[i] == 0xFF:
        marker = data[i + 1]
        if marker == 0xDA:
            break
        length = int.from_bytes(data[i + 2:i + 4], "big")
        body = data[i + 4:i + 2 + length]
        if marker == 0xE2 and body.startswith(b"ICC_PROFILE\x00"):
            pass                                                   # how to show its colours, nothing about the photo
        elif 0xE1 <= marker <= 0xEF:
            out.append(f"APP{marker - 0xE0} {body[:12]!r}")
        elif marker == 0xFE and not body.startswith(b"Lavc"):      # the encoder's own name is no metadata of the photo
            out.append(f"comment {body[:20]!r}")
        i += 2 + length
    return out


def silence(path: Path, seconds: float) -> None:
    with wave.Wave_write(str(path)) as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(48000)
        w.writeframes(bytes(int(48000 * seconds) * 2))


# ─── the cache ───────────────────────────────────────────────────────────────

def cache_dir(given: Optional[str] = None) -> Path:
    """$CIRIS_MARKETING_MEDIA or a directory under the system's temporary one. Never inside the repository."""
    d = Path(given or os.environ.get(CACHE_ENV) or Path(tempfile.gettempdir()) / "ciris-marketing-media").expanduser().resolve()
    if d == ROOT or ROOT in d.parents:
        raise MediaError(f"the cache {d} is inside the repository, which is public: name a directory outside it")
    return d


def prepare(ids: Optional[Sequence[str]] = None, cache: Optional[Path] = None, *, doc: Optional[dict] = None,
            get: Callable[[str], bytes] = _get, sh: Callable = subprocess.run, ffmpeg: Optional[str] = None,
            log: Callable = print) -> dict[str, Path]:
    """{id: the file the app is given}, for `ids` (every one when None), fetching and converting what is not there."""
    doc = doc or load()
    bad = problems(doc)
    if bad:
        raise MediaError("the manifest: " + "; ".join(bad))
    cache = cache_dir(str(cache) if cache else None)
    items = {i["id"]: i for i in doc["items"]}
    made = {i["id"]: i for i in doc["made"]}
    want = list(ids) if ids else [*items, *made]
    unknown = sorted(set(want) - set(items) - set(made))
    if unknown:
        raise MediaError(f"the manifest has no {unknown}; it has {[*items, *made]}")
    ready = cache / "ready"
    ready.mkdir(parents=True, exist_ok=True)
    out: dict[str, Path] = {}

    def run(args: list[str], to: Path) -> None:
        exe = ffmpeg or ffmpeg_exe()
        part = to.with_name(to.name + ".part")
        r = sh([exe, "-hide_banner", "-loglevel", "error", "-y", *args, str(part)], capture_output=True, text=True)
        if r.returncode != 0 or not part.is_file() or not part.stat().st_size:
            part.unlink(missing_ok=True)
            raise MediaError(f"{to.stem}: ffmpeg exited {r.returncode}: {(r.stderr or '')[-400:]}")
        part.replace(to)

    def one(name: str) -> Path:
        if name in out:
            return out[name]
        it = items.get(name) or made[name]
        how = it.get("convert") or it["make"]
        # The name carries the recipe and the source, so a changed manifest makes the file again.
        seal = hashlib.sha256(json.dumps([how, [items[f]["sha256"] for f in how.get("from") or []],
                                          it.get("sha256")], sort_keys=True).encode()).hexdigest()[:10]
        to = ready / f"{name}-{seal}.{EXT[how['to']]}"
        if not to.is_file():
            if name in items:
                src = download(it, cache / "downloads", get)
                run(clip_args(how, src) if how["to"] == "y4m" else photo_args(how, src), to)
                if how["to"] == "jpeg":
                    left = jpeg_metadata(to.read_bytes())
                    if left:
                        to.unlink()
                        raise MediaError(f"{name}: the converted photograph still carries {left}: not used")
            elif how["to"] == "wav":
                silence(to, float(how["silence_s"]))
            else:
                run(slideshow_args(how, [one(f) for f in how["from"]]), to)
            log(f"  [media] {name}: {to} ({to.stat().st_size:,} bytes)")
        out[name] = to
        return to

    for name in want:
        one(name)
    return out


def main(argv: Optional[Sequence[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("action", choices=("check", "fetch"))
    ap.add_argument("ids", nargs="*", help="the items to fetch (default: every one)")
    ap.add_argument("--cache", help=f"where the files go (default ${CACHE_ENV}, else the temporary directory)")
    args = ap.parse_args(argv)
    try:
        doc = load()
        bad = problems(doc)
        if bad:
            raise MediaError("; ".join(bad))
        if args.action == "check":
            print(f"OK {len(doc['items'])} items, {len(doc['made'])} made from them")
            return 0
        for name, path in prepare(args.ids, args.cache and Path(args.cache), doc=doc).items():
            print(f"{name}\t{path}")
    except (MediaError, OSError) as e:
        print(f"FAIL {e}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
