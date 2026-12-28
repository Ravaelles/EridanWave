package starengine

import Mathematics.Maff
import Micro.Actions.Combat.Decisionmaking.FightOrFlee
import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Local-outmatch retreat (owner trace 2026-12-28, PurpleWave
 * f8432/f9407: our fragments of two-three dragoons held
 * Fight/HoldShot/Reposition vs four-five enemy dragoons until
 * they died one by one, while ten more of our dragoons stood
 * across the map and global ArmyStrengthUnits were strongly in
 * our favor - Retreat never fired). Root cause: the
 * volley-refreshed fight latch short-circuited judgment at ANY
 * local deficit; it was built only for the parity one-volley
 * swing. Production seam: Combat's selection latch reads
 * FightOrFlee.locallyOutmatched over HP-weighted effective skim
 * of the local battle; past the margin the latch releases and
 * judgment owns the verdict. The treated pilot mirrors that
 * gate (same-kind bodies, so skim is proportional to HP-weighted
 * count within the 12-tile local radius); the control pilot
 * mirrors the latch-without-gate world (always Fight/chase).
 *
 * Scenario: fragment of 2 dragoons vs 5 enemy dragoons, with 10
 * more friendly dragoons far offstage (global 12v5, local 2v5).
 * Treated fragments must break off and survive; control
 * fragments must die. Parity pin: in a 1v1 the treated pilot
 * must NOT flee while healthy (one-volley swings ~11% stay
 * inside the margin - the latch incident this branch carries).
 */
class LocalRetreatSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Retreat.name + StarEngineTags.PvP.name) }

  private val localRadiusPx: Double = 384.0

  private class FragmentPilot(treated: Boolean) extends Pilot {
    var fleeFrames: Int = 0
    var fleeWhileHealthy: Int = 0

    private def effective(bodies: Seq[Body], me: Body): Double =
      bodies.view
        .filter(b => b.alive && me.dist(b) <= localRadiusPx)
        .map(b => b.hp / b.kind.maxTotalHealth).sum

    private def skim(bodies: Seq[Body], me: Body): Double =
      bodies.view
        .filter(b => b.alive && me.dist(b) <= localRadiusPx)
        .size.toDouble

    override def direct(me: Body, world: World): Directive = {
      val nearestFoe = Maff.minBy(world.foes.view.filter(_.alive).toSeq)(f => me.dist(f))
      nearestFoe match {
        case None => Hold
        case Some(foe) =>
          val outmatched = treated && FightOrFlee.locallyOutmatched(
            localUsSkim = skim(world.ours, me),
            localFoeSkim = skim(world.foes, me),
            localUsEffective = effective(world.ours, me),
            localFoeEffective = effective(world.foes, me))
          if (outmatched) {
            fleeFrames += 1
            if (me.hp > 0.4 * me.kind.maxTotalHealth) fleeWhileHealthy += 1
            MoveTo(me.x - 2000.0, me.y)
          } else Chase(foe)
      }
    }
  }

  private class FoePilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      Maff.minBy(world.ours.view.filter(_.alive).toSeq)(o => me.dist(o)) match {
        case Some(target) => Chase(target)
        case None         => Hold
      }
  }

  private class HoldPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = Hold
  }

  private def dragoon(x: Double, y: Double): Body =
    new Body(Protoss.Dragoon, x, y, Protoss.Dragoon.maxTotalHealth)

  private def runFragment(treated: Boolean): (Seq[Body], Seq[FragmentPilot]) = {
    val fragment = Seq(dragoon(0.0, -48.0), dragoon(0.0, 48.0))
    val ball = (0 until 10).map(i => dragoon(4000.0 + (i % 5) * 48.0, -4000.0 + (i / 5) * 48.0))
    val foes = (0 until 5).map(i => dragoon(340.0, -96.0 + i * 48.0))
    val fragmentPilots = fragment.map(_ => new FragmentPilot(treated))
    val pilots = scala.collection.mutable.Map[Body, Pilot]()
    fragment.zip(fragmentPilots).foreach { case (b, p) => pilots(b) = p }
    ball.foreach(b => pilots(b) = new HoldPilot)
    foes.foreach(b => pilots(b) = new FoePilot)
    val world = new World(fragment ++ ball, foes, pilots.toMap, Seq.empty)
    var i = 0
    while (i < 1500 && fragment.exists(_.alive)) { world.step(); i += 1 }
    (fragment, fragmentPilots)
  }

  test("a locally outmatched fragment breaks off and regroups; the latch-held control dies (PurpleWave f8432)") {
    val (treatedBodies, treatedPilots) = runFragment(treated = true)
    val (controlBodies, _) = runFragment(treated = false)
    println(s"DIAG localretreat treated hp=${treatedBodies.map(_.hp.toInt)} flee=${treatedPilots.map(_.fleeFrames)}; " +
      s"control hp=${controlBodies.map(_.hp.toInt)}")
    assert(treatedPilots.forall(_.fleeFrames > 0),
      "treated fragment never broke off - the local-outmatch gate never fired")
    assert(treatedBodies.forall(_.alive),
      s"treated fragment died despite breaking off: ${treatedBodies.map(b => b.hp.toInt)}")
    assert(controlBodies.forall(b => !b.alive),
      s"control fragment survived the 2v5 it charged into: ${controlBodies.map(b => b.hp.toInt)} - scenario broken")
  }

  test("parity 1v1 never flees while healthy (the fight-latch incident stays fixed)") {
    val ours = dragoon(0.0, 0.0)
    val foe = dragoon(300.0, 0.0)
    val pilot = new FragmentPilot(treated = true)
    val pilots = Map[Body, Pilot](ours -> pilot, foe -> new FoePilot)
    val world = new World(Seq(ours), Seq(foe), pilots, Seq.empty)
    var i = 0
    while (i < 1500 && ours.alive && foe.alive) { world.step(); i += 1 }
    println(s"DIAG localretreat parity oursHp=${ours.hp.toInt} foeHp=${foe.hp.toInt} flee=${pilot.fleeFrames} healthyFlee=${pilot.fleeWhileHealthy}")
    assert(pilot.fleeWhileHealthy == 0,
      "parity pilot fled on a one-volley swing - the margin released the latch at parity")
  }
}
