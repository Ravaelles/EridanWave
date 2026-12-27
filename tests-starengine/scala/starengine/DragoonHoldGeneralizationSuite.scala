package starengine

import Micro.Actions.Combat.Maneuvering.HoldToShoot
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitClasses.UnitClass
import org.scalatest.funsuite.AnyFunSuite

/**
 * Hold-to-shoot generalization (owner order 2026-12-27): the
 * production v2 seam (Combat.holdToShootAgrees race; the kind-blind
 * potshot widening was later reverted - AlwaysAttack is special
 * victims only) mirrored by pilots against four committed
 * chasers - slow zealot, speedling, vulture, enemy dragoon.
 * Honesty note (review Major 3): the treated pilot models a
 * stop-plant with latched state; production Combat plants by
 * drifting to the perch - this suite validates the race kernels
 * inside a mirrored pilot, not the shipped execution shape.
 * Treated pilot races both velocity components with a braking
 * allowance (it keeps its velocity for brakingFrames after the
 * plant decision, then holds planted while the race holds);
 * control mirrors the shipped v1 race (enemy component only,
 * instant plant). Gaps are center distances, the engine's own
 * gun-phase convention (existing suites' shape); reported shot
 * distances convert center to edge tiles. Owner metrics per
 * scenario: first-shot frame and edge distance, hit frames
 * taken, hp lost, duration to resolution. Treated must not
 * regress any metric on any chaser kind - a one-kind win with a
 * one-kind loss is overfitting, not a generalization.
 */
class DragoonHoldGeneralizationSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name) }

  private case class Metrics(
      duration: Int,
      firstShotFrame: Int,
      firstShotDistTiles: Double,
      hitsTaken: Int,
      hpLost: Double,
      plants: Int,
      dragoonAlive: Boolean,
      enemyAlive: Boolean)

  private class DragoonPilot(foe: => Body, treated: Boolean, kite: Boolean = true) extends Pilot {
    private var prevMeX = 0.0
    private var prevMeY = 0.0
    private var prevFoeX = 0.0
    private var prevFoeY = 0.0
    private var firstFrame = true
    var plants = 0
    private var brakingLeft = 0
    private var brakeX = 0.0
    private var brakeY = 0.0
    private var planted = false

    private def raceAgrees(
        me: Body,
        gapPx: Double,
        rangePx: Double,
        enemyApproachRaw: Double,
        ourToward: Double): Boolean = {
      val closing = math.max(0.0, enemyApproachRaw - 0.25)
      if (treated)
        HoldToShoot.alignedApproach(enemyApproachRaw, foe.speed) &&
          HoldToShoot.shouldStandRace(
            gapPx = gapPx,
            effectiveRangePx = rangePx + HoldToShoot.approachBonusPx(closing, foe.speed),
            cooldownLeft = me.cooldownLeft,
            latencyFrames = 3,
            enemyApproachPxPerFrame = closing,
            ourTowardEnemyPxPerFrame = ourToward,
            brakingFrames = HoldToShoot.brakingFrames,
            holdMarginFrames = HoldToShoot.holdMarginFrames)
      else
        HoldToShoot.shouldStand(
          gapPx = gapPx,
          effectiveRangePx = rangePx + HoldToShoot.approachBonusPx(closing, foe.kind.topSpeed),
          cooldownLeft = me.cooldownLeft,
          latencyFrames = 3,
          closingPxPerFrame = closing,
          holdMarginFrames = HoldToShoot.holdMarginFrames)
    }

    override def direct(me: Body, world: World): Directive = {
      val myVx = if (firstFrame) 0.0 else me.x - prevMeX
      val myVy = if (firstFrame) 0.0 else me.y - prevMeY
      val foeVx = if (firstFrame) 0.0 else foe.x - prevFoeX
      val foeVy = if (firstFrame) 0.0 else foe.y - prevFoeY
      prevMeX = me.x
      prevMeY = me.y
      prevFoeX = foe.x
      prevFoeY = foe.y
      firstFrame = false

      val center = me.dist(foe)
      val rangePx = me.rangeAgainst(foe)
      if (center <= rangePx) return Hold

      val axisX = if (center > 0) (me.x - foe.x) / center else 1.0
      val axisY = if (center > 0) (me.y - foe.y) / center else 0.0
      val enemyApproachRaw = foeVx * axisX + foeVy * axisY
      val ourToward = -(myVx * axisX + myVy * axisY)

      // Braking: velocity decays linearly over brakingFrames, so
      // the stop point sits half the naive distance out; the
      // pilot traverses it at engine speed, then latches planted.
      if (treated && brakingLeft > 0) {
        brakingLeft -= 1
        if (brakingLeft == 0) planted = true

        return MoveTo(brakeX, brakeY)
      }

      if (treated && planted) {
        if (raceAgrees(me, center, rangePx, enemyApproachRaw, ourToward)) {
          plants += 1

          return Hold
        }

        planted = false
      }

      if (raceAgrees(me, center, rangePx, enemyApproachRaw, ourToward)) {
        plants += 1
        if (treated) {
          // Linear-decay stop point (kernel shrink uses the same
          // half-velocity average); traverse takes ~half the
          // braking frames at engine constant speed.
          brakeX = me.x + myVx * HoldToShoot.brakingFrames / 2.0
          brakeY = me.y + myVy * HoldToShoot.brakingFrames / 2.0
          brakingLeft = math.max(1, HoldToShoot.brakingFrames / 2)
          planted = false

          return MoveTo(brakeX, brakeY)
        }

        return Hold
      }

      if (!kite) return Hold

      if (me.cooldownLeft == 0 || center > rangePx + 64.0) {
        // Gun ready (or still far): settle at the firing edge.
        MoveTo(foe.x + axisX * rangePx, foe.y + axisY * rangePx)
      } else {
        // Kiting on cooldown: away along the gap axis.
        MoveTo(me.x + axisX * 400.0, me.y + axisY * 400.0)
      }
    }
  }

  /** Enemy dragoon mirror: fires in reach, kites on cooldown. */
  private class EnemyDragoonPilot(foe: => Body) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val center = me.dist(foe)
      val rangePx = me.rangeAgainst(foe)
      if (center <= rangePx) Hold
      else {
        val axisX = if (center > 0) (me.x - foe.x) / center else 1.0
        val axisY = if (center > 0) (me.y - foe.y) / center else 0.0
        if (me.cooldownLeft == 0) MoveTo(foe.x + axisX * rangePx, foe.y + axisY * rangePx)
        else MoveTo(me.x + axisX * 400.0, me.y + axisY * 400.0)
      }
    }
  }

  private def run(kind: UnitClass, startDist: Double, speedOverride: Double, treated: Boolean): Metrics = {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    dragoon.cooldownLeft = 20
    val foe = new Body(kind, startDist, 0.0, kind.maxTotalHealth)
    if (!speedOverride.isNaN) foe.speedOverride = speedOverride
    val dpilot = new DragoonPilot(foe, treated)
    val fpilot: Pilot =
      if (kind == Protoss.Dragoon) new EnemyDragoonPilot(dragoon)
      else new Pilot {
        override def direct(me: Body, world: World): Directive = Chase(dragoon)
      }
    val world = new World(Seq(dragoon), Seq(foe), Map[Body, Pilot](dragoon -> dpilot, foe -> fpilot), Seq.empty)
    // Latency lives in the pilot kernel calls (latencyFrames = 3, the
    // production seam read); the engine order buffer stays 0 so the
    // delay is counted once, in the kernel - setting both double-
    // counts it and measurably skews the mirror duel (449f vs 304f).
    val halfDims = (dragoon.kind.dimensionMax + foe.kind.dimensionMax) / 2.0
    var firstShotFrame = -1
    var firstShotDist = Double.NaN
    var hitsTaken = 0
    var prevFoeHp = foe.hp
    var prevDragHp = dragoon.hp
    var i = 0
    while (i < 6000 && foe.alive && dragoon.alive) {
      world.step()
      i += 1
      if (firstShotFrame < 0 && foe.hp < prevFoeHp) {
        firstShotFrame = i
        firstShotDist = (dragoon.dist(foe) - halfDims) / 32.0
      }
      if (dragoon.hp < prevDragHp) hitsTaken += 1
      prevFoeHp = foe.hp
      prevDragHp = dragoon.hp
    }
    Metrics(
      duration = i,
      firstShotFrame = firstShotFrame,
      firstShotDistTiles = firstShotDist,
      hitsTaken = hitsTaken,
      hpLost = dragoon.maxHp - dragoon.hp,
      plants = dpilot.plants,
      dragoonAlive = dragoon.alive,
      enemyAlive = foe.alive)
  }

  private case class Scenario(name: String, kind: UnitClass, startDist: Double, speedOverride: Double)

  private val scenarios = Seq(
    Scenario("slow zealot", Protoss.Zealot, 320.0, Double.NaN),
    Scenario("speedling", Zerg.Zergling, 320.0, Zerg.Zergling.topSpeed * 1.34),
    Scenario("vulture", Terran.Vulture, 420.0, Double.NaN),
    Scenario("enemy dragoon", Protoss.Dragoon, 420.0, Double.NaN))

  scenarios.foreach { s =>
    test(s"v2 plant does not regress any owner metric vs ${s.name}") {
      val treated = run(s.kind, s.startDist, s.speedOverride, treated = true)
      val control = run(s.kind, s.startDist, s.speedOverride, treated = false)
      println(s"DIAG holdgen ${s.name}: treated dur=${treated.duration} firstF=${treated.firstShotFrame} " +
        s"firstTiles=${treated.firstShotDistTiles} hits=${treated.hitsTaken} hpLost=${treated.hpLost.toInt} " +
        s"plants=${treated.plants} dragAlive=${treated.dragoonAlive} foeAlive=${treated.enemyAlive}; " +
        s"control dur=${control.duration} firstF=${control.firstShotFrame} " +
        s"firstTiles=${control.firstShotDistTiles} hits=${control.hitsTaken} hpLost=${control.hpLost.toInt} " +
        s"plants=${control.plants} dragAlive=${control.dragoonAlive} foeAlive=${control.enemyAlive}")
      // Mirror duel is initiative-symmetric: parity of outcome is
      // the property there; committed chasers must die.
      if (s.kind == Protoss.Dragoon)
        assert(treated.dragoonAlive == control.dragoonAlive,
          "treated mirror duel flipped the winner vs control")
      else
        assert(!treated.enemyAlive && treated.dragoonAlive,
          s"treated dragoon did not resolve the duel vs ${s.name}")
      assert(treated.plants > 0, s"v2 plant never engaged vs ${s.name}")
      assert(treated.firstShotFrame > 0 && control.firstShotFrame > 0,
        s"a dragoon never fired vs ${s.name} - scenario broken")
      assert(treated.firstShotDistTiles >= control.firstShotDistTiles - 0.34,
        s"first shot landed closer vs ${s.name} (${treated.firstShotDistTiles} vs ${control.firstShotDistTiles} tiles)")
      assert(treated.hitsTaken <= control.hitsTaken,
        s"more hit frames taken vs ${s.name} (${treated.hitsTaken} vs ${control.hitsTaken})")
      assert(treated.hpLost <= control.hpLost,
        s"more hp lost vs ${s.name} (${treated.hpLost.toInt} vs ${control.hpLost.toInt})")
      // Duration tolerance: a few engine frames of braking decay
      // noise; the live A/B batch owns the statistical duration.
      assert(treated.duration <= control.duration + 8,
        s"scenario resolved slower vs ${s.name} (${treated.duration} vs ${control.duration} frames)")
    }
  }

  test("a perpendicular passer never plants the treated dragoon") {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    dragoon.cooldownLeft = 20
    // Lane a kilometer south, velocity across the gap axis: the
    // approach component stays under half the passer's speed for
    // the whole crossing - the alignment gate must never plant.
    val passer = new Body(Protoss.Zealot, -500.0, -1000.0, Protoss.Zealot.maxTotalHealth)
    // kite = false isolates the plant gate: the dragoon holds
    // its ground unless the race plants it.
    val dpilot = new DragoonPilot(passer, treated = true, kite = false)
    val ppilot = new Pilot {
      override def direct(me: Body, world: World): Directive = MoveTo(3000.0, -1000.0)
    }
    val world = new World(
      Seq(dragoon), Seq(passer), Map[Body, Pilot](dragoon -> dpilot, passer -> ppilot), Seq.empty)
    var i = 0
    while (i < 900) {
      world.step()
      i += 1
    }
    println(s"DIAG holdgen sideways: plants=${dpilot.plants} dragHp=${dragoon.hp.toInt}")
    assert(dpilot.plants == 0, "treated dragoon planted for a sideways passer - alignment gate failed")
    assert(dragoon.hp == dragoon.maxHp, "passer landed a hit it should never have been offered")
  }
}
