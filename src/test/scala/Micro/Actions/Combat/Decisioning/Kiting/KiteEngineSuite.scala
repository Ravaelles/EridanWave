package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite

/**
 * Kite verdicts, one engine: every pure decision the behavior composes,
 * read off an explicit profile. Merged from the per-duel suites -
 * the verdicts never changed, only their address did.
 */
class KiteEngineSuite extends AnyFunSuite {

  test("wound levels follow total HP boundaries") {    assert(KiteEngine.isCriticallyWounded(KiteProfiles.Default, 25))
    assert( ! KiteEngine.isCriticallyWounded(KiteProfiles.Default, 26))
    assert(KiteEngine.isSeriouslyWounded(KiteProfiles.Default, 65))
    assert(KiteEngine.isSeriouslyWounded(KiteProfiles.Default, 25))
    assert( ! KiteEngine.isSeriouslyWounded(KiteProfiles.Default, 66))
  }

  test("offset grows linearly with injury up to the maximum") {
    assert(KiteEngine.woundOffsetTiles(KiteProfiles.Default, 0.0) == 0.0)
    assert(KiteEngine.woundOffsetTiles(KiteProfiles.Default, 0.5) == KiteProfiles.Default.maxOffsetTiles / 2)
    assert(KiteEngine.woundOffsetTiles(KiteProfiles.Default, 1.0) == KiteProfiles.Default.maxOffsetTiles)
  }

  private def retreat(
    totalHealth: Int,
    cooldownLeft: Int,
    enemyInMargin: Boolean = true,
    hasMeleeNearby: Boolean = false): Boolean =
    KiteEngine.shouldRetreatRanged(KiteProfiles.Default, totalHealth, cooldownLeft, enemyInMargin, hasMeleeNearby)

  test("critical retreats until nearly ready, serious until almost ready") {
    assert(retreat(totalHealth = 20, cooldownLeft = 5))
    assert( ! retreat(totalHealth = 20, cooldownLeft = 4))
    assert(retreat(totalHealth = 60, cooldownLeft = 11))
    assert( ! retreat(totalHealth = 60, cooldownLeft = 10))
  }

  test("mild wounds hold against ranged guns: only the dying yield") {    assert( ! retreat(totalHealth = 120, cooldownLeft = 16))
    assert( ! retreat(totalHealth = 120, cooldownLeft = 22))
    assert( ! retreat(totalHealth = 170, cooldownLeft = 22))
  }

  test("no retreat without an enemy pressing with margin") {
    assert( ! retreat(totalHealth = 20, cooldownLeft = 22, enemyInMargin = false))
  }

  test("melee on top always kites while cooling, at any health") {
    assert(retreat(totalHealth = 180, cooldownLeft = 20, hasMeleeNearby = true))
    assert( ! retreat(totalHealth = 180, cooldownLeft = 15, hasMeleeNearby = true))
    assert( ! retreat(totalHealth = 180, cooldownLeft = 0, hasMeleeNearby = true))
  }

  test("fresh hulls hold the line without melee around") {
    assert( ! retreat(totalHealth = 170, cooldownLeft = 22))
    assert( ! retreat(totalHealth = 166, cooldownLeft = 22))
    assert( ! retreat(totalHealth = 165, cooldownLeft = 22))
  }

  test("sub-61 hulls save themselves, everything else holds and shoots") {
    assert(retreat(totalHealth = 60, cooldownLeft = 11))
    assert( ! retreat(totalHealth = 60, cooldownLeft = 10))
    assert( ! retreat(totalHealth = 61, cooldownLeft = 22))
    assert( ! retreat(totalHealth = 140, cooldownLeft = 22))
    assert( ! retreat(totalHealth = 170, cooldownLeft = 22))
  }

  test("seriously wounded skip volley discipline") {
    assert(KiteEngine.exemptFromVolley(KiteProfiles.Default, 60))
    assert(KiteEngine.exemptFromVolley(KiteProfiles.Default, 20))
    assert( ! KiteEngine.exemptFromVolley(KiteProfiles.Default, 66))
  }

  test("a banked stock skips kiting, poverty kites") {
    assert( ! KiteEngine.skipKiting(KiteProfiles.Default, 0))
    assert( ! KiteEngine.skipKiting(KiteProfiles.Default, 999))
    assert(KiteEngine.skipKiting(KiteProfiles.Default, 1000))
    assert(KiteEngine.skipKiting(KiteProfiles.Default, 4000))
  }

