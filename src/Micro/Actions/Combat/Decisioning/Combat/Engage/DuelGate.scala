package Micro.Actions.Combat.Decisioning.Combat.Engage

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.Combat.Decisioning.Combat.{Combat, EngageAdvance}
import Micro.Actions.Combat.Decisioning.Combat.Dress.{ApproachEnemyFormation, DressSnapshot}
import Micro.Actions.Combat.Decisioning.Combat.Shared.{CombatDistances, VolleyHold}
import Micro.Actions.Combat.Decisioning.Kiting.{DuelScope, FacingAway, KiteEscape, KiteProfiles, KiteVolley, KiteWounds}
import Micro.Targeting.TradeSense
import Micro.Actions.Combat.Decisioning.Pack.PreyDrive
import ProxyBwapi.Races.{Protoss, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Tactic.Squads.Decisions.SquadState
import Tactic.Squads.MarchOrders

/**
 * Duel gates (owner order): the permission, safety, worth and veto
 * reads every duel stage shares - one home instead of a stage body.
 * KiteDuelStage owned them by accident of history; Close, ForceAttack,
 * the verdict fallback, Abuse and the formation break read the same
 * vintage. CombatEngagement sequences, never gates.
 */
object DuelGate {

  /**
   * Brace latch (owner order, 1Drag_v_1Zeal): a stop reads as no
   * closing, so an unlatched brace gate would flap march/hold every
   * other frame - hold once, hold through the threat, release when it
   * ends. Shared by the march brace and the fight forced attack:
   * whoever owns the approach releases the other's hold, so no stale
   * brace fires behind a forced attack.
   */
  private[Decisioning] val braceLatch = new Utilities.Latch

  /**
   * Charge, shared through the Kite and Close stages): reach or a real
   * chase plus pack arrival, no outlier or drill stand-down, no screen
   * to hold - and nothing else. Answers only whether the duel may own
   * the frame, never whether it is worth billing: the worth verdict
   * lives in Close alone, while Kite answers it per hull through the
   * kite verdict. Returns the verdict plus the one-line breakdown the
   * gate notes sign when the duel stands the frame down.
   */
  def outerGate(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      // Lone blade chase (owner order, 1Drag_v_1Zeal): with no guns nearby
      // the duel is free, so a chased hull always enters -
      // otherwise the volley branch above declines healthy hulls while the
      // dance stands down for a kite that never comes, and the cooling
      // slide reaches contact instead.
      val profile = KiteProfiles.forUnit(unit)
      val gunsNear = unit.matchups.threats.exists(t =>
        t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
        unit.pixelDistanceEdge(t) * Maff.inv32 <= profile.chaseTiles)
      val meleeChase = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).exists(t =>
        t.likelyStillThere && t.unitClass.melee &&
        ! FacingAway.dismissMelee(isMelee = true, FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(unit.pixel))))
      // A volley nobody wants still needs reach: without contact, a
      // hittable gun or a seen enemy inside formation range the duel
      // would charge across the map under auto-acquire - the march and
      // the formation own those frames instead.
      val noVolley = ! unit.matchups.wantsToVolley.contains(true) && KiteEscape.duelInReach(
        hasContact = unit.matchups.threatsInRange.nonEmpty,
        hasHittable = unit.matchups.targetsInRange.nonEmpty,
        seenNear = DressSnapshot.seenNearFoe(unit))
      val loneBlade = KiteEscape.loneBladeDuel(gunsNear, meleeChase, unit.unitClass.melee)
      // Blades never charge on sight alone (owner order, 4+3Zeal): the
      // whole outer gate bows to the pack arrival - own duel, pack
      // fight or a real chase. Sight-only approaches march through the
      // forming line instead of trickling in over it. Once anyone bites,
      // the pack joins together (a forming line that watches one hull
      // die alone donates the ball in detail instead).
      val bladeArrival = ! unit.unitClass.melee || CombatDistances.meleeArrivesWithPack(
        hasHittable      = unit.matchups.targetsInRange.nonEmpty,
        hasContact       = unit.matchups.threatsInRange.nonEmpty,
        squadEngagedUpon = combat.squadEngagedUpon,
        squadEngagingOn  = combat.squadEngagingOn) || combat.shouldChase
      // Outlier rally (owner order): a hull far ahead of its pack that
      // is already fighting while the pack's heart is still clean
      // rejoins the centroid instead of charging alone - the march leg
      // walks it home, the duel stands down here. Lone wolves duel as
      // before. Arrival hands back (owner order, DragZeal statue): a
      // hull already home fights instead of posing - the veto lifts
      // and the terminal below stands down, so the duel owns arrived
      // frames and the rally only walks the genuinely displaced.
      // One shared predicate (the march leg, the brawl and the
      // terminal read the same arrival), so nobody disagrees about
      // who rallies.
      val outlier = Tactic.Squads.MarchOrders.outlierNeedsRally(unit)
      // Forced drill (owner order): while the window runs nobody charges,
      // no matter what - not on sight, not on contact, not for the pack.
      // The bitten vanguard rallies home through the outlier leg above
      // while the line proves itself; the whole pack joins once the drill
      // stands. Retreat still dissolves everything through its own verdict.
      val forced = unit.squad.exists(squad => SquadState.formForced(squad, With.frame))
      // Dragoon screen (owner order, mirror of the Zealot leash): guns
      // never enter contact before the blades - bladeArrival is
      // vacuously true for ranged hulls, so without this the dragoons
      // out-march their zealots and meet the enemy alone, convex
      // instead of concave. Holds only the approach: contact, hittable
      // guns and a joined pack stay free.
      val screened = Tactic.Squads.MarchOrders.dragoonScreenHolds(unit)
      val (safe, safetyWhy) = safetyClear(bladeArrival, outlier, forced, screened)
      val verdict = (combat.distances.readyToApproachTarget || noVolley || profile.exemptFromVolley( unit.totalHealth) || combat.shouldChase || loneBlade) && safe

      (verdict, s"ready=${combat.distances.readyToApproachTarget} noVolley=$noVolley loneBlade=$loneBlade " + safetyWhy)
    }

  /**
   * Safety vetoes (one predicate, owner order): pack arrival, outlier
   * rally, forced drill and the dragoon screen - the formation-safety
   * half of the duel permission. Shared by the permission and the
   * verdict fallback below, so both read one vintage of who stands
   * down instead of disagreeing about it.
   */
  def safetyClear(bladeArrival: Boolean, outlier: Boolean, forced: Boolean, screened: Boolean): (Boolean, String) =
      (bladeArrival && ! outlier && ! forced && ! screened,
        s"arrival=$bladeArrival outlier=$outlier forced=$forced screened=$screened")

  /**
   * Safety read (one vintage for the fallback below): the same four
   * vetoes the permission reads, recomputed for a hull the
   * permission already stood down - blades still need the pack, the
   * rally, the drill and the screen still stand.
   */
  def safetyOf(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      val bladeArrival = ! unit.unitClass.melee || CombatDistances.meleeArrivesWithPack(
        hasHittable      = unit.matchups.targetsInRange.nonEmpty,
        hasContact       = unit.matchups.threatsInRange.nonEmpty,
        squadEngagedUpon = combat.squadEngagedUpon,
        squadEngagingOn  = combat.squadEngagingOn) || combat.shouldChase
      // Arrival hands back like the permission above: the fallback
      // recomputes the same vote, never a stricter one.
      safetyClear(
        bladeArrival,
        Tactic.Squads.MarchOrders.outlierNeedsRally(unit),
        unit.squad.exists(squad => SquadState.formForced(squad, With.frame)),
        Tactic.Squads.MarchOrders.dragoonScreenHolds(unit))
    }

  /**
   * Verdict claim (pure flags for the suite, owner order, ZDZD): an
   * open permission always claims; a closed one still claims when
   * the shipped kite verdict says yield and no safety veto stands -
   * the gate never vetoes what the verdict orders. Safety stays
   * absolute: a vetoed hull never claims, verdict or not.
   */
  def claimsOnVerdict(permissionOpen: Boolean, verdictWantsKite: Boolean, safetyClear: Boolean): Boolean =
      permissionOpen || (verdictWantsKite && safetyClear)

  /**
   * Close permission (owner order, 4+3Zeal): the duel gate plus the
   * closing designated duel - a designated foe inside the chase band
   * while the gap shrinks is a meeting engagement the duel owns,
   * never the march. Same vintage as the verdict above, so the gate
   * never disagrees with itself. Kite keeps the unextended gate -
   * this branch is the duel closing, never yielding.
   */
  def closeGate(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      val (open, why) = outerGate(unit, combat)
      if (open) return (true, why)

      // A closing duel needs a live designation: stale fog memories,
      // corpses and buildings never prove a meeting engagement, so
      // only a live visible foe past our reach counts as closing.
      val target = combat.target.filter(t => t.alive && t.visible)
      val closing = target.exists(t =>
        EngageAdvance.closesDesignated(
          beyondTiles = unit.pixelsToGetInRange(t) * Maff.inv32,
          chaseTiles = KiteProfiles.forUnit(unit).chaseTiles,
          closingTilesPerFrame = (t.speedApproaching(unit.pixel) + unit.speedApproaching(t.pixel)) * Maff.inv32))
      (closing, if (closing) why + " closingDesignated" else why)
    }

  /**
   * Duel worth (owner order, moved verbatim from the old shared gate):
   * a duel that bills more than the hull is a donation, never
   * pressure - three guns focus one hull down while eight split over
   * eight trade evenly. Joined packmates draw fire, so the verdict
   * reads the pack, never the lone hull. Buildings keep their own
   * doctrines (static pushes, sieges). Binds Close absolutely; Kite
   * answers it per hull through the kite verdict instead. The victim
   * is explicit: the charge bills the designated pick, the forced
   * attack bills the victim it closes - worth against any other hull
   * answers the wrong question.
   */
  def tradeWorth(unit: FriendlyUnitInfo, combat: Combat, target: Option[UnitInfo]): Boolean = {
      val profile = KiteProfiles.forUnit(unit)
      target.forall(t =>
        t.unitClass.isBuilding || TradeSense.worthDuel(
          myHp = unit.totalHealth.toDouble,
          targetHp = t.totalHealth.toDouble,
          myDps = unit.dpfOnNextHitAgainst(t),
          enemyDpsOnMe = unit.matchups.threats.view.filter(g =>
            g.likelyStillThere && g.visible && g.canAttack(unit) &&
              unit.pixelDistanceEdge(g) <= g.pixelRangeAgainst(unit) + profile.chaseTiles * 32.0)
            .map(_.dpfOnNextHitAgainst(unit)).sum,
          ourEngaged = 1 + unit.squad.map(_.units.count(o =>
            o.id != unit.id && o.alive && o.unitClass.isWarrior &&
              (o.matchups.engagedUpon ||
                o.pixelDistanceCenter(t.pixel) <= profile.chaseTiles * 32.0))).getOrElse(0)))
    }

  /**
   * Kite permission (owner order, 2DragUpg_v_3HydraUpg): the duel gate
   * plus the cooldown kite - a PvZ dragoon with a long-empty gun under
   * chase-band press may always yield, even out of reach with a
   * sleeping gun (the approach owns those frames, never the duel).
   * Same kernel the verdict reads, so the gate never vetoes what the
   * verdict orders. Close keeps the unextended gate below.
   */
  def kiteGate(unit: FriendlyUnitInfo, combat: Combat): (Boolean, String) = {
      val (open, why) = outerGate(unit, combat)
      if (open) return (true, why)

      val profile = KiteProfiles.forUnit(unit)
      val dragoon = KiteProfiles.asDragoon(profile)
      if ( ! Protoss.Dragoon(unit) || unit.cooldownLeft < dragoon.pvzKiteCooldownFrames) return (false, why)

      val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
      val scope = DuelScope.read(
        With.enemies.exists(_.isZerg),
        With.enemies.exists(_.isTerran),
        foeWarriors.exists(_.unitClass.isZerg),
        foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u)))
      val chasePx = profile.chaseTiles * 32.0
      val target = combat.target
      val yields = KiteVolley.yieldsCooldownGun(
        dragoon,
        isDragoon = true,
        scope.zergRules,
        unit.matchups.targetNearest.nonEmpty,
        unit.cooldownLeft,
        target.exists(Zerg.Scourge),
        target.exists(t => ! t.unitClass.isBuilding && unit.pixelRangeAgainst(t) < t.pixelRangeAgainst(unit)),
        fullyHealthy = KiteWounds.isFullyHealthy(unit.shieldWound, unit.hitPoints, unit.unitClass.maxHitPoints, dragoon.zergShieldWound),
        foeClose = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(_.likelyStillThere),
        unit.matchups.targetNearest.exists(_.unitClass.isBuilding),
        unit.matchups.threatsInPixels(chasePx).exists(t =>
          t.likelyStillThere && t.unitClass.melee &&
            ! FacingAway.dismissMelee(isMelee = true, FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(unit.pixel)))),
        unit.matchups.threatsInPixels(chasePx).exists(t =>
          t.likelyStillThere && Zerg.Hydralisk(t)),
        unit.matchups.threats.exists(t =>
          t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
            unit.pixelDistanceEdge(t) * Maff.inv32 <= profile.chaseTiles),
        unit.totalHealth)
      (yields, if (yields) why + " cooldownKite" else why)
    }

  /**
   * Helpless prey, unit-level read for the engage gate and the formation
   * break below: workers-only contacts, or a three-to-one local skim
   * from the forecast the dressing already trusts.
   */
  def preyDrive(unit: FriendlyUnitInfo): Boolean = {
    val targets = unit.matchups.targets
    val workersOnly = targets.nonEmpty && targets.forall(_.unitClass.isWorker)
    val (usSkim, foeSkim) = unit.combatForecast
      .map(battle => (battle.us.skimStrengthTotal, battle.enemy.skimStrengthTotal))
      .getOrElse((0.0, 0.0))

    PreyDrive.shouldHunt(workersOnly, usSkim, foeSkim)
  }

  /**
   * One-touch veto (owner order, watched game): below eighteen total HP
   * a zealot volley kills - a one-touch hull never plants the Shoot
   * phase, the kite owns the frame instead. One home for every plant
   * gate (volley stage, advance pre-read), same vintage as the duel's
   * snapshot: scope off the field, melee gap off live threats.
   */
  def oneTouchVeto(unit: FriendlyUnitInfo, target: Option[UnitInfo]): Boolean = {
    val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
    val scope = DuelScope.read(
      With.enemies.exists(_.isZerg),
      With.enemies.exists(_.isTerran),
      foeWarriors.exists(_.unitClass.isZerg),
      foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u)))
    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    val finisher = target.exists(t => KiteVolley.finisherKills(t.totalHealth, unit.damageOnNextHitAgainst(t)))

    ! finisher && KiteWounds.kitesOneTouch(scope.zergRules || scope.pvpRules, unit.totalHealth, unit.cooldownLeft, nearestMeleeTiles)
  }

  /**
   * Aiming volley (owner order, one vintage for the force, the march
   * and the aiming hold): a warrior with a loaded designated volley,
   * no one-touch veto and no contact the duel already owns holds its
   * approach instead of marching through the firing solution.
   */
  def aimingVolley(unit: FriendlyUnitInfo, combat: Combat): Boolean =
    unit.unitClass.isWarrior && ! combat.shouldRetreat &&
      VolleyHold.shouldVolley(retreating = false, unit.cooldownLeft, combat.designatedInRange) &&
      ! EngageAdvance.duelOwnsContact(combat.foeNearContact) &&
      ! oneTouchVeto(unit, combat.target)

  /**
   * Melee-static cover (owner order): a melee hull with masonry
   * hittable swings instead of repositioning - its only play against
   * buildings is contact. Read once here, never per leg.
   */
  def meleeStatic(unit: FriendlyUnitInfo, combat: Combat): Boolean =
    unit.unitClass.melee && ! combat.shouldRetreat && Maff.minBy(unit.matchups.targetsInRange)(
      _.pixelDistanceEdge(unit)).exists(_.unitClass.isBuilding)
}
