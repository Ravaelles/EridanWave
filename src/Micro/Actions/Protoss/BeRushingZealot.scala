package Micro.Actions.Protoss

import Debugging.Visualizations.Rendering.DrawMap
import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Action
import Micro.Actions.Combat.Tactics.Recharge
import Micro.Agency.{Commander, UnitBehavior}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.?
import Utilities.Time.Minutes
import Utilities.UnitFilters.{IsWarrior, IsWorker}

object BeRushingZealot extends Action with UnitBehavior {

  override def allowed(unit: FriendlyUnitInfo): Boolean = (
    Protoss.Zealot(unit)
    && With.frame < Minutes(8)()
    && rushMayClaim(unit.squad.map(_.fightConsensus))
    && unit.agent.destinationFinal.pixel.exists(p => ! p.metro.exists(_.isOurs) && p.proximity < 0.5)
    && unit.team.forall(u => u.warriorsCasters.forall(u => u.isAny(Protoss.Probe, Protoss.Zealot, Protoss.ShieldBattery) || u.pixelDistanceCenter(unit) > 320))
  )

  /** Rush claim gate (pure flag for the suite): the leg is an
    * early zealot micro UNDER squad intent, never a replacement for
    * it. It may only claim while its squad's fight consensus is on;
    * consensus off (disengaging/reassembling) or no squad at all
    * (detached hull past halfway, whose own pixel reads as enemy
    * territory) leaves the hull to generic squad travel. Without
    * the gate, pure-zealot islands kept rushing enemy-ward dozens
    * of tiles from the enemy base through a Regroup disengage and
    * held a split formation for ~100 seconds (CherryPi incident,
    * trace f8010-11000: 33 rush claims inside Regroup windows). */
  def rushMayClaim(squadConsensus: Option[Boolean]): Boolean =
    squadConsensus.contains(true)

  /** Rush destination (pure pixels for the suite): the enemy heart
    * spread per hull on a bounded 5x5, 48px-step grid, stable per
    * unit id. Every rusher used to aim at the exact heart pixel -
    * the pack body-blocked there (incident trace: Unstick loops).
    * The seam snaps the pick to traversable ground and clamps it. */
  def rushDestination(heart: Mathematics.Points.Pixel, unitId: Int): Mathematics.Points.Pixel =
    heart.add(Mathematics.Points.Pixel(((unitId % 5) - 2) * 48, (((unitId / 5) % 5) - 2) * 48))

  // Concrete leg names in the act log (owner order 2026-12-27;
  // conventions rule 45): a bare "BeRushingZealot" tail hides WHICH
  // rush decision wedges against Unstick - the Crona f11122 trace
  // showed the whole pack alternating BeRushingZealot/Unstick with
  // no way to tell a blocked RushMove from a fighting RushAttack.
  val legBattery  : String = "RushBattery"
  val legPotshot  : String = "RushPotshot"
  val legMove     : String = "RushMove"
  val legTrap     : String = "RushTrap"
  val legAttack   : String = "RushAttack"
  val legIntercept: String = "RushIntercept"
  val legRetreat  : String = "RushRetreat"

  private val typeStrength = Map(
    (Terran.SCV,            0.3),
    (Terran.Marine,         0.4),
    (Terran.Vulture,        1.0),
    (Terran.Firebat,        0.6),
    (Terran.Bunker,         2.0),

    (Protoss.Probe,         0.3),
    (Protoss.Zealot,        1.0),
    (Protoss.Dragoon,       0.75),
    (Protoss.PhotonCannon,  1.75),

    (Zerg.Drone,            0.3),
    (Zerg.Zergling,         0.35),
    (Zerg.Hydralisk,        0.65),
    (Zerg.SunkenColony,     3.5)
  )

  private def scoreUnit(zealot: FriendlyUnitInfo, u: UnitInfo): Double = {
    val sign        = ?(u.isFriendly, 1, ?(u.isEnemy, -1, 0))
    val proximity   = Math.max(0, 1 - Math.max(0, u.pixelsToGetInRange(zealot) - zealot.matchups.pixelsToTargetRange.getOrElse(0d)) / 196.0)
    val health      = u.totalHealth / u.unitClass.maxTotalHealth.toDouble
    val strength    = typeStrength.getOrElse(u.unitClass, u.unitClass.subjectiveValue / Protoss.Zealot.subjectiveValue)
    val marine      = u.matchups.threats.exists(_.isAny(Terran.Marine, Terran.Vulture))
    val zergling    = u.matchups.threats.exists(Zerg.Zergling)
    val dragoon     = u.matchups.threats.exists(Protoss.Dragoon)
    val fighting    = u.matchups.allies.filter(IsWarrior).exists(_.matchups.threatsInRange.nonEmpty)
    val lowAllyHP   = Maff.min(zealot.matchups.allies.filter(Protoss.Zealot).filter(_.matchups.threatsInPixels(8).nonEmpty).map(_.totalHealth.toDouble)).getOrElse(1000.0)
    val assisting   = Maff.clamp(zealot.totalHealth / Math.max(1.0, lowAllyHP), 1.0, 2.0)
    val hysteresis  =
      ?(u.isOurs,
        ?(marine,
          ?(fighting, 1.5, 0.8),
        ?(zergling,
          ?(fighting, 1.2, 0.8),
        ?(dragoon,
          ?(fighting, 3.0, 0.7),
          ?(fighting, 1.1, 0.9)))),
      1.0)
    val busyness    = ?(u.gathering || u.constructing, 0.5, 1.0)
    sign * proximity * health * strength * hysteresis * busyness * assisting
  }

