package Micro.Actions.Combat.Decisioning

import Micro.Actions.Combat.Decisioning.Formation.{AdjustLineBack, AdjustLineVerdict, VanguardSnapshot}
import org.scalatest.funsuite.AnyFunSuite

class AdjustLineVerdictSuite extends AnyFunSuite {

  // All distances in tiles.

  private def evenDuel(own: Double = 4.4, avg: Double = 5.0): VanguardSnapshot =
    VanguardSnapshot(
      drilling = true,
      packFighting = false,
      wallUs = 100.0,
      wallFoe = 100.0,
      totalHp = 180,
      ownRangePx = 128.0,
      foeRangePx = 128.0,
      myHp = 80.0,
      foeHp = 80.0,
      myDps = 10.0 / 30,
      foeDps = 10.0 / 30,
      ownTiles = own,
      avgTiles = avg)

  test("an outnumbering pack holds its line: +40% with 80hp never yields") {
    assert(AdjustLineVerdict.holdsOutnumbered(usSkim = 140.0, foeSkim = 100.0, totalHp = 80))
    assert(AdjustLineVerdict.holdsOutnumbered(usSkim = 200.0, foeSkim = 100.0, totalHp = 180))
    assert(AdjustLineVerdict.holdsOutnumbered(usSkim = 0.0, foeSkim = 0.0, totalHp = 80))
    assert( ! AdjustLineVerdict.holdsOutnumbered(usSkim = 139.9, foeSkim = 100.0, totalHp = 180))
    assert( ! AdjustLineVerdict.holdsOutnumbered(usSkim = 140.0, foeSkim = 100.0, totalHp = 79))
    assert( ! AdjustLineVerdict.holdsOutnumbered(usSkim = 100.0, foeSkim = 100.0, totalHp = 180))
  }

  test("outranging is strictly greater - equal guns still dress") {
    assert(AdjustLineVerdict.outranges(ownRangePx = 129.0, foeRangePx = 128.0))
    assert( ! AdjustLineVerdict.outranges(ownRangePx = 128.0, foeRangePx = 128.0))
    assert( ! AdjustLineVerdict.outranges(ownRangePx = 96.0, foeRangePx = 128.0))
  }

  test("a hull that outguns its duel by half plants instead of yielding") {
    assert(AdjustLineVerdict.winMargin == 1.5)
    // Dragoon-ish: 180hp at 20dmg/30f vs 80hp at 10dmg/30f bills 40 for 180 - plants.
    assert(AdjustLineVerdict.standsWinning(myHp = 180.0, foeHp = 80.0, myDps = 20.0 / 30, foeDps = 10.0 / 30))
    // An even duel bills exactly the hull - yields.
    assert( ! AdjustLineVerdict.standsWinning(myHp = 80.0, foeHp = 80.0, myDps = 10.0 / 30, foeDps = 10.0 / 30))
    // A losing hull never plants.
    assert( ! AdjustLineVerdict.standsWinning(myHp = 40.0, foeHp = 80.0, myDps = 10.0 / 30, foeDps = 10.0 / 30))
    // A gun that cannot hurt the foe never plants, whatever the margin.
    assert( ! AdjustLineVerdict.standsWinning(myHp = 180.0, foeHp = 80.0, myDps = 0.0, foeDps = 10.0 / 30))
  }

  test("positioning never owns a fighting frame, no exceptions") {
    // Owner order (architectural ban): the fallback dresses a forming
    // line, never a fighting one - while any mate fights, the duel
    // owns every frame and the feet never step, whatever the lead.
    assert(AdjustLineVerdict.ownsFormingFrame(drilling = true, packFighting = false))
    assert( ! AdjustLineVerdict.ownsFormingFrame(drilling = true, packFighting = true))
    assert( ! AdjustLineVerdict.ownsFormingFrame(drilling = false, packFighting = false))
    assert( ! AdjustLineVerdict.ownsFormingFrame(drilling = false, packFighting = true))
  }

