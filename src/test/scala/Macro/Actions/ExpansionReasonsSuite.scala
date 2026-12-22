package Macro.Actions

import org.scalatest.funsuite.AnyFunSuite

class ExpansionReasonsSuite extends AnyFunSuite {

  test("the ledger renders base numbers with their reasons once built") {
    ExpansionReasons.reset()
    assert(ExpansionReasons.render(confirmedBases = 99) == "")
    ExpansionReasons.note(2, "Enemy went FFE")
    ExpansionReasons.note(3, "Enemy contained")
    ExpansionReasons.note(4, "Minerals allows")
    assert(ExpansionReasons.render(confirmedBases = 99) == "2(Enemy went FFE), 3(Enemy contained), 4(Minerals allows)")
    // unbuilt allowances stay invisible until their base completes
    ExpansionReasons.reset()
    ExpansionReasons.note(2, "Enemy went FFE")
    ExpansionReasons.note(3, "Enemy contained")
    assert(ExpansionReasons.render(confirmedBases = 2) == "2(Enemy went FFE)")
    assert(ExpansionReasons.render(confirmedBases = 3) == "2(Enemy went FFE), 3(Enemy contained)")
  }

  test("the latest pending allowance wins when the base completes") {
    ExpansionReasons.reset()
    ExpansionReasons.note(2, "Reactive natural")
    ExpansionReasons.note(2, "Building room at home")
    assert(ExpansionReasons.render(confirmedBases = 1) == "")
    assert(ExpansionReasons.render(confirmedBases = 99) == "2(Building room at home)")
  }

  test("refusals render as the next base's pending reason and clear on allowance") {
    ExpansionReasons.reset()
    ExpansionReasons.note(2, "Natural expansion")
    assert(ExpansionReasons.render(confirmedBases = 2) == "2(Natural expansion)")
    ExpansionReasons.refuse("Mining-base cap 3 reached")
    assert(ExpansionReasons.render(confirmedBases = 2) == "2(Natural expansion), next(Mining-base cap 3 reached)")
    // latest refusal wins; empty clears
    ExpansionReasons.refuse("Waiting for minerals")
    assert(ExpansionReasons.render(confirmedBases = 2) == "2(Natural expansion), next(Waiting for minerals)")
    ExpansionReasons.refuse("")
    assert(ExpansionReasons.render(confirmedBases = 2) == "2(Natural expansion)")
    // an allowance supersedes the refusal record
    ExpansionReasons.refuse("Mining-base cap 3 reached")
    ExpansionReasons.note(3, "Forge-FE third base")
    assert(ExpansionReasons.render(confirmedBases = 3) == "2(Natural expansion), 3(Forge-FE third base)")
    ExpansionReasons.reset()
    assert(ExpansionReasons.render(confirmedBases = 99) == "")
  }

  test("unnamed allowances render the index fallback, never a gap") {
    ExpansionReasons.reset()
    ExpansionReasons.note(2, "")
    ExpansionReasons.note(5, "")
    assert(ExpansionReasons.render(confirmedBases = 99) == "2(Natural expansion), 5(Expansion)")
    ExpansionReasons.reset()
    assert(ExpansionReasons.render(confirmedBases = 99) == "")
  }
}
