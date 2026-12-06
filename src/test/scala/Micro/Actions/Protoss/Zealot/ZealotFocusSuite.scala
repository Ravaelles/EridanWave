package Micro.Actions.Protoss.Zealot

import org.scalatest.funsuite.AnyFunSuite

/**
 * Zealot focus fire (owner order, 4+3Zeal): a cooling blade (twelve
 * frames or more on the gun) designates the duel it deletes first -
 * hit points split over the guns already on it, so the pack finishes
 * instead of spreading. A nearly-loaded blade spends its own volley
 * first (most wounded inside a tile and a fifth), falling back to the
 * nearest foe past the band. Pure rows in, one pick out; the brain
 * feeds it live targets, never the reverse.
 */
class ZealotFocusSuite extends AnyFunSuite {

  private def row(foeId: Int, distTiles: Double, totalHp: Double, focusedBy: Int): ZealotFocus.FocusRow =
    ZealotFocus.FocusRow(foeId, distTiles, totalHp, focusedBy)

  test("time-to-kill ranks focused duels first, even wounded ones second") {
    // Owner order, verbatim example: foe A at 50hp held by one of ours
    // bills 25, foe B at 60hp held by three bills 15 - B dies first,
    // so the pack shoots B despite the extra hit points.
    assert(ZealotFocus.score(totalHp = 50.0, focusedBy = 1) == 25.0)
    assert(ZealotFocus.score(totalHp = 60.0, focusedBy = 3) == 15.0)
    val pick = ZealotFocus.pickBest(
      Seq(row(foeId = 1, distTiles = 1.5, totalHp = 50.0, focusedBy = 1),
        row(foeId = 2, distTiles = 1.5, totalHp = 60.0, focusedBy = 3)),
      cooldownLeft = 12)
    assert(pick.exists(_.foeId == 2))
  }

  test("cooling blades commit past the band, never at ghosts") {
    // Inside two tiles the lowest bill wins, whatever the range -
    // outside two tiles the duel never walks a focus pick across the
    // map (the march and the duel own those frames instead).
    val pick = ZealotFocus.pickBest(
      Seq(row(foeId = 1, distTiles = 1.9, totalHp = 200.0, focusedBy = 0),
        row(foeId = 2, distTiles = 2.1, totalHp = 10.0, focusedBy = 5)),
      cooldownLeft = 20)
    assert(pick.exists(_.foeId == 1))
    assert(ZealotFocus.pickBest(Seq.empty, cooldownLeft = 20).isEmpty)
  }

  test("a nearly loaded blade spends its own volley first") {
    // Eleven frames on the gun: the most wounded hull inside a tile
    // and a fifth earns the plant - the walk-up must not donate the
    // volley it already paid for. Past the band the pick is empty and
    // the caller falls back to the nearest foe (same hull, honest
    // owner: the duel bills the far victim, never a focus pick).
    val plant = ZealotFocus.pickBest(
      Seq(row(foeId = 1, distTiles = 1.0, totalHp = 80.0, focusedBy = 0),
        row(foeId = 2, distTiles = 0.5, totalHp = 30.0, focusedBy = 0)),
      cooldownLeft = 11)
    assert(plant.exists(_.foeId == 2))
    val walk = ZealotFocus.pickBest(
      Seq(row(foeId = 1, distTiles = 5.0, totalHp = 80.0, focusedBy = 0),
        row(foeId = 2, distTiles = 3.0, totalHp = 10.0, focusedBy = 0)),
      cooldownLeft = 11)
    assert(walk.isEmpty)
    assert(ZealotFocus.pickBest(Seq.empty, cooldownLeft = 11).isEmpty)
  }

  test("twelve frames on the gun still focuses, eleven spends") {
    // The band edge is the volley, not the pick: a gun twelve frames
    // out joins the pack, eleven frames out shoots its own duel.
    val focus = ZealotFocus.pickBest(
      Seq(row(foeId = 1, distTiles = 1.5, totalHp = 100.0, focusedBy = 0)),
      cooldownLeft = 12)
    assert(focus.exists(_.foeId == 1))
  }
}