  override protected def perform(zealot: FriendlyUnitInfo): Unit = {
    val scores = zealot.matchups
      .allUnits
      .filter(_.unitClass.attacksGround)
      .map(scoreUnit(zealot, _))
      .toVector
    val score                 = scores.sum
    val canPotshot            = zealot.readyForAttackOrder && zealot.matchups.targetsInRange.exists(_.canAttack(zealot))
    val hugging               = zealot.matchups.targetsInRange.exists(t => t.canAttack(zealot) && t.pixelRangeAgainst(zealot) > 32)
    val shouldFight           = score > 0 || canPotshot || hugging
    val batteries = With.units.ours
      .filter(b =>
        Protoss.ShieldBattery(b)
        && b.complete
        && b.energy * 2 > zealot.unitClass.maxShields - zealot.shieldPoints
        && (zealot.shieldPoints < ?(zealot.pixelDistanceEdge(b) < 64, zealot.unitClass.maxShields, 10)))
      .toVector
    val battery               = Maff.minBy(batteries)(_.pixelDistanceEdge(zealot))
    zealot.agent.shouldFight  = shouldFight
    // Per-hull rush destination (review fix): the old unconditional
    // destinationNext write of the exact enemy-heart pixel mutated
    // whichever Destination the stack resolved to - the Station
    // slot when defined, the squad Terminus otherwise - poisoning
    // generic travel and, for slotless hulls, latching allowed()
    // onto its own write. The claiming branches below write the
    // Decision level (this leg's own slot) instead; a perform that
    // claims nothing leaves Terminus/Station honest for the tail.
    val rushDest              = rushDestination(
      With.scouting.enemyMain.map(_.heart.center).getOrElse(With.scouting.enemyHome.center), zealot.id)
      .traversiblePixel(zealot).clamp(32)
    DrawMap.label(f"$score%.2f", zealot.pixel.add(0, 24))

    if (zealot.matchups.targetsInRange.forall( ! _.unitClass.attacksGround)
      && zealot.matchups.threatsInRange.isEmpty
      && battery.isDefined) {
      zealot.agent.act(legBattery)
      Commander.rightClick(zealot, battery.get)
    } else if (shouldFight) {
      zealot.agent.decision.set(rushDest)
      if (canPotshot) {
        attack(zealot, zealot.matchups.targetsInRange.minBy(_.totalHealth), legPotshot)
      } else {
        val targets = With.units.enemy.filter(t => t.unitClass.attacksGround && t.visible)
        if (targets.isEmpty) {
          zealot.agent.act(legMove)
          Commander.move(zealot)
        } else {
          val trappedDragoons = targets.filter(t =>
            Protoss.Dragoon(t)
              && t.tile.adjacent4.count(_.walkable) < 2
              && t.inRangeToAttack(zealot)
              && t.matchups.targetsInRange.exists(b => b.unitClass.isBuilding && t.pixelDistanceEdge(b) < 16))
          if (trappedDragoons.nonEmpty && false) { // Disabled since we aren't doing Pylon traps
            Maff.minBy(trappedDragoons)(_.pixelDistanceEdge(zealot)).foreach(attack(zealot, _, legTrap))
          } else {
            val targets = zealot.matchups.targets
              .filter(_.canAttack(zealot))
              .filter(_.visible)
              .filter(t => ! IsWorker(t) || (t.metro.exists(zealot.agent.destinationFinal.pixel.get.metro.contains) && (t.matchups.targetsInRange.nonEmpty || t.constructing || t.gathering) || zealot.pixelsToGetInRange(t) < 16))
            if (targets.nonEmpty) {
              val target = targets.minBy(t => t.totalHealth + 1.0 * zealot.pixelsToGetInRange(t))
              if (zealot.readyForAttackOrder(target) || ! target.canMove) {
                attack(zealot, target, legAttack)
              } else if (target.isAny(Protoss.Zealot, Zerg.Zergling, IsWorker) && target.presumptiveTarget.contains(zealot) && target.inRangeToAttack(zealot)) {
                retreat(zealot)
              } else if (target.speedApproaching(zealot) < 0) {
                zealot.agent.decision.set(target.projectFrames(zealot.cooldownLeft))
                zealot.agent.act(legIntercept)
                Commander.move(zealot)
              } else {
                attack(zealot, target, legAttack)
              }
            } else {
              // Filtered-target fallthrough (review fix): the tail
              // Commander.move below still issues the rush move -
              // it logs RushMove like the no-visible-targets path
              // instead of holding the bare brain credit.
              zealot.agent.act(legMove)
            }
          }
        }
      }
      Commander.move(zealot)
    } else {
      retreat(zealot)
    }
  }

  def attack(zealot: FriendlyUnitInfo, target: UnitInfo, leg: String = legAttack): Unit = {
    zealot.agent.toAttack = Some(target)
    zealot.agent.act(leg)
    Commander.attack(zealot)
  }

  def retreat(zealot: FriendlyUnitInfo): Unit = {
    if (zealot.matchups.pixelsToThreatRange.isEmpty) return

    Recharge(zealot)

    val allies  = zealot.matchups.allies.filter(IsWarrior).filter(_.matchups.pixelsToThreatRange.exists(_ > zealot.matchups.pixelsToThreatRange.get + 64))
    val home    = Maff.minBy(allies)(_.matchups.pixelsToThreatRange)
      .map(_.pixel)
      .getOrElse(With.geography.home.center)

    zealot.agent.decision.set(home)
    zealot.agent.act(legRetreat)
    Commander.move(zealot)
  }
}
