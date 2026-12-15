package starengine

import Information.Battles.ArmyStrength
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Skirmish.FightRules
import Micro.Targeting.CannonDiscipline
import ProxyBwapi.Races.Protoss
import Tactic.Squads.Decisions.MarchDress
import org.scalatest.funsuite.AnyFunSuite

/**
 * Even dragoons under a cannon (owner order, BetaStar grind): two guns
 * into two guns plus a covered cannon is a donation, not a duel - the
 * line stands off instead of walking the covered warrior down. Pilots
 * call the shipped keep-off, veto and advantage kernels with
 * engine-measured reads; the engine owns the loop only. A commanding
 * local edge (+50%) still grinds the gun itself. Foes hold the gun:
 * nobody is chased across the map, the only question is whether our
 * line walks into coverage that outguns it.
 */
class DragoonEvenVsCannonSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name + StarEngineTags.Static.name) }

  /** Local skim, same window as the shipped wall push: the pack that would answer. */
  private def localScore(me: Body, world: World): Double = {
    val horizon = MarchDress.pushLocalTiles * 32.0
    val us = world.ours.view.filter(o => o.alive && o.kind.isWarrior && me.dist(o) <= horizon).map(_.kind.skimulationValue).sum
    val foe = world.foes.view.filter(f => f.alive && (f.kind.isWarrior || f.kind.isStaticDefense) && me.dist(f) <= horizon).map(_.kind.skimulationValue).sum
    ArmyStrength.score(us, foe)
  }

  private def cannonTiles(me: Body, world: World): Double =
    world.foes.view.filter(f => f.alive && f.kind == Protoss.PhotonCannon).map(me.dist(_) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

  /** Nearest hittable warrior and whether a live gun covers it. */
  private def coveredTarget(me: Body, world: World): Boolean = {
    val target = Maff.minBy(world.foes.view.filter(f => f.alive && f.kind.isWarrior && me.canHit(f)))(me.dist)
    target.exists(t => world.foes.exists(g =>
      g.alive && g.kind == Protoss.PhotonCannon &&
        t.dist(g) <= g.rangeAgainst(t) + FightRules.staticCoverMarginTiles * 32.0))
  }

  /** Production doctrine off engine reads: covered chase is declined,
    * keep-off walks out, everything else closes and chews. */
  private class DuelPilot(homeX: Double, homeY: Double) extends Pilot {
    var keepOffFires = 0
    var vetoFires = 0

    override def direct(me: Body, world: World): Directive = {
      val score = localScore(me, world)
      val advantaged = CannonDiscipline.advantaged(score)
      if (me.kind == Protoss.Dragoon && CannonDiscipline.shouldLeave(cannonTiles(me, world), me.lossFraction, advantaged)) {
        keepOffFires += 1
        val gun = world.foes.filter(f => f.alive && f.kind == Protoss.PhotonCannon).minBy(me.dist)
        val stand = CannonDiscipline.keepOffTiles(me.lossFraction) * 32.0 + 32.0
        val dist = math.max(me.dist(gun), 1.0)
        return MoveTo(gun.x + (me.x - gun.x) / dist * stand, gun.y + (me.y - gun.y) / dist * stand)
      }
      if (CannonDiscipline.coveredChase(me.kind == Protoss.Dragoon, coveredTarget(me, world), advantaged)) {
        vetoFires += 1
        return MoveTo(homeX, homeY)
      }
      val picks = world.foes.view.filter(f =>
        f.alive && CannonDiscipline.mayPickCannon(
          f.kind == Protoss.PhotonCannon,
          advantaged,
          me.dist(f) <= me.rangeAgainst(f))).toSeq
      Maff.minBy(picks)(me.dist).map(Chase).getOrElse(Hold)
    }
  }

  private def run(ourXs: Seq[Double], foeXs: Seq[Double], startY: Double, frames: Int): (Seq[Body], Seq[Body], Seq[DuelPilot]) = {
    val ours = ourXs.map(x => new Body(Protoss.Dragoon, x, startY, Protoss.Dragoon.maxTotalHealth))
    val foes = foeXs.map(x => new Body(Protoss.Dragoon, x, 100.0, Protoss.Dragoon.maxTotalHealth)) :+
      new Body(Protoss.PhotonCannon, 0.0, 100.0, Protoss.PhotonCannon.maxTotalHealth)
    val pilots = ours.map(b => new DuelPilot(b.x, b.y))
    val world = new World(ours, foes,
      ours.zip(pilots).toMap ++ foes.map(_ -> new Pilots.Hold).toMap, Seq.empty)
    while (world.frame < frames && ours.exists(_.alive) && foes.exists(_.alive)) world.step()
    (ours, foes, pilots)
  }

  test("an even line under a covered cannon stands off instead of walking in") {
    // 2v2 dragoons plus a live gun: no one walks the covered warrior
    // down, no one plants volleys inside the trigger - the veto owns
    // every frame, so the pack holds home ground instead of donating
    // into coverage it cannot outshoot.
    val (ours, foes, pilots) = run(Seq(-100.0, 100.0), Seq(-150.0, 150.0), startY = 350.0, frames = 1500)
    val cannon = foes.find(_.kind == Protoss.PhotonCannon).get
    val endDist = ours.filter(_.alive).map(_.dist(cannon) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    println(s"DIAG even cannonHp=${cannon.hp.toInt} endDist=${endDist.toInt} vetoes=${pilots.map(_.vetoFires).sum} left=${ours.count(_.alive)}")
    assert(pilots.map(_.vetoFires).sum > 0, "covered-chase veto never fired on the walk-in")
    assert(ours.forall(_.alive), "an even line fed the covered gun")
    assert(cannon.hp == Protoss.PhotonCannon.maxTotalHealth, "gun took fire without +50% - the pick veto never named it")
    assert(endDist >= CannonDiscipline.keepOffTiles(0.0), f"a hull finished inside the trigger at ${endDist}%.1f tiles")
  }

  test("a commanding line grinds the gun itself") {
    // 5v2 plus the gun: +50% local owns both the walk-in and the pick,
    // so the pack closes and chews the covering gun instead of standing
    // the veto off. The assertion is the mechanism - the veto never
    // fires and the gun takes fire - not the body count of an unkited
    // engine brawl.
    val (ours, foes, pilots) = run(Seq(-120.0, -60.0, 0.0, 60.0, 120.0), Seq(-150.0, 150.0), startY = 350.0, frames = 3000)
    val cannon = foes.find(_.kind == Protoss.PhotonCannon).get
    val full = Protoss.PhotonCannon.maxTotalHealth
    println(s"DIAG strong cannonHp=${cannon.hp.toInt}/$full vetoes=${pilots.map(_.vetoFires).sum} left=${ours.count(_.alive)}")
    assert(pilots.forall(_.vetoFires == 0), "veto fired at +50% - the advantage never released the pick")
    assert(cannon.hp < full, "gun untouched at +50% - the line never chewed it")
    assert(ours.exists(_.alive), "the whole pack died taking the gun")
  }
}
