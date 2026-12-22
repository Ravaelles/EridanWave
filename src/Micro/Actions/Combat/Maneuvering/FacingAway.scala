package Micro.Actions.Combat.Maneuvering

import Mathematics.Maff

/**
 * Pure facing reads (no game access): a melee enemy showing its back
 * neither chases nor hits us, so it must not trigger kiting. Angles in
 * radians; the difference wraps through pi, so a foe at 3.0 facing -3.0
 * looks straight at us. Naming follows the picture, not Atlantis.
 * (Ported from f/step-a Decisioning.Kiting; this tree's kiting lives
 * in Combat, whose package is Maneuvering for shared maneuver legs.)
 */
object FacingAway {

  /** Inside this half-angle around us the enemy looks at us
    * (owner order, 1Drag_v_1Zeal): plus-minus seventy degrees counts
    * as facing - a blade arcing into the duel meets the hold before
    * it arrives, not after it turns head-on. */
  val facingHalfAngle: Double = 70.0 * Math.PI / 180.0

  /** Past this angle the enemy shows its back. */
  val backAngle: Double = 3 * Math.PI / 4

  def angleDiff(foeAngle: Double, radiansFoeToUs: Double): Double =
    Math.abs(Maff.normalizePiToPi(radiansFoeToUs - foeAngle))

  def facingUs(foeAngle: Double, radiansFoeToUs: Double): Boolean =
    angleDiff(foeAngle, radiansFoeToUs) <= facingHalfAngle

  def showingBack(foeAngle: Double, radiansFoeToUs: Double): Boolean =
    angleDiff(foeAngle, radiansFoeToUs) >= backAngle

  /** Turned-away melee is no kite trigger; everything else still is. */
  def dismissMelee(isMelee: Boolean, foeShowsBack: Boolean): Boolean =
    isMelee && foeShowsBack
}
