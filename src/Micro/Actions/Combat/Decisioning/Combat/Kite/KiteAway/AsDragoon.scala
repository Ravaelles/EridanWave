package Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway

import Lifecycle.With
import Mathematics.{Maff, Points, WoundMargin}
import Micro.Actions.Combat.Decisioning.Combat.Combat
import Micro.Actions.Combat.Decisioning.Kiting.{KiteAwayAsDragoon, KiteEscape, KitePress, KiteProfile, KiteProfiles, KiteYield}
import Micro.Agency.Commander
import Micro.Actions.UnitDecision
import Micro.Coordination.Pushing.{DragoonMakeRoom, TrafficPriorities}
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

/**
 * Dragoon withdrawal leg (owner order, one reason per unit): the
 * yielding half of the kite - how far, and the order that spends it.
 * Where to step lives in Place; this leg only decides the stride and
 * issues it. Zealots ride the same leg through their profile; the
 * verdict above already chose the dance.
 */
object AsDragoon extends Micro.Actions.BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean =
    unit.canMove && (! unit.unitClass.melee || unit.isAny(Protoss.Zealot, Protoss.Archon))
  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)
  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)
  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /**
   * Contact floor (owner order, 1Drag_v_1Zeal post-mortem): under blades
   * the yield never drops below the paced step. A fresh wound want is
   * ~zero, and a zero step is standing - the paced step keeps the hull
   * ahead of the chase while still landing every cooldown cycle.
   */
  def contactYield(unit: FriendlyUnitInfo, woundWant: Double, profile: KiteProfile): Double = {
    val dragoon = KiteProfiles.asDragoon(profile)
    val meleeContact = unit.matchups.threatsInPixels(dragoon.holdContactTiles * 32.0).exists(t =>
      t.likelyStillThere && t.unitClass.melee)
    // Walk-back inside the cooldown, wound-independent: the paced cap
    // takes min() with the wound want, so a fresh hull paces zero and
    // the floor below it lifts nothing. Contact needs the raw walk-back
    // (shoot every cycle, spend cooling frames on distance), floored by
    // the wound want above it, never capped by it.
    val walkback = KiteEscape.walkbackPixels(unit.cooldownLeft, unit.topSpeed, With.latency.latencyFrames)
    if (meleeContact) KiteEscape.contactYield(woundWant, walkback) else woundWant
  }

  /**
   * Edge-capped contact step (owner order: never walk out of range):
   * the contact floor can overshoot the gun's own reach, so the step
   * stops at max range minus the edge margin instead. A hull already
   * there holds (the gate above), so this only trims the stride.
   */
  def edgedYield(unit: FriendlyUnitInfo, woundWant: Double, profile: KiteProfile): Double = {
    val foe = unit.matchups.targetNearest.get
    KiteEscape.edgeCappedYield(
      contactYield(unit, woundWant, profile),
      unit.pixelDistanceEdge(foe) * Maff.inv32,
      unit.pixelRangeMax * Maff.inv32,
      profile.kiteEdgeTiles)
  }

  def run(unit: FriendlyUnitInfo, combat: Combat, hasMeleeNearby: Boolean, profile: KiteProfile): Boolean = {
    val dragoon = KiteProfiles.asDragoon(profile)
    unit.agent.act(UnitDecision.KiteAway)
    // A commanded withdrawal is not stuckness (Stardust parity): a
    // loaded, in-range, non-firing gun withholds fire on purpose, never
    // a failure - but a withdrawal that never moves is. The move counter
    // belongs to movement (natural reset) and to Unstick, so the leg
    // resets only the attack counter: zeroing both every frame blinded
    // the detector through hour-long jams (~150f KiteAway hang with the
    // gap frozen). Plants hold (tryingToMove stays false), so they never
    // trip the move counter.
    unit.resetAttackSticking()
    // Early-home (owner order, Crona choke): a PvZ dragoon kiting on a
    // thin line (fewer than ten warriors out) between six and fifty
    // ground tiles out of the main walks the main instead of searching
    // the fan - the choke sprint mills the duel into the surround while
    // the main is the safe receive. The kite verdict already chose the
    // yield, so the move overrides the firing solution like the long
    // kite below instead of standing through it.
    if (Protoss.Dragoon(unit) && profile == KiteProfiles.DragoonVsZerg) {
      val home = Information.Geography.Bases.main
      val distMainTiles = home.map(h => unit.tile.groundTiles(h.heart).toDouble).getOrElse(Double.PositiveInfinity)
      val warriorsOut = With.units.ours.count(o => o.alive && o.unitClass.isWarrior)
      if (KiteAwayAsDragoon.PvZ.retreatsHome(warriorsOut, distMainTiles)) {
        home.foreach(h => {
          unit.agent.act(UnitDecision.KiteAway)
          Debugging.Probe.note("KiteGate", unit.id, f"early home ${distMainTiles.toInt}")
          unit.agent.decision.set(h.heart.center.walkablePixel)
          Commander.moveOverriding(unit)
        })

        return true
      }
    }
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
    // PvZ long kites (owner order, 2DragUpg_v_3HydraUpg): a cooling
    // PvZ dragoon yields the full walk-back, edge-capped to its reach -
    // the wound-capped shuffle donates the trade for nothing, and the
    // edge cap keeps the volley (never walk out of range).
    val woundWant = WoundMargin(0.0, dragoon.maxOffsetTiles).pixels(unit.woundPercent())
    val meleeNear = unit.matchups.threatsInPixels(dragoon.enemyMarginTiles * 32.0).exists(t => t.likelyStillThere && t.unitClass.melee)
    val nearDeadFar = dragoon.isNearDead( unit.shieldPoints, unit.unitClass.maxShields) && meleeNear
    // Flee-first (owner order, 1DragWounded): a bleeding hull with melee
    // inside the chase runs far instead of edging to zero - the edge cap
    // assumes a hull that can afford the trade, and a dying hull cannot.
    // Below the contact-survival floor the hull always runs far (owner
    // order, 1DragWounded f63): a 6-HP dragoon donates itself standing -
    // even a full wound want (~1.4 tiles) never outruns the zealot's
    // next swing.
    val nearestMeleeTiles = Maff.minBy(unit.matchups.threats.view.filter(t => t.likelyStillThere && t.unitClass.melee))(
      unit.pixelDistanceEdge(_)).map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)
    // Fleeing hulls cruise instead of re-aiming every frame: without a
    // held heading the duel band (outside contact, inside the chase)
    // re-derives the course off the jittering chaser and never reaches
    // top speed - exactly where a dying hull needs it most. Same
    // exclusion as the mirror: guns keep their twitch, near-dead keeps
    // its far flight.
    val fleeFirst = dragoon.fleesFirst( unit.totalHealth, nearestMeleeTiles) ||
      (Protoss.Dragoon(unit) && unit.totalHealth < dragoon.contactHp)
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
      if (KitePress.clearsEscape(unit.shieldPoints, boxedMates)) {
        Commander.pushAway(unit, unit.pixel, TrafficPriorities.Bump)
      }
    }
    // Make room (owner order, Drag_v_LingsUpg): a dying blade, or a
    // blade with melee on it, must not get wedged in its own pack -
    // mates stacked inside two tenths back off through the traffic
    // system instead of standing on the escape. PvZ presses at three
    // blades, PvP at two; warriors only, so workers never part the
    // pack. The push radius is the crowd itself: only stacked mates
    // feel it, never the formation.
    if (Protoss.Dragoon(unit)) {
      val meleeNearPress = unit.matchups.threats.count(t =>
        t.likelyStillThere && t.unitClass.melee && t.unitClass.isWarrior &&
        unit.pixelDistanceEdge(t) <= DragoonMakeRoom.pressTiles * 32.0)
      if (DragoonMakeRoom.needsRoom(
        unit.shieldPoints,
        meleeNearPress,
        With.enemies.exists(_.isProtoss),
        With.enemies.exists(_.isZerg))) {
        Commander.pushAway(unit, unit.pixel, TrafficPriorities.Bump, DragoonMakeRoom.crowdTiles * 32.0)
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
        if (! gunsNear && meleeContact) KiteEscape.escapeYield(edged, dragoon.meleeEscapeTiles) else edged
      }
      // PvZ long kite (owner order): run the full walk-back in a straight
      // line, no edge cap - the capped shuffle stood the hull in place
      // while hydras closed for free, and going out of range does not
      // matter (the walk-back returns the hull on time for the volley).
      // Every other duel keeps the edge-capped min: the mirror paces its
      // volleys inside its own reach, never out of it.
      else if (profile == KiteProfiles.DragoonVsZerg) KiteEscape.contactYield(
        woundWant,
        KiteEscape.walkbackPixels(unit.cooldownLeft, unit.topSpeed, With.latency.latencyFrames))
      else KiteYield.offsetPixels(woundWant, unit.cooldownLeft, unit.topSpeed, With.latency.latencyFrames + 2)
    val away = anchor.project(unit.matchups.targetNearest.get.pixel, -offsetPixels).walkablePixel
    // The leash stays in the gun-free duel too: dragging the pack into a
    // gunfight breaks the focus the leash exists to keep. Committed
    // strides cruise instead of braking into every hop: short steps reset
    // acceleration faster than the gap opens, so the yield strides past
    // its point along the same ray and the direction still comes from
    // the duel.
    val leashedAway = if (gunsNear) away else Place.leashed(unit, unit.matchups.targetNearest.get, away, profile)
    // Committed strides cruise instead of braking into every hop, but
    // only where no guns watch: the mirror paces its volleys inside its
    // own reach, and dying hulls keep their far flight.
    val escapeStridePx = KiteEscape.escapeStrideTiles * 32.0
    // One resource net per frame (stride plus the widest ring),
    // shared by the cruise and the held course below.
    val (mineralsNear, geysersNear) = Place.resourceNet(unit, tiles = Place.resourceNetTiles)
    val committed = Place.committed(unit, dragoon, profile, hasMeleeNearby, fleeFirst, nearDeadFar, gunsNear, leashedAway, escapeStridePx, mineralsNear, geysersNear)
    // Steady the course: re-deriving the heading every frame from a
    // jittering chaser turns forever instead of cruising, so a held
    // heading stands until it lapses or the duel turns past the cone.
    // Lone blades only: the mirror stays twitchy on purpose. New games
    // restart the frame counter, which releases every hold.
    val steadied = Place.steadied(unit, dragoon, committed, hasMeleeNearby, fleeFirst, nearDeadFar, gunsNear, escapeStridePx, mineralsNear, geysersNear)
    // Held destination (owner order, 1v1 legs): the heading hold drops
    // where its ray reads a leg and the fresh pick then flaps
    // left/right around it - the held spot commits to one side while
    // it stays a legal escape inside the cone.
    val held = Place.heldSpot(unit, dragoon, steadied, hasMeleeNearby, fleeFirst, nearDeadFar, gunsNear, mineralsNear, geysersNear)
    // Nearer-step veto (owner order): a kite step landing closer to the
    // designated victim than it starts is a mis-set - the leg steps a
    // last resort instead of walking into contact, and holds instead
    // of feeding the generic Attack an attack-move into the pocket.
    val spot = Place.clearFleeSpot(unit, held)
    val foe = unit.matchups.targetNearest.get
    val distNowPx = unit.pixelDistanceEdge(foe)
    def aborts(s: Points.Pixel): Boolean =
      KiteEscape.abortsNearerStep(foe.pixelDistanceEdge(unit, s), distNowPx) ||
        ! KiteEscape.clearsFoe(foe.pixelDistanceEdge(unit, s))
    val stepped =
      if ( ! aborts(spot)) Some(spot)
      else {
        Debugging.Probe.note("KiteGate", unit.id, f"nearer-step abort dest=${foe.pixelDistanceEdge(unit, spot).toInt} now=${distNowPx.toInt}")
        Place.lastResort(unit).filter(s => ! aborts(s))
      }
    if (stepped.isEmpty) {
      // Own the frame (owner order, Drag_v_Zeal): a LOADED gun with no
      // step holds its gap instead of standing Attack down into
      // contact - holding spends the volley the chase would have fired
      // from farther out. A cooling gun owns nothing here: holding
      // under blades with an empty gun donates the hull, so the frame
      // falls through to the Retreat below, which flees far instead.
      if (unit.cooldownLeft > 0) return false

      Debugging.Probe.note("KiteGate", unit.id, "stand, no step")
      unit.agent.act(UnitDecision.HoldFire)
      unit.agent.decision.set(unit.pixel)
      Commander.hold(unit)

      return true
    }

    unit.agent.decision.set(stepped.get)
    // Kite moves interrupt the firing solution (owner order: always run
    // on kite): the verdict already weighed spend-vs-flee, and the veto
    // stands the hull it just ordered out - a standing attack order on a
    // live in-range target vetoes every move. Contact kites always did;
    // the PvZ long kite joins them (the mirror keeps its twitchy volley
    // pacing). Tight deadband (owner order, 1DragWounded): the
    // continuing-order dedup would otherwise cruise on a stale point
    // while the presser closes the gap for free - kiting re-aims every
    // step.
    if (meleeContact || profile == KiteProfiles.DragoonVsZerg) Commander.moveOverriding(unit)
    else combat.maneuvers.move(32.0)

    true
  }
}
