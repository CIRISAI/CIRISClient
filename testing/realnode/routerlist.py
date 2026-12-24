"""READ ONLY: what the router maps, by UPnP (SSDP search, then GetGenericPortMappingEntry). Sends no Add and no Delete.
Prints only counts and whether an entry is on the given internal ports; the full list goes to the private folder."""
import sys, socket, json, re, time, urllib.request
from urllib.parse import urljoin, urlparse
OUT, PORTS = sys.argv[1], [int(p) for p in sys.argv[2:]]
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.settimeout(3); locs = set()
for st in ("urn:schemas-upnp-org:device:InternetGatewayDevice:1", "urn:schemas-upnp-org:device:InternetGatewayDevice:2"):
    s.sendto(f'M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: "ssdp:discover"\r\nMX: 2\r\nST: {st}\r\n\r\n'.encode(), ("239.255.255.250", 1900))
end = time.time() + 4
while time.time() < end:
    try: m = re.search(rb"(?im)^location:\s*(\S+)", s.recv(4096)); locs.add(m.group(1).decode()) if m else None
    except OSError: break
print("gateways that answer UPnP:", len(locs)); rows = []; ok = False
for loc in locs:
    h = urlparse(loc).hostname or ""
    if not re.match(r"(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|169\.254\.)", h): print("not a local address; skipped"); continue
    x = urllib.request.urlopen(loc, timeout=6).read(200000).decode(errors="replace")
    for t, c in re.findall(r"<serviceType>([^<]*WAN(?:IP|PPP)Connection:\d)</serviceType>.*?<controlURL>([^<]*)</controlURL>", x, re.S):
        for i in range(200):
            b = f'<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:GetGenericPortMappingEntry xmlns:u="{t}"><NewPortMappingIndex>{i}</NewPortMappingIndex></u:GetGenericPortMappingEntry></s:Body></s:Envelope>'
            try: r = urllib.request.urlopen(urllib.request.Request(urljoin(loc, c), b.encode(), {"Content-Type": 'text/xml; charset="utf-8"', "SOAPAction": f'"{t}#GetGenericPortMappingEntry"'}), timeout=6).read(20000).decode(errors="replace")
            except urllib.error.HTTPError as e: ok = ok or b"713" in e.read(4000); break
            ok = True; rows.append({k: (re.search(f"<{k}>([^<]*)<", r) or [None, None])[1] for k in ("NewExternalPort", "NewProtocol", "NewInternalPort", "NewInternalClient", "NewEnabled", "NewPortMappingDescription", "NewLeaseDuration")})
open(OUT, "w").write(json.dumps(rows, indent=1)); print("list readable:", ok, "entries:", len(rows), "on my ports:", sum(int(r["NewInternalPort"] or 0) in PORTS for r in rows))
