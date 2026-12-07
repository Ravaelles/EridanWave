package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Zealot duel (owner order): every knob only blades read, with the verdicts that read them. Guns never enter this trait.
 */
trait ZealotDuel extends KiteProfile {

  // Blade bars, in HP.
  var bladeHoldHp: Int = 60
  var woundHp: Int = 60

  // Blade bars, in frames.
  var bladeHoldCooldown: Int = 14
  var calmFrames: Int = 40
  var calmHp: Int = 41

  // Blade radii, in tiles.
  var packMateTiles: Double = 2.0
  var packKiteTiles: Double = 1.0

  def holdsMeleeGround(totalHealth: Int, cooldownLeft: Int): Boolean = KiteRetreat.holdsMeleeGround(this, totalHealth, cooldownLeft)
  def shouldRetreatMelee(totalHp: Int, coolingDown: Boolean, hasSlowLingNearby: Boolean, hasSpeedlingNearby: Boolean, packIntact: Boolean, outnumberedByZealots: Boolean, attackingMelee: Boolean): Boolean =
    KiteRetreat.shouldRetreatMelee(this, totalHp, coolingDown, hasSlowLingNearby, hasSpeedlingNearby, packIntact, outnumberedByZealots, attackingMelee)
  def holdsWhenCalm(framesSinceDamage: Int, totalHp: Int): Boolean = KiteRetreat.holdsWhenCalm(this, framesSinceDamage, totalHp)
}
