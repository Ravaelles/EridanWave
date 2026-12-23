package starengine

import Information.Battles.Types.JudgmentModifiers
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Ranged hold vs unsupported Vultures (owner order 2026-12-23,
 * Hao Pan trace: dragoons chain Fight/Retreat every two frames
 * against Vultures with their sieged tanks a dozen tiles behind).
 * The decision under test is the shipped JudgmentModifiers
 * vultureHoldApplies kernel: with a swing nearly ready, shields
 * mostly whole, no sieged tank within fourteen ground tiles and
 * a Vulture within ten, the ranged hull holds its range advantage
 * (stand and shoot) instead of retreating. The pilot mirrors the
 * production verdict stripped to the duel: hold -> stand at reach
 * and fire; no hold -> fallback mirror (potshot when the gun is
 * ready and a Vulture is in reach, else step away). The control
 * is the same pilot with the hold disabled - the kite-back
 * behavior - and must show the westward retreat the hold avoids.
 * Engine distances are center-based; ground tiles stand in as
 * center tiles on this open field (production reads ground tiles
 * for the tank term).
 */
class DragoonVultureHoldSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Hunt.name) }

  private class RangedPilot(holdEnabled: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val vultures = world.foes.view.filter(f => f.alive && f.kind == Terran.Vulture)
      if (vultures.isEmpty) return Hold

      val nearest = vultures.minBy(me.dist)
      val wound = if (me.kind.maxShields > 0) me.kind.maxShields - me.shieldPoints else me.maxHp - me.hp
      val nearestTankGroundTiles = world.foes.view
        .filter(f => f.alive && f.kind == Terran.SiegeTankSieged)
        .map(f => f.dist(me) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val hold = holdEnabled && JudgmentModifiers.vultureHoldApplies(
        cooldownLeft = me.cooldownLeft,
        cooldownMax = me.cooldownAgainst(nearest),
        wound = wound.toInt,
        nearestSiegedTankGroundTiles = nearestTankGroundTiles,
        nearestVultureTiles = me.dist(nearest) / 32.0)
      val inReach = me.dist(nearest) <= me.rangeAgainst(nearest)
      if (hold) {
        if (inReach) Hold else Chase(nearest)
      } else if (me.cooldownLeft == 0 && inReach) {
        Hold // potshot mirror: fire, then step away next frames
      } else {
        val dx = me.x - nearest.x
        val dy = me.y - nearest.y
        val dist = math.sqrt(dx * dx + dy * dy)
        if (dist > 0) MoveTo(me.x + dx / dist * 256.0, me.y + dy / dist * 256.0) else Hold
      }
    }
  }

  private case class Outcome(vulturesDeadFrame: Int, startXs: Seq[Double], maxWestDisplacement: Double, rangedAlive: Int)

  private def run(ours: Seq[Body], vultures: Seq[Body], holdEnabled: Boolean): Outcome = {
    val tanks = Seq(
      new Body(Terran.SiegeTankSieged, 790.0, 0.0, Terran.SiegeTankSieged.maxTotalHealth),
      new Body(Terran.SiegeTankSieged, 790.0, 300.0, Terran.SiegeTankSieged.maxTotalHealth))
    tanks.foreach(_.passive = true)
    val pilots: Map[Body, Pilot] =
      ours.map(_ -> new RangedPilot(holdEnabled)).toMap ++
        vultures.map(_ -> new Pilots.ZombieAttack(_.ours, (0.0, 0.0))).toMap ++
        tanks.map(_ -> new Pilots.Hold).toMap
    val world = new World(ours, vultures ++ tanks, pilots, Seq.empty)
    world.splitShields = true
    val startXs = ours.map(_.x)
    var maxWest = 0.0
    while (world.frame < 3000 && vultures.exists(_.alive) && ours.exists(_.alive)) {
      world.step()
      ours.zip(startXs).foreach { case (b, x0) => maxWest = math.max(maxWest, x0 - b.x) }
    }
    Outcome(
      vulturesDeadFrame = if (vultures.forall(! _.alive)) world.frame else -1,
      startXs = startXs,
      maxWestDisplacement = maxWest,
      rangedAlive = ours.count(_.alive))
  }

  test("dragoons hold range against unsupported vultures instead of kiting home") {
    def dragoons() = Seq(
      new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth),
      new Body(Protoss.Dragoon, 0.0, 64.0, Protoss.Dragoon.maxTotalHealth))
    def vultures() = Seq(
      new Body(Terran.Vulture, 150.0, 0.0, Terran.Vulture.maxTotalHealth),
      new Body(Terran.Vulture, 150.0, 64.0, Terran.Vulture.maxTotalHealth))

    val held = run(dragoons(), vultures(), holdEnabled = true)
    val kited = run(dragoons(), vultures(), holdEnabled = false)
    println(s"DIAG hold: vulturesDeadAt=${held.vulturesDeadFrame} maxWest=${held.maxWestDisplacement.toInt}px rangedAlive=${held.rangedAlive}")
    println(s"DIAG kite: vulturesDeadAt=${kited.vulturesDeadFrame} maxWest=${kited.maxWestDisplacement.toInt}px rangedAlive=${kited.rangedAlive}")
    assert(held.vulturesDeadFrame > 0, "holding dragoons never killed the unsupported vultures")
    assert(held.rangedAlive == 2, "holding dragoons died to unsupported vultures")
    // The ready window is half the cycle: between volleys the hulls still
    // step back, so the hold is a bounded retreat that kills faster -
    // strictly less displacement than kiting, strictly earlier kills.
    assert(held.maxWestDisplacement < 250.0, "holding dragoons retreated past the bounded window")
    assert(held.maxWestDisplacement < kited.maxWestDisplacement, "the hold did not reduce retreat displacement")
    assert(held.vulturesDeadFrame < kited.vulturesDeadFrame, "the hold did not kill faster than kiting")
    assert(kited.maxWestDisplacement > 192.0, "the kite control did not retreat - the scenario does not discriminate")
  }

  test("a reaver holds its range the same way: scarabs out of the retreat path") {
    def reaver() = Seq(new Body(Protoss.Reaver, 0.0, 0.0, Protoss.Reaver.maxTotalHealth))
    // Three vultures spaced past the scarab splash radius: the engine
    // scarab deals 100 to its primary, so one hull cannot discriminate.
    def vultures() = Seq(
      new Body(Terran.Vulture, 200.0, 0.0, Terran.Vulture.maxTotalHealth),
      new Body(Terran.Vulture, 270.0, 10.0, Terran.Vulture.maxTotalHealth),
      new Body(Terran.Vulture, 340.0, 20.0, Terran.Vulture.maxTotalHealth))

    val probeReaver = reaver().head
    val probeVulture = vultures().head
    println(s"DIAG reaver dmg=${probeReaver.damageAgainst(probeVulture)} splash=${probeReaver.splashOuterPx} range=${probeReaver.rangeAgainst(probeVulture)} vultureHp=${probeVulture.hp}")
    val held = run(reaver(), vultures(), holdEnabled = true)
    val kited = run(reaver(), vultures(), holdEnabled = false)
    println(s"DIAG reaver hold: vulturesDeadAt=${held.vulturesDeadFrame} maxWest=${held.maxWestDisplacement.toInt}px rangedAlive=${held.rangedAlive}")
    println(s"DIAG reaver kite: vulturesDeadAt=${kited.vulturesDeadFrame} maxWest=${kited.maxWestDisplacement.toInt}px rangedAlive=${kited.rangedAlive}")
    assert(held.vulturesDeadFrame > 0, "holding reaver never killed the unsupported vultures")
    assert(held.rangedAlive == 1, "the holding reaver died to unsupported vultures")
    assert(held.maxWestDisplacement < kited.maxWestDisplacement, "the hold did not reduce the reaver's retreat displacement")
    assert(kited.maxWestDisplacement > 96.0, "the kite control did not retreat - the scenario does not discriminate")
  }
}
