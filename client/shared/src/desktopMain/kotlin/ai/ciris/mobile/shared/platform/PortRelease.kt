package ai.ciris.mobile.shared.platform

import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket

/**
 * WAIT FOR THE PORTS, NOT FOR THE PID (CIRISClient#40).
 *
 * After a factory reset the next setup could not boot: the backend the app
 * had just stopped still held `:4242` (Edge transport) and `:4243` (node API),
 * and the new one died on Edge init. Two facts from the agent side decide the
 * shape of this file:
 *
 *   1. SIGTERM is accepted, logged, and never acted on (CIRISAgent#1152) — the
 *      graceful release in `runtime.shutdown()` is never entered, so no wait on
 *      a polite request completes. `SIGKILL` is the only thing that works.
 *   2. `SIGKILL` releases the ports QUICKLY — about 2s measured — but not
 *      immediately, and `Process.waitFor()` returns as soon as the pid is
 *      gone. Starting the next backend in that gap is exactly the failure.
 *
 * So the invariant a restart needs is "these ports can be bound", checked by
 * binding them. A pid being dead is not evidence of that. And there is NO
 * second SIGTERM anywhere in this path: the agent's handler turns a second
 * signal into `KeyboardInterrupt`, which bypasses the graceful release on a
 * build where #1152 is fixed.
 */
object PortRelease {

    /** The Edge transport port. Not in [BackendEndpoint] because the client never talks to it. */
    const val EDGE_PORT = 4242

    /**
     * Can the node take [port] right now? Asked by binding it the way the node does, on every address it may be held on.
     *
     * ON LINUX AND macOS THE NODE BINDS WITH SO_REUSEADDR, so a port with only finished connections on it is free to it.
     * Asked without that option such a port read as held for up to a minute after the node had gone: a start within
     * that time waited fifteen seconds and was then refused, with nothing listening at all (CIRISClient#643). With the
     * option macOS lets a second socket bind an address a listener holds more or less narrowly, so each address is
     * asked by itself, and a port that accepts a connection is held whatever the binds say. On Windows the option
     * lets one process take another's port, so it is never set there.
     */
    fun isFree(port: Int): Boolean {
        if (accepts(port)) return false
        if (windows) return binds { ServerSocket().apply { reuseAddress = false } to InetSocketAddress(port) }
        return binds { ServerSocket().apply { reuseAddress = true } to InetSocketAddress(port) } &&
            binds { v4() to InetSocketAddress("0.0.0.0", port) } &&
            binds { v4() to InetSocketAddress("127.0.0.1", port) }
    }

    private val windows = System.getProperty("os.name", "").lowercase().startsWith("win")

    private fun v4(): ServerSocket =
        java.nio.channels.ServerSocketChannel.open(java.net.StandardProtocolFamily.INET).socket().apply { reuseAddress = true }

    private fun binds(at: () -> Pair<ServerSocket, InetSocketAddress>): Boolean =
        try {
            val (socket, address) = at()
            socket.use { it.bind(address) }
            true
        } catch (_: IOException) {
            false
        }

    private fun accepts(port: Int): Boolean =
        try {
            java.net.Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) }
            true
        } catch (_: IOException) {
            false
        }

    /**
     * Block until every port in [ports] is free, or [timeoutMs] passes.
     *
     * @return the ports STILL HELD when this returns — empty means success.
     *         The caller decides what a non-empty answer means; this does not
     *         throw, because on a shutdown path there is nobody to catch it.
     */
    fun awaitFree(
        ports: List<Int>,
        timeoutMs: Long,
        pollMs: Long = 200,
        isFree: (Int) -> Boolean = ::isFree,
        now: () -> Long = System::currentTimeMillis,
        sleep: (Long) -> Unit = Thread::sleep,
    ): List<Int> {
        val deadline = now() + timeoutMs
        while (true) {
            val held = ports.filter { !isFree(it) }
            if (held.isEmpty()) return emptyList()
            if (now() >= deadline) return held
            sleep(pollMs)
        }
    }
}
