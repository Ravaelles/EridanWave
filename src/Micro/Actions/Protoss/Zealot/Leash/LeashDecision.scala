package Micro.Actions.Protoss.Zealot.Leash

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Zealot.ZealotLeash

/**
 * Leash verdict (owner order: one place decides): whether this zealot
 * holds, walks a melee down, screens behind the guns or rejoins them.
 * Pure - reads one LeashSituation, answers one verdict. Legs execute
 * and never branch on game reads; the latch lives in the behavior the
 * way steady headings live in the kite leg.
 */
sealed trait LeashVerdict

case object LeashStandDown extends LeashVerdict

final case class LeashWalkdown(pixel: Pixel) extends LeashVerdict

final case class LeashScreen(pixel: Pixel) extends LeashVerdict

final case class LeashHome(pixel: Pixel) extends LeashVerdict

object LeashDecision {

  /**
   * Leash verdict (owner order): melee closing on our guns breaks the
   * screen and gets walked down; buildings near the guns get chewed the
   * same way; otherwise the line holds behind the dragoons at their
   * average gap plus the offset, and only a latched leash walks home.
   * The duel owns engaged hulls, the dress owns forming ones - this
   * owns the rest, in this order, first answer winning like the kite
   * ladder beside it.
   */
  def decide(s: LeashSituation, latched: Boolean): LeashVerdict = {
    // Not ours, cannot move, or opted out: nothing to decide.
    if ( ! s.isZealot || ! s.canMove) return LeashStandDown
    if (s.isScout || s.yolo || s.suicide) return LeashStandDown
    if (s.retreatHeld) return LeashStandDown

    // Attacking blades keep their duel: the leash binds the approach,
    // never the fight in progress.
    if (s.hasOwnHittable) return LeashStandDown

    // No dragoon inside ten tiles: the leash guards the zealot's own
    // guns, never a march across the map - every verdict below stands
    // down and the hull rejoins through the pack instead.
    if ( ! ZealotLeash.holdsLeash(s.anchorTiles)) return LeashStandDown

    // A blade on a sieged tank stays on it, and static guns veto the
    // walk home outright - both predate the screen.
    if (s.tankHugHold) return LeashStandDown
    if (s.staticVetoed) return LeashStandDown

    if ( ! s.vsProtoss) return LeashStandDown

    // Contact: enemy melee inside the trigger band of a dragoon - walk
    // the nearest such blade down instead of holding while the pack's
    // guns are already in range.
    s.walkdownFoe.foreach(foe =>
      if (ZealotLeash.breaksScreen(s.meleeToGunsTiles)) return LeashWalkdown(foe))

    // Structures: a non-static building inside the chase band of a
    // dragoon gets chewed instead of screened past.
    s.structureFoe.foreach(foe =>
      if (ZealotLeash.chasesStructure(s.structureToGunsTiles)) return LeashWalkdown(foe))

    // Press (owner order): in a PvP dragoon duel the blades join the
    // grind instead of screening behind the guns - while our dragoons
    // trade with theirs the screen would hold the line out of the
    // fight it came to join. Walkdowns above keep theirs; the screen
    // and the walk home below stand down so Close owns the frame.
    if (s.pressDragoons) return LeashStandDown

    // Screen: no melee on the guns - a blade glued to its Dragoon
    // holds a tile ahead of the dragoons' average gap, on our own ray,
    // so the line starts the duel together instead of parking behind
    // it. Farther than a tile and a half the blade stands down and
    // rejoins instead of screening from afar.
    s.screenFoe.foreach(foe => if (s.anchor.nonEmpty && ZealotLeash.holdsScreenAnchor(s.anchorTiles)) return LeashScreen(
      ZealotLeash.screenSpot(foe, s.ownPixel, s.avgDragoonGapTiles - ZealotLeash.screenAheadTiles)))

    // Leash home: a latched hull walks back to its dragoon; the latch
    // (not this verdict) owns the hysteresis, mirror of the kite hold.
    if (latched) s.anchor.foreach(a => return LeashHome(a))

    LeashStandDown
  }
}

