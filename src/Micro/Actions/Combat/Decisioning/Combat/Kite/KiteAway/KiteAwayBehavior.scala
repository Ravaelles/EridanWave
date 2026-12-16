package Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway

import Debugging.Probe
import Lifecycle.With
import Mathematics.{Maff, WoundMargin}
import Micro.Actions.Combat.Decisioning.Kiting.{ClusterSafety, DuelScope, HoldGround, HoldShot, HoldVolley, Kite, KiteDecision, KitePress, KiteProfile, KiteProfiles, KiteRetreat, KiteSituation, KiteWounds, KiteYield, SquadKite, StandDown}
import Micro.Actions.UnitDecision
import Micro.Agency.Commander
import Micro.Coordination.Pushing.TrafficPriorities
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Micro.Actions.Combat.Decisioning.Formation.StaticStandoff
import Micro.Actions.Combat.Decisioning.Combat.Combat

/**
 * Kite behavior (was CombatEngagement.kiteAway): legs only, no verdicts.
 * run() answers nothing itself: it reads the situation, asks KiteDecision
 * for the one verdict, and executes exactly one leg (kite, plant, hold
 * the rim, hold the shot, or stand down). Matchup scoping lives in the
 * verdict beside the kernels that define it; this object only moves.
 * Returns true when it moved or held the unit.
 */
