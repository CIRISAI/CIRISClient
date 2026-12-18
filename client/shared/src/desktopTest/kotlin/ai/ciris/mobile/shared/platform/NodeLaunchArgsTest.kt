package ai.ciris.mobile.shared.platform

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A desktop starts its node with `--home` alone only when the node says it is
 * 0.5.246 or later. Every other answer keeps `--key-id ciris-client`: an older
 * node with no `--key-id` boots an existing desktop home as a second identity.
 */
class NodeLaunchArgsTest {
    private val legacy = listOf("--home", "/h", "--key-id", "ciris-client")

    @Test fun aNodeThatPicksItsOwnKeyGetsOnlyItsHome() {
        assertEquals(listOf("--home", "/h"), NodeLaunchArgs.forNode("/h", listOf(0, 5, 246)))
        assertEquals(listOf("--home", "/h"), NodeLaunchArgs.forNode("/h", listOf(0, 5, 300)))
        assertEquals(listOf("--home", "/h"), NodeLaunchArgs.forNode("/h", listOf(0, 6, 0)))
        assertEquals(listOf("--home", "/h"), NodeLaunchArgs.forNode("/h", listOf(1, 0, 0)))
    }

    @Test fun anOlderNodeOrAnUnknownOneIsStartedAsBefore() {
        assertEquals(legacy, NodeLaunchArgs.forNode("/h", listOf(0, 5, 245)))
        assertEquals(legacy, NodeLaunchArgs.forNode("/h", listOf(0, 4, 999)))
        assertEquals(legacy, NodeLaunchArgs.forNode("/h", null), "no answer is not 0.5.246")
    }

    @Test fun theVersionIsTheLineTheServerPrintsAndNothingElse() {
        assertEquals(listOf(0, 5, 246), NodeLaunchArgs.parseVersion("ciris-server 0.5.246\n"))
        assertEquals(listOf(0, 5, 246), NodeLaunchArgs.parseVersion("some banner\nciris-server 0.5.246\n"))
        assertNull(NodeLaunchArgs.parseVersion("unknown serve arg: --version"))
        assertNull(NodeLaunchArgs.parseVersion(""))
        // A number that only looks like a version, in a path or a note, is not one.
        assertNull(NodeLaunchArgs.parseVersion("keyring tier pinned: home /home/u/ciris-0.9.900 (tracked: CIRISServer#783)"))
        assertNull(NodeLaunchArgs.parseVersion("ciris-server 0.5.246 --home /x"))
        assertNull(NodeLaunchArgs.parseVersion("other-server 0.5.246"))
    }

    /**
     * A home whose `.env` records the node's key (`CIRIS_NODE_KEY_ID`, written by the agent's setup when the owner
     * chose to run without AI) is started on THAT key, whatever the node's version. ciris-server 0.6.0 to 0.7.1
     * started with `--home` alone on such a home comes up under a new node id that has no owner, and refuses every
     * send with 403 `auth.owner_gate.node_unowned` (reported by CIRISServer; measured there on 0.7.1).
     */
    @Test fun aHomeThatRecordsItsKeyIsStartedOnThatKey() {
        val home = kotlin.io.path.createTempDirectory("node-home").toFile()
        try {
            File(home, ".env").writeText(
                "# written by setup\nCIRIS_CONFIGURED=\"true\"\nCIRIS_RUN_WITHOUT_AI=true\nCIRIS_NODE_KEY_ID=ciris-agent-bootstrap\n",
            )
            val h = home.absolutePath
            val recorded = listOf("--home", h, "--key-id", "ciris-agent-bootstrap")
            assertEquals(recorded, NodeLaunchArgs.forNode(h, listOf(0, 7, 1)), "0.6.0 to 0.7.1 pick the wrong key on their own")
            assertEquals(recorded, NodeLaunchArgs.forNode(h, listOf(0, 6, 0)))
            assertEquals(recorded, NodeLaunchArgs.forNode(h, listOf(0, 7, 2)), "a node that no longer needs the flag is still given it")
            assertEquals(recorded, NodeLaunchArgs.forNode(h, listOf(0, 5, 245)), "an older node gets the recorded key, not the guess")
            assertEquals(recorded, NodeLaunchArgs.forNode(h, null), "and so does one whose version cannot be read")

            File(home, ".env").writeText("CIRIS_NODE_KEY_ID = \"ciris-agent-bootstrap-mplbdbzbed\"\n")
            assertEquals(
                listOf("--home", h, "--key-id", "ciris-agent-bootstrap-mplbdbzbed"),
                NodeLaunchArgs.forNode(h, listOf(0, 7, 1)),
                "quotes and spacing are the file's, not the key's",
            )
        } finally {
            home.deleteRecursively()
        }
    }