  test("the anchor binds the line to twenty tiles, past it the march owns the walk") {
    assert(AdjustLineVerdict.anchorTiles == 20.0)
    assert(AdjustLineVerdict.inAnchorReach(16.3))
    assert(AdjustLineVerdict.inAnchorReach(20.0))
    assert( ! AdjustLineVerdict.inAnchorReach(20.1))
  }

  test("a lone hull rallies to the pack instead of dressing: safe past range-plus-six, alone past two") {
    // Owner order: AdjustLine never poses for nobody - with no foe
    // able to attack inside six tiles past its own range and no
    // friendly combat unit inside two tiles, the hull walks to the
    // nearest mate instead of dressing the line.
    assert(AdjustLineVerdict.threatMarginTiles == 6.0)
    assert(AdjustLineVerdict.loneMateTiles == 2.0)
    // A foe at exactly range-plus-six still binds; past it the hull is safe.
    assert(AdjustLineVerdict.threatensWithMargin(gapTiles = 10.0, foeRangeTiles = 4.0))
    assert( ! AdjustLineVerdict.threatensWithMargin(gapTiles = 10.1, foeRangeTiles = 4.0))
    assert(AdjustLineVerdict.threatensWithMargin(gapTiles = 6.0, foeRangeTiles = 0.0))
    assert( ! AdjustLineVerdict.threatensWithMargin(gapTiles = 6.1, foeRangeTiles = 0.0))
    // A mate at two tiles keeps the dress; past two the hull rallies.
    assert( ! AdjustLineVerdict.alonePastMates(nearestMateTiles = 2.0))
    assert(AdjustLineVerdict.alonePastMates(nearestMateTiles = 2.1))
    // The verdict needs both: safe and alone rallies, either held dresses.
    assert(AdjustLineVerdict.ralliesToPack(safe = true, nearestMateTiles = 2.1))
    assert( ! AdjustLineVerdict.ralliesToPack(safe = true, nearestMateTiles = 2.0))
    assert( ! AdjustLineVerdict.ralliesToPack(safe = false, nearestMateTiles = 5.0))
  }

  test("appliesPlant fires only on a won outranging duel") {
    assert(AdjustLineVerdict.appliesPlant(evenDuel().copy(ownRangePx = 129.0, myHp = 180.0, foeHp = 80.0, myDps = 20.0 / 30, foeDps = 10.0 / 30)))
    assert( ! AdjustLineVerdict.appliesPlant(evenDuel()))
  }