object KiteAwayBehavior extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && (! unit.unitClass.melee || unit.isAny(Protoss.Zealot, Protoss.Archon))
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && (! unit.unitClass.melee || unit.isAny(Protoss.Zealot, Protoss.Archon))
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Kill-switch for the whole kite behavior (kept for experiments;
    * normal play leaves it on). Pre-gates below (banked stock, yolo,
    * no-move, static standoff, kitable hull) stand ahead of the verdict:
    * they answer whether this hull can kite at all, never whether it
    * should this frame. */
  var kiteEnabled: Boolean = true

  def run(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! kiteEnabled) return false

    val profile = KiteProfiles.forUnit(unit)
    val dragoon = KiteProfiles.asDragoon(profile)
    val zealot = KiteProfiles.asZealot(profile)
    if (With.yolo.active) return false
    // A banked stock buys the trade: expendable units hold their DPS
    // instead of yielding ground while cooling down.
    if (profile.skipKiting( With.self.minerals)) return false
    if ( ! unit.canMove) return false
    if (staticStandoff(unit, combat, profile)) return true
    if ( ! kitable(unit, profile)) return false
    // One verdict, many legs (owner order, rule 11): KiteDecision answers
    // whether THIS hull kites THIS frame, and as what. This behavior
    // only executes the verdict - no gates live here anymore.
    val snap = KiteSituation.read(unit, combat, dragoon)
    KiteDecision.decide(dragoon, zealot, snap) match {
      case Kite(packMeleeNearby) => AsDragoon.run(unit, combat, packMeleeNearby, profile)
      case HoldVolley => plantVolley(unit); true
      case HoldGround => holdGround(unit); true
      case HoldShot => holdShot(unit); true
      case StandDown =>
        Debugging.Probe.note("KiteGate", unit.id, kiteWhy(unit, profile, snap))
        false
    }
  }

  private def kitable(unit: FriendlyUnitInfo, profile: KiteProfile): Boolean = {
    val zealot = KiteProfiles.asZealot(profile)
    if (unit.unitClass.melee && ! unit.isAny(Protoss.Zealot, Protoss.Archon)) return false
    // Mirror blades never kite healthy (owner order, 4+3Zeal): a PvP
    // zealot above sixty hit points stands and brawls instead of
    // yielding - kiting a mirror blade donates the trade while the
    // chaser swings for free. Only dying blades yield, like the wounded
    // bar below.
    if (unit.unitClass.melee && KiteWounds.holdsMirrorGround(Protoss.Zealot(unit), With.enemies.exists(_.isProtoss), unit.totalHealth)) return false
    // Loaded blades never kite (owner order, 4+3Zeal): a zealot this
    // close to firing stands and spends the volley instead of yielding
    // ground for free - kiting on a nearly ready gun donates the shot
    // while the chaser swings. The early blade kite below owns its own
    // frames: a cooling, wounded PvZ blade yields even inside twelve.
    // The squad clock below owns its own frames too: a pack-ordered
    // step-off yields even fresh and loaded - simultaneity is the
    // doctrine, and the unanimous release re-arms every gun as one.
    val earlyBladeKite = KitePress.kitesEarlyBlade(
      unit.matchups.threatsInPixels(zealot.enemyMarginTiles * 32.0).filter(_.likelyStillThere)
        .exists(t => Utilities.UnitFilters.IsSlowling(t) || Utilities.UnitFilters.IsSpeedling(t)),
      unit.cooldownLeft,
      unit.shieldWound)
    // Thin blades kite cooling and scratched (owner order, Steamhammer
    // grind): a PvZ zealot dueling melee on an emptying gun yields even
    // with few frames left - standing donates the surround. Same seat
    // as the early blade below, one bar on every map (rule 31).
    val thinBladeKite = KitePress.kitesThinBlade(
      Protoss.Zealot(unit),
      With.enemies.exists(_.isZerg),
      unit.cooldownLeft,
      unit.shieldWound,
      unit.agent.toAttack.exists(t => t.alive && t.unitClass.melee))
    val squadKite = SquadKite.ordered(unit)
    if (Protoss.Zealot(unit) && unit.cooldownLeft <= KitePress.zealotLoadedCooldownFrames && ! earlyBladeKite && ! thinBladeKite && ! squadKite) return false
    // Healthy blades never kite like ranged (owner order, 4+3 grind):
    // a blade with hit points to trade stands and brawls; only
    // bleeding blades yield. A swing nearly over also holds - kiting
    // away from a loaded swing donates it for nothing. Same early
    // exemption as above: the wound outranks the hold. A squad-ordered
    // step-off outranks it too, like the early one. A thin-blade kite
    // outranks it like both: wound plus cooldown plus a melee duel
    // outranks the hold, whatever the mirror says.
    if (unit.unitClass.melee && ! earlyBladeKite && ! thinBladeKite && ! squadKite && zealot.holdsMeleeGround( unit.totalHealth, unit.cooldownLeft)) return false
    // Blades need no formation to yield (KiteRetreat.requiresFormation):
    // melee never holds dress slots, so the gate would only strand blades
    // on formation-less maps. Ranged hulls keep it - their kite is a
    // dress-line maneuver. Lone hulls kite free (owner order, Drag_v_Zeal
    // endgame): with no living warrior mates there is no line to dress,
    // so requiring its engagement strands the last dragoon standing
    // instead of kiting, and AdvanceGate holds it in place.
    // Pressed hulls with no slot duel anyway (owner order, 2Drag_v_3Zeal):
    // contact owns the feet, formation or not - standing in the press
    // without legs donates the hull exactly like the lone one above.
    // Post-holders and unpressed hulls keep the gate, so guards keep
    // their posts and reinforcements keep marching to the line.
    val hasMates = unit.squad.exists(_.units.exists(o => o.id != unit.id && o.alive && o.unitClass.isWarrior))
    val pressed = unit.matchups.threatsInRange.exists(_.likelyStillThere)
    if (KiteRetreat.holdsForFormation(unit.unitClass.melee, unit.formationEngage.isDefined, hasMates, unit.squad.exists(_.holdsGround), pressed)) return false

    true
  }

  /**
   * Kite intent (owner order, Drag_v_Zeal Attack overwrite): the duel
   * wants this hull kiting and the leg would run it - the generic
   * Attack stands down instead of overwriting the kite move with an
   * attack order into the pocket. Scoped to KiteAway hulls: carriers,
   * reavers and workers keep today's Attack. Mirrors run()'s decline
   * gates (kill-switch, yolo, banked stock, no-move, kitable hull), so
   * the two never disagree about who owns the frame. The static
   * standoff reads the same pure gate the leg executes (no move), so
   * Attack stands down instead of overwriting the step-out.
   */
  def wantsKite(unit: FriendlyUnitInfo): Boolean = {
    if ( ! appliesToUnit(unit)) return false

    if ( ! kiteEnabled) return false

    if (With.yolo.active) return false

    val profile = KiteProfiles.forUnit(unit)
    if (profile.skipKiting(With.self.minerals)) return false

    if ( ! unit.canMove) return false

    if (standsOff(unit, profile)) return true

    if ( ! kitable(unit, profile)) return false

    val dragoon = KiteProfiles.asDragoon(profile)
    KiteDecision.decide(dragoon, KiteProfiles.asZealot(profile), KiteSituation.read(unit, unit.agent.combat, dragoon)) match {
      case Kite(_) => true
      case _       => false
    }
  }

  // Hold-to-shoot act (no verdict here): the verdict already checked
  // the committed chaser against the nearly-ready gun. Standing takes
  // the free shot; the kite owns every other cooling frame.
  private def holdShot(unit: FriendlyUnitInfo): Unit = {
    unit.agent.act(UnitDecision.HoldFire)
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)
  }

  // Rim hold act (no verdict here): the verdict already checked the
  // firing position against the rim. Holding keeps the volley instead
  // of walking back into the same shot.
  private def holdGround(unit: FriendlyUnitInfo): Unit = {
    unit.agent.act(UnitDecision.HoldFire)
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)
  }

  // KiteGate note for verdict declines (diagnostic mirror of the old
  // gate tripwire): names which press the hull stood down on, so the
  // trace shows doctrine instead of silence. Never decides anything.
  private def kiteWhy(unit: FriendlyUnitInfo, profile: KiteProfile, f: KiteSituation): String = {
    val scope = DuelScope.read(f.raceZerg, f.raceTerran, f.foeZergUnits, f.foeProtossDuelists)
    val cooling = ! KiteProfiles.asDragoon(profile).holdsForVolley(f.cooldownLeft)
    val foes = With.units.enemy.count(u => u.alive && u.unitClass.isWarrior)
    s"verdict=StandDown zerg=${scope.zergRules} cool=$cooling chase=${f.meleeChase} wound=${f.shieldWound} melee2=${f.meleeWithin2Tiles} hydra=${f.hydraClosing} hp=${f.shieldPoints} cd=${f.cooldownLeft} raceZ=${f.raceZerg} unitZ=${f.foeZergUnits} nFoe=$foes raceP=${With.enemies.exists(_.isProtoss)} unitP=${f.foeProtossDuelists}"
  }

  private def plantVolley(unit: FriendlyUnitInfo): Unit = {
    unit.agent.act(UnitDecision.HoldFire)
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)
  }

  // Static standoff: an idle unit standing inside a defensive building's
  // reach while the cluster takes fire steps out to range + margin + bonus
  // instead of absorbing hits. Fighting units (targets in range) and
  // committed pushes (shouldFight) are untouched; the attack window lapses
  // once fire stops, so the squad resumes on its own (hysteresis).
  private def staticStandoff(unit: FriendlyUnitInfo, combat: Combat, profile: KiteProfile): Boolean = {
    if ( ! standsOff(unit, profile)) return false

    val threat = Maff.minBy(unit.matchups.threats.filter(t =>
      t.unitClass.isStaticDefense &&
      ! Micro.Targeting.StaticPower.unpowered(t.isEnemy, t.unitClass.isBuilding, t.unitClass.isProtoss, t.powered)))(_.pixelDistanceEdge(unit))
    stepOut(unit, combat, threat.get, standoffGap(unit, threat.get, profile))

    true
  }

  /** Standoff intent (pure read for wantsKite below): the same gate the
   * leg executes, without the move - Attack stands down on a standoff
   * hull instead of overwriting the step-out with an attack order into
   * the static's reach. */
  private def standsOff(unit: FriendlyUnitInfo, profile: KiteProfile): Boolean = {
    if ( ! standoffHot(unit)) return false

    val threat = Maff.minBy(unit.matchups.threats.filter(t =>
      t.unitClass.isStaticDefense &&
      ! Micro.Targeting.StaticPower.unpowered(t.isEnemy, t.unitClass.isBuilding, t.unitClass.isProtoss, t.powered)))(_.pixelDistanceEdge(unit))
    if (threat.isEmpty) return false

    standoffGap(unit, threat.get, profile) > 0
  }

  private def standoffHot(unit: FriendlyUnitInfo): Boolean = {
    if (unit.agent.shouldFight) return false

    if (unit.matchups.targetsInRange.nonEmpty) return false

    val squadUnits = unit.squad.map(_.units).getOrElse(Seq(unit))
    val clusterHot = squadUnits.exists(u => ClusterSafety.recentlyAttacked(With.framesSince(u.lastFrameTakingDamage)))
    if ( ! clusterHot) return false

    true
  }

  private def standoffGap(unit: FriendlyUnitInfo, threat: UnitInfo, profile: KiteProfile): Double =
    ClusterSafety.standoffGapPixels(
      unit.pixelDistanceEdge(threat),
      threat.pixelRangeAgainst(unit),
      profile.enemyMarginTiles,
      clusterAttacked = true)

  private def stepOut(unit: FriendlyUnitInfo, combat: Combat, threat: UnitInfo, gap: Double): Unit = {
    unit.agent.act(UnitDecision.HoldFire)
    unit.agent.decision.set(unit.pixel.project(threat.pixel, -gap).walkablePixel)
    combat.maneuvers.move()
  }
}
