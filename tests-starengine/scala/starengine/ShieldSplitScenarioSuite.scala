package starengine

import Micro.Targeting.ProtossWallIn
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Shield split (engine addition, World.splitShields opt-in):
 * production kernels key on shieldPoints separately everywhere
 * (wall-in kite at <=30, creep at >=20, hold floors) - the
 * pooled bar could only proxy them with total hp. Split mode
 * carves the shield portion from the total on first step,
 * soaks damage unarmored before hull, and regens shields after
 * a quiet window. Default off: every pooled suite reads
 * bit-for-bit as before.
 */
class ShieldSplitScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Targeting.name) }

  private class ChasePilot(target: () => Body) extends Pilot {
    override def direct(me: Body, world: World): Directive = Chase(target())
  }

  private def runCombat(split: Boolean, frames: Int): (Body, Body, World) = {
    val victim = new Body(Protoss.Dragoon, 0.0, 0.0, 100.0)
    // Enemy zealot on the foe side: same tables, the engine
    // does not care about owners.
    val attacker = new Body(Protoss.Zealot, 80.0, 0.0, Protoss.Zealot.maxTotalHealth)
    val pilots: Map[Body, Pilot] = Map[Body, Pilot](
      victim -> new Pilots.Hold,
      attacker -> new ChasePilot(() => victim))
    val world = new World(Seq(victim), Seq(attacker), pilots, Seq.empty)
    world.splitShields = split
    var f = 0
    while (f < frames) { world.step(); f += 1 }
    (victim, attacker, world)
  }

  test("split mode soaks shields before hull while pooled mode knows no shields") {
    val (splitVictim, _, _) = runCombat(split = true, frames = 90)
    val (pooledVictim, _, _) = runCombat(split = false, frames = 90)
    println(s"DIAG shields split hp=${splitVictim.hp.toInt} shields=${splitVictim.shields.toInt} pooled hp=${pooledVictim.hp.toInt} shieldPoints=${pooledVictim.shieldPoints.toInt}")
    // Zealot hits land identically in both modes (armor 0 makes
    // full == net), so totals agree - only the split knows where
    // the damage sits.
    assert(splitVictim.hp == pooledVictim.hp, "split and pooled totals diverged under identical fire")
    assert(splitVictim.shields > 0.0 && splitVictim.shields < 80.0, "shields neither soaked nor survived")
    assert(pooledVictim.shieldPoints == 0.0, "pooled mode invented shields")
  }

  test("shields regen after a quiet window and stop at the type maximum") {
    val (victim, attacker, world) = runCombat(split = true, frames = 90)
    val shieldsAfterCombat = victim.shields
    val hpAfterCombat = victim.hp
    assert(shieldsAfterCombat < 80.0, "combat left the shields untouched - the scenario does not discriminate")
    attacker.hp = 0.0
    var f = 0
    while (f < 900 && victim.shields < 79.5) { world.step(); f += 1 }
    println(s"DIAG shields regen from=${shieldsAfterCombat.toInt} to=${victim.shields.toInt} hpDelta=${(victim.hp - hpAfterCombat).toInt} frames=$f")
    assert(victim.shields >= 79.5, "shields never regenerated after the quiet window")
    assert(math.abs((victim.hp - hpAfterCombat) - (victim.shields - shieldsAfterCombat)) <= 1.0,
      "regen grew the shield portion without growing the total bar")
  }

  test("the production creep gate reads real engine shields") {
    val (fresh, _, _) = runCombat(split = true, frames = 1)
    assert(fresh.shields == 80.0, "a fresh dragoon did not carve its full shield portion")
    assert(ProtossWallIn.creepReady(
      shieldPoints = fresh.shieldPoints.toInt, framesSinceAttack = 36, attackingNow = false, movedTiles = 0.0))
    fresh.shields = 10.0
    assert( ! ProtossWallIn.creepReady(
      shieldPoints = fresh.shieldPoints.toInt, framesSinceAttack = 36, attackingNow = false, movedTiles = 0.0),
      "a stripped hull read as creep-ready on pooled hp alone")
  }
}
