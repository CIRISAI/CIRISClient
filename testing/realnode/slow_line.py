"""slow_line.py <listen port> <to port> <file with the rate in Mbit/s; 0 or no file = as fast as it goes> [one way in ms]: a relay between two nodes on one computer that makes
their line slow, without any administrator's right. Pieces of 1,400 bytes go out at the rate of the file, which is read again each half second, so a round can change it in the middle. Its
buffers are small: what doesn't fit waits at the sender, as it does before a slow uplink. Each way has the rate for itself. A line a second to standard output: Mbit/s each way.
`slow_line.py --self-test` sends through it at 10 and 5 Mbit/s and says what came."""
import socket, sys, threading, time
PIECE, SMALL = 1400, 32 * 1024


class Line:
    def __init__(self, rate_of, delay=0.0): self.rate_of, self.delay, self.through = rate_of, delay, [0, 0]

    def one_way(self, a, b, way):
        """From [a] to [b], a piece at a time, each at its turn."""
        turn = time.monotonic(); rate = self.rate_of(); looked = turn
        try:
            while data := a.recv(PIECE):
                now = time.monotonic()
                if now - looked > .5: rate, looked = self.rate_of(), now
                if rate:
                    turn = max(turn, now - .005) + len(data) * 8 / (rate * 1e6)
                    if turn > now: time.sleep(turn - now)
                b.sendall(data); self.through[way] += len(data)
        except OSError: pass
        for s in (a, b):
            try: s.shutdown(socket.SHUT_RDWR)
            except OSError: pass

    def serve(self, listen, to):
        srv = socket.socket(); srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); srv.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, SMALL); srv.bind(("127.0.0.1", listen)); srv.listen(16)
        while True:
            a, _ = srv.accept(); b = socket.socket(); b.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, SMALL)
            try: b.connect(("127.0.0.1", to))
            except OSError: a.close(); continue
            for s in (a, b): s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1); s.setsockopt(socket.SOL_SOCKET, socket.SO_SNDBUF, SMALL)
            if self.delay: time.sleep(self.delay)
            for w, (x, y) in enumerate(((a, b), (b, a))): threading.Thread(target=self.one_way, args=(x, y, w), daemon=True).start()


def self_test():
    ok = True
    for rate in (10, 5):
        sink = socket.socket(); sink.bind(("127.0.0.1", 0)); sink.listen(1); p = socket.socket(); p.bind(("127.0.0.1", 0)); port = p.getsockname()[1]; p.close(); got = [0]
        threading.Thread(target=Line(lambda r=rate: r).serve, args=(port, sink.getsockname()[1]), daemon=True).start(); time.sleep(.3)
        c = socket.create_connection(("127.0.0.1", port)); s, _ = sink.accept()
        def take(s, got):
            while d := s.recv(65536): got[0] += len(d)
        threading.Thread(target=take, args=(s, got), daemon=True).start(); c.setblocking(False); t = time.monotonic(); given = 0
        while time.monotonic() - t < 5:
            try: given += c.send(b"x" * 65536)
            except BlockingIOError: time.sleep(.002)
        sec = time.monotonic() - t; m = got[0] * 8 / 1e6 / sec; good = abs(m - rate) < rate * .1; ok &= good
        print(f"{'ok ' if good else 'BAD'} asked for {rate} Mbit/s: {m:.2f} came through in {sec:.0f} s; {(given - got[0]) / 1024:.0f} KB waited at the sender and on the way"); c.close()
    return 0 if ok else 1


if __name__ == "__main__":
    if "--self-test" in sys.argv: sys.exit(self_test())
    listen, to, path = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
    def rate():
        try: return float(open(path).read())
        except (OSError, ValueError): return 0.0
    line = Line(rate, float(sys.argv[4]) / 1000 if len(sys.argv) > 4 else 0.0); threading.Thread(target=line.serve, args=(listen, to), daemon=True).start(); was = [0, 0]
    while True:
        time.sleep(1); now = list(line.through); print(f"{time.time():.1f} rate {rate():g}: {(now[0] - was[0]) * 8 / 1e6:.2f} there, {(now[1] - was[1]) * 8 / 1e6:.2f} back", flush=True); was = now
