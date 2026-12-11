"""The case proxy's QUEUE: an ordered schedule of armed answers ("the third write gets no answer, then the read
after it says owned"). Loopback only; the stand-in node is test_case_proxy's. The single `/arm` keeps its own
tests there, untouched. Planted defects at the bottom go red."""

from __future__ import annotations

import json
import unittest

from ciris_harness.case_proxy import ArmError
from testing.test_case_proxy import ProxyCase

CLAIM, OWNED = "/v1/setup/claim-remote", "/v1/setup/owned-nodes"
DROP = {"kind": "drop"}
OWNED_BODY = {"kind": "status", "status": 200, "body": {"owner": "k1", "nodes": []}}


class Queue(ProxyCase):
    def _gone(self, verb, path) -> bool:
        try:
            self.call(verb, path)
        except (ConnectionError, OSError):
            return True
        return False

    def test_the_third_write_gets_no_answer_then_the_read_after_it_says_owned(self) -> None:
        self.ctl.queue("claim-then-owned", [{"verb": "POST", "path": CLAIM, "after": 2, "answer": DROP},
                                            {"verb": "GET", "path": OWNED, "answer": OWNED_BODY}])
        st, body = self.call("GET", OWNED)                  # not the head yet: the node answers
        self.assertEqual(json.loads(body)["from"], "node")
        for _ in range(2):                                  # the first two writes reach the node
            st, body = self.call("POST", CLAIM, b"{}")
            self.assertEqual(json.loads(body)["from"], "node")
        self.assertTrue(self._gone("POST", CLAIM))          # the third: no answer
        st, body = self.call("GET", OWNED)                  # then the read says owned
        self.assertEqual((st, json.loads(body)), (200, {"owner": "k1", "nodes": []}))
        st, body = self.call("GET", OWNED)                  # the queue is spent: the node again
        self.assertEqual(json.loads(body)["from"], "node")
        self.assertEqual(self.ctl.seen()["queue"], {"at": 2, "of": 2})

    def test_an_arm_replaces_a_queue_and_disarm_clears_both(self) -> None:
        self.ctl.queue("q", [{"verb": "POST", "path": CLAIM, "answer": DROP}])
        self.ctl.arm("one", "GET", OWNED, OWNED_BODY)
        st, body = self.call("POST", CLAIM, b"{}")
        self.assertEqual(json.loads(body)["from"], "node")
        out = self.ctl.disarm()
        self.assertEqual(out["disarmed"], "one")
        st, body = self.call("GET", OWNED)
        self.assertEqual(json.loads(body)["from"], "node")


class PlantedQueue(ProxyCase):
    def test_an_entry_never_fires_before_the_one_in_front_of_it(self) -> None:
        self.ctl.queue("order", [{"verb": "POST", "path": CLAIM, "answer": DROP},
                                 {"verb": "GET", "path": OWNED, "answer": OWNED_BODY}])
        st, body = self.call("GET", OWNED)
        self.assertEqual(json.loads(body)["from"], "node", "the second entry answered before the first fired")

    def test_a_bad_queue_is_refused_with_the_step(self) -> None:
        for steps, why in (([], "non-empty"), ([{"verb": "GET", "path": OWNED, "answer": DROP, "after": -1}], "step 0"),
                           ([{"verb": "GET", "path": OWNED, "answer": {"kind": "teleport"}}], "step 0")):
            with self.subTest(why=why), self.assertRaisesRegex(ArmError, why):
                self.ctl.queue("bad", steps)


if __name__ == "__main__":
    unittest.main()