    /** No recorded key: the launch is exactly what it was. */
    @Test fun aHomeThatRecordsNoKeyIsStartedAsBefore() {
        val home = kotlin.io.path.createTempDirectory("node-home").toFile()
        try {
            val h = home.absolutePath
            val alone = listOf("--home", h)
            val legacyHere = listOf("--home", h, "--key-id", "ciris-client")
            // No .env at all.
            assertEquals(alone, NodeLaunchArgs.forNode(h, listOf(0, 7, 1)))
            assertEquals(legacyHere, NodeLaunchArgs.forNode(h, null))
            // A .env that does not name the key, names it empty, or only in a comment.
            for (env in listOf(
                "CIRIS_CONFIGURED=\"true\"\nCIRIS_RUN_WITHOUT_AI=true\n",
                "CIRIS_NODE_KEY_ID=\n",
                "CIRIS_NODE_KEY_ID=\"\"\n",
                "# CIRIS_NODE_KEY_ID=ciris-agent-bootstrap\n",
                "",
            )) {
                File(home, ".env").writeText(env)
                assertEquals(alone, NodeLaunchArgs.forNode(h, listOf(0, 7, 1)), "for .env: $env")
                assertEquals(legacyHere, NodeLaunchArgs.forNode(h, listOf(0, 5, 245)), "for .env: $env")
            }
        } finally {
            home.deleteRecursively()
        }
    }

    private fun withEnv(env: String, check: (home: String) -> Unit) {
        val home = kotlin.io.path.createTempDirectory("node-home").toFile()
        try {
            File(home, ".env").writeText(env)
            check(home.absolutePath)
        } finally {
            home.deleteRecursively()
        }
    }

    private val current = listOf(0, 7, 1)
    private fun keyed(h: String, key: String) = listOf("--home", h, "--key-id", key)

    /**
     * The agent's launcher reads the same line of the same file (CIRISAgent `ciris_engine/node_only.py`,
     * `read_env_file` and `node_only_config`), and the two must name the same key: a different one is a different
     * node. Its rule, where it differs from this client's other `.env` reader: the LAST line that names the key
     * wins, the name is matched exactly, one matching pair of quotes comes off, and what is left is trimmed.
     */
    @Test fun theRecordedKeyIsReadAsTheAgentReadsIt() {
        withEnv("CIRIS_NODE_KEY_ID=first-key\nCIRIS_RUN_WITHOUT_AI=true\nCIRIS_NODE_KEY_ID=second-key\n") { h ->
            assertEquals(keyed(h, "second-key"), NodeLaunchArgs.forNode(h, current), "the last line that names it wins")
        }
        withEnv("CIRIS_NODE_KEY_ID=first-key\nCIRIS_NODE_KEY_ID=\n") { h ->
            assertEquals(listOf("--home", h), NodeLaunchArgs.forNode(h, current), "a last line that says nothing is no key, not the earlier one")
        }
        withEnv("CIRIS_NODE_KEY_ID=first-key\nCIRIS_NODE_KEY_ID=\"  \"\n") { h ->
            assertEquals(listOf("--home", h), NodeLaunchArgs.forNode(h, current), "nothing but spaces is nothing")
        }
        withEnv("ciris_node_key_id=some-key\n") { h ->
            assertEquals(listOf("--home", h), NodeLaunchArgs.forNode(h, current), "the agent matches the name exactly, so this line is not the key")
        }
        withEnv("  CIRIS_NODE_KEY_ID  =  ' spaced-key '  \n") { h ->
            assertEquals(keyed(h, "spaced-key"), NodeLaunchArgs.forNode(h, current), "one pair of quotes off, then trimmed")
        }
        withEnv("CIRIS_NODE_KEY_ID=\"'nested-key'\"\n") { h ->
            // The agent takes ONE pair off and would hand the node 'nested-key', quotes and all. That is no alias.
            assertEquals(listOf("--home", h), NodeLaunchArgs.forNode(h, current), "a second pair of quotes is part of the value, and not a key")
        }
    }

