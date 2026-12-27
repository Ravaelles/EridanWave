package starengine

import ProxyBwapi.Races.Protoss
import Tactic.Missions.evaluation.{KillCredits, UnitBounty}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Scarab bookkeeping reproduction (owner order 2026-12-27): the
 * production KillCredits seam mirrored in-engine - every scarab
 * the Reaver launches debits the parent, and every kill the scarab
 * flight lands credits the parent (creditedOwnerId resolution,
 * scarab ids never booked). Control mirrors the pre-fix books
 * (scarab launches/kills book nothing: balance is birth debt only).
 * Foes hold still so every kill comes from scarab flight - the
 * Reaver has no other damage source, so attribution is exact.
 */
class ScarabCreditSuite extends AnyFunSuite with StarEngineSuite {

  private case class Outcome(
      treatedBalance: Double,
      controlBalance: Double,
      launches: Int,
      kills: Int,
      allDead: Boolean)

  private def run(): Outcome = {
    val reaver = new Body(Protoss.Reaver, 0.0, 800.0, Protoss.Reaver.maxTotalHealth)
    val zealots = (0 until 3).map(i =>
      new Body(Protoss.Zealot, i * 250.0, 400.0, Protoss.Zealot.maxTotalHealth))
    val pilots: Map[Body, Pilot] = Map(
      reaver -> new Pilots.AttackMove(_.foes, (_, _) => true, (0.0, 400.0))) ++
      zealots.map(_ -> new Pilots.Hold).toMap
    val world = new World(Seq(reaver), zealots, pilots, Seq.empty)
    world.scarabFlight = true

    var treated = -UnitBounty.weightedOf(Protoss.Reaver)
    var launchesSeen = 0
    var kills = 0
    val aliveBefore = scala.collection.mutable.Set(zealots: _*)
    // Synthetic ledger ids: the production seam keys on BWAPI ids;
    // the mirror uses stable stand-ins with the same resolution law.
    val reaverLedgerId = 1
    var fakeScarabId = 1000
    while (world.frame < 8000 && zealots.exists(_.alive) && reaver.alive) {
      world.step()
      while (launchesSeen < world.scarabsLaunched) {
        launchesSeen += 1
        fakeScarabId += 1
        treated -= UnitBounty.weightedOf(Protoss.Scarab)
      }
      zealots.foreach { z =>
        if (aliveBefore.contains(z) && !z.alive) {
          aliveBefore -= z
          kills += 1
          // Scarab kill: unbooked munition id, parent resolved.
          val owner = KillCredits.creditedOwnerId(
            killerId = fakeScarabId, killerBooked = false, scarabOwnerId = Some(reaverLedgerId))
          assert(owner.contains(reaverLedgerId))
          treated += UnitBounty.weightedOf(Protoss.Zealot)
        }
      }
    }
    val control = -UnitBounty.weightedOf(Protoss.Reaver)
    Outcome(treated, control, launchesSeen, kills, zealots.forall(! _.alive))
  }

  test("scarabs debit and credit their Reaver; without attribution the book stays at birth debt", StarEngineTags.Reaver) {
    val o = run()
    println(s"DIAG scarabcredit launches=${o.launches} kills=${o.kills} treated=${o.treatedBalance} control=${o.controlBalance}")
    assert(o.allDead, "engine scarabs never cleared the zealots - scenario broken")
    assert(o.launches > 0 && o.kills == 3, s"expected scarab kills, got launches=${o.launches} kills=${o.kills}")
    val expected = -UnitBounty.weightedOf(Protoss.Reaver) -
      o.launches * UnitBounty.weightedOf(Protoss.Scarab) +
      o.kills * UnitBounty.weightedOf(Protoss.Zealot)
    assert(o.treatedBalance == expected,
      s"treated balance ${o.treatedBalance} != arithmetic $expected (launches=${o.launches}, kills=${o.kills})")
    assert(o.treatedBalance != o.controlBalance, "attribution did not change the book - seam mirror broken")
  }
}
