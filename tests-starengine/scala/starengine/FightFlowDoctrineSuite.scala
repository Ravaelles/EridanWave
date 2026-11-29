package starengine

import Micro.Actions.Combat.Decisioning.{FightFlow, FightPhase, FightSnapshot}
import Micro.Actions.Combat.Decisioning.Kiting.{KiteEngine, KiteProfiles}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * FightFlow doctrine, in the engine: the same phase kernel the live
 * dispatch is pinned to, driving pilots on both seats. Two questions
 * the unit suite cannot answer get their mechanism here - does the
 * order win the duel it was tuned for (5 dragoons against the swarm,
 * kiting while cooling instead of standing the surround down), and do
 * unit states follow the squad verdict (a retreating squad's hulls all
 * read Retreat, even loaded).
 *
 * Engine approximations, all documented: one pooled HP bar (shields
 * read as the first 80 damage), no formations (Dress never holds, the
 * line kits open-field), no storms or crucial victims (Dodge and
 * CrucialShoot stay covered by unit tests and their own suites).
 */
class FightFlowDoctrineSuite extends AnyFunSuite with StarEngineSuite {

  private val ShieldBar = 80
  private val LoadedWindow = 10

  private def foesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.foes else world.ours

  /** Engine snapshot for the shipped kernel: same fields, same priority. */
  private def snapshot(me: Body, foes: Seq[Body], retreatOrdered: Boolean, earlyPress: Boolean = true, hydraPress: Boolean = true, terranPress: Boolean = true): FightSnapshot = {
    val live = foes.filter(_.alive)
    val nearest = live.sortBy(me.dist).headOption
    val hittableInRange = live.filter(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f))
    val loaded = me.cooldownLeft <= LoadedWindow && hittableInRange.nonEmpty
    val cooling = me.cooldownLeft > LoadedWindow
    val margin = KiteProfiles.DragoonVsZerg.enemyMarginTiles * 32.0
    val chase = KiteProfiles.DragoonVsZerg.chaseTiles * 32.0
    val pressed = live.exists(f => me.dist(f) <= me.rangeAgainst(f) + margin)
    val meleeNear = live.exists(f => f.kind.melee && me.dist(f) <= 2.0 * 32.0)
    val meleeChase = live.exists(f => f.kind.melee && me.dist(f) <= chase)
    val hydraChase = live.exists(f => f.kind == Zerg.Hydralisk && me.dist(f) <= chase)
    val shieldWound = math.min(math.max(0, (me.maxHp - me.hp).toInt), ShieldBar)
    val shieldPoints = math.min(ShieldBar, math.max(0, ShieldBar - math.max(0, (me.maxHp - me.hp).toInt)))
    val pvz = me.kind == Protoss.Dragoon && live.exists(_.kind.isZerg) && ! live.exists(_.kind.isProtoss)
    val pvt = me.kind == Protoss.Dragoon && live.exists(_.kind.isTerran) && ! live.exists(_.kind.isProtoss) && ! live.exists(_.kind.isZerg)
    val gunsNear = live.exists(f => f.canHit(me) && ! f.kind.melee && me.dist(f) <= chase)
    FightSnapshot(
      canAct = me.alive,
      dodgeNeeded = false,
      marchOwnsFeet = false,
      crucialVictimArmed = false,
      retreatOrdered = retreatOrdered,
      loadedShot = loaded,
      kiteWanted = nearest.isDefined && ((cooling && pressed) ||
        (pvz && KiteEngine.kitesZergDuel(shieldWound, meleeNear) && (pressed || meleeNear)) ||
        (earlyPress && KiteEngine.pressesEarly(pvz, cooling, meleeChase)) ||
        (hydraPress && KiteEngine.fleesHydras(pvz, shieldPoints, me.cooldownLeft, hydraChase)) ||
        (terranPress && KiteEngine.pressesTerran(pvt, cooling, gunsNear))),
      dressHolds = false,
      closeCalled = nearest.exists(f => me.dist(f) > me.rangeAgainst(f)),
      searchWanted = false)
  }

  /** Executor mapping: phase to feet, mirroring the live legs. */
  private def act(me: Body, world: World, foes: Seq[Body], phase: FightPhase, home: (Double, Double)): Directive = {
    val live = foes.filter(_.alive)
    phase match {
      case FightPhase.Retreat | FightPhase.March => MoveTo(home._1, home._2)
      case FightPhase.Shoot | FightPhase.Close | FightPhase.Search =>
        live.filter(f => me.canHit(f)).sortBy(me.dist).headOption.map(Chase).getOrElse(MoveTo(home._1, home._2))
      case FightPhase.Kite =>
        live.sortBy(me.dist).headOption match {
          case Some(f) =>
            val dx = me.x - f.x
            val dy = me.y - f.y
            val d = math.sqrt(dx * dx + dy * dy)
            if (d > 0) MoveTo(me.x + dx / d * 128.0, me.y + dy / d * 128.0) else Hold
          case None => Hold
        }
      case _ => Hold
    }
  }

  /** Flow pilot: the shipped kernel decides, the mapping above moves. */
  private class FlowPilot(home: (Double, Double), retreat: () => Boolean, earlyPress: Boolean = true, hydraPress: Boolean = true, terranPress: Boolean = true) extends Pilot {
    val phases = new scala.collection.mutable.ArrayBuffer[FightPhase]()

    override def direct(me: Body, world: World): Directive = {
      val phase = FightFlow.phaseFor(snapshot(me, foesOf(me, world), retreat(), earlyPress, hydraPress, terranPress))
      phases += phase
      act(me, world, foesOf(me, world), phase, home)
    }
  }

  /** Legacy pilot: never yields, always presses the nearest foe. */
  private class PlantPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      foesOf(me, world).filter(_.alive).sortBy(me.dist).headOption.map(Chase).getOrElse(Hold)
  }

  private def dragoons(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Protoss.Dragoon, 600.0 + i * 40.0, y, Protoss.Dragoon.maxTotalHealth))

  private def lings(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Zerg.Zergling, 600.0 + i * 30.0, y, Zerg.Zergling.maxTotalHealth))

  private def marines(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Terran.Marine, 600.0 + i * 32.0, y, Terran.Marine.maxTotalHealth))

  private def hydras(n: Int, y: Double): Seq[Body] =
    (0 until n).map(i => new Body(Zerg.Hydralisk, 620.0 + i * 45.0, y, Zerg.Hydralisk.maxTotalHealth))

  private def grindMixed(oursP: Body => Pilot, foeP: Body => Pilot): (Int, Int) = {
    val ours = dragoons(5, 900.0)
    val foes = lings(9, 100.0) ++ hydras(4, 60.0)
    val world = new World(ours, foes, (ours.map(o => o -> oursP(o)) ++ foes.map(f => f -> foeP(f))).toMap, Seq.empty)
    world.run(9000)
    (13 - foes.count(_.alive), 5 - ours.count(_.alive))
  }

  private def grind(oursN: Int, foeN: Int, oursP: Body => Pilot, foeP: Body => Pilot): (Int, Int, World) = {
    val ours = dragoons(oursN, 900.0)
    val foes = lings(foeN, 100.0)
    val world = new World(ours, foes, (ours.map(o => o -> oursP(o)) ++ foes.map(f => f -> foeP(f))).toMap, Seq.empty)
    world.run(9000)
    (foeN - foes.count(_.alive), oursN - ours.count(_.alive), world)
  }

  test("flow kites the swarm instead of standing the surround down") {
    val (flowKills, flowLost, _) = grind(5, 12, _ => new FlowPilot((700.0, 1400.0), () => false), f => new Pilots.ZombieAttack(w => w.ours, (700.0, 1400.0)))
    val (plantKills, plantLost, _) = grind(5, 12, _ => new PlantPilot, f => new Pilots.ZombieAttack(w => w.ours, (700.0, 1400.0)))
    println(s"DIAG flow dealt=$flowKills taken=$flowLost; plant dealt=$plantKills taken=$plantLost")
    assert(plantLost > 0, "the swarm must pressure the plant, or the scenario proves nothing")
    assert(flowKills >= plantKills, "the kite must not donate volleys")
    assert(flowLost < plantLost, "yielding cooling frames must save hulls")
  }

  test("unit states follow the squad verdict: retreat means Retreat") {
    val pilot = new FlowPilot((700.0, 1400.0), () => true)
    val (_, _, world) = grind(5, 12, _ => pilot, f => new Pilots.ZombieAttack(w => w.ours, (700.0, 1400.0)))
    assert(pilot.phases.nonEmpty, "the duel must run")
    assert(pilot.phases.forall(_ == FightPhase.Retreat), "every hull reads Retreat while the squad retreats")
  }

  test("healthy hulls hold the approach: no kite before contact") {
    val pilot = new FlowPilot((700.0, 1400.0), () => false)
    grind(5, 12, _ => pilot, f => new Pilots.ZombieAttack(w => w.ours, (700.0, 1400.0)))
    assert(pilot.phases.take(60).nonEmpty, "the duel must run")
    assert( ! pilot.phases.take(60).contains(FightPhase.Kite), "healthy hulls with distant lings close instead of kiting")
  }

  test("early press kites closing blades under guns instead of waiting for contact") {
    val early = new FlowPilot((700.0, 1400.0), () => false, earlyPress = true, hydraPress = true, terranPress = true)
    val late = new FlowPilot((700.0, 1400.0), () => false, earlyPress = false, hydraPress = false, terranPress = false)
    val (flowKills, flowLost) = grindMixed(_ => early, f => new Pilots.ZombieAttack(w => w.ours, (700.0, 1400.0)))
    val (lateKills, lateLost) = grindMixed(_ => late, f => new Pilots.ZombieAttack(w => w.ours, (700.0, 1400.0)))
    println(s"DIAG early-press dealt=$flowKills taken=$flowLost; margin-only dealt=$lateKills taken=$lateLost")
    assert(early.phases.contains(FightPhase.Kite), "the early press must fire in the mixed grind")
    assert(flowKills + lateLost >= lateKills + flowLost, "kiting closing blades early must not lose the mixed grind")
  }

  private def grindPvt(oursP: Body => Pilot, foeP: Body => Pilot): (Int, Int, World) = {
    val ours = dragoons(5, 900.0)
    val foes = marines(6, 100.0)
    val world = new World(ours, foes, (ours.map(o => o -> oursP(o)) ++ foes.map(f => f -> foeP(f))).toMap, Seq.empty)
    world.run(9000)
    (6 - foes.count(_.alive), 5 - ours.count(_.alive), world)
  }

  test("PvT dragoons kite closing guns instead of trading the cooldown standing") {
    val flow = new FlowPilot((700.0, 1400.0), () => false)
    val (flowKills, flowLost, _) = grindPvt(_ => flow, f => new Pilots.ZombieAttack(w => w.ours, (700.0, 100.0)))
    val legacy = new FlowPilot((700.0, 1400.0), () => false, earlyPress = false, hydraPress = false, terranPress = false)
    val (lateKills, lateLost, _) = grindPvt(_ => legacy, f => new Pilots.ZombieAttack(w => w.ours, (700.0, 100.0)))
    println(s"DIAG pvt flow dealt=$flowKills taken=$flowLost; stand dealt=$lateKills taken=$lateLost")
    assert(flow.phases.contains(FightPhase.Kite), "cooling pressed dragoons kite marines instead of standing")
    assert(flowKills + lateLost >= lateKills + flowLost, "kiting closing guns must not lose the PvT grind")
  }
}
