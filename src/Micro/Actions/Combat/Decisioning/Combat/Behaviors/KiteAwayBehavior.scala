package Micro.Actions.Combat.Decisioning

import Lifecycle.{Enemy, PerGame, With}
import Mathematics.Points.Pixel
import Mathematics.{Maff, WoundMargin}
import Micro.Actions.Combat.Decisioning.Kiting.{ClusterSafety, DragoonDuel, FacingAway, HoldToShoot, KiteEngine, KiteProfile, KiteProfiles, KiteYield, MaintainRangeFromYourTarget, SteadyGround, ZealotDuel}
import Micro.Actions.Combat.Maneuvering.FleeMineralClearance
import Micro.Agency.{Commander, OrderContinue}
import Micro.Coordination.Pushing.TrafficPriorities
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}
import Utilities.UnitFilters.{IsSlowling, IsSpeedling}

/**
 * Kite behavior (was CombatEngagement.kiteAway): wounded units yield ground
 * instead of dying in place. Runs before the dress line (withdrawing beats
 * dressing), only while an enemy presses within range plus margin and the
 * weapon still needs its cooldown. A committed chaser met with a ready gun
 * holds to shoot instead (HoldToShoot); turned-away melee never triggers
 * the retreat (FacingAway). Returns true when it moved or held the unit.
 */
object KiteAwayBehavior extends PerGame {

  /**
   * Kill-switch for the whole kite behavior (kept for experiments;
   * normal play leaves it on).
   *
   * Matchup scope table (owner order: group by race, never leak): every
   * hold below names which duel it answers for. PvP-only holds never
   * see a Zerg or Terran press (fresh shields, holdsFire, holdsVolley,
   * fresh loaded hulls, cooling allowance); PvZ-only holds never see a
   * mirror (zergFresh, gated by the non-mirror press below); shared
   * holds read no matchup at all (plant the loaded volley, dying volley,
   * absolute contact, healthy-and-nothing-close, hold-to-shoot, masonry).
   * The non-mirror press bypasses the mirror holds, never the shared
   * ones: a wounded or pressed dragoon still spends its loaded volley
   * first and still yields contact while near-dead. The early press
   * (chase-band melee on a cooling gun), the hydra press (closing
   * hydras on a wounded cooling gun) and the Terran press (closing guns
   * on a cooling gun) are PvZ/PvT-only - mirrors keep the contact rule.
   * Non-dragoons keep the old Terran stand-down outright.
   */
  var kiteEnabled: Boolean = true

  /** Held kite headings by unit: re-deriving every frame turns forever. */
  private val steadyHeadings = new scala.collection.mutable.HashMap[Int, (Double, Int)]()

