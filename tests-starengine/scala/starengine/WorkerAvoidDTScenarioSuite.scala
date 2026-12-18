package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.{AvoidDarkTemplar, AvoidUnseenKillers, DefendBaseFromDT, WorkerAvoidDT, WorkerDefendBuildings}
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Worker avoid-DT (owner order): probes under two Dark Templars
 * on a 15x15-tile patch. The avoid pilot runs the shipped
 * kernel rule - past the worker radius from the nearest blade,
 * step straight away from it - while the control pilot flees
 * the home corner like a generic retreat. HP sums decide:
 * dodging the blades must keep the line alive where the
 * corner run feeds it piecemeal.
 */
class WorkerAvoidDTScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Retreat.name) }

  private class AvoidPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      if (me.dist(nearest) < AvoidDarkTemplar.workerAvoidTiles * 32.0) {
        val away = AvoidUnseenKillers.awayFrom(
          Pixel(me.x.toInt, me.y.toInt), Pixel(nearest.x.toInt, nearest.y.toInt), AvoidDarkTemplar.fleeTiles)
        MoveTo(away.x.toDouble, away.y.toDouble)
      } else Hold
    }
  }

  private class HomeCornerPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val nearest = foes.sortBy(me.dist).headOption.getOrElse(return Hold)
      if (me.dist(nearest) < AvoidDarkTemplar.workerAvoidTiles * 32.0) MoveTo(16.0, 16.0) else Hold
    }
  }

  private def run(probePilot: Body => Pilot, frames: Int = 1200): Double = {
    val probes = (0 until 6).map(i =>
      new Body(Protoss.Probe, 200.0 + i * 16.0, 240.0, Protoss.Probe.maxTotalHealth))
    val dts = Seq(
      new Body(Protoss.DarkTemplar, 240.0, 60.0, Protoss.DarkTemplar.maxTotalHealth),
      new Body(Protoss.DarkTemplar, 240.0, 420.0, Protoss.DarkTemplar.maxTotalHealth))
    val pilots = (probes.map(p => p -> probePilot(p)) ++
      dts.map(d => d -> new Pilots.AttackMove(w => w.ours, (_, _) => true, (240.0, 240.0)))).toMap
    val world = new World(probes, dts, pilots, Seq.empty)
    world.run(frames)
    probes.map(_.hp).sum
  }

  test("a cooling dragoon attacks the visible blade at the buildings instead of holding formation") {
    // Owner order (DefendBaseFromDT, BetaStar f8219 flap): the
    // shipped leg claims cooling warriors onto a visible enemy
    // Templar inside four tiles of our buildings; the ready-gun
    // duel leg (AlwaysAttackInRange's DT terms) owns the hull
    // once in reach. The pilot mirrors both reads on engine
    // state (seenByOpponent stands in for visible, edge tiles
    // from the real radii); control holds formation forever.
    class DefendPilot(building: Body, withLeg: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        if ( ! withLeg) return Hold

        val blades = world.foes.filter(f => f.alive && f.kind == Protoss.DarkTemplar && f.seenByOpponent)
        val dt = blades.sortBy(me.dist).headOption.getOrElse(return Hold)
        val edge = (dt.dist(building) - Constraints.PushApart.radiusOf(dt) -
          Constraints.PushApart.radiusOf(building)) / 32.0
        val cooling = DefendBaseFromDT.gunCooling(me.cooldownLeft)
        val inReach = me.dist(dt) <= me.rangeAgainst(dt)
        if (DefendBaseFromDT.nearBuilding(edge) && (cooling || inReach) && me.canHit(dt)) Chase(dt) else Hold
      }
    }

    def runDefense(withLeg: Boolean): Double = {
      val gateway = new Body(Protoss.Gateway, 0.0, 0.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val dragoon = new Body(Protoss.Dragoon, 460.0, 0.0, Protoss.Dragoon.maxTotalHealth)
      dragoon.cooldownLeft = 40
      val observer = new Body(Protoss.Observer, 160.0, -200.0, Protoss.Observer.maxTotalHealth)
      val dt = new Body(Protoss.DarkTemplar, 160.0, 0.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      dt.passive = true
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        dragoon -> new DefendPilot(gateway, withLeg),
        gateway -> new Pilots.Hold,
        observer -> new Pilots.Hold,
        dt -> new Pilots.Hold)
      val world = new World(Seq(gateway, dragoon, observer), Seq(dt), pilots, Seq.empty)
      world.run(1500)
      dt.hp
    }

    val treatedHp = runDefense(withLeg = true)
    val controlHp = runDefense(withLeg = false)
    println(s"DIAG defend-dt treatedHp=$treatedHp controlHp=$controlHp")
    assert(treatedHp < Protoss.DarkTemplar.maxTotalHealth, "the cooling dragoon never engaged the blade at the buildings")
    assert(controlHp == Protoss.DarkTemplar.maxTotalHealth, "the formation control shot the blade without the leg - the scenario does not discriminate")
  }

  test("the dedicated avoid runs straight out where the generic retreat dies sooner") {
    // Owner order (BetaStar mineral-line massacre): inside
    // 3.5 tiles the dedicated avoid owns the frame - straight
    // away from the blade, remembered or seen. Control mirrors
    // the generic retreat: run for the home corner and stop.
    // Death frame decides (the blade is faster than the probe;
    // straight-line flight buys the most ground).
    class AvoidPilot extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val dt = world.foes.view.filter(f => f.alive && f.kind == Protoss.DarkTemplar).sortBy(me.dist).headOption.getOrElse(return Hold)
        val edge = (me.dist(dt) - Constraints.PushApart.radiusOf(me) - Constraints.PushApart.radiusOf(dt)) / 32.0
        if (WorkerAvoidDT.inAvoidRange(edge)) {
          val away = AvoidUnseenKillers.awayFrom(
            Pixel(me.x.toInt, me.y.toInt), Pixel(dt.x.toInt, dt.y.toInt), WorkerAvoidDT.fleeTiles)
          MoveTo(away.x.toDouble, away.y.toDouble)
        } else Hold
      }
    }

    def runAvoidPilot(pilot: Pilot): Int = {
      val probe = new Body(Protoss.Probe, 240.0, 600.0, Protoss.Probe.maxTotalHealth)
      val dt = new Body(Protoss.DarkTemplar, 240.0, 240.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        probe -> pilot,
        dt -> new Pilots.AttackMove(w => w.ours, (_, _) => true, (240.0, 600.0)))
      val world = new World(Seq(probe), Seq(dt), pilots, Seq.empty)
      var f = 0
      while (f < 1200 && probe.alive) { world.step(); f += 1 }
      if (probe.alive) 1200 else f
    }

    val treatedFrames = runAvoidPilot(new AvoidPilot)
    val controlFrames = runAvoidPilot(new HomeCornerPilot)
    println(s"DIAG worker-avoid-dt treatedFrames=$treatedFrames controlFrames=$controlFrames")
    assert(treatedFrames > controlFrames, "the dedicated avoid died no later than the generic corner retreat - the scenario does not discriminate")
  }

  test("dodging the blades keeps the probes alive where the corner run dies") {
    val avoidHp = run(_ => new AvoidPilot)
    val cornerHp = run(_ => new HomeCornerPilot)

    println(s"DIAG worker-avoid avoidHp=$avoidHp cornerHp=$cornerHp")
    assert(avoidHp > cornerHp, "the worker dodge must outlive the generic corner flee")
  }

  test("weak-army workers swarm the ling chewing the gateway instead of gathering through it") {
    // Owner order (early defense vs ordinary units): at zero
    // combat units the line itself drives off the attacker at
    // the buildings. Pilot mirrors WorkerDefendBuildings
    // (shared pick: the attacker closest to our buildings);
    // control gathers in place while the ling works.
    class DefendPilot(gateway: Body, withDefend: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        if ( ! withDefend) return Hold

        val ling = world.foes.view.filter(f => f.alive && f.kind == Zerg.Zergling).sortBy(f =>
          f.dist(gateway) - Constraints.PushApart.radiusOf(f) - Constraints.PushApart.radiusOf(gateway)).headOption.getOrElse(return Hold)
        val edge = (ling.dist(gateway) - Constraints.PushApart.radiusOf(ling) -
          Constraints.PushApart.radiusOf(gateway)) / 32.0
        val combatUnits = world.ours.count(u => u.alive && u.kind.isWarrior)
        if (WorkerDefendBuildings.shouldDefend(combatUnits, edge, targetIsDarkTemplar = false) && me.canHit(ling)) Chase(ling) else Hold
      }
    }

    def runDefend(withDefend: Boolean): (Double, Double) = {
      val gateway = new Body(Protoss.Gateway, 0.0, 0.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val probes = Seq(
        new Body(Protoss.Probe, 160.0, 0.0, Protoss.Probe.maxTotalHealth),
        new Body(Protoss.Probe, 200.0, 20.0, Protoss.Probe.maxTotalHealth),
        new Body(Protoss.Probe, 160.0, 40.0, Protoss.Probe.maxTotalHealth))
      val ling = new Body(Zerg.Zergling, 300.0, 0.0, Zerg.Zergling.maxTotalHealth)
      val pilots = scala.collection.mutable.Map[Body, Pilot](
        gateway -> new Pilots.Hold,
        ling -> new Pilots.AttackMove(w => w.ours, (_, _) => true, (0.0, 0.0)))
      // Control stand-in for gather/retreat ownership: the line
      // never shoots back (passive), it just runs for the corner.
      if ( ! withDefend) probes.foreach(_.passive = true)
      probes.foreach(p => pilots(p) = if (withDefend) new DefendPilot(gateway, withDefend = true) else new HomeCornerPilot)
      val world = new World(gateway +: probes, Seq(ling), pilots.toMap, Seq.empty)
      world.run(1500)
      (gateway.hp, ling.hp)
    }

    val (treatedGateway, treatedLing) = runDefend(withDefend = true)
    val (controlGateway, _) = runDefend(withDefend = false)
    println(s"DIAG worker-defend treatedGateway=$treatedGateway treatedLing=$treatedLing controlGateway=$controlGateway")
    assert(treatedLing <= 0.0, "the swarming workers never killed the ling at the gateway")
    assert(treatedGateway == Protoss.Gateway.maxTotalHealth, "the gateway took damage while the swarm answered - interception broken")
    assert(controlGateway < Protoss.Gateway.maxTotalHealth, "the gathering control lost no hull - the scenario does not discriminate")
  }

  test("a damaged worker flees a remembered blade from eight tiles out, not three") {
    // Owner order (BetaStar natural farm): damage plus a
    // remembered blade inside eight tiles owns the frame long
    // before the blade reaches swing range. Pilot mirrors
    // WorkersAvoidDT fires/latch on engine reads (current
    // damage stands in for the recent-hit read); control
    // gathers in place through the approach.
    class DamagedPilot extends Pilot {
      private var fleeing: Boolean = false

      override def direct(me: Body, world: World): Directive = {
        val dt = world.foes.view.filter(f => f.alive && f.kind == Protoss.DarkTemplar).sortBy(me.dist).headOption
        dt match {
          case None =>
            fleeing = false
            Hold
          case Some(blade) =>
            val edge = (me.dist(blade) - Constraints.PushApart.radiusOf(me) - Constraints.PushApart.radiusOf(blade)) / 32.0
            val damaged = me.hp < me.maxHp
            if (WorkerAvoidDT.inAvoidRange(edge) || WorkerAvoidDT.damageFleeRange(edge, damaged)) fleeing = true
            if (fleeing) {
              val away = AvoidUnseenKillers.awayFrom(
                Pixel(me.x.toInt, me.y.toInt), Pixel(blade.x.toInt, blade.y.toInt), WorkerAvoidDT.fleeTiles)
              MoveTo(away.x.toDouble, away.y.toDouble)
            } else Hold
        }
      }
    }

    def runDamagePilot(pilot: Pilot): Int = {
      val probe = new Body(Protoss.Probe, 240.0, 600.0, 30.0)
      val dt = new Body(Protoss.DarkTemplar, 240.0, 240.0, Protoss.DarkTemplar.maxTotalHealth)
      dt.cloaked = true
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        probe -> pilot,
        dt -> new Pilots.AttackMove(w => w.ours, (_, _) => true, (240.0, 600.0)))
      val world = new World(Seq(probe), Seq(dt), pilots, Seq.empty)
      var f = 0
      while (f < 1200 && probe.alive) { world.step(); f += 1 }
      if (probe.alive) 1200 else f
    }

    val treatedFrames = runDamagePilot(new DamagedPilot)
    val controlFrames = runDamagePilot(new Pilots.Hold)
    println(s"DIAG worker-damage-flee treatedFrames=$treatedFrames controlFrames=$controlFrames")
    assert(treatedFrames > controlFrames, "the damaged flee bought no ground over gathering through the approach")
  }
}
