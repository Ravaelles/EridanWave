package starengine

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Foe storm casting (owner order 2026-12-27): the engine's storm
 * machinery was ours-only; foe High Templars now cast through the
 * same CastStorm directive (energy deducted, lands
 * StormCastFrames later, flat box damage). Treated arm: a charged
 * foe HT storms the clustered dragoons twice (200 energy / 75 per
 * cast). Control: a drained battery casts nothing and the pack is
 * untouched - the scenario discriminates on the caster's battery.
 */
class FoeStormSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Templar.name + StarEngineTags.Psionic.name) }

  private class FoeStormPilot(victims: () => Seq[Body]) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val near = victims().filter(v => v.alive && me.dist(v) <= World.StormCastRangePx)
      if (near.size >= 2 && me.energy >= World.StormCostEnergy)
        CastStorm(near.map(_.x).sum / near.size, near.map(_.y).sum / near.size)
      else Hold
    }
  }

  private def run(charged: Boolean): (Seq[Body], Body, World) = {
    val dragoons = Seq(
      new Body(Protoss.Dragoon, 300.0, 300.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 340.0, 310.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 320.0, 350.0, Protoss.Dragoon.maxTotalHealth))
    val ht = new Body(Protoss.HighTemplar, 300.0, 120.0, Protoss.HighTemplar.maxTotalHealth)
    if ( ! charged) ht.energy = 0
    val pilots = dragoons.map(d => d -> new Pilots.Hold).toMap + (ht -> new FoeStormPilot(() => dragoons))
    val world = new World(dragoons, Seq(ht), pilots, Seq.empty)
    var i = 0
    while (i < 300) { world.step(); i += 1 }
    (dragoons, ht, world)
  }

  test("a charged foe High Templar storms the pack; a drained battery cannot") {
    val (treated, ht, world) = run(charged = true)
    val (control, controlHt, controlWorld) = run(charged = false)
    val treatedHp = treated.map(_.hp).sum
    val controlHp = control.map(_.hp).sum
    println(s"DIAG treated casts=${world.stormsCast(ht)} packHp=${treatedHp.toInt}; " +
      s"control casts=${controlWorld.stormsCast(controlHt)} packHp=${controlHp.toInt}")
    assert(world.stormsCast(ht) == 2, "charged foe HT did not cast exactly twice (battery 200 / cost 75)")
    assert(ht.energy == 200 - 2 * World.StormCostEnergy, s"battery reads ${ht.energy}, expected 50 after two casts")
    assert(new Body(Protoss.HighTemplar, 0.0, 0.0, Protoss.HighTemplar.maxTotalHealth).energy == 200,
      "a fresh High Templar body does not start charged")
    assert(treatedHp < controlHp - World.StormDamage,
      "charged foe HT dealt no storm damage to the pack")
    assert(controlWorld.stormsCast(controlHt) == 0, "drained HT cast anyway - the battery gate is broken")
    assert(controlHp == control.map(_.kind.maxTotalHealth).sum,
      "control pack took damage without any cast - the scenario does not discriminate")
  }
}
