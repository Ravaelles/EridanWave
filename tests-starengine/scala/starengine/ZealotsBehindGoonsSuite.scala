package starengine

import Micro.Actions.Combat.Decisioning.Formation.{AdjustLineBack, ZealotsBehindGoons}
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Zealots behind goons, in the engine: blades hold two tiles behind
 * the foremost Dragoon while hydras press and no melee touches the
 * guns - unless the blades ARE the army or the pack overmatches
 * locally, in which case they duel. The pilot calls the shipped
 * kernels on the same facts production reads (press band, shares,
 * local skim, gaps); legs hold or walk back along the away ray, never
 * chase. Skim reads pooled HP - the suite keeps both sides inside the
 * pack radius, so totals decide, not geometry. Counters name the
 * decision branch taken (duel vs hold vs walk-back), not the directive
 * issued: an out-of-range duel still reads as a duel. Scouts,
 * commits and suicides keep their explicit orders and are not
 * piloted here.
 */
class ZealotsBehindGoonsSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Dragoon.name + StarEngineTags.Hydra.name + StarEngineTags.PvZ.name) }

  /** Pilot, production order: trigger, exceptions, anchor, step. */
  private class HoldPilot(dragoons: Seq[Body]) extends Pilot {
    var duels = 0
    var holds = 0
    var backs = 0
    var advances = 0

    private def duelFor(me: Body, live: Seq[Body]): Directive = {
      duels += 1
      live.filter(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f)).sortBy(me.dist).headOption.map(Chase).getOrElse(Hold)
    }

    override def direct(me: Body, world: World): Directive = {
      val live = world.foes.filter(_.alive)
      val ours = world.ours.filter(_.alive)
      if (live.exists(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))) return duelFor(me, live)

      val press = dragoons.filter(_.alive).map(d =>
        live.exists(f => f.kind.melee && d.dist(f) <= ZealotsBehindGoons.meleePressTiles * 32.0))
      if ( ! ZealotsBehindGoons.pressFree(press)) return duelFor(me, live)

      val warriors = ours.count(_.kind.isWarrior)
      val blades = ours.count(_.kind == Protoss.Zealot)
      if (ZealotsBehindGoons.bladeMajority(blades, warriors)) return duelFor(me, live)

      val usSkim = ours.filter(o => o.dist(me) <= ZealotsBehindGoons.packRadiusTiles * 32.0).map(_.hp).sum
      val foeSkim = live.filter(f => f.dist(me) <= ZealotsBehindGoons.packRadiusTiles * 32.0).map(_.hp).sum
      if (ZealotsBehindGoons.outmatches(usSkim, foeSkim)) return duelFor(me, live)

      val foe = live.sortBy(me.dist).headOption.getOrElse(return Hold)
      val anchor = dragoons.filter(_.alive)
        .flatMap(d => live.sortBy(d.dist).headOption.map(f => d.dist(f) / 32.0))
        .reduceOption(_ min _).getOrElse(return Hold)
      val own = me.dist(foe) / 32.0
      // Pulsing line (owner order): ahead of the dragoon average the
      // blade falls back, the rest advance on the foe instead of
      // parking - one shared kernel with production, never a copy.
      val avgAll = dragoons.filter(_.alive)
        .flatMap(d => live.sortBy(d.dist).headOption.map(f => d.dist(f) / 32.0))
      val avgGap = if (avgAll.isEmpty) Double.PositiveInfinity else avgAll.sum / avgAll.size
      if ( ! ZealotsBehindGoons.advancePast(own, avgGap)) {
        backs += 1
        val step = AdjustLineBack.fallbackTiles(own, anchor, ZealotsBehindGoons.behindTiles) * 32.0
        val dx = me.x - foe.x
        val dy = me.y - foe.y
        val d = math.sqrt(dx * dx + dy * dy)
        if (d > 0) MoveTo(me.x + dx / d * step, me.y + dy / d * step) else Hold
      } else {
        advances += 1
        MoveTo(foe.x, foe.y)
      }
    }
  }

  private def grind(zealots: Seq[Body], dragoons: Seq[Body], foes: Seq[Body], frames: Int): HoldPilot = {
    val pilot = new HoldPilot(dragoons)
    val pilots: Map[Body, Pilot] =
      (zealots.map(z => z -> (pilot: Pilot)) ++ dragoons.map(d => d -> (new Pilots.Hold: Pilot)) ++ foes.map(f => f -> (new Pilots.ZombieAttack(w => w.ours, (600.0, 1400.0)): Pilot))).toMap
    val world = new World(zealots ++ dragoons, foes, pilots, Seq.empty)
    var f = 0
    while (f < frames) {
      world.step()
      f += 1
    }
    pilot
  }

  private def dragoons(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Protoss.Dragoon, 560.0 + i * 40.0, y, Protoss.Dragoon.maxTotalHealth))

  private def zealotsAt(ys: Double*): Seq[Body] =
    ys.zipWithIndex.map { case (y, i) => new Body(Protoss.Zealot, 580.0 + i * 30.0, y, Protoss.Zealot.maxTotalHealth) }

  private def hydras(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Zerg.Hydralisk, 560.0 + i * 30.0, y, Zerg.Hydralisk.maxTotalHealth))

  test("blades pulse with the guns instead of parking behind them") {
    // Two blades, three guns, six hydras pressing: minority blades
    // with even odds pulse with the line - one ahead falls back, one
    // behind advances. A chase that catches up still trades (leash
    // parity): the doctrine owns the duel, so pulsing must dominate
    // dueling, not forbid it.
    val pilot = grind(zealotsAt(820.0, 920.0), dragoons(3, 900.0), hydras(6, 100.0), 100)
    println(s"DIAG pulse duels=${pilot.duels} backs=${pilot.backs} advances=${pilot.advances}")
    assert(pilot.backs > 0, "the ahead blade never walked back to the line")
    assert(pilot.advances > 0, "the behind blade never advanced instead of parking")
    assert(pilot.duels < pilot.backs + pilot.advances, "dueling outpaced pulsing - the line does not own the frame")
  }

  test("blades that are the army fight instead of holding") {
    // Four blades, one gun: nothing to hide behind, so they duel.
    val pilot = grind(zealotsAt(880.0, 890.0, 900.0, 910.0), dragoons(1, 900.0), hydras(6, 100.0), 100)
    println(s"DIAG majority duels=${pilot.duels} holds=${pilot.holds} backs=${pilot.backs}")
    assert(pilot.duels > 0, "a blade majority held instead of fighting")
  }

  test("local overmatch fights instead of holding") {
    // Two blades, three guns, one hydra already inside the pack
    // radius: overwhelming local odds duel instead of holding.
    val pilot = grind(zealotsAt(820.0, 920.0), dragoons(3, 900.0), hydras(1, 600.0), 100)
    println(s"DIAG overmatch duels=${pilot.duels} holds=${pilot.holds} backs=${pilot.backs}")
    assert(pilot.duels > 0, "an overmatching pack held instead of trading")
  }

  test("melee inside 2.8 of any dragoon releases the blades") {
    // Owner order: lings at 2.7 press the guns (the pack brawls),
    // at 2.9 the hold owns the frame. Eight static lings keep the local
    // skim below overmatch all run (a Hold dragoon still shoots), so
    // only the press band decides - live ones close through it either way.
    def runWithLingsAt(distPx: Double): HoldPilot = {
      val dragoon = new Body(Protoss.Dragoon, 560.0, 900.0, Protoss.Dragoon.maxTotalHealth)
      val zealot = new Body(Protoss.Zealot, 580.0, 880.0, Protoss.Zealot.maxTotalHealth)
      val hydra = new Body(Zerg.Hydralisk, 560.0, 100.0, Zerg.Hydralisk.maxTotalHealth)
      val lings = (0 until 8).map(i =>
        new Body(Zerg.Zergling, 500.0 + i * 15.0, 900.0 - distPx, Zerg.Zergling.maxTotalHealth))
      val pilot = new HoldPilot(Seq(dragoon))
      val pilots: Map[Body, Pilot] = Map(
        zealot -> (pilot: Pilot),
        dragoon -> (new Pilots.Hold: Pilot),
        hydra -> (new Pilots.Hold: Pilot)) ++ lings.map(_ -> (new Pilots.Hold: Pilot)).toMap
      val world = new World(Seq(zealot, dragoon), Seq(hydra) ++ lings, pilots, Seq.empty)
      var f = 0
      while (f < 20) { world.step(); f += 1 }
      pilot
    }
    val close = runWithLingsAt(2.7 * 32.0)
    println(s"DIAG press duels=${close.duels} holds=${close.holds} backs=${close.backs}")
    assert(close.duels > 0, "lings at 2.7 held instead of brawling with the pack")
    val far = runWithLingsAt(2.9 * 32.0)
    println(s"DIAG calm duels=${far.duels} holds=${far.holds} backs=${far.backs}")
    assert(far.duels == 0, "lings at 2.9 released the blades past the press band")
    assert(far.holds + far.backs > 0, "a calm line neither held nor walked back")
  }
}