  test("appliesYield needs a forming quiet line, an open duel and a real lead") {
    assert(AdjustLineVerdict.appliesYield(evenDuel(), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesYield(evenDuel(own = 4.6), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesYield(evenDuel().copy(packFighting = true), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesYield(evenDuel().copy(drilling = false), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesYield(evenDuel().copy(wallUs = 140.0, totalHp = 180), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesYield(evenDuel().copy(ownRangePx = 129.0, myHp = 180.0, foeHp = 80.0, myDps = 20.0 / 30, foeDps = 10.0 / 30), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesYield(evenDuel().copy(ownTiles = 21.0, avgTiles = 22.0), gateTiles = AdjustLineBack.vanguardGateTiles))
  }

  test("appliesAdvance mirrors the yield: a hull behind its average walks up (Drag_v_HydraUpg)") {
    // Owner order: the forward twin of the yield above - a forming
    // quiet line, an open duel and a real lag past the same gate.
    // One advance step lands a tenth past the average, inside the
    // dead band, so the advance self-terminates like the yield.
    assert(AdjustLineVerdict.appliesAdvance(evenDuel(own = 5.6), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesAdvance(evenDuel(), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesAdvance(evenDuel(own = 5.4), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesAdvance(evenDuel(own = 5.6).copy(packFighting = true), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesAdvance(evenDuel(own = 5.6).copy(drilling = false), gateTiles = AdjustLineBack.vanguardGateTiles))
    // Owner order (4+3Zeal): the outnumbered hold binds the yield
    // only - a locally outnumbering sturdy line still advances its
    // behind hulls, or split clusters never merge.
    assert(AdjustLineVerdict.appliesAdvance(evenDuel(own = 5.6).copy(wallUs = 140.0, totalHp = 180), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesAdvance(evenDuel(own = 5.6).copy(ownRangePx = 129.0, myHp = 180.0, foeHp = 80.0, myDps = 20.0 / 30, foeDps = 10.0 / 30), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesAdvance(evenDuel(own = 21.0, avg = 20.0), gateTiles = AdjustLineBack.vanguardGateTiles))
  }


  test("appliesRally mirrors the rally verdict, one gate for the seam") {
    assert(AdjustLineVerdict.appliesRally(safe = true, nearestMateTiles = 2.1))
    assert( ! AdjustLineVerdict.appliesRally(safe = true, nearestMateTiles = 2.0))
    assert( ! AdjustLineVerdict.appliesRally(safe = false, nearestMateTiles = 5.0))
  }

  test("the outnumbered hold binds the yield, never the advance (4+3Zeal)") {
    // Owner order: the rear catches up while the vanguard holds - a
    // locally outnumbering sturdy line still advances its behind hulls
    // into the line, or split clusters read local odds and never merge
    // (rear held at own=17 avg=13 while the vanguard dressed alone).
    assert(AdjustLineVerdict.appliesAdvance(evenDuel(own = 17.0, avg = 13.0).copy(wallUs = 140.0), gateTiles = AdjustLineBack.vanguardGateTiles))
    assert( ! AdjustLineVerdict.appliesYield(evenDuel(own = 4.4, avg = 5.0).copy(wallUs = 140.0), gateTiles = AdjustLineBack.vanguardGateTiles))
  }

  test("mate closeness packs touching past a tenth (4+3Zeal)") {
    // Owner order: the line first, then the pack - dress owns the frame
    // above, this only tightens a formed line. Edge distance already
    // subtracts both hulls, so the band reads touching: at zero the
    // hulls truly stand shoulder-to-shoulder.
    assert(AdjustLineVerdict.mateCloseBandTiles == 0.1)
    assert(AdjustLineVerdict.appliesMateClose(nearestMateEdgeTiles = 0.11))
    assert(AdjustLineVerdict.appliesMateClose(nearestMateEdgeTiles = 2.0))
    assert( ! AdjustLineVerdict.appliesMateClose(nearestMateEdgeTiles = 0.1))
    assert( ! AdjustLineVerdict.appliesMateClose(nearestMateEdgeTiles = 0.0))
  }

  test("the rally latch holds the walk through the band, threat releases at once") {
    // Owner order: the rally commits like the march rally - enter past
    // two tiles, release a half tile inside it, threat releases the
    // same frame. Same band shape the march rally reads, one home.
    assert(AdjustLineVerdict.rallyReleaseTiles == 1.5)
    assert(AdjustLineVerdict.rallyLatched(unitId = 101, safe = true, nearestMateTiles = 2.1))
    assert(AdjustLineVerdict.rallyLatched(unitId = 101, safe = true, nearestMateTiles = 1.7))
    assert( ! AdjustLineVerdict.rallyLatched(unitId = 101, safe = true, nearestMateTiles = 1.4))
    assert( ! AdjustLineVerdict.rallyLatched(unitId = 102, safe = false, nearestMateTiles = 5.0))
    assert( ! AdjustLineVerdict.rallyLatched(unitId = 103, safe = true, nearestMateTiles = 2.0))
    assert(AdjustLineVerdict.rallyLatched(unitId = 103, safe = true, nearestMateTiles = 2.1))
    assert( ! AdjustLineVerdict.rallyLatched(unitId = 103, safe = false, nearestMateTiles = 2.1))
  }
}