    /**
     * What is passed is a key alias or nothing. Neither the agent nor the server checks the value (the server takes
     * `--key-id` as written, CIRISServer `src/lib.rs` `parse_serve_flags`), so this does: letters, digits, `-`, `_`
     * and `.`, starting with a letter or digit, at most 64. A value that is not one is not passed, and the node is
     * started as it would be with no key recorded.
     */
    @Test fun aValueThatIsNotAKeyAliasIsNeverPassed() {
        val notAliases = listOf(
            "-x", "--home", "--key-id=other", "-", "--bootstrap", // never an argument that reads as a flag
            "two words", "tab\tbed", "a/b", "a\\b", "../up", ".hidden", "_lead", "a=b", "a;b", "a\$b", "a'b", "a\"b", "ключ",
            "a".repeat(65),
        )
        for (bad in notAliases) {
            withEnv("CIRIS_NODE_KEY_ID=$bad\n") { h ->
                assertEquals(listOf("--home", h), NodeLaunchArgs.forNode(h, current), "from .env: $bad")
                assertEquals(listOf("--home", h, "--key-id", "ciris-client"), NodeLaunchArgs.forNode(h, null), "from .env, version unknown: $bad")
            }
            // Handed in directly, it is refused the same way.
            assertEquals(listOf("--home", "/h"), NodeLaunchArgs.forNode("/h", current, bad), "given: $bad")
        }
        for (good in listOf(
            "ciris-agent-bootstrap", "ciris-agent-bootstrap-mplbdbzbed", "ciris-client", "ciris-server", "ciris-status",
            "datum", "Sage_2.test", "7", "a".repeat(64),
        )) {
            withEnv("CIRIS_NODE_KEY_ID=$good\n") { h ->
                assertEquals(keyed(h, good), NodeLaunchArgs.forNode(h, current), "from .env: $good")
            }
        }
    }

    /** The log says that something was not passed, and how long it was. It does not say what it was. */
    @Test fun theLogLineForARefusedValueDoesNotRepeatIt() {
        for (bad in listOf("--home", "s3cret token", "../../etc/passwd")) {
            val note = NodeLaunchArgs.notPassedNote(bad)
            assertEquals(false, bad in note, note)
            assertEquals(false, '\n' in note, "one line")
            assertEquals(true, "CIRIS_NODE_KEY_ID" in note && "${bad.length} characters" in note, note)
        }
    }

    /** The probe against real processes: one that answers, one that refuses, one that hangs, one that is not there. */
    @Test fun theProbeBelievesOnlyACleanAnswer() {
        if (System.getProperty("os.name").lowercase().contains("win")) return
        val dir = kotlin.io.path.createTempDirectory("node-version").toFile()
        fun script(name: String, body: String) = File(dir, name).apply { writeText("#!/bin/sh\n$body\n"); setExecutable(true) }.absolutePath
        try {
            assertEquals(listOf(0, 5, 246), NodeLaunchArgs.probe(script("new", "echo 'ciris-server 0.5.246'")))
            assertNull(NodeLaunchArgs.probe(script("old", "echo 'unknown serve arg: --version' >&2; exit 2")),
                "an older node refuses the flag, and its refusal is not a version")
            assertNull(NodeLaunchArgs.probe(script("liar", "echo '0.5.246'; exit 1")), "a version on a failed exit is not believed")
            assertNull(NodeLaunchArgs.probe(script("hang", "sleep 30"), timeoutSeconds = 1), "a node that does not answer is not waited for")
            assertEquals(
                listOf(0, 5, 245),
                NodeLaunchArgs.probe(script("noisy", "echo 'ciris_server: keyring tier pinned, home /h/ciris-0.9.900 (CIRISServer#783)' >&2; echo 'ciris-server 0.5.245'")),
                "a note on stderr that holds a version-like number is not the version",
            )
            assertNull(NodeLaunchArgs.probe(script("stderr-only", "echo 'ciris-server 0.5.246' >&2")), "stdout is where the server says it")
            assertNull(NodeLaunchArgs.probe(File(dir, "absent").absolutePath))
        } finally {
            dir.deleteRecursively()
        }
    }
}
