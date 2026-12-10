package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Dragoon duel (owner order): every knob only dragoons read, with the verdicts that read them. Zealots never enter this trait.
 */
trait DragoonDuel extends KiteProfile {

  // Dragoon wound bars, in total HP.
  var kiteVsRangedHp: Int = 61
  var sturdyHullHp: Int = 80
  var contactHp: Int = 55

  // Loaded-gun shield bar (owner order, 2Drag_v_3Zeal): a hull this
  // fresh with a loaded gun and a victim it can hit never kites - it
  // plants the volley instead of yielding ground it could shoot from.
  var loadedPlantShieldWound: Int = 40

  // Dragoon cooldown bars, in frames.
  var loadedCooldownFrames: Int = 10
  var criticalCooldown: Int = 4
  var mildCooldown: Int = 18
  var contactCooldownFrames: Int = 15
  var imminentVolleyFrames: Int = 6
  var volleyHoldCooldown: Int = 20

  // PvZ long-empty gun, in frames (owner order, 2DragUpg_v_3HydraUpg):
  // a PvZ dragoon with a long-empty gun always yields while cooling,
  // whatever the wound ladder or the rim say - standing the trade
  // against closing hydras donates the hull. A wounded hull yields
  // even earlier, from the wounded bar with the sturdy line as its
  // wound bar. Exceptions only: an AlwaysAttack prey on the pick, a
  // victim that outranges us, and masonry (unless dying).
  var pvzKiteCooldownFrames: Int = 10
  var pvzWoundedKiteCooldownFrames: Int = 7

  // Ling press, in frames and tiles (owner order, Drag_v_LingsUpg):
  // a PvZ dragoon with seven-plus frames on the gun and a Zergling
  // inside 3.3 tiles always yields - standing the trade against
  // closing speedlings donates the hull one volley at a time. No
  // health, facing or chase gates: the radius is the gate.
  var lingPressCooldownFrames: Int = 7
  var lingPressTiles: Double = 3.3

  // Mirror press, in frames and tiles (owner order, Dragoons_v_Zealots):
  // a PvP dragoon with seven-plus frames on the gun and enemy melee
  // inside 3.4 tiles always yields - standing the trade lets blades
  // close for free. No health, facing or chase gates, mirroring the
  // ling press beside it with the mirror's own band.
  var pvpPressCooldownFrames: Int = 7
  var pvpPressTiles: Double = 3.4

  // Dragoon radii, in tiles.
  var kiteContactTiles: Double = 2.6
  var holdContactTiles: Double = 2.7
  var contactRadiusTiles: Double = 2.0
  var nearDeadTiles: Double = 2.8
  var meleeEscapeTiles: Double = 1.0

  // Dragoon rim hold, in tiles: no melee inside this band, nothing
  // reaching the hull inside this bonus, victim truly in range.
  var rimMeleeTiles: Double = 2.5
  var rimBonusTiles: Double = 0.5

  // Dragoon near-dead bar, in shield points.
  var nearDeadShields: Int = 5

  def holdsForVolley(cooldownLeft: Int): Boolean = KiteVolley.holdsForVolley(this, cooldownLeft)
  def shouldKite(shieldWound: Int, meleeNearby: Boolean): Boolean = KitePress.shouldKite(this, shieldWound, meleeNearby)
  def kitesWhileCooling(pvp: Boolean, cooldownLeft: Int, enemyPressing: Boolean): Boolean = KitePress.kitesWhileCooling(this, pvp, cooldownLeft, enemyPressing)
  def shouldRetreatRanged(totalHealth: Int, cooldownLeft: Int, enemyInMargin: Boolean, hasMeleeNearby: Boolean): Boolean =
    KiteRetreat.shouldRetreatRanged(this, totalHealth, cooldownLeft, enemyInMargin, hasMeleeNearby)
  def mustFleeContact(cooldownLeft: Int, meleeContact: Boolean, totalHealth: Int): Boolean = KiteRetreat.mustFleeContact(this, cooldownLeft, meleeContact, totalHealth)
  def mustHideFromTemplar(cooldownLeft: Int, templarNear: Boolean): Boolean = KiteRetreat.mustHideFromTemplar(this, cooldownLeft, templarNear)
  def holdsFire(cooldownLeft: Int, hitPoints: Int, enemyClose: Boolean): Boolean = KiteVolley.holdsFire(this, cooldownLeft, hitPoints, enemyClose)
  def holdsVolley(cooldownLeft: Int, totalHealth: Int): Boolean = KiteVolley.holdsVolley(this, cooldownLeft, totalHealth)
  def isNearDead(shieldPoints: Int, maxShields: Int): Boolean = KiteWounds.isNearDead(this, shieldPoints, maxShields)
  def shouldPlant(cooldownLeft: Int, hasHittable: Boolean, shieldPoints: Int, maxShields: Int, hasMeleeNearby: Boolean): Boolean =
    KiteVolley.shouldPlant(this, cooldownLeft, hasHittable, shieldPoints, maxShields, hasMeleeNearby)
  def shouldFleeNearDead(shieldPoints: Int, maxShields: Int, enemyInMargin: Boolean, hasMeleeNearby: Boolean): Boolean =
    KiteRetreat.shouldFleeNearDead(this, shieldPoints, maxShields, enemyInMargin, hasMeleeNearby)
  def holdsShot(totalHealth: Int, nearestMeleeTiles: Double): Boolean = KiteVolley.holdsShot(this, totalHealth, nearestMeleeTiles)
  def fleesFirst(totalHealth: Int, nearestMeleeTiles: Double): Boolean = KiteRetreat.fleesFirst(this, totalHealth, nearestMeleeTiles)
  def plantsFromEdge(totalHealth: Int, nearestMeleeTiles: Double, atEdge: Boolean): Boolean = KiteVolley.plantsFromEdge(this, totalHealth, nearestMeleeTiles, atEdge)
}