  override def reset(): Unit = { steadyHeadings.clear() }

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
    // Fresh shields hold their ground in PvP (owner order): a dragoon
    // with at least 5 shields and no enemy melee inside 2.7 tiles has
    // nothing to kite from: concentrating volleys on one shared target
    // outweighs any ground the yield would buy, cooling or not - the
    // gun keeps firing through the stand instead of donating the duel
    // to footwork. A hull with 20+ shields holds even tighter: blades
    // inside the outer band but past 2.5 tiles are still too far to
    // carve, so the stand survives contact that never arrives.
    val meleeClose = unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.unitClass.melee &&
        unit.pixelDistanceEdge(t) <= 2.7 * 32.0)
    val meleeVeryClose = unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.unitClass.melee &&
        unit.pixelDistanceEdge(t) <= 2.5 * 32.0)
    // Matchup scoping (owner order): the no-kite refinements below are
    // PvP-only. Against Zerg the classic ladder decides, held only by
    // fresh shields. Terran never kites, period - the whole leg stands
    // down and the duel owns those frames instead (unvalidated so far;
    // ladder judges). Read up here: SteadyGround and the PvZ rule below
    // need it before the ladder.
    val enemyIsProtoss = With.enemies.exists(_.isProtoss)
    val enemyIsZerg = With.enemies.exists(_.isZerg)
    val enemyIsTerran = With.enemies.exists(_.isTerran)
    // Matchup reads the field, never the lobby alone (owner order,
    // ZealDrag_v_LingsHydra): UMS preplaces Zerg warriors under Terran
    // players and lists a Protoss race with no Protoss warriors - a
    // race-only read sees PvP while the duel is PvZ, so mirror holds
    // stand dragoons down while lings chew. The profile picker already
    // reads units; the gate agrees with it: Zerg if the lobby or the
    // field says Zerg, Protoss only if Protoss dragoons or blades stand
    // on it. Terran keeps the lobby read (no Terran warriors on this
    // map to confuse it).
    val foeWarriors = With.units.enemy.view.filter(u => u.alive && u.unitClass.isWarrior)
    val fieldZerg = foeWarriors.exists(_.unitClass.isZerg)
    val fieldProtoss = foeWarriors.exists(u => Protoss.Dragoon(u) || Protoss.Zealot(u))
    val matchupZerg = (enemyIsZerg || fieldZerg) && ! fieldProtoss
    val matchupProtoss = fieldProtoss
    // ShieldWound gates need shields to read: shieldless hulls (a
    // drafted Vulture, mind-controlled steel) always read zero, so the
    // refinements below would pin them standing forever. They keep the
    // classic ladder instead.
    val shielded = unit.unitClass.maxShields > 0
    val zergRules = matchupZerg
    val pvpRules = matchupProtoss
    val terranPure = enemyIsTerran && ! matchupProtoss && ! matchupZerg
    // PvZ dragoon rule (owner order): the swarm always draws the kite -
    // only a fully healthy hull with no melee inside two tiles holds the
    // line. The mirror holds below (SteadyGround, fresh shields) were
    // tuned for dragoon mirrors, never for lings on top.
    val meleeWithin2Tiles = unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.unitClass.melee &&
        unit.pixelDistanceEdge(t) * Maff.inv32 <= 2.0)
    val pvzKite = zergRules && Protoss.Dragoon(unit) &&
      KiteEngine.kitesZergDuel(unit.shieldWound, meleeWithin2Tiles)
    // Non-mirror press (owner order): PvZ and PvT dragoons kite on pressure
    // alone, never on wounds - the mirror fresh-holds below (SteadyGround,
    // zergFresh, fresh shields) are PvP-only. Wounded or melee-contacted
    // hulls always count; cooling hulls count closing blades (chase band),
    // closing hydras (PvZ), or closing guns (PvT). Loaded guns still belong
    // to the volley above; this only opens the door for cooling hulls.
    val cooling = ! dragoon.holdsForVolley(unit.cooldownLeft)
    val meleeChase = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).exists(t =>
      t.likelyStillThere && t.unitClass.melee &&
      ! FacingAway.dismissMelee(isMelee = true, FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(unit.pixel))))
    val gunsNear = unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
      unit.pixelDistanceEdge(t) * Maff.inv32 <= profile.chaseTiles)
    val hydraClosing = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).exists(t =>
      t.likelyStillThere && Zerg.Hydralisk(t))
    val coolingEarly = KiteEngine.pressesEarly(zergRules, cooling, meleeChase)
    val hydraPress = Protoss.Dragoon(unit) &&
      KiteEngine.fleesHydras(zergRules, unit.shieldPoints, unit.cooldownLeft, hydraClosing)
    val terranPress = Protoss.Dragoon(unit) &&
      KiteEngine.pressesTerran(terranPure, cooling, gunsNear)
    val pressExempt = pvzKite || (Protoss.Dragoon(unit) && (coolingEarly || terranPress)) || hydraPress
    if (Enemy.protoss() && ! Enemy.terran() && ! Enemy.zerg() &&
      Protoss.Dragoon(unit) &&
      ((unit.shieldPoints >= 5 && ! meleeClose) ||
        (unit.shieldPoints >= 20 && ! meleeVeryClose))) return false

    // Steady ground (owner order): fresh shields or a dragoon above its
    // pack's dragoon average never move backward - hide-away, contact
    // flight and the kite leg all stand down together. PvZ dragoons
    // skip it: the swarm always draws the kite (rule above).
    val dragoonMates = unit.squad.map(_.units).getOrElse(Seq(unit)).view.filter(m =>
      m.id != unit.id && m.alive && Protoss.Dragoon(m))
    if ( ! pressExempt && SteadyGround.standsFirm(
      profile,
      Protoss.Dragoon(unit),
      unit.shieldWound,
      unit.totalHealth,
      dragoonMates.map(_.totalHealth).sum,
      dragoonMates.size)) return false

    val nearest = unit.matchups.targetNearest
    if (nearest.isEmpty) return false
    // Absolute templar hide-away (owner order): a cooling dragoon with
    // templars pressing always yields - standing holds no volley an
    // unseen swing could land, and the chase prods below never outrun
    // blades they cannot see. Bypasses every gate below by construction.
    if (Protoss.Dragoon(unit) && dragoon.mustHideFromTemplar( 
      unit.cooldownLeft,
      unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).exists(t =>
        t.likelyStillThere && Protoss.DarkTemplar(t)))) {
      kiteAway(unit, combat, hasMeleeNearby = true, profile)

      return true
    }
    // Absolute contact rule (owner order): a cooling dragoon with blades
    // on top always yields - bypasses every gate below by construction.
    // Loaded guns never reach it (their cooldown sits below the bar).
    if (Protoss.Dragoon(unit) && dragoon.mustFleeContact( 
      unit.cooldownLeft,
      unit.matchups.threatsInPixels(dragoon.contactRadiusTiles * 32.0).exists(t =>
        t.likelyStillThere && t.unitClass.melee),
      unit.totalHealth)) {
      kiteAway(unit, combat, hasMeleeNearby = true, profile)

      return true
    }
    // Matchup scoping, continued: pure-Terran non-dragoons keep the old
    // stand-down - only dragoons kite Terran (owner order), everything
    // else runs the ladder untouched below.
    if (terranPure && ! Protoss.Dragoon(unit)) return false
    // Fresh, loaded and clear hulls hold their fire instead of kiting:
    // the kite donated the shooting on the ZealDrag mirror, so a hull
    // with the gun inside its window, enough hull to trade, and nothing
    // in contact never enters the kite decision at all. PvP-only. A lone
    // blade chase is the exception: with no guns nearby the duel is
    // free, so a fresh hull yields before contact instead of after the
    // first hit - the contact kite below owns those frames instead.
    // Lone blades press differently depending on ranged company: with no
    // guns inside the chase radius the duel is free, so a fresh hull
    // yields before contact instead of after the first hit - the contact
    // kite below owns those frames instead. Guns nearby keep the mirror
    // discipline: every tile yielded is paid for in volleys.
    val contactClose = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(_.likelyStillThere)
    // Reach reads, measured once so every leg below agrees: the nearest
    // blade in tiles, and the gun's edge inside its own reach.
    val edgeTiles = unit.pixelRangeMax * Maff.inv32 - profile.kiteEdgeTiles
    val nearTiles = Maff.minBy(
      unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      t => unit.pixelDistanceEdge(t))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    if (pvpRules && shielded && dragoon.holdsFire( unit.cooldownLeft, unit.hitPoints, contactClose) && (gunsNear || ! meleeChase)) return false
    // Cooling-but-healthy hulls hold their volleys in range (owner
    // order): a long cooldown still to wait with enough hull to tank
    // it plants instead of yielding - the wait buys no ground worth
    // the walk-back. PvP-scoped like its fresh-loaded sibling; Zerg
    // keeps the classic ladder.
    if (pvpRules && dragoon.holdsVolley( unit.cooldownLeft, unit.totalHealth) && unit.matchups.targetsInRange.nonEmpty) return false
    // Shared margin read (plant and gate agree by construction): live
    // threats only, turned-away melee dismissed. A blade pressing any
    // mate carves a planted hull, so the plant holds volleys against
    // guns alone - never where melee presses the pack.
    val squadUnits = unit.squad.map(_.units).getOrElse(Seq(unit))
    val marginPixels = profile.enemyMarginTiles * 32.0
    def inMargin(u: FriendlyUnitInfo) =
      u.matchups.threatsInPixels(marginPixels).filter(t =>
        t.likelyStillThere &&
        ! FacingAway.dismissMelee(t.unitClass.melee,
          FacingAway.showingBack(t.angleRadians, t.pixel.radiansTo(u.pixel))))
    val enemyInMargin = squadUnits.exists(u => inMargin(u).nonEmpty)
    val hasMeleeNearby = squadUnits.exists(u => inMargin(u).exists(_.unitClass.melee))
    // Loaded-enough hulls plant the volley instead of entering the kite
    // decision at all: with something hittable inside our reach and the
    // gun inside its window, holding outdamages any ground the yield
    // would buy. Near-dead hulls never plant - only yield. Without guns
    // nearby the plant needs the edge: standing in contact donates the
    // swing for a volley the next cycle fires from range for free.
    val atEdge = profile.holdsTheEdge( nearTiles, edgeTiles)
    if (dragoon.shouldPlant( unit.cooldownLeft, unit.matchups.targetsInRange.nonEmpty, unit.shieldPoints, unit.unitClass.maxShields, hasMeleeNearby) &&
      dragoon.holdsShot( unit.totalHealth, nearTiles) &&
      dragoon.plantsFromEdge( unit.totalHealth, nearTiles, atEdge) &&
      (gunsNear || atEdge)) {
      plantVolley(unit)

      return true
    }

    // Dying volley first (owner order: shoot every cycle): a near-dead
    // hull with a loaded gun and something hittable spends the shot
    // before running - kiting far past a loaded volley donates the only
    // damage it will ever deal. The escape resumes once the gun cools.
    // Never into contact (owner order, 1DragWounded): a blade already
    // inside the floor carves the hull mid-volley. Answers through the
    // shared volley verdict, like every other leg.
    if (dragoon.isNearDead( unit.shieldPoints, unit.unitClass.maxShields) &&
      dragoon.holdsShot( unit.totalHealth, nearTiles) &&
      dragoon.plantsFromEdge( unit.totalHealth, nearTiles, profile.holdsTheEdge( nearTiles, edgeTiles)) &&
      VolleyDiscipline.shouldVolley(retreating = false, unit.cooldownLeft, unit.matchups.targetsInRange.nonEmpty)) {
      plantVolley(unit)

      return true
    }

    // Rim hold (owner order, ZealDrag_v_LingsHydra): a cooling PvZ
    // dragoon whose designated victim sits inside its own reach holds
    // the firing position instead of yielding it - past the rim the
    // yielded ground buys no safety, only a walk back into the same
    // shot. Holds only with no melee inside the rim band, a hull sturdy
    // enough to tank or nothing reaching it even with the bonus, and
    // the victim truly in range. Near-dead flight, contact legs and
    // loaded volleys own their frames untouched above and below.
    val meleeWithinRim = unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.unitClass.melee &&
        unit.pixelDistanceEdge(t) * Maff.inv32 <= dragoon.rimMeleeTiles)
    val nothingReachesWithBonus = ! unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.canAttackWithBonus(dragoon.rimBonusTiles, unit))
    val victimInRange = combat.target.exists(t =>
      unit.inRangeToAttack(t) && VolleyDiscipline.geometricallyInRange(unit.pixelDistanceEdge(t), unit.pixelRangeAgainst(t)))
    if (Protoss.Dragoon(unit) && KiteEngine.holdsRim(
      dragoon, zergRules, meleeWithinRim, unit.totalHealth, nothingReachesWithBonus, victimInRange)) {
      unit.agent.act("RimHold")
      unit.agent.decision.set(unit.pixel)
      Commander.hold(unit)

      return true
    }

    // Owner order (kite while cooling, hold the volley and the edge):
    // melee pressing a ranged hull inside our reach means distance is
    // life - but a gun about to speak holds its volley, and a hull
    // already at the edge holds its ground instead of donating it.
    // Near-dead hulls keep their own flight below; guns alone keep the
    // old ladder; Terran never kites above. Zerg fresh hulls keep
    // their classic hold. A lone blade with no guns nearby presses
    // from the chase radius instead of the margin: the duel is free, so
    // the kite starts before contact instead of after the first hit.
    // The press is personal (owner order, Drag_v_LingsUpg): a pack-wide
    // margin drafted far hulls with loaded guns into plants they could
    // not shoot - HoldPosition with nothing in range, frozen for the
    // whole duel while the pack brawled without them. Only a press on
    // this hull enters the kite decision; far hulls decline and walk to
    // the fight through Close instead.
    val meleeNear = inMargin(unit).exists(_.unitClass.melee)
    // meleePressing reads the press computed above (chase-band melee,
    // closing hydras, closing Terran guns): the same verdict gates the
    // block below and the fresh-hold bypasses above, so the ladder and
    // the block never disagree about who presses.
    val meleePressing = ! unit.unitClass.melee && (meleeNear || (! gunsNear && meleeChase) || coolingEarly || hydraPress || terranPress)
    val zergFresh = zergRules && shielded && unit.shieldWound <= profile.zergShieldWound && ! pressExempt
    if ((pvpRules || zergRules || terranPure) && ! zergFresh && meleePressing &&
      ! dragoon.isNearDead( unit.shieldPoints, unit.unitClass.maxShields)) {
      // Loaded volleys plant - without guns nearby only at the edge: a
      // marginal plant donates the swing for a shot the next cycle fires
      // from range for free. The edge plant stands regardless: past the
      // edge the contact cannot reach.
      // Edge plants shoot; anywhere else a loaded gun with no guns around
      // kites first and shoots from the edge instead of trading contact.
      // Holding through the cooldown lets the chaser walk into contact
      // for free, so the walk-back owns cooling frames and the edge owns
      // only the shot itself.
      val edge = profile.holdsTheEdge( nearTiles, edgeTiles)
      val loadedVolley = dragoon.holdsForVolley( unit.cooldownLeft)
      // No outrunning the presser: a blade as fast or faster catches
      // every yield, so the walk donates the ground for nothing - plant
      // the loaded volley and trade instead. Slower blades are kited
      // to the edge and shot for free as before.
      val fastestBlade = unit.matchups.threatsInPixels(profile.chaseTiles * 32.0).view
        .filter(t => t.likelyStillThere && t.unitClass.melee)
        .map(_.topSpeed).foldLeft(0.0)(_ max _)
      // A plant without a hittable is sleep, not a volley: HoldPosition
      // with nothing in range never fires, so edge-dancing blades freeze
      // the hull for the whole duel (owner order, Drag_v_LingsUpg: two
      // dragoons stood 1900 frames silent at the edge). The hull yields
      // instead and plants the shot once they walk into reach.
      val hasHittable = unit.matchups.targetsInRange.nonEmpty
      // Bleeding hulls hold their loaded volleys for the edge: without it
      // the volley costs contact, and contact kills a hull this hurt.
      if (hasHittable && dragoon.holdsShot( unit.totalHealth, nearTiles) && dragoon.plantsFromEdge( unit.totalHealth, nearTiles, edge) && ((edge && (gunsNear || loadedVolley)) || (gunsNear && loadedVolley) ||
        (loadedVolley && KiteEngine.shouldTradeContact(unit.topSpeed, fastestBlade)))) {
        plantVolley(unit)

        return true
      }

      kiteAway(unit, combat, hasMeleeNearby = true, profile)

      return true
    }

    if ( ! shouldKite(unit, enemyInMargin, hasMeleeNearby, pvpRules, zergRules, shielded, profile, pvzKite)) return false
    // Bleeding hulls never hold-to-shoot into blades (owner order,
    // 1DragWounded): the free shot is not free when the swing lands
    // first - they kite and let the edge plants take safe shots.
    if (dragoon.holdsShot( unit.totalHealth, nearTiles) && dragoon.plantsFromEdge( unit.totalHealth, nearTiles, profile.holdsTheEdge( nearTiles, edgeTiles)) && holdToShoot(unit, combat)) return true
    // Masonry never chases: kiting away from a building anchor donates
    // DPS and time for nothing, so a building anchor holds instead of
    // yielding. Hold-to-shoot above is untouched: a free shot at a
    // pressing chaser is still taken.
    if (KiteEngine.holdAgainstBuildings(nearest.exists(_.unitClass.isBuilding))) return false

    kiteAway(unit, combat, hasMeleeNearby, profile)

    true
  }

  private def kitable(unit: FriendlyUnitInfo, profile: KiteProfile): Boolean = {
    val zealot = KiteProfiles.asZealot(profile)
    if (unit.unitClass.melee && ! unit.isAny(Protoss.Zealot, Protoss.Archon)) return false
    // Healthy blades never kite like ranged (owner order, 4+3 grind):
    // a blade with hit points to trade stands and brawls; only
    // bleeding blades yield. A swing nearly over also holds - kiting
    // away from a loaded swing donates it for nothing.
    if (unit.unitClass.melee && zealot.holdsMeleeGround( unit.totalHealth, unit.cooldownLeft)) return false
    // Blades need no formation to yield (KiteEngine.requiresFormation):
    // melee never holds dress slots, so the gate would only strand blades
    // on formation-less maps. Ranged hulls keep it - their kite is a
    // dress-line maneuver.
    if (KiteEngine.requiresFormation(unit.unitClass.melee) && unit.formationEngage.isEmpty) return false

    true
  }

  private def shouldKite(unit: FriendlyUnitInfo, enemyInMargin: Boolean, hasMeleeNearby: Boolean, pvpRules: Boolean, zergRules: Boolean, shielded: Boolean, profile: KiteProfile, pvzKite: Boolean): Boolean = {
    val dragoon = KiteProfiles.asDragoon(profile)
    if (unit.unitClass.melee) return shouldKiteMelee(unit, pvpRules, zergRules, shielded, KiteProfiles.asZealot(profile))

    // Healthy hulls with nothing close hold the line: full shields and
    // no live threat inside two tiles means no reason to yield ground,
    // even if a squad mate's margin is hot (owner order). Ranged only;
    // melee answers through the pack gate below.
    if (unit.unitClass.maxShields > 0 && unit.shieldWound == 0 &&
      ! unit.matchups.threatsInPixels(64.0).exists(_.likelyStillThere)) return false

    // Zerg fresh hulls hold: the classic ladder below owns the rest.
    // PvZ dragoons skip it: the swarm always draws the kite (rule in
    // run), only whole hulls without melee hold - decided above.
    if (zergRules && shielded && unit.shieldWound <= dragoon.zergShieldWound && ! pvzKite) return false

    // Fresh hulls hold their loaded volleys, contact or not: at or below
    // the fresh wound the gun outweighs the yield, so a loaded gun never
    // yields without real shield damage AND blades in contact. A cooling
    // gun holds no volley - standing through the cooldown donates the
    // contact for nothing, so only a loaded gun may hold. PvP-only, and
    // only where shields exist to read: other matchups run the ladder
    // untouched.
    if (pvpRules && shielded) {
      val meleeClose = unit.matchups.threatsInPixels(dragoon.kiteContactTiles * 32.0).exists(t =>
        t.likelyStillThere && t.unitClass.melee)
      if ( ! dragoon.shouldKite( unit.shieldWound, meleeClose) && dragoon.holdsForVolley( unit.cooldownLeft)) return false
    }

    // Near-dead hulls kite on melee contact alone: collapsed shields with
    // blades on top mean the next volley kills, so the wound ladder below
    // never gets to hold them for shots they never live to fire. Guns
    // alone cannot be outrun, so the hull holds its last volleys instead.
    if (dragoon.shouldFleeNearDead( unit.shieldPoints, unit.unitClass.maxShields, enemyInMargin, hasMeleeNearby)) return true
    // PvP cooling allowance (owner order): 18+ frames of wait with the
    // enemy pressing means kite, wound or not. Loaded volleys, plants
    // and fresh shields decided above; this owns only cooling hulls
    // past them, never a loaded gun and never a fresh one.
    if (dragoon.kitesWhileCooling( pvpRules, unit.cooldownLeft, enemyInMargin)) return true
    if ( ! dragoon.shouldRetreatRanged( unit.totalHealth, unit.cooldownLeft, enemyInMargin, hasMeleeNearby)) return false

    true
  }

  /**
   * Melee kite gate (thin seam over the pure kernel): maintain-range
   * first (blades stick close to everything but lings), the kernel's
   * terms second - nearby lings, a superior zealot pack, or a dying
   * hull still swinging at melee. Anything else stands.
   */
  private def shouldKiteMelee(unit: FriendlyUnitInfo, pvpRules: Boolean, zergRules: Boolean, shielded: Boolean, profile: KiteProfile): Boolean = {
    val zealot = KiteProfiles.asZealot(profile)
    // Zerg fresh hulls hold: the classic ladder below owns the rest.
    if (zergRules && shielded && unit.shieldWound <= zealot.zergShieldWound) return false

    val marginPixels = zealot.enemyMarginTiles * 32
    // Live blades only: ghost zealots must not inflate the pack count.
    val liveMargin = unit.matchups.threatsInPixels(marginPixels).filter(_.likelyStillThere)
    // Maintain range (owner order): blades stick close to everything but
    // lings - ranged pressers are chased down, never yielded to. The
    // only yield a zealot ever makes is the ling surround.
    val foeIsLing = liveMargin.exists(t => IsSlowling(t) || IsSpeedling(t))
    if ( ! MaintainRangeFromYourTarget.mayYield(
      MaintainRangeFromYourTarget.stance(isDragoon = false, foeIsLing))) return false
    if (pvpRules) {
      // Do NOT gate melee kiting on nearby guns (measured 2026-11-24):
      // the kernel below only yields cooling blades, so a guns-nearby
      // veto forces cooling hulls to stand under fire dealing nothing.
      // Standing loaded blades already hold through the fresh-hold and
      // calm gates above. Re-add only with proof that standing cooling
      // blades out-damage kiting ones.

      // Calm healthy-enough blades hold: not hit in forty frames with
      // 41+ HP means no pressure worth yielding to - stand and swing.
      if (zealot.holdsWhenCalm( With.framesSince(unit.lastFrameTakingDamage), unit.totalHealth)) return false

      // Pack-average hold: blades whose mates average less HP hold the
      // frame instead of kiting - the healthier hull stands while the
      // pack chews together.
      val packMates = unit.matchups.allies.view.filter(a =>
        a.alive && Protoss.Zealot(a) && a.id != unit.id && unit.pixelDistanceEdge(a) <= zealot.packMateTiles * 32.0)
      if (KiteEngine.standsWithWeakerPack(packMates.map(_.totalHealth).sum, packMates.size, unit.totalHealth)) return false
    }

    val foeZealots = liveMargin.count(Protoss.Zealot)
    val mates = unit.matchups.allies.count(a =>
      a.alive && a.unitClass.isWarrior && a.pixelDistanceEdge(unit) <= marginPixels)

    zealot.shouldRetreatMelee( 
      totalHp = unit.totalHealth,
      coolingDown = unit.cooldownLeft > 0,
      hasSlowLingNearby = liveMargin.exists(IsSlowling),
      hasSpeedlingNearby = liveMargin.exists(IsSpeedling),
      packIntact = Maff.minBy(unit.matchups.allies.view.filter(a =>
        a.alive && Protoss.Zealot(a) && a.id != unit.id))(_.pixelDistanceCenter(unit.pixel))
        .exists(mate => unit.pixelDistanceCenter(mate.pixel) * Maff.inv32 <= zealot.packKiteTiles),
      outnumberedByZealots = foeZealots > mates + 1,
      attackingMelee = unit.matchups.targetNearest.exists(_.unitClass.melee))
  }

  // Hold-to-shoot: a committed chaser met with a ready gun is a free shot,
  // not a reason to yield ground. Fires only when we'd otherwise kite, and
  // never steals another duel's target: the chaser must be ours or none.
  // Vultures duel on their own rule: nearly-ready guns fire in range, and
  // head-on sprinters meet the shot at bonus reach - kiting a Vulture
  // donates the exact distance its speed wants.
  private def holdingShot(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    // Live chasers only: holding against a fogged ghost stands the hull
    // down for nothing while the real presser walks in for free.
    val chaser = Maff.minBy(unit.matchups.threats.view.filter(_.likelyStillThere))(_.pixelDistanceEdge(unit))
    chaser.exists(c => combat.target.forall(_.id == c.id) && holdsAgainst(unit, c))
  }

  private def holdsAgainst(unit: FriendlyUnitInfo, chaser: UnitInfo): Boolean = {
    if (Terran.Vulture(chaser)) {
      // Our reach, never the chaser's: at 4-5 tiles a Dragoon cannot
      // reply to a Vulture, so measuring "in range" against the
      // Vulture's five tiles pins a hold with a silent gun - the unit
      // stands inside enemy range instead of kiting. Potshot reads the
      // same duel off our range; the hold must agree with it.
      HoldToShoot.shouldStandVsVulture(
        unit.pixelDistanceEdge(chaser),
        unit.pixelRangeAgainst(chaser),
        unit.cooldownLeft,
        With.latency.latencyFrames,
        chaser.speedApproaching(unit.pixel),
        FacingAway.facingUs(chaser.angleRadians, chaser.pixel.radiansTo(unit.pixel)))
    } else {
      HoldToShoot.shouldStand(
        unit.pixelDistanceEdge(chaser),
        HoldToShoot.effectiveRange(chaser.pixelRangeAgainst(unit), chaser.topSpeed, windupFrames = 0, unit.topSpeed * unit.unitClass.accelerationFrames / 2.0),
        unit.cooldownLeft,
        With.latency.latencyFrames,
        chaser.speedApproaching(unit.pixel),
        HoldToShoot.holdMarginFrames)
    }
  }

  private def holdToShoot(unit: FriendlyUnitInfo, combat: Combat): Boolean = {
    if ( ! holdingShot(unit, combat)) return false

    unit.agent.act("HoldToShoot")
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)

    true
  }

  private def plantVolley(unit: FriendlyUnitInfo): Unit = {
    unit.agent.act("KiteHold")
    unit.agent.decision.set(unit.pixel)
    Commander.hold(unit)
  }

  /**
   * Contact floor (owner order, 1Drag_v_1Zeal post-mortem): under blades
   * the yield never drops below the paced step. A fresh wound want is
   * ~zero, and a zero step is standing - the paced step keeps the hull
   * ahead of the chase while still landing every cooldown cycle.
   */
  private def contactYield(unit: FriendlyUnitInfo, woundWant: Double, profile: KiteProfile): Double = {
    val dragoon = KiteProfiles.asDragoon(profile)
    val meleeContact = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(t =>
      t.likelyStillThere && t.unitClass.melee)
    // Walk-back inside the cooldown, wound-independent: the paced cap
    // takes min() with the wound want, so a fresh hull paces zero and
    // the floor below it lifts nothing. Contact needs the raw walk-back
    // (shoot every cycle, spend cooling frames on distance), floored by
    // the wound want above it, never capped by it.
    val walkback = Math.max(0, unit.cooldownLeft - (With.latency.latencyFrames + 2)) * unit.topSpeed
    if (meleeContact) KiteEngine.contactYield(woundWant, walkback) else woundWant
  }

  /**
   * Edge-capped contact step (owner order: never walk out of range):
   * the contact floor can overshoot the gun's own reach, so the step
   * stops at max range minus the edge margin instead. A hull already
   * there holds (the gate above), so this only trims the stride.
   */
  private def edgedYield(unit: FriendlyUnitInfo, woundWant: Double, profile: KiteProfile): Double = {
    val foe = unit.matchups.targetNearest.get
    KiteEngine.edgeCappedYield(
      contactYield(unit, woundWant, profile),
      unit.pixelDistanceEdge(foe) * Maff.inv32,
      unit.pixelRangeMax * Maff.inv32,
      profile.kiteEdgeTiles)
  }

  private def kiteAway(unit: FriendlyUnitInfo, combat: Combat, hasMeleeNearby: Boolean, profile: KiteProfile): Unit = {
    val dragoon = KiteProfiles.asDragoon(profile)
    unit.agent.act("KiteAway")
    // A commanded withdrawal is not stuckness: the stuck detector reads
    // a loaded, in-range, non-firing gun as failure and would stop the
    // hull mid-kite - exactly the stutter that lets chasers close for
    // free. Withholding fire on purpose is the doctrine, not a stall.
    unit.resetSticking()
    // Yield from the feet, never from the pin: a static formation slot
    // brakes the fallback every stride (arrive, guard, re-issue), and
    // the stutter lets chasers close for free - the loss pattern on
    // lone duels. A receding anchor never arrives, so the hull cruises
    // instead of stopping; the dress leg reclaims it when the gate
    // closes, so the line still gets its hull back.
    val anchor = unit.pixel
    // Only yield what the cooldown forces against guns alone: the step
    // never exceeds the walk-back inside the remaining cooldown, so the
    // return trip stops eating the next volley. Any blade pressure on
    // the pack keeps the full wound want instead - in a mixed furball
    // the short step optimizes the ranged sub-duel but donates blade
    // contact, and distance is life against contact. Melee on top of a
    // near-dead hull goes far instead - blades carve what stands, and
    // the wound want understates the exit a dying hull needs.
    val woundWant = WoundMargin(0.0, dragoon.maxOffsetTiles).pixels(unit.woundPercent())
    val meleeNear = unit.matchups.threatsInPixels(dragoon.enemyMarginTiles * 32.0).exists(t => t.likelyStillThere && t.unitClass.melee)
    val nearDeadFar = dragoon.isNearDead( unit.shieldPoints, unit.unitClass.maxShields) && meleeNear
    // Flee-first (owner order, 1DragWounded): a bleeding hull with melee
    // inside the chase runs far instead of edging to zero - the edge cap
    // assumes a hull that can afford the trade, and a dying hull cannot.
    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    // Fleeing hulls cruise instead of re-aiming every frame: without a
    // held heading the duel band (outside contact, inside the chase)
    // re-derives the course off the jittering chaser and never reaches
    // top speed - exactly where a dying hull needs it most. Same
    // exclusion as the mirror: guns keep their twitch, near-dead keeps
    // its far flight.
    val fleeFirst = dragoon.fleesFirst( unit.totalHealth, nearestMeleeTiles)
    val runFar = nearDeadFar || fleeFirst
    // Escape clearance (owner order): a dying dragoon wedged in its own
    // pack cannot slip out - mates stacked inside half a tile make room
    // through the traffic system instead of standing on the escape.
    // Bump priority: the hull is already leaving, so the pack yields the
    // corridor (boarding preempts the same way). Dragoons only for now;
    // blades want the ball, not the gap.
    if (Protoss.Dragoon(unit) && runFar) {
      val boxedMates = unit.matchups.allies.count(a => a.friendly.exists(f =>
        f.alive && f.id != unit.id && ! f.flying && f.unitClass.isWarrior && f.pixelDistanceEdge(unit) <= 0.5 * 32.0))
      if (KiteEngine.clearsEscape(unit.shieldPoints, boxedMates)) {
        Commander.pushAway(unit, unit.pixel, TrafficPriorities.Bump)
      }
    }
    // No guns nearby, blades on top: a loaded hull still steps out
    // instead of planting into the swing - the gap reopens and the next
    // volley fires from range for free. Guns nearby keep the mirror
    // discipline: every tile yielded is paid for in volleys.
    val gunsNear = unit.matchups.threats.exists(t =>
      t.likelyStillThere && t.canAttack(unit) && ! t.unitClass.melee &&
      unit.pixelDistanceEdge(t) * Maff.inv32 <= dragoon.chaseTiles)
    val meleeContact = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(t => t.likelyStillThere && t.unitClass.melee)
    val offsetPixels = if (runFar) dragoon.nearDeadTiles * 32.0
      else if (hasMeleeNearby) {
        val edged = edgedYield(unit, woundWant, profile)
        if (! gunsNear && meleeContact) KiteEngine.escapeYield(edged, dragoon.meleeEscapeTiles) else edged
      }
      else KiteYield.offsetPixels(woundWant, unit.cooldownLeft, unit.topSpeed, With.latency.latencyFrames + 2)
    val away = anchor.project(unit.matchups.targetNearest.get.pixel, -offsetPixels).walkablePixel
    // The leash stays in the gun-free duel too: dragging the pack into a
    // gunfight breaks the focus the leash exists to keep. Committed
    // strides cruise instead of braking into every hop: short steps reset
    // acceleration faster than the gap opens, so the yield strides past
    // its point along the same ray and the direction still comes from
    // the duel.
    val leashedAway = if (gunsNear) away else leashed(unit, unit.matchups.targetNearest.get, away, profile)
    // Committed strides cruise instead of braking into every hop, but
    // only where no guns watch: the mirror paces its volleys inside its
    // own reach, and dying hulls keep their far flight.
    val committed =
      if ( ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar) {
        val far = unit.pixel.project(leashedAway, dragoon.packBandTiles * 32.0)
        if (far.walkable) far else leashedAway.walkablePixel
      } else leashedAway
    // Steady the course: re-deriving the heading every frame from a
    // jittering chaser turns forever instead of cruising, so a held
    // heading stands until it lapses or the duel turns past the cone.
    // Lone blades only: the mirror stays twitchy on purpose. New games
    // restart the frame counter, which releases every hold.
    val freshHeading = unit.pixel.radiansTo(committed)
    val steadied = steadyHeadings.get(unit.id) match {
      case Some((held, heldFrame)) if ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar &&
        ! dragoon.shouldRefreshHeading( heldFrame, With.frame) &&
        KiteEngine.holdsHeading(freshHeading, held, OrderContinue.headingConeRadians) =>
        unit.pixel.radiateRadians(held, dragoon.packBandTiles * 32.0).walkablePixel
      case _ =>
        if ( ! gunsNear && (hasMeleeNearby || fleeFirst) && ! nearDeadFar) steadyHeadings(unit.id) = (freshHeading, With.frame)
        committed
    }
    unit.agent.decision.set(clearFleeSpot(unit, steadied))
    // Contact kites interrupt the firing solution explicitly: a standing
    // attack order on a live in-range target vetoes every move, so the
    // gate-proven yield (cooling hull, blades on top) would pose forever
    // behind its own volley. Loaded guns never reach this leg, so the
    // interrupt spends no volleys - it only spends cooling frames.
    // Tight deadband (owner order, 1DragWounded): the continuing-order
    // dedup would otherwise cruise on a stale point while the presser
    // closes the gap for free - kiting re-aims every step.
    if (meleeContact) Commander.moveOverriding(unit)
    else combat.maneuvers.move(32.0)
  }

  /**
   * Resource-clear flee spot (owner order): large hulls wedge between
   * fields and die there, so a flee point inside the knob rings slides
   * onto the ring along the away-ray - the duel's direction survives,
   * only the distance grows. The wide geyser ring strides past it to
   * the far side instead of hugging it. The net covers the widest ring
   * (tilesInRadius, never adjacent9 - a narrow net starves the veto).
   * Deterministic per frame (a settled spot projects onto itself), so
   * the dedup holds the order instead of flapping.
   */
  private def clearFleeSpot(unit: FriendlyUnitInfo, spot: Pixel): Pixel = {
    if ( ! FleeMineralClearance.applies(unit.unitClass.size == ProxyBwapi.Size.Large, unit.flying)) return spot

    val nearby = spot.tile.tilesInRadius(FleeMineralClearance.lookupRadiusTiles).view.flatMap(_.units).toSeq
    val minerals = nearby.filter(_.unitClass.isMinerals).map(_.pixel)
    val geysers = nearby.filter(_.unitClass.isGas).map(_.pixel)
    if (FleeMineralClearance.clearOfResources(spot, minerals, geysers)) return spot

    FleeMineralClearance.pushClear(spot, minerals, geysers).walkablePixel
  }

  /**
   * Pack leash (owner order): a kiter that ran more than six tiles from
   * its nearest friendly warrior steers back toward the pack instead of
   * across the map - but never closer to the chaser than it stands, and
   * never on a heading that turns it back into the chase. No warriors
   * out, no leash: a lone hull kites free. Near-dead hulls keep their
   * far flight instead of dying among friends. The return lands on the
   * six-tile ring, never at the friend's feet: the yield keeps its
   * distance while the pack stays in sharing range.
   */
  private def leashed(unit: FriendlyUnitInfo, foe: UnitInfo, away: Mathematics.Points.Pixel, profile: KiteProfile): Mathematics.Points.Pixel = {
    val dragoon = KiteProfiles.asDragoon(profile)
    if (dragoon.isNearDead( unit.shieldPoints, unit.unitClass.maxShields)) return away

    Maff.minBy(unit.matchups.allies.view.filter(a =>
      a.alive && a.id != unit.id && a.unitClass.isWarrior))(unit.pixelDistanceEdge(_))
      .filter(f => KiteEngine.shouldLeash(
        unit.pixelDistanceEdge(f) * Maff.inv32,
        dragoon.packBandTiles,
        f.pixelDistanceEdge(foe),
        unit.pixelDistanceEdge(foe),
        KiteEngine.alignedAway(unit.pixel, f.pixel, foe.pixel)))
      .map(f => {
        val over = f.pixel.pixelDistance(away) - dragoon.packBandTiles * 32.0
        if (over <= 0) away else away.project(f.pixel, over).walkablePixel
      })
      .getOrElse(away)
  }

  // Static standoff: an idle unit standing inside a defensive building's
  // reach while the cluster takes fire steps out to range + margin + bonus
  // instead of absorbing hits. Fighting units (targets in range) and
  // committed pushes (shouldFight) are untouched; the attack window lapses
  // once fire stops, so the squad resumes on its own (hysteresis).
  private def staticStandoff(unit: FriendlyUnitInfo, combat: Combat, profile: KiteProfile): Boolean = {
    if ( ! standoffHot(unit)) return false

    val threat = Maff.minBy(unit.matchups.threats.filter(_.unitClass.isStaticDefense))(_.pixelDistanceEdge(unit))
    if (threat.isEmpty) return false

    val gap = standoffGap(unit, threat.get, profile)
    if (gap <= 0) return false

    stepOut(unit, combat, threat.get, gap)

    true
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
    unit.agent.act("StaticStandoff")
    unit.agent.decision.set(unit.pixel.project(threat.pixel, -gap).walkablePixel)
    combat.maneuvers.move()
  }
}
