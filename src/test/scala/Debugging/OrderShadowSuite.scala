package Debugging

import org.scalatest.funsuite.AnyFunSuite

/**
 * Order shadow: every duel frame tallies the kernel-predicted order
 * against the dispatch-claimed one ("-" for survival and unclaimed).
 * Agreement is the healthy state - the kernel specifies, the table
 * executes. A sustained mismatch pair names the phase the kernel
 * misreads, per order, so the per-order migrations below know which
 * decider to subsume first. Counted, not probed - the Duel rows carry
 * both orders, the summary carries the rate and the worst pairs.
 */
class OrderShadowSuite extends AnyFunSuite {

  test("full agreement reports the rate, not pairs") {
    OrderShadow.reset()
    OrderShadow.tally("Kite", "Kite")
    OrderShadow.tally("Fight", "Fight")
    val report = OrderShadow.summary()
    assert(report.contains("100%"))
    assert( ! report.contains(">"))
  }

  test("mismatch pairs report with counts, agreement first") {
    OrderShadow.reset()
    OrderShadow.tally("Kite", "Kite")
    OrderShadow.tally("Kite", "Close")
    OrderShadow.tally("Kite", "Close")
    OrderShadow.tally("Fight", "Fight")
    val report = OrderShadow.summary()
    assert(report.contains("50%"))
    assert(report.contains("Kite>Close 2"))
  }

  test("survival and unclaimed read as gaps, never as alarming splits") {
    // A fought-against survival prediction still names its split, but
    // bare abstention is a hold, never a disagreement.
    OrderShadow.reset()
    OrderShadow.tally("-", "Fight")
    OrderShadow.tally("Kite", "-")
    val report = OrderShadow.summary()
    assert(report.contains("->Fight 1"))
    assert( ! report.contains("Kite>-"))
  }

  test("bare abstention summarizes as holds, never as splits") {
    OrderShadow.reset()
    OrderShadow.tally("Kite", "-")
    OrderShadow.tally("Move", "-")
    val report = OrderShadow.summary()
    assert(report.contains("0% agree"))
    assert(report.contains("no cross-family splits"))
    assert(report.contains("unclaimed holds"))
    assert( ! report.contains("Kite>-"))
    assert( ! report.contains("Move>-"))
  }

  test("slept frames never tally - nobody acted on them") {
    OrderShadow.reset()
    OrderShadow.tally("Engage", "Move", ready = false)
    OrderShadow.tally("Engage", "Move", ready = false)
    OrderShadow.tally("Kite", "Kite", ready = true)
    val report = OrderShadow.summary()
    assert(report.contains("100%"))
    assert( ! report.contains("Engage>Move"))
  }

  test("empty ledger reports no duels") {
    OrderShadow.reset()
    assert(OrderShadow.summary().contains("no duels"))
  }

  test("state shadow tallies predicted state against claimed state") {
    OrderShadow.reset()
    OrderShadow.tallyState("Fighting", "Fighting")
    OrderShadow.tallyState("Kiting", "Closing")
    OrderShadow.tallyState("Kiting", "Closing")
    val report = OrderShadow.stateSummary()
    assert(report.contains("33%"))
    assert(report.contains("Kiting>Closing 2"))
  }

  test("state shadow ignores slept frames and gaps") {
    OrderShadow.reset()
    OrderShadow.tallyState("Fighting", "Fighting", ready = false)
    OrderShadow.tallyState("Advancing", "Advancing")
    val report = OrderShadow.stateSummary()
    assert(report.contains("100%"))
    assert( ! report.contains(">"))
  }

  test("legacy-brain shadow counts claimed frames per brain, nobody else") {
    OrderShadow.reset()
    OrderShadow.tallyBe("BeZealotVsZealot")
    OrderShadow.tallyBe("BeZealotVsZealot")
    OrderShadow.tallyBe("BeCarrier")
    OrderShadow.tallyBe("Follow")
    val report = OrderShadow.beSummary()
    assert(report.contains("BeZealotVsZealot 2"))
    assert(report.contains("BeCarrier 1"))
    assert( ! report.contains("Follow"))
  }

  test("legacy-brain shadow stays quiet without claims") {
    OrderShadow.reset()
    assert(OrderShadow.beSummary().contains("no legacy claims"))
  }

  test("state shadow counts unclaimed frames per state, apart from agreement") {
    OrderShadow.reset()
    OrderShadow.tallyState("Advancing", "-")
    OrderShadow.tallyState("Advancing", "-")
    OrderShadow.tallyState("Advancing", "Advancing")
    val report = OrderShadow.stateSummary()
    assert(report.contains("100%"))
    assert(report.contains("unclaimed: Advancing 2"))
  }

  test("state shadow names cross-family claims apart from unclaimed") {
    OrderShadow.reset()
    OrderShadow.tallyState("Advancing", "-")
    OrderShadow.tallyState("Kiting", "Closing")
    val report = OrderShadow.stateSummary()
    assert(report.contains("cross-family: Kiting>Closing 1"))
    assert(report.contains("unclaimed: Advancing 1"))
  }
}
