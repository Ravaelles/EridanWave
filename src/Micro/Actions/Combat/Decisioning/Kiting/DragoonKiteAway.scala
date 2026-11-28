package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Dragoon kite-away (composition over inheritance): every dragoon-only
 * kite verdict lives here, owned by the dragoon duel - the behavior
 * composes this with the generic KiteAway kernels and the MeleeKiteAway
 * blade rules instead of inheriting them. No isDragoon flags: membership
 * in this object IS the dragoon check, so a misplaced call cannot
 * compile its way into the wrong duel. Pure numbers for the suite;
 * KiteAwayBehavior is the only game-aware caller.
 */
object DragoonKiteAway {

  /**
   * Absolute contact radius, in tiles (owner order): blades this close
   * always outrun a cooling gun - no volley to hold, no trade to take.
   */
  var contactKiteTiles: Double = 2.0

  /**
   * Absolute contact cooldown, in frames (owner order): at this much
   * cooldown left the gun holds no volley worth standing for.
   */
  var contactKiteCooldown: Int = 15

  /**
   * Absolute contact hull cap, in HP (owner order): healthy hulls stand
   * and trade blades in contact instead of kiting like melee - at or
   * above this many hit points the trade beats the yield, so only
   * bleeding hulls flee contact.
   */
  var contactKiteHp: Int = 55

  /**
   * Absolute contact rule (pure flags for the suite): a cooling,
   * bleeding dragoon with blades on top always yields - no volley to
   * hold, no trade a hurt hull can take, no gate to consult. Loaded
   * guns never reach it (their cooldown sits below the bar by
   * construction); healthy hulls never reach it either (they stand
   * and trade - see contactKiteHp).
   */
  def mustFleeContact(cooldownLeft: Int, meleeContact: Boolean, totalHealth: Int): Boolean =
    meleeContact && cooldownLeft >= contactKiteCooldown && totalHealth < contactKiteHp

  /**
   * Hide-away cooldown, frames (owner order): an unseen swing never
   * lands, so any real cooldown runs instead of standing for a volley
   * the hull cannot fire - six, not the contact fifteen, because a
   * blade already on top needs no windup to carve.
   */
  val hideAwayCooldown: Int = 6

  /**
   * Absolute hide-away (pure flags for the suite): a cooling dragoon
   * with templars pressing always yields - no edge to hold, no volley
   * to wait for, no facing to consult. Zealots keep their own duel.
   */
  def mustHideFromTemplar(cooldownLeft: Int, templarNear: Boolean): Boolean =
    templarNear && cooldownLeft >= hideAwayCooldown

  /** Zerg fresh hulls hold: the classic ladder decides the rest. */
  val zergShieldWound: Int = 8

  /**
   * Fresh, loaded and clear hulls hold their fire instead of kiting:
   * with the gun inside its window, enough hull to trade, and nothing
   * inside contact range, the volley outweighs any ground the yield
   * would buy. Owner order from the ZealDrag mirror (the kite donated
   * the shooting).
   */
  var steadyCooldownFrames: Int = 15

  var steadyHullHp: Int = 80

  var steadyContactTiles: Double = 2.7

  def holdsFire(cooldownLeft: Int, hitPoints: Int, enemyClose: Boolean): Boolean =
    cooldownLeft <= steadyCooldownFrames && hitPoints >= steadyHullHp && ! enemyClose

  /**
   * Cooling-but-healthy hulls hold their volleys in range instead of
   * kiting: with a long cooldown still to wait and enough hull to tank
   * it, yielding ground buys nothing - the hull plants and the next
   * volley fires from the same ground. Owner order (4+3 grind): hold
   * iff cooldown>=20 and totalHp>80, never if less.
   */
  var volleyHoldCooldownFrames: Int = 20

  var volleyHoldHp: Int = 80

  def holdsVolley(cooldownLeft: Int, totalHealth: Int): Boolean =
    cooldownLeft >= volleyHoldCooldownFrames && totalHealth > volleyHoldHp
}
