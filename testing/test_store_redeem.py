"""A payment the store has taken keeps its way to its credits (CSD-056, CIRISClient#629, #679).

The phones' store code is read from source: Linux compiles neither the Swift host nor a store, and nothing is ever bought in
a test. What the shared code does with an outcome is tested in BillingViewModelTest and BillingWireTest.
"""
import re
from pathlib import Path

import pytest

REPO = Path(__file__).resolve().parent.parent
SWIFT = REPO / "client/iosApp/iosApp/StoreKitManager.swift"
ANDROID = REPO / "client/androidApp/src/main/kotlin/ai/ciris/mobile/billing/BillingManager.kt"
SHARED = REPO / "client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared"
MONEY = [
    SWIFT, ANDROID, SHARED / "viewmodels/BillingViewModel.kt", SHARED / "viewmodels/BillingState.kt",
    SHARED / "ui/screens/BillingScreen.kt", REPO / "client/androidApp/src/main/kotlin/ai/ciris/mobile/MainActivity.kt",
]


def _function(source: str, head: str) -> str:
    """The body of the one function that starts with [head]."""
    start = source.index(head)
    at = source.index("{", start)
    depth = 0
    for i in range(at, len(source)):
        depth += {"{": 1, "}": -1}.get(source[i], 0)
        if depth == 0:
            return source[at:i + 1]
    raise AssertionError(f"{head}: never closed")


def test_the_iphone_redeems_again_what_it_has_been_paid():
    swift = SWIFT.read_text()
    again = _function(swift, "func redeemUnfinished(")
    assert "for await result in Transaction.unfinished" in again
    assert "await redeem(transaction" in again
    # What StoreKit hands over later (a parent's approval) takes the same way.
    assert "redeemIfSignedIn()" in _function(swift, "private func listenForTransactions(")


def test_an_iphone_purchase_is_finished_only_with_its_credits():
    swift = SWIFT.read_text()
    assert swift.count(".finish()") == 1, "a transaction that is finished without credits is a payment nobody can redeem"
    redeem = _function(swift, "private func redeem(")
    assert redeem.index("guard verifyResult.success else") < redeem.index("transaction.finish()")


def test_an_iphone_purchase_goes_to_the_account_that_made_it():
    swift = SWIFT.read_text()
    assert ".appAccountToken($0)" in _function(swift, "func purchase(")
    assert "transaction.appAccountToken == account" in _function(swift, "func redeemUnfinished(")


def test_a_launch_play_turned_away_took_no_payment():
    """Play gives a launch it turned away its answer twice, to the caller and to the listener. No sheet opened, so nothing was paid."""
    android = ANDROID.read_text()
    launch = _function(android, "fun launchPurchaseFlow(")
    steps = ["launchFailed = false", ".launchBillingFlow(", "launchFailed = true", "invoke(PurchaseResultType.NotTaken)"]
    assert [launch.count(step) for step in steps] == [1] * 4 and sorted(steps, key=launch.index) == steps
    heard = _function(android, "override fun onPurchasesUpdated(")
    broke_off = heard[heard.index("BillingResponseCode.SERVICE_DISCONNECTED"):heard.index("else -> {")]
    assert "if (launchFailed) PurchaseResultType.NotTaken else PurchaseResultType.StoreSilent" in broke_off


def test_android_redeems_again_when_the_app_comes_back():
    activity = (REPO / "client/androidApp/src/main/kotlin/ai/ciris/mobile/MainActivity.kt").read_text()
    assert "processPendingPurchases()" in _function(activity, "override fun onResume(")
    assert "handlePurchase(purchase)" in _function(ANDROID.read_text(), "fun processPendingPurchases(")


@pytest.mark.parametrize("path", MONEY, ids=lambda p: p.name)
def test_no_price_and_no_failed_purchase_stands_in_the_code(path):
    source = path.read_text()
    assert not re.search(r"[$€£]\s?\d+[.,]\d\d", source), "a price comes from the store or the AI assistant"
    assert "Purchase failed" not in source, "after the store took the payment that sentence leads to paying twice"