  test("fresh hulls and ranged-only pressure never kite") {
    assert(KiteEngine.shouldKite(KiteProfiles.Default, shieldWound = 15, meleeNearby = true))
    assert(KiteEngine.shouldKite(KiteProfiles.Default, shieldWound = 80, meleeNearby = true))
    assert( ! KiteEngine.shouldKite(KiteProfiles.Default, shieldWound = 14, meleeNearby = true))
    assert( ! KiteEngine.shouldKite(KiteProfiles.Default, shieldWound = 0, meleeNearby = true))
    assert( ! KiteEngine.shouldKite(KiteProfiles.Default, shieldWound = 15, meleeNearby = false))
    assert( ! KiteEngine.shouldKite(KiteProfiles.Default, shieldWound = 80, meleeNearby = false))
  }



  test("contact floor never drops below the paced step") {
    assert(KiteEngine.contactYield(woundWantPixels = 0.0, pacedPixels = 96.0) == 96.0)
    assert(KiteEngine.contactYield(woundWantPixels = 120.0, pacedPixels = 96.0) == 120.0)
    assert(KiteEngine.contactYield(woundWantPixels = 96.0, pacedPixels = 96.0) == 96.0)
  }

  test("cooling guns hold their volleys, loaded guns hold the edge") {
    assert(KiteEngine.holdsForVolley(KiteProfiles.Default, cooldownLeft = 0))
    assert(KiteEngine.holdsForVolley(KiteProfiles.Default, cooldownLeft = 10))
    assert( ! KiteEngine.holdsForVolley(KiteProfiles.Default, cooldownLeft = 11))
    assert(KiteEngine.holdsTheEdge(KiteProfiles.Default, distTiles = 3.3, rangeTiles = 4.0))
    assert(KiteEngine.holdsTheEdge(KiteProfiles.Default, distTiles = 4.0, rangeTiles = 4.0))
    assert( ! KiteEngine.holdsTheEdge(KiteProfiles.Default, distTiles = 3.2, rangeTiles = 4.0))
  }

  test("edge-capped steps never walk out of range") {
    assert(math.abs(KiteEngine.edgeCappedYield(stepPixels = 128.0, distTiles = 2.0, rangeTiles = 4.0, edgeTiles = 0.7) - 1.3 * 32.0) < 1e-9)
    assert(math.abs(KiteEngine.edgeCappedYield(stepPixels = 128.0, distTiles = 3.0, rangeTiles = 4.0, edgeTiles = 0.7) - 0.3 * 32.0) < 1e-9)
    assert(KiteEngine.edgeCappedYield(stepPixels = 128.0, distTiles = 3.5, rangeTiles = 4.0, edgeTiles = 0.7) == 0.0)
  }

  test("pins the lone-blade chase, leash and escape") {
    assert(KiteProfiles.Default.chaseTiles == 7.0)
    assert(KiteProfiles.Default.packBandTiles == 6.0)
    assert(KiteProfiles.Default.meleeEscapeTiles == 1.0)
    assert(KiteProfiles.Default.steadyHoldFrames == 8)
  }

  test("an approaching blade starts the kite before contact") {
    assert(KiteEngine.shouldChase(distTiles = 7.0, chaseTiles = 7.0))
    assert(KiteEngine.shouldChase(distTiles = 3.0, chaseTiles = 7.0))
    assert( ! KiteEngine.shouldChase(distTiles = 7.1, chaseTiles = 7.0))
  }

  test("a lone blade with no guns nearby belongs to the duel, not the line") {
    assert(KiteEngine.loneBladeDuel(gunsNear = false, meleeChase = true, melee = false))
    assert( ! KiteEngine.loneBladeDuel(gunsNear = true, meleeChase = true, melee = false))
    assert( ! KiteEngine.loneBladeDuel(gunsNear = false, meleeChase = false, melee = false))
    assert( ! KiteEngine.loneBladeDuel(gunsNear = false, meleeChase = true, melee = true))
  }

  test("unoutrunnable pressers are traded, slower ones are kited to the edge") {
    assert(KiteEngine.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 6.0))
    assert(KiteEngine.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 5.0))
    assert( ! KiteEngine.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 4.0))
    assert( ! KiteEngine.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 0.0))
  }

  test("the duel owns contact, hittable guns and seen enemies in range") {
    assert(KiteEngine.duelInReach(hasContact = true, hasHittable = false, seenNear = false))
    assert(KiteEngine.duelInReach(hasContact = false, hasHittable = true, seenNear = false))
    assert(KiteEngine.duelInReach(hasContact = false, hasHittable = false, seenNear = true))
    assert( ! KiteEngine.duelInReach(hasContact = false, hasHittable = false, seenNear = false))
  }



  test("a held heading survives jitter but releases on turns and lapses") {
    assert( ! KiteEngine.shouldRefreshHeading(KiteProfiles.Default, lastFrame = 10, frame = 12))
    assert(KiteEngine.shouldRefreshHeading(KiteProfiles.Default, lastFrame = 10, frame = 18))
    assert(KiteEngine.shouldRefreshHeading(KiteProfiles.Default, lastFrame = 100, frame = 5))
    assert(KiteEngine.holdsHeading(freshRadians = 0.1, heldRadians = 0.0, coneRadians = math.Pi / 4))
    assert( ! KiteEngine.holdsHeading(freshRadians = 1.0, heldRadians = 0.0, coneRadians = math.Pi / 4))
  }

  test("the leash pulls home but never toward the chaser") {
    assert(KiteEngine.shouldLeash(distFriendTiles = 6.1, leashTiles = 6.0, distFriendFoePx = 400.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEngine.shouldLeash(distFriendTiles = 6.0, leashTiles = 6.0, distFriendFoePx = 400.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEngine.shouldLeash(distFriendTiles = 10.0, leashTiles = 6.0, distFriendFoePx = 100.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEngine.shouldLeash(distFriendTiles = 10.0, leashTiles = 6.0, distFriendFoePx = 50.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEngine.shouldLeash(distFriendTiles = 10.0, leashTiles = 6.0, distFriendFoePx = 400.0, distUnitFoePx = 100.0, alignedAway = false))
  }

  test("the run home must head away from the foe") {
    val unit = new Mathematics.Points.Pixel(0, 0)
    val north = new Mathematics.Points.Pixel(0, 100)
    val foeSouth = new Mathematics.Points.Pixel(0, -100)
    assert(KiteEngine.alignedAway(unit, north, foeSouth))
    assert( ! KiteEngine.alignedAway(unit, foeSouth, foeSouth))
    assert( ! KiteEngine.alignedAway(unit, new Mathematics.Points.Pixel(100, 0), foeSouth))
  }

  test("a loaded hull with blades on top still steps out") {
    assert(KiteEngine.escapeYield(stepPixels = 0.0, escapeTiles = 1.0) == 32.0)
    assert(KiteEngine.escapeYield(stepPixels = 64.0, escapeTiles = 1.0) == 64.0)
  }


  test("pvp cooling allowance: 18+ frames of wait with pressure means kite") {
    assert(KiteEngine.kitesWhileCooling(KiteProfiles.Default, pvp = true, cooldownLeft = 18, enemyPressing = true))
    assert(KiteEngine.kitesWhileCooling(KiteProfiles.Default, pvp = true, cooldownLeft = 30, enemyPressing = true))
    assert( ! KiteEngine.kitesWhileCooling(KiteProfiles.Default, pvp = true, cooldownLeft = 17, enemyPressing = true))
    assert( ! KiteEngine.kitesWhileCooling(KiteProfiles.Default, pvp = true, cooldownLeft = 30, enemyPressing = false))
    assert( ! KiteEngine.kitesWhileCooling(KiteProfiles.Default, pvp = false, cooldownLeft = 30, enemyPressing = true))
  }

  test("fresh, loaded and clear hulls hold their fire instead of kiting") {
    assert(KiteEngine.holdsFire(KiteProfiles.Default, cooldownLeft = 0, hitPoints = 100, enemyClose = false))
    assert(KiteEngine.holdsFire(KiteProfiles.Default, cooldownLeft = 15, hitPoints = 80, enemyClose = false))
    assert( ! KiteEngine.holdsFire(KiteProfiles.Default, cooldownLeft = 16, hitPoints = 80, enemyClose = false))
    assert( ! KiteEngine.holdsFire(KiteProfiles.Default, cooldownLeft = 0, hitPoints = 79, enemyClose = false))
    assert( ! KiteEngine.holdsFire(KiteProfiles.Default, cooldownLeft = 0, hitPoints = 80, enemyClose = true))
  }

  test("cooling-but-healthy hulls hold their volleys in range") {
    assert(KiteEngine.holdsVolley(KiteProfiles.Default, cooldownLeft = 20, totalHealth = 81))
    assert(KiteEngine.holdsVolley(KiteProfiles.Default, cooldownLeft = 30, totalHealth = 100))
    assert( ! KiteEngine.holdsVolley(KiteProfiles.Default, cooldownLeft = 19, totalHealth = 100))
    assert( ! KiteEngine.holdsVolley(KiteProfiles.Default, cooldownLeft = 20, totalHealth = 80))
    assert( ! KiteEngine.holdsVolley(KiteProfiles.Default, cooldownLeft = 0, totalHealth = 100))
  }

  test("a cooling dragoon with blades on top always yields, loaded or fresh") {
    assert(KiteEngine.mustFleeContact(KiteProfiles.Default, cooldownLeft = 15, meleeContact = true, totalHealth = 54))
    assert(KiteEngine.mustFleeContact(KiteProfiles.Default, cooldownLeft = 30, meleeContact = true, totalHealth = 40))
    assert( ! KiteEngine.mustFleeContact(KiteProfiles.Default, cooldownLeft = 15, meleeContact = true, totalHealth = 55))
    assert( ! KiteEngine.mustFleeContact(KiteProfiles.Default, cooldownLeft = 15, meleeContact = true, totalHealth = 100))
    assert( ! KiteEngine.mustFleeContact(KiteProfiles.Default, cooldownLeft = 14, meleeContact = true, totalHealth = 40))
    assert( ! KiteEngine.mustFleeContact(KiteProfiles.Default, cooldownLeft = 15, meleeContact = false, totalHealth = 40))
  }

  test("a cooling dragoon always hides from templars, cooldown six and up") {
    assert(KiteEngine.mustHideFromTemplar(KiteProfiles.Default, cooldownLeft = 6, templarNear = true))
    assert(KiteEngine.mustHideFromTemplar(KiteProfiles.Default, cooldownLeft = 30, templarNear = true))
    assert( ! KiteEngine.mustHideFromTemplar(KiteProfiles.Default, cooldownLeft = 5, templarNear = true))
    assert( ! KiteEngine.mustHideFromTemplar(KiteProfiles.Default, cooldownLeft = 30, templarNear = false))
  }

  private def retreatMelee(
    totalHp: Int = 200,
    coolingDown: Boolean = true,
    hasSlowLingNearby: Boolean = false,
    hasSpeedlingNearby: Boolean = false,
    packIntact: Boolean = false,
    outnumberedByZealots: Boolean = false,
    attackingMelee: Boolean = false): Boolean =
    KiteEngine.shouldRetreatMelee(KiteProfiles.Default, totalHp, coolingDown, hasSlowLingNearby, hasSpeedlingNearby, packIntact, outnumberedByZealots, attackingMelee)

  test("a ready gun never yields ground") {    assert( ! retreatMelee(coolingDown = false, hasSlowLingNearby = true))
    assert( ! retreatMelee(coolingDown = false, outnumberedByZealots = true))
    assert( ! retreatMelee(totalHp = 10, coolingDown = false, attackingMelee = true))
  }

  test("slow lings nearby break the line at any health") {
    assert(retreatMelee(totalHp = 200, hasSlowLingNearby = true))
    assert(retreatMelee(totalHp = 10, hasSlowLingNearby = true))
  }

  test("speedlings break only a balled line, loners stand and swing") {
    assert(retreatMelee(totalHp = 200, hasSpeedlingNearby = true, packIntact = true))
    assert( ! retreatMelee(totalHp = 200, hasSpeedlingNearby = true, packIntact = false))
    assert( ! retreatMelee(totalHp = 200, hasSpeedlingNearby = true))
  }

  test("a superior zealot pack breaks the line at any health") {
    assert(retreatMelee(totalHp = 200, outnumberedByZealots = true))
  }

  test("a dying hull yields its melee duel, a scratched one does not") {
    assert(retreatMelee(totalHp = 60, attackingMelee = true))
    assert( ! retreatMelee(totalHp = 61, attackingMelee = true))
    assert( ! retreatMelee(totalHp = 60, attackingMelee = false))
  }

  test("a healthy hull without a reason stands") {
    assert( ! retreatMelee())
    assert( ! retreatMelee(totalHp = 200, attackingMelee = true))
  }

  test("blades need no formation, guns keep the dress-line gate") {
    assert( ! KiteEngine.requiresFormation(melee = true))
    assert(KiteEngine.requiresFormation(melee = false))
  }

  test("calm healthy-enough blades hold instead of kiting") {
    assert(KiteEngine.holdsWhenCalm(KiteProfiles.Default, framesSinceDamage = 41, totalHp = 42))
    assert(KiteEngine.holdsWhenCalm(KiteProfiles.Default, framesSinceDamage = 400, totalHp = 160))
    assert( ! KiteEngine.holdsWhenCalm(KiteProfiles.Default, framesSinceDamage = 40, totalHp = 160))
    assert( ! KiteEngine.holdsWhenCalm(KiteProfiles.Default, framesSinceDamage = 41, totalHp = 41))
    assert( ! KiteEngine.holdsWhenCalm(KiteProfiles.Default, framesSinceDamage = 0, totalHp = 160))
  }

  test("blades whose mates average less hold instead of kiting") {
    assert(KiteEngine.standsWithWeakerPack(mateHpTotal = 60, mateCount = 2, myHp = 100))
    assert(KiteEngine.standsWithWeakerPack(mateHpTotal = 30, mateCount = 1, myHp = 31))
    assert( ! KiteEngine.standsWithWeakerPack(mateHpTotal = 0, mateCount = 0, myHp = 100))
    assert( ! KiteEngine.standsWithWeakerPack(mateHpTotal = 100, mateCount = 2, myHp = 50))
    assert( ! KiteEngine.standsWithWeakerPack(mateHpTotal = 200, mateCount = 2, myHp = 100))
  }

  test("a detached blade holds formation instead of dueling alone") {
    assert(KiteEngine.holdsForPack(KiteProfiles.Default, isMelee = true, hasPack = true, nearestMateTiles = 6.1, nearestFoeTiles = 7.0))
    assert(KiteEngine.holdsForPack(KiteProfiles.Default, isMelee = true, hasPack = true, nearestMateTiles = 60.0, nearestFoeTiles = 0.0))
    assert( ! KiteEngine.holdsForPack(KiteProfiles.Default, isMelee = false, hasPack = true, nearestMateTiles = 6.1, nearestFoeTiles = 7.0))
    assert( ! KiteEngine.holdsForPack(KiteProfiles.Default, isMelee = true, hasPack = false, nearestMateTiles = 99.0, nearestFoeTiles = 7.0))
    assert( ! KiteEngine.holdsForPack(KiteProfiles.Default, isMelee = true, hasPack = true, nearestMateTiles = 6.0, nearestFoeTiles = 7.0))
    assert( ! KiteEngine.holdsForPack(KiteProfiles.Default, isMelee = true, hasPack = true, nearestMateTiles = 60.0, nearestFoeTiles = 7.1))
  }

  test("healthy blades and loaded swings hold instead of kiting") {
    assert(KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 61, cooldownLeft = 30))
    assert(KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 100, cooldownLeft = 30))
    assert(KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 40, cooldownLeft = 14))
    assert(KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 40, cooldownLeft = 0))
    assert(KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 20, cooldownLeft = 13))
    assert( ! KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 60, cooldownLeft = 15))
    assert( ! KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 60, cooldownLeft = 30))
    assert( ! KiteEngine.holdsMeleeGround(KiteProfiles.Default, totalHealth = 40, cooldownLeft = 30))
  }

  test("a nearly loaded gun plants for the volley") {
    assert(KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 0, hasHittable = true, shieldPoints = 79, maxShields = 80, hasMeleeNearby = false))
    assert(KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 6, hasHittable = true, shieldPoints = 40, maxShields = 80, hasMeleeNearby = false))
  }

  test("whole hulls belong to the line, never to the duel") {
    assert( ! KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 0, hasHittable = true, shieldPoints = 80, maxShields = 80, hasMeleeNearby = false))
    assert(KiteEngine.isWounded(shieldPoints = 79, maxShields = 80))
    assert( ! KiteEngine.isWounded(shieldPoints = 80, maxShields = 80))
    assert( ! KiteEngine.isWounded(shieldPoints = 0, maxShields = 0))
  }

  test("long cooldowns keep yielding, empty reach keeps moving") {
    assert( ! KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 7, hasHittable = true, shieldPoints = 80, maxShields = 80, hasMeleeNearby = false))
    assert( ! KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 0, hasHittable = false, shieldPoints = 80, maxShields = 80, hasMeleeNearby = false))
  }

  test("blades on top never plant") {
    assert( ! KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 0, hasHittable = true, shieldPoints = 80, maxShields = 80, hasMeleeNearby = true))
  }

  test("near-dead hulls never plant") {
    assert( ! KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 0, hasHittable = true, shieldPoints = 5, maxShields = 80, hasMeleeNearby = false))
    assert( ! KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 0, hasHittable = true, shieldPoints = 0, maxShields = 80, hasMeleeNearby = false))
  }

  test("shieldless hulls are never near-dead") {
    assert( ! KiteEngine.isNearDead(KiteProfiles.Default, shieldPoints = 0, maxShields = 0))
    assert( ! KiteEngine.shouldPlant(KiteProfiles.Default, cooldownLeft = 0, hasHittable = true, shieldPoints = 0, maxShields = 0, hasMeleeNearby = false))
  }

  test("near-dead hulls kite on melee contact alone, past the wound ladder") {
    assert(KiteEngine.shouldFleeNearDead(KiteProfiles.Default, shieldPoints = 5, maxShields = 80, enemyInMargin = true, hasMeleeNearby = true))
    assert( ! KiteEngine.shouldFleeNearDead(KiteProfiles.Default, shieldPoints = 6, maxShields = 80, enemyInMargin = true, hasMeleeNearby = true))
    assert( ! KiteEngine.shouldFleeNearDead(KiteProfiles.Default, shieldPoints = 5, maxShields = 80, enemyInMargin = false, hasMeleeNearby = true))
    assert( ! KiteEngine.shouldFleeNearDead(KiteProfiles.Default, shieldPoints = 0, maxShields = 0, enemyInMargin = true, hasMeleeNearby = true))
  }

  test("near-dead hulls hold their last volleys against guns alone") {
    assert( ! KiteEngine.shouldFleeNearDead(KiteProfiles.Default, shieldPoints = 5, maxShields = 80, enemyInMargin = true, hasMeleeNearby = false))
  }

  test("bleeding hulls never start a volley with blades inside 2.8 tiles") {
    assert(KiteEngine.holdsShot(KiteProfiles.Default, totalHealth = 200, nearestMeleeTiles = 0.0))
    assert(KiteEngine.holdsShot(KiteProfiles.Default, totalHealth = 66, nearestMeleeTiles = 0.0))
    assert(KiteEngine.holdsShot(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = 2.8))
    assert( ! KiteEngine.holdsShot(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = 2.79))
    assert( ! KiteEngine.holdsShot(KiteProfiles.Default, totalHealth = 40, nearestMeleeTiles = 0.0))
  }

  test("bleeding hulls flee first from melee inside the chase") {
    assert(KiteEngine.fleesFirst(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = 7.0))
    assert(KiteEngine.fleesFirst(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = 2.8))
    assert( ! KiteEngine.fleesFirst(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = 7.01))
    assert( ! KiteEngine.fleesFirst(KiteProfiles.Default, totalHealth = 66, nearestMeleeTiles = 2.0))
    assert( ! KiteEngine.fleesFirst(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = Double.PositiveInfinity))
  }

  test("fleeing hulls hold volleys for the edge, healthy hulls keep every leg") {
    assert(KiteEngine.plantsFromEdge(KiteProfiles.Default, totalHealth = 200, nearestMeleeTiles = 0.0, atEdge = false))
    assert(KiteEngine.plantsFromEdge(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = 5.0, atEdge = true))
    assert( ! KiteEngine.plantsFromEdge(KiteProfiles.Default, totalHealth = 65, nearestMeleeTiles = 5.0, atEdge = false))
    assert( ! KiteEngine.plantsFromEdge(KiteProfiles.Default, totalHealth = 40, nearestMeleeTiles = 2.0, atEdge = false))
  }
}
