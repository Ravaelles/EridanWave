package Micro.Actions.Combat.Decisioning.Kiting

import org.scalatest.funsuite.AnyFunSuite
import ProxyBwapi.Races.{Protoss, Zerg}

/**
 * Kite kernel verdicts: every pure decision the behavior composes, read
 * off an explicit profile. Merged from the per-duel suites, then split
 * with KiteEngine into one home per question - the verdicts never
 * changed, only their address did.
 */
class KiteKernelsSuite extends AnyFunSuite {

  test("wound levels follow total HP boundaries") {    assert(KiteProfiles.Default.isCriticallyWounded( 25))
    assert( ! KiteProfiles.Default.isCriticallyWounded( 26))
    assert(KiteProfiles.Default.isSeriouslyWounded( 65))
    assert(KiteProfiles.Default.isSeriouslyWounded( 25))
    assert( ! KiteProfiles.Default.isSeriouslyWounded( 66))
  }

  test("offset grows linearly with injury up to the maximum") {
    assert(KiteProfiles.Default.woundOffsetTiles( 0.0) == 0.0)
    assert(KiteProfiles.Default.woundOffsetTiles( 0.5) == KiteProfiles.Default.maxOffsetTiles / 2)
    assert(KiteProfiles.Default.woundOffsetTiles( 1.0) == KiteProfiles.Default.maxOffsetTiles)
  }

  private def retreat(
    totalHealth: Int,
    cooldownLeft: Int,
    enemyInMargin: Boolean = true,
    hasMeleeNearby: Boolean = false): Boolean =
    KiteProfiles.DragoonVsDragoons.shouldRetreatRanged( totalHealth, cooldownLeft, enemyInMargin, hasMeleeNearby)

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
    assert(KiteProfiles.Default.exemptFromVolley( 60))
    assert(KiteProfiles.Default.exemptFromVolley( 20))
    assert( ! KiteProfiles.Default.exemptFromVolley( 66))
  }

  test("a banked stock skips kiting, poverty kites") {
    assert( ! KiteProfiles.Default.skipKiting( 0))
    assert( ! KiteProfiles.Default.skipKiting( 999))
    assert(KiteProfiles.Default.skipKiting( 1000))
    assert(KiteProfiles.Default.skipKiting( 4000))
  }

  test("fresh hulls and ranged-only pressure never kite") {
    assert(KiteProfiles.DragoonVsDragoons.shouldKite( shieldWound = 15, meleeNearby = true))
    assert(KiteProfiles.DragoonVsDragoons.shouldKite( shieldWound = 80, meleeNearby = true))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldKite( shieldWound = 14, meleeNearby = true))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldKite( shieldWound = 0, meleeNearby = true))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldKite( shieldWound = 15, meleeNearby = false))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldKite( shieldWound = 80, meleeNearby = false))
  }

  test("contact floor never drops below the paced step") {
    assert(KiteEscape.contactYield(woundWantPixels = 0.0, pacedPixels = 96.0) == 96.0)
    assert(KiteEscape.contactYield(woundWantPixels = 120.0, pacedPixels = 96.0) == 120.0)
    assert(KiteEscape.contactYield(woundWantPixels = 96.0, pacedPixels = 96.0) == 96.0)
  }

  test("a loaded healthy hull with a victim never kites (1Drag_v_1Zeal)") {
    // Muzzle hot and hull whole: the volley plants instead of yielding
    // ground it could shoot from - the kite leg would own the frame and
    // the VolleyWaste ledger would never see the forgone shot.
    assert(KiteVolley.plantsLoadedVolley(cooldownLeft = 0, totalHealth = 40, hasVictim = true, hasHittable = true))
    assert(KiteVolley.plantsLoadedVolley(cooldownLeft = 0, totalHealth = 180, hasVictim = true, hasHittable = true))
    assert( ! KiteVolley.plantsLoadedVolley(cooldownLeft = 0, totalHealth = 39, hasVictim = true, hasHittable = true))
    assert( ! KiteVolley.plantsLoadedVolley(cooldownLeft = 1, totalHealth = 180, hasVictim = true, hasHittable = true))
    assert( ! KiteVolley.plantsLoadedVolley(cooldownLeft = 0, totalHealth = 180, hasVictim = false, hasHittable = true))
  }

  test("a loaded gun with nothing hittable never plants into an approach (1Drag_v_1Zeal)") {
    // Planting out of range parks the hull while the chaser closes for
    // free - the duel below owns the approach instead.
    assert( ! KiteVolley.plantsLoadedVolley(cooldownLeft = 0, totalHealth = 180, hasVictim = true, hasHittable = false))
    assert( ! KiteVolley.plantsLoadedVolley(cooldownLeft = 0, totalHealth = 40, hasVictim = true, hasHittable = false))
  }

  test("a duo plants together: exactly one live mate is the whole pack (2Drag_v_3Zeal)") {
    // One mate is the pack here - shared volleys flip the math while
    // lone kites donate the duo one hull at a time. Two-plus mates
    // keep the pack plant above; mateless hulls keep the lone kite.
    assert(KiteVolley.duoPlantMates == 1)
    assert(KiteVolley.plantsDuoWithMate(dragoonMatesCount = 1))
    assert( ! KiteVolley.plantsDuoWithMate(dragoonMatesCount = 0))
    assert( ! KiteVolley.plantsDuoWithMate(dragoonMatesCount = 2))
  }

  test("a cooling dragoon never stops kiting inside contact (1Drag_v_1Zeal)") {
    // Owner order: cooldown>=5 plus melee inside 2.8 tiles always kites -
    // walking those frames in on Walk/AttackMove donates contact for
    // nothing. No health, facing, chase or matchup gates: the radius
    // plus the gun is the whole rule, fresh shields included.
    assert(KitePress.pressesContact(isDragoon = true, cooldownLeft = 5, meleeClose28 = true, hasVictim = true))
    assert(KitePress.pressesContact(isDragoon = true, cooldownLeft = 30, meleeClose28 = true, hasVictim = true))
    assert( ! KitePress.pressesContact(isDragoon = true, cooldownLeft = 4, meleeClose28 = true, hasVictim = true))
    assert( ! KitePress.pressesContact(isDragoon = true, cooldownLeft = 5, meleeClose28 = false, hasVictim = true))
    assert( ! KitePress.pressesContact(isDragoon = true, cooldownLeft = 5, meleeClose28 = true, hasVictim = false))
    assert( ! KitePress.pressesContact(isDragoon = false, cooldownLeft = 5, meleeClose28 = true, hasVictim = true))
  }

  test("a cooling wounded blade yields early in PvZ (10Zeal_v_Lings)") {
    // Owner order: cooldown>=10 plus twenty-plus shield wound with
    // lings in the margin kites - #239 stood f150-174 through sixty
    // shield damage and died f219; the grind math only works when
    // blades re-engage loaded. UMS PvZ only; ladder keeps today's
    // holds.
    assert(KitePress.kitesEarlyBlade(umsMode = true, foeLing = true, cooldownLeft = 10, shieldWound = 20))
    assert(KitePress.kitesEarlyBlade(umsMode = true, foeLing = true, cooldownLeft = 30, shieldWound = 59))
    assert( ! KitePress.kitesEarlyBlade(umsMode = true, foeLing = true, cooldownLeft = 9, shieldWound = 20))
    assert( ! KitePress.kitesEarlyBlade(umsMode = true, foeLing = true, cooldownLeft = 10, shieldWound = 19))
    assert( ! KitePress.kitesEarlyBlade(umsMode = true, foeLing = false, cooldownLeft = 30, shieldWound = 59))
    assert( ! KitePress.kitesEarlyBlade(umsMode = false, foeLing = true, cooldownLeft = 30, shieldWound = 59))
  }

  test("a cooling scratched blade dueling melee kites on ladder") {
    // Owner order (Steamhammer grind): cooldown>=6 plus thirteen-plus
    // shield wound with a melee victim kites - standing the cooldown
    // donates the surround while the next volley is still frames out.
    // Ladder only: UMS keeps the early-blade bar, mirrors keep theirs.
    assert(KitePress.thinBladeKiteCooldownFrames == 6)
    assert(KitePress.thinBladeKiteWound == 13)
    assert(KitePress.kitesThinBlade(umsMode = false, isZealot = true, pvzDuel = true, cooldownLeft = 6, shieldWound = 13, meleeVictim = true))
    assert(KitePress.kitesThinBlade(umsMode = false, isZealot = true, pvzDuel = true, cooldownLeft = 30, shieldWound = 59, meleeVictim = true))
    assert( ! KitePress.kitesThinBlade(umsMode = false, isZealot = true, pvzDuel = true, cooldownLeft = 5, shieldWound = 13, meleeVictim = true))
    assert( ! KitePress.kitesThinBlade(umsMode = false, isZealot = true, pvzDuel = true, cooldownLeft = 6, shieldWound = 12, meleeVictim = true))
    assert( ! KitePress.kitesThinBlade(umsMode = false, isZealot = true, pvzDuel = true, cooldownLeft = 6, shieldWound = 13, meleeVictim = false))
    assert( ! KitePress.kitesThinBlade(umsMode = false, isZealot = true, pvzDuel = false, cooldownLeft = 30, shieldWound = 59, meleeVictim = true))
    assert( ! KitePress.kitesThinBlade(umsMode = true, isZealot = true, pvzDuel = true, cooldownLeft = 30, shieldWound = 59, meleeVictim = true))
    assert( ! KitePress.kitesThinBlade(umsMode = false, isZealot = false, pvzDuel = true, cooldownLeft = 30, shieldWound = 59, meleeVictim = true))
  }

  test("a kite step landing closer than it starts never runs") {
    assert(KiteEscape.abortsNearerStep(distDestPx = 90.0, distNowPx = 100.0))
    assert( ! KiteEscape.abortsNearerStep(distDestPx = 100.0, distNowPx = 100.0))
    assert( ! KiteEscape.abortsNearerStep(distDestPx = 110.0, distNowPx = 100.0))
  }

  test("a lone duo mate past the pack band pulls the escape home (2Drag_v_3Zeal)") {
    assert(KiteEscape.shouldCohere(mateCount = 1, mateDistTiles = 7.0, leashTiles = 6.0))
    assert(KiteEscape.shouldCohere(mateCount = 1, mateDistTiles = 21.0, leashTiles = 6.0))
    assert( ! KiteEscape.shouldCohere(mateCount = 1, mateDistTiles = 6.0, leashTiles = 6.0))
    assert( ! KiteEscape.shouldCohere(mateCount = 1, mateDistTiles = 5.0, leashTiles = 6.0))
    assert( ! KiteEscape.shouldCohere(mateCount = 0, mateDistTiles = 21.0, leashTiles = 6.0))
    assert( ! KiteEscape.shouldCohere(mateCount = 2, mateDistTiles = 21.0, leashTiles = 6.0))
  }

  test("a kite step landing inside 3.5 tiles of the foe never runs (2Drag_v_3Zeal)") {
    // A step that arrives into contact re-picks every frame and never
    // reaches top speed - short steps that close the gap donate the
    // swing they were meant to buy, so the leg picks a new point
    // instead of shuffling in place.
    assert(KiteEscape.foeClearTiles == 3.5)
    assert(KiteEscape.clearsFoe(distPx = 3.5 * 32.0))
    assert(KiteEscape.clearsFoe(distPx = 10.0 * 32.0))
    assert( ! KiteEscape.clearsFoe(distPx = 3.49 * 32.0))
    assert( ! KiteEscape.clearsFoe(distPx = 0.0))
  }

  test("cooling guns hold their volleys, loaded guns hold the edge") {
    assert(KiteProfiles.DragoonVsDragoons.holdsForVolley( cooldownLeft = 0))
    assert(KiteProfiles.DragoonVsDragoons.holdsForVolley( cooldownLeft = 10))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsForVolley( cooldownLeft = 11))
    assert(KiteProfiles.Default.holdsTheEdge( distTiles = 3.3, rangeTiles = 4.0))
    assert(KiteProfiles.Default.holdsTheEdge( distTiles = 4.0, rangeTiles = 4.0))
    assert( ! KiteProfiles.Default.holdsTheEdge( distTiles = 3.2, rangeTiles = 4.0))
  }

  test("edge-capped steps never walk out of range") {
    assert(math.abs(KiteEscape.edgeCappedYield(stepPixels = 128.0, distTiles = 2.0, rangeTiles = 4.0, edgeTiles = 0.7) - 1.3 * 32.0) < 1e-9)
    assert(math.abs(KiteEscape.edgeCappedYield(stepPixels = 128.0, distTiles = 3.0, rangeTiles = 4.0, edgeTiles = 0.7) - 0.3 * 32.0) < 1e-9)
    assert(KiteEscape.edgeCappedYield(stepPixels = 128.0, distTiles = 3.5, rangeTiles = 4.0, edgeTiles = 0.7) == 0.0)
  }

  test("pins the lone-blade chase, leash and escape") {
    assert(KiteProfiles.Default.chaseTiles == 7.0)
    assert(KiteProfiles.Default.packBandTiles == 6.0)
    assert(KiteProfiles.DragoonVsDragoons.meleeEscapeTiles == 1.0)
    assert(KiteProfiles.Default.steadyHoldFrames == 8)
  }

  test("an approaching blade starts the kite before contact") {
    assert(KiteEscape.shouldChase(distTiles = 7.0, chaseTiles = 7.0))
    assert(KiteEscape.shouldChase(distTiles = 3.0, chaseTiles = 7.0))
    assert( ! KiteEscape.shouldChase(distTiles = 7.1, chaseTiles = 7.0))
  }

  test("a lone blade with no guns nearby belongs to the duel, not the line") {
    assert(KiteEscape.loneBladeDuel(gunsNear = false, meleeChase = true, melee = false))
    assert( ! KiteEscape.loneBladeDuel(gunsNear = true, meleeChase = true, melee = false))
    assert( ! KiteEscape.loneBladeDuel(gunsNear = false, meleeChase = false, melee = false))
    assert( ! KiteEscape.loneBladeDuel(gunsNear = false, meleeChase = true, melee = true))
  }

  test("unoutrunnable pressers are traded, slower ones are kited to the edge") {
    assert(KiteEscape.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 6.0))
    assert(KiteEscape.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 5.0))
    assert( ! KiteEscape.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 4.0))
    assert( ! KiteEscape.shouldTradeContact(unitTopSpeed = 5.0, fastestBladeSpeed = 0.0))
  }

  test("the duel owns contact, hittable guns and seen enemies in range") {
    assert(KiteEscape.duelInReach(hasContact = true, hasHittable = false, seenNear = false))
    assert(KiteEscape.duelInReach(hasContact = false, hasHittable = true, seenNear = false))
    assert(KiteEscape.duelInReach(hasContact = false, hasHittable = false, seenNear = true))
    assert( ! KiteEscape.duelInReach(hasContact = false, hasHittable = false, seenNear = false))
  }

  test("a held heading survives jitter but releases on turns and lapses") {
    assert( ! KiteProfiles.Default.shouldRefreshHeading( lastFrame = 10, frame = 12))
    assert(KiteProfiles.Default.shouldRefreshHeading( lastFrame = 10, frame = 18))
    assert(KiteProfiles.Default.shouldRefreshHeading( lastFrame = 100, frame = 5))
    assert(KiteEscape.holdsHeading(freshRadians = 0.1, heldRadians = 0.0, coneRadians = math.Pi / 4))
    assert( ! KiteEscape.holdsHeading(freshRadians = 1.0, heldRadians = 0.0, coneRadians = math.Pi / 4))
  }

  test("the leash pulls home but never toward the chaser") {
    assert(KiteEscape.shouldLeash(distFriendTiles = 6.1, leashTiles = 6.0, distFriendFoePx = 400.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEscape.shouldLeash(distFriendTiles = 6.0, leashTiles = 6.0, distFriendFoePx = 400.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEscape.shouldLeash(distFriendTiles = 10.0, leashTiles = 6.0, distFriendFoePx = 100.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEscape.shouldLeash(distFriendTiles = 10.0, leashTiles = 6.0, distFriendFoePx = 50.0, distUnitFoePx = 100.0, alignedAway = true))
    assert( ! KiteEscape.shouldLeash(distFriendTiles = 10.0, leashTiles = 6.0, distFriendFoePx = 400.0, distUnitFoePx = 100.0, alignedAway = false))
  }

  test("the run home must head away from the foe") {
    val unit = new Mathematics.Points.Pixel(0, 0)
    val north = new Mathematics.Points.Pixel(0, 100)
    val foeSouth = new Mathematics.Points.Pixel(0, -100)
    assert(KiteEscape.alignedAway(unit, north, foeSouth))
    assert( ! KiteEscape.alignedAway(unit, foeSouth, foeSouth))
    assert( ! KiteEscape.alignedAway(unit, new Mathematics.Points.Pixel(100, 0), foeSouth))
  }

  test("a loaded hull with blades on top still steps out") {
    assert(KiteEscape.escapeYield(stepPixels = 0.0, escapeTiles = 1.0) == 32.0)
    assert(KiteEscape.escapeYield(stepPixels = 64.0, escapeTiles = 1.0) == 64.0)
  }

  test("pvp cooling allowance: 18+ frames of wait with pressure means kite") {
    assert(KiteProfiles.DragoonVsDragoons.kitesWhileCooling( pvp = true, cooldownLeft = 18, enemyPressing = true))
    assert(KiteProfiles.DragoonVsDragoons.kitesWhileCooling( pvp = true, cooldownLeft = 30, enemyPressing = true))
    assert( ! KiteProfiles.DragoonVsDragoons.kitesWhileCooling( pvp = true, cooldownLeft = 17, enemyPressing = true))
    assert( ! KiteProfiles.DragoonVsDragoons.kitesWhileCooling( pvp = true, cooldownLeft = 30, enemyPressing = false))
    assert( ! KiteProfiles.DragoonVsDragoons.kitesWhileCooling( pvp = false, cooldownLeft = 30, enemyPressing = true))
  }

  test("fresh, loaded and clear hulls hold their fire instead of kiting") {
    assert(KiteProfiles.DragoonVsDragoons.holdsFire( cooldownLeft = 0, hitPoints = 100, enemyClose = false))
    assert(KiteProfiles.DragoonVsDragoons.holdsFire( cooldownLeft = 15, hitPoints = 80, enemyClose = false))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsFire( cooldownLeft = 16, hitPoints = 80, enemyClose = false))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsFire( cooldownLeft = 0, hitPoints = 79, enemyClose = false))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsFire( cooldownLeft = 0, hitPoints = 80, enemyClose = true))
  }

  test("cooling-but-healthy hulls hold their volleys in range") {
    assert(KiteProfiles.DragoonVsDragoons.holdsVolley( cooldownLeft = 20, totalHealth = 81))
    assert(KiteProfiles.DragoonVsDragoons.holdsVolley( cooldownLeft = 30, totalHealth = 100))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsVolley( cooldownLeft = 19, totalHealth = 100))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsVolley( cooldownLeft = 20, totalHealth = 80))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsVolley( cooldownLeft = 0, totalHealth = 100))
  }

  test("a cooling dragoon with blades on top always yields, loaded or fresh") {
    assert(KiteProfiles.DragoonVsDragoons.mustFleeContact( cooldownLeft = 15, meleeContact = true, totalHealth = 54))
    assert(KiteProfiles.DragoonVsDragoons.mustFleeContact( cooldownLeft = 30, meleeContact = true, totalHealth = 40))
    assert( ! KiteProfiles.DragoonVsDragoons.mustFleeContact( cooldownLeft = 15, meleeContact = true, totalHealth = 55))
    assert( ! KiteProfiles.DragoonVsDragoons.mustFleeContact( cooldownLeft = 15, meleeContact = true, totalHealth = 100))
    assert( ! KiteProfiles.DragoonVsDragoons.mustFleeContact( cooldownLeft = 14, meleeContact = true, totalHealth = 40))
    assert( ! KiteProfiles.DragoonVsDragoons.mustFleeContact( cooldownLeft = 15, meleeContact = false, totalHealth = 40))
  }

  test("a cooling dragoon always hides from templars, cooldown six and up") {
    assert(KiteProfiles.DragoonVsDragoons.mustHideFromTemplar( cooldownLeft = 6, templarNear = true))
    assert(KiteProfiles.DragoonVsDragoons.mustHideFromTemplar( cooldownLeft = 30, templarNear = true))
    assert( ! KiteProfiles.DragoonVsDragoons.mustHideFromTemplar( cooldownLeft = 5, templarNear = true))
    assert( ! KiteProfiles.DragoonVsDragoons.mustHideFromTemplar( cooldownLeft = 30, templarNear = false))
  }

  private def retreatMelee(
    totalHp: Int = 200,
    coolingDown: Boolean = true,
    hasSlowLingNearby: Boolean = false,
    hasSpeedlingNearby: Boolean = false,
    packIntact: Boolean = false,
    outnumberedByZealots: Boolean = false,
    attackingMelee: Boolean = false): Boolean =
    KiteProfiles.ZealotVsProtoss.shouldRetreatMelee( totalHp, coolingDown, hasSlowLingNearby, hasSpeedlingNearby, packIntact, outnumberedByZealots, attackingMelee)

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
    assert( ! KiteRetreat.requiresFormation(melee = true))
    assert(KiteRetreat.requiresFormation(melee = false))
  }

  test("a pressed hull with no slot still duels, posts and marches keep the gate (2Drag_v_3Zeal)") {
    // A mated hull with no slot has no line to dress - but contact owns
    // the feet: pressed it duels anyway instead of standing in the press
    // without legs. Post-holders and unpressed hulls keep today's gate.
    assert( ! KiteRetreat.holdsForFormation(melee = true, engaged = false, hasMates = true, holdsPost = false, pressed = true))
    assert( ! KiteRetreat.holdsForFormation(melee = false, engaged = true, hasMates = true, holdsPost = false, pressed = true))
    assert( ! KiteRetreat.holdsForFormation(melee = false, engaged = false, hasMates = false, holdsPost = false, pressed = true))
    assert( ! KiteRetreat.holdsForFormation(melee = false, engaged = false, hasMates = true, holdsPost = false, pressed = true))
    assert(KiteRetreat.holdsForFormation(melee = false, engaged = false, hasMates = true, holdsPost = true, pressed = true))
    assert(KiteRetreat.holdsForFormation(melee = false, engaged = false, hasMates = true, holdsPost = false, pressed = false))
  }

  test("calm healthy-enough blades hold instead of kiting") {
    assert(KiteProfiles.ZealotVsProtoss.holdsWhenCalm( framesSinceDamage = 41, totalHp = 42))
    assert(KiteProfiles.ZealotVsProtoss.holdsWhenCalm( framesSinceDamage = 400, totalHp = 160))
    assert( ! KiteProfiles.ZealotVsProtoss.holdsWhenCalm( framesSinceDamage = 40, totalHp = 160))
    assert( ! KiteProfiles.ZealotVsProtoss.holdsWhenCalm( framesSinceDamage = 41, totalHp = 41))
    assert( ! KiteProfiles.ZealotVsProtoss.holdsWhenCalm( framesSinceDamage = 0, totalHp = 160))
  }

  test("blades whose mates average less hold instead of kiting") {
    assert(KiteRetreat.standsWithWeakerPack(mateHpTotal = 60, mateCount = 2, myHp = 100))
    assert(KiteRetreat.standsWithWeakerPack(mateHpTotal = 30, mateCount = 1, myHp = 31))
    assert( ! KiteRetreat.standsWithWeakerPack(mateHpTotal = 0, mateCount = 0, myHp = 100))
    assert( ! KiteRetreat.standsWithWeakerPack(mateHpTotal = 100, mateCount = 2, myHp = 50))
    assert( ! KiteRetreat.standsWithWeakerPack(mateHpTotal = 200, mateCount = 2, myHp = 100))
  }

  test("a detached blade holds formation instead of dueling alone") {
    assert(KiteProfiles.Default.holdsForPack( isMelee = true, hasPack = true, nearestMateTiles = 6.1, nearestFoeTiles = 7.0))
    assert(KiteProfiles.Default.holdsForPack( isMelee = true, hasPack = true, nearestMateTiles = 60.0, nearestFoeTiles = 0.0))
    assert( ! KiteProfiles.Default.holdsForPack( isMelee = false, hasPack = true, nearestMateTiles = 6.1, nearestFoeTiles = 7.0))
    assert( ! KiteProfiles.Default.holdsForPack( isMelee = true, hasPack = false, nearestMateTiles = 99.0, nearestFoeTiles = 7.0))
    assert( ! KiteProfiles.Default.holdsForPack( isMelee = true, hasPack = true, nearestMateTiles = 6.0, nearestFoeTiles = 7.0))
    assert( ! KiteProfiles.Default.holdsForPack( isMelee = true, hasPack = true, nearestMateTiles = 60.0, nearestFoeTiles = 7.1))
  }

  test("healthy blades and loaded swings hold instead of kiting") {
    assert(KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 61, cooldownLeft = 30))
    assert(KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 100, cooldownLeft = 30))
    assert(KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 40, cooldownLeft = 14))
    assert(KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 40, cooldownLeft = 0))
    assert(KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 20, cooldownLeft = 13))
    assert( ! KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 60, cooldownLeft = 15))
    assert( ! KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 60, cooldownLeft = 30))
    assert( ! KiteProfiles.ZealotVsProtoss.holdsMeleeGround( totalHealth = 40, cooldownLeft = 30))
  }

  test("a nearly loaded gun plants for the volley") {
    assert(KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 0, hasHittable = true, shieldPoints = 79, maxShields = 80, hasMeleeNearby = false))
    assert(KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 6, hasHittable = true, shieldPoints = 40, maxShields = 80, hasMeleeNearby = false))
  }

  test("whole hulls belong to the line, never to the duel") {
    assert( ! KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 0, hasHittable = true, shieldPoints = 80, maxShields = 80, hasMeleeNearby = false))
    assert(KiteWounds.isWounded(shieldPoints = 79, maxShields = 80))
    assert( ! KiteWounds.isWounded(shieldPoints = 80, maxShields = 80))
    assert( ! KiteWounds.isWounded(shieldPoints = 0, maxShields = 0))
  }

  test("long cooldowns keep yielding, empty reach keeps moving") {
    assert( ! KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 7, hasHittable = true, shieldPoints = 80, maxShields = 80, hasMeleeNearby = false))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 0, hasHittable = false, shieldPoints = 80, maxShields = 80, hasMeleeNearby = false))
  }

  test("blades on top never plant") {
    assert( ! KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 0, hasHittable = true, shieldPoints = 80, maxShields = 80, hasMeleeNearby = true))
  }

  test("near-dead hulls never plant") {
    assert( ! KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 0, hasHittable = true, shieldPoints = 5, maxShields = 80, hasMeleeNearby = false))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 0, hasHittable = true, shieldPoints = 0, maxShields = 80, hasMeleeNearby = false))
  }

  test("shieldless hulls are never near-dead") {
    assert( ! KiteProfiles.DragoonVsDragoons.isNearDead( shieldPoints = 0, maxShields = 0))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldPlant( cooldownLeft = 0, hasHittable = true, shieldPoints = 0, maxShields = 0, hasMeleeNearby = false))
  }

  test("near-dead hulls kite on melee contact alone, past the wound ladder") {
    assert(KiteProfiles.DragoonVsDragoons.shouldFleeNearDead( shieldPoints = 5, maxShields = 80, enemyInMargin = true, hasMeleeNearby = true))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldFleeNearDead( shieldPoints = 6, maxShields = 80, enemyInMargin = true, hasMeleeNearby = true))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldFleeNearDead( shieldPoints = 5, maxShields = 80, enemyInMargin = false, hasMeleeNearby = true))
    assert( ! KiteProfiles.DragoonVsDragoons.shouldFleeNearDead( shieldPoints = 0, maxShields = 0, enemyInMargin = true, hasMeleeNearby = true))
  }

  test("near-dead hulls hold their last volleys against guns alone") {
    assert( ! KiteProfiles.DragoonVsDragoons.shouldFleeNearDead( shieldPoints = 5, maxShields = 80, enemyInMargin = true, hasMeleeNearby = false))
  }

  test("bleeding hulls never start a volley with blades inside 2.8 tiles") {
    assert(KiteProfiles.DragoonVsDragoons.holdsShot( totalHealth = 200, nearestMeleeTiles = 0.0))
    assert(KiteProfiles.DragoonVsDragoons.holdsShot( totalHealth = 66, nearestMeleeTiles = 0.0))
    assert(KiteProfiles.DragoonVsDragoons.holdsShot( totalHealth = 65, nearestMeleeTiles = 2.8))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsShot( totalHealth = 65, nearestMeleeTiles = 2.79))
    assert( ! KiteProfiles.DragoonVsDragoons.holdsShot( totalHealth = 40, nearestMeleeTiles = 0.0))
  }

  test("bleeding hulls flee first from melee inside the chase") {
    assert(KiteProfiles.DragoonVsDragoons.fleesFirst( totalHealth = 65, nearestMeleeTiles = 7.0))
    assert(KiteProfiles.DragoonVsDragoons.fleesFirst( totalHealth = 65, nearestMeleeTiles = 2.8))
    assert( ! KiteProfiles.DragoonVsDragoons.fleesFirst( totalHealth = 65, nearestMeleeTiles = 7.01))
    assert( ! KiteProfiles.DragoonVsDragoons.fleesFirst( totalHealth = 66, nearestMeleeTiles = 2.0))
    assert( ! KiteProfiles.DragoonVsDragoons.fleesFirst( totalHealth = 65, nearestMeleeTiles = Double.PositiveInfinity))
  }

  test("fleeing hulls hold volleys for the edge, healthy hulls keep every leg") {
    assert(KiteProfiles.DragoonVsDragoons.plantsFromEdge( totalHealth = 200, nearestMeleeTiles = 0.0, atEdge = false))
    assert(KiteProfiles.DragoonVsDragoons.plantsFromEdge( totalHealth = 65, nearestMeleeTiles = 5.0, atEdge = true))
    assert( ! KiteProfiles.DragoonVsDragoons.plantsFromEdge( totalHealth = 65, nearestMeleeTiles = 5.0, atEdge = false))
    assert( ! KiteProfiles.DragoonVsDragoons.plantsFromEdge( totalHealth = 40, nearestMeleeTiles = 2.0, atEdge = false))
  }

  test("pvz dragoons kite the swarm, only whole hulls without melee hold") {
    assert( ! KitePress.kitesZergDuel(shieldWound = 0, meleeWithin2Tiles = false))
    assert(KitePress.kitesZergDuel(shieldWound = 0, meleeWithin2Tiles = true))
    assert(KitePress.kitesZergDuel(shieldWound = 1, meleeWithin2Tiles = false))
    assert(KitePress.kitesZergDuel(shieldWound = 14, meleeWithin2Tiles = false))
  }

  test("a dying hull boxed by its pack clears the escape, whole or spaced hulls never") {
    assert(KitePress.clearsEscape(shieldPoints = 10, mateCount = 3))
    assert(KitePress.clearsEscape(shieldPoints = 0, mateCount = 5))
    assert( ! KitePress.clearsEscape(shieldPoints = 11, mateCount = 3))
    assert( ! KitePress.clearsEscape(shieldPoints = 10, mateCount = 2))
    assert( ! KitePress.clearsEscape(shieldPoints = 80, mateCount = 9))
  }

  test("fast blades closing through the chase press a cooling PvZ gun early") {
    assert(KitePress.pressesEarly(pvzDuel = true, cooling = true, meleeChase = true))
    assert( ! KitePress.pressesEarly(pvzDuel = true, cooling = false, meleeChase = true))
    assert( ! KitePress.pressesEarly(pvzDuel = true, cooling = true, meleeChase = false))
    assert( ! KitePress.pressesEarly(pvzDuel = false, cooling = true, meleeChase = true))
  }

  test("cooling dragoons yield to lings inside 3.3 tiles, whatever the chase says") {
    val dragoon = KiteProfiles.DragoonVsZerg
    assert(dragoon.lingPressCooldownFrames == 7)
    assert(dragoon.lingPressTiles == 3.3)
    assert(KitePress.pressesLings(dragoon, pvzDuel = true, cooldownLeft = 7, lingClose33 = true))
    assert(KitePress.pressesLings(dragoon, pvzDuel = true, cooldownLeft = 30, lingClose33 = true))
    assert( ! KitePress.pressesLings(dragoon, pvzDuel = true, cooldownLeft = 6, lingClose33 = true))
    assert( ! KitePress.pressesLings(dragoon, pvzDuel = true, cooldownLeft = 7, lingClose33 = false))
    assert( ! KitePress.pressesLings(dragoon, pvzDuel = false, cooldownLeft = 7, lingClose33 = true))
  }

  test("a pressed PvZ dragoon kites while cooling, only triple eval stands it") {
    // Owner order (Drag_v_LingsUpg): health never stands the trade -
    // only full shields with triple local skim trade instead of
    // yielding. The kite owns everything cooling past six frames; the
    // plant owns loaded guns.
    assert(KitePress.lingKiteCooldownFrames == 6)
    assert(KitePress.lingStandEvalRatio == 3.0)
    assert(KitePress.kitesLingsAbsolute(cooldownLeft = 7, lingPressing = true, shieldWound = 30, localSkimRatio = 0.0))
    assert(KitePress.kitesLingsAbsolute(cooldownLeft = 7, lingPressing = true, shieldWound = 0, localSkimRatio = 0.0))
    assert(KitePress.kitesLingsAbsolute(cooldownLeft = 30, lingPressing = true, shieldWound = 80, localSkimRatio = 1.5))
    assert( ! KitePress.kitesLingsAbsolute(cooldownLeft = 7, lingPressing = true, shieldWound = 0, localSkimRatio = 3.0))
    assert( ! KitePress.kitesLingsAbsolute(cooldownLeft = 7, lingPressing = true, shieldWound = 0, localSkimRatio = 9.0))
    assert(KitePress.kitesLingsAbsolute(cooldownLeft = 7, lingPressing = true, shieldWound = 0, localSkimRatio = 2.99))
    assert( ! KitePress.kitesLingsAbsolute(cooldownLeft = 6, lingPressing = true, shieldWound = 30, localSkimRatio = 0.0))
    assert( ! KitePress.kitesLingsAbsolute(cooldownLeft = 0, lingPressing = true, shieldWound = 0, localSkimRatio = 0.0))
    assert( ! KitePress.kitesLingsAbsolute(cooldownLeft = 7, lingPressing = false, shieldWound = 30, localSkimRatio = 0.0))
  }

  test("only full shields with triple eval stand a press down") {
    assert(KitePress.standsOverwhelmingLings(shieldWound = 0, localSkimRatio = 3.0))
    assert(KitePress.standsOverwhelmingLings(shieldWound = 0, localSkimRatio = 9.0))
    assert( ! KitePress.standsOverwhelmingLings(shieldWound = 0, localSkimRatio = 2.99))
    assert( ! KitePress.standsOverwhelmingLings(shieldWound = 1, localSkimRatio = 9.0))
  }

  test("cooling dragoons yield to melee inside 3.4 tiles in the mirror, unconditionally") {
    val dragoon = KiteProfiles.DragoonVsDragoons
    assert(dragoon.pvpPressCooldownFrames == 7)
    assert(dragoon.pvpPressTiles == 3.4)
    assert(KitePress.pressesPvp(dragoon, pvpRules = true, cooldownLeft = 7, meleeClose34 = true))
    assert(KitePress.pressesPvp(dragoon, pvpRules = true, cooldownLeft = 30, meleeClose34 = true))
    assert( ! KitePress.pressesPvp(dragoon, pvpRules = true, cooldownLeft = 6, meleeClose34 = true))
    assert( ! KitePress.pressesPvp(dragoon, pvpRules = true, cooldownLeft = 7, meleeClose34 = false))
    assert( ! KitePress.pressesPvp(dragoon, pvpRules = false, cooldownLeft = 7, meleeClose34 = true))
  }

  test("the wounded floor rides the class, dragoons bill the tuned knob") {
    // Owner order: one method, never two knobs - dragoons kite off the
    // A/B-tuned floor below, every other class holds sixty until its
    // own game names a number.
    assert(KiteWounds.woundedFleeHp(Protoss.Dragoon) == KiteWounds.dragoonWoundedFleeHp)
    assert(KiteWounds.woundedFleeHp(Protoss.Zealot) == 60)
    assert(KiteWounds.woundedFleeHp(Zerg.Hydralisk) == 60)
  }

  test("wounded dragoons kite melee inside 3.7 tiles until the gun loads") {
    // The boundary rides the dragoon knob, never a hardcoded number -
    // the A/B tunes the knob, the suite pins the edge around it.
    val floor = KiteWounds.dragoonWoundedFleeHp
    assert(KiteWounds.woundedFleeHp(Protoss.Dragoon) == floor)
    assert(KiteWounds.woundedMeleeTiles == 3.7)
    assert(KiteWounds.kitesWounded(pvzDuel = true, pvpRules = false, totalHp = floor, cooldownLeft = 15, meleeClose37 = true, woundHp = floor))
    assert(KiteWounds.kitesWounded(pvzDuel = true, pvpRules = false, totalHp = 20, cooldownLeft = 1, meleeClose37 = true, woundHp = floor))
    assert( ! KiteWounds.kitesWounded(pvzDuel = true, pvpRules = false, totalHp = floor, cooldownLeft = 0, meleeClose37 = true, woundHp = floor))
    assert( ! KiteWounds.kitesWounded(pvzDuel = true, pvpRules = false, totalHp = floor + 1, cooldownLeft = 15, meleeClose37 = true, woundHp = floor))
    assert( ! KiteWounds.kitesWounded(pvzDuel = true, pvpRules = false, totalHp = floor, cooldownLeft = 15, meleeClose37 = false, woundHp = floor))
    assert( ! KiteWounds.kitesWounded(pvzDuel = false, pvpRules = false, totalHp = floor, cooldownLeft = 15, meleeClose37 = true, woundHp = floor))
  }

  test("half-shield dragoons with a long-empty gun always yield (16Drag_v_16Drag)") {
    // Owner order A/B: yield on a burned-through battery (twenty shields
    // with twelve-plus frames) or on a holed hull (eighty total HP with
    // six-plus frames) - hit points never come back, so a holed hull
    // spends nothing standing. Longer guns keep their plant: a victim
    // that outranges us is shot standing, never kited away.
    assert(KiteWounds.shieldKiteDeepShields == 20)
    assert(KiteWounds.shieldKiteDeepCooldown == 12)
    assert(KiteWounds.hullKiteHp == 80)
    assert(KiteWounds.hullKiteCooldown == 6)
    assert(KiteWounds.kitesShields(pvzDuel = false, pvpRules = true, shieldPoints = 20, totalHp = 120, cooldownLeft = 12, outrangedVictim = false))
    assert(KiteWounds.kitesShields(pvzDuel = true, pvpRules = false, shieldPoints = 80, totalHp = 80, cooldownLeft = 6, outrangedVictim = false))
    assert(KiteWounds.kitesShields(pvzDuel = true, pvpRules = false, shieldPoints = 0, totalHp = 10, cooldownLeft = 30, outrangedVictim = false))
    assert( ! KiteWounds.kitesShields(pvzDuel = false, pvpRules = true, shieldPoints = 20, totalHp = 120, cooldownLeft = 12, outrangedVictim = true))
    assert( ! KiteWounds.kitesShields(pvzDuel = false, pvpRules = true, shieldPoints = 21, totalHp = 120, cooldownLeft = 12, outrangedVictim = false))
    assert( ! KiteWounds.kitesShields(pvzDuel = false, pvpRules = true, shieldPoints = 20, totalHp = 120, cooldownLeft = 11, outrangedVictim = false))
    assert( ! KiteWounds.kitesShields(pvzDuel = false, pvpRules = true, shieldPoints = 80, totalHp = 81, cooldownLeft = 11, outrangedVictim = false))
    assert( ! KiteWounds.kitesShields(pvzDuel = false, pvpRules = false, shieldPoints = 0, totalHp = 0, cooldownLeft = 30, outrangedVictim = false))
  }

  test("wounded mirror duels kite the same way (1DragWounded_v_1Zeal)") {
    // Same shape as the PvZ wounded duel, mirror seat: a dying dragoon
    // yields closing blades until loaded instead of trading standing.
    assert(KiteWounds.kitesWounded(pvzDuel = false, pvpRules = true, totalHp = KiteWounds.dragoonWoundedFleeHp, cooldownLeft = 15, meleeClose37 = true, woundHp = KiteWounds.dragoonWoundedFleeHp))
    assert( ! KiteWounds.kitesWounded(pvzDuel = false, pvpRules = true, totalHp = KiteWounds.dragoonWoundedFleeHp, cooldownLeft = 0, meleeClose37 = true, woundHp = KiteWounds.dragoonWoundedFleeHp))
    assert( ! KiteWounds.kitesWounded(pvzDuel = false, pvpRules = true, totalHp = KiteWounds.dragoonWoundedFleeHp + 1, cooldownLeft = 15, meleeClose37 = true, woundHp = KiteWounds.dragoonWoundedFleeHp))
    assert( ! KiteWounds.kitesWounded(pvzDuel = false, pvpRules = false, totalHp = KiteWounds.dragoonWoundedFleeHp, cooldownLeft = 15, meleeClose37 = true, woundHp = KiteWounds.dragoonWoundedFleeHp))
  }

  test("wounded dragoons yield to pressing hydras, whole or cooling-fresh hulls hold") {
    assert(KiteRetreat.fleesHydras(pvzDuel = true, shieldPoints = 40, cooldownLeft = 9, hydraClosing = true))
    assert(KiteRetreat.fleesHydras(pvzDuel = true, shieldPoints = 0, cooldownLeft = 30, hydraClosing = true))
    assert( ! KiteRetreat.fleesHydras(pvzDuel = true, shieldPoints = 41, cooldownLeft = 9, hydraClosing = true))
    assert( ! KiteRetreat.fleesHydras(pvzDuel = true, shieldPoints = 40, cooldownLeft = 8, hydraClosing = true))
    assert( ! KiteRetreat.fleesHydras(pvzDuel = true, shieldPoints = 40, cooldownLeft = 9, hydraClosing = false))
    assert( ! KiteRetreat.fleesHydras(pvzDuel = false, shieldPoints = 40, cooldownLeft = 9, hydraClosing = true))
  }

  test("cooling PvT dragoons yield to closing guns, whole or loaded hulls hold") {
    assert(KitePress.pressesTerran(pvtDuel = true, cooling = true, gunsClosing = true))
    assert( ! KitePress.pressesTerran(pvtDuel = true, cooling = false, gunsClosing = true))
    assert( ! KitePress.pressesTerran(pvtDuel = true, cooling = true, gunsClosing = false))
    assert( ! KitePress.pressesTerran(pvtDuel = false, cooling = true, gunsClosing = true))
  }

  test("sturdy PvZ hulls hold the rim when the victim stays in range, nothing else does") {
    val p = KiteProfiles.DragoonVsZerg
    assert(KiteVolley.holdsRim(p, pvzDuel = true, meleeWithinRim = false, totalHealth = 180, nothingReachesWithBonus = false, victimInRange = true))
    assert(KiteVolley.holdsRim(p, pvzDuel = true, meleeWithinRim = false, totalHealth = 81, nothingReachesWithBonus = false, victimInRange = true))
    assert(KiteVolley.holdsRim(p, pvzDuel = true, meleeWithinRim = false, totalHealth = 80, nothingReachesWithBonus = true, victimInRange = true))
    assert( ! KiteVolley.holdsRim(p, pvzDuel = true, meleeWithinRim = true, totalHealth = 180, nothingReachesWithBonus = true, victimInRange = true))
    assert( ! KiteVolley.holdsRim(p, pvzDuel = true, meleeWithinRim = false, totalHealth = 80, nothingReachesWithBonus = false, victimInRange = true))
    assert( ! KiteVolley.holdsRim(p, pvzDuel = true, meleeWithinRim = false, totalHealth = 40, nothingReachesWithBonus = false, victimInRange = true))
    assert( ! KiteVolley.holdsRim(p, pvzDuel = true, meleeWithinRim = false, totalHealth = 180, nothingReachesWithBonus = true, victimInRange = false))
    assert( ! KiteVolley.holdsRim(p, pvzDuel = false, meleeWithinRim = false, totalHealth = 180, nothingReachesWithBonus = true, victimInRange = true))
  }

  private def cooldownYield(
    cooldownLeft: Int,
    hasVictim: Boolean = true,
    preyVictim: Boolean = false,
    outrangedVictim: Boolean = false,
    fullyHealthy: Boolean = false,
    foeClose: Boolean = true,
    anchorIsBuilding: Boolean = false,
    meleeChase: Boolean = true,
    hydraClosing: Boolean = false,
    gunsNear: Boolean = false,
    totalHealth: Int = 150,
    isDragoon: Boolean = true,
    zergRules: Boolean = true): Boolean =
    KiteVolley.yieldsCooldownGun(
      KiteProfiles.DragoonVsZerg, isDragoon, zergRules,
      hasVictim, cooldownLeft, preyVictim, outrangedVictim, fullyHealthy, foeClose, anchorIsBuilding,
      meleeChase, hydraClosing, gunsNear, totalHealth)

  test("a long-empty PvZ gun yields under press, whatever the wound") {
    assert(cooldownYield(cooldownLeft = 20, meleeChase = true))
    assert(cooldownYield(cooldownLeft = 18, hydraClosing = true, meleeChase = false))
    assert(cooldownYield(cooldownLeft = 30, gunsNear = true, meleeChase = false))
    assert( ! cooldownYield(cooldownLeft = 9, meleeChase = true))
  }

  test("the bar releases below ten") {
    assert( ! cooldownYield(cooldownLeft = 9, meleeChase = true))
    assert( ! cooldownYield(cooldownLeft = 9, meleeChase = true, totalHealth = 100))
    assert(cooldownYield(cooldownLeft = 10, meleeChase = true))
    assert(cooldownYield(cooldownLeft = 10, meleeChase = true, totalHealth = 180))
  }

  test("wounded hulls kite from seven up") {
    assert(cooldownYield(cooldownLeft = 7, meleeChase = true, totalHealth = 80))
    assert(cooldownYield(cooldownLeft = 9, meleeChase = true, totalHealth = 60))
    assert( ! cooldownYield(cooldownLeft = 7, meleeChase = true, totalHealth = 81))
    assert( ! cooldownYield(cooldownLeft = 6, meleeChase = true, totalHealth = 60))
  }

  test("no victim, prey, outrange or masonry hold the bar") {
    assert( ! cooldownYield(cooldownLeft = 20, hasVictim = false, meleeChase = true))
    assert( ! cooldownYield(cooldownLeft = 20, preyVictim = true, meleeChase = true))
    assert( ! cooldownYield(cooldownLeft = 20, outrangedVictim = true, meleeChase = true))
    assert( ! cooldownYield(cooldownLeft = 20, anchorIsBuilding = true, meleeChase = false))
    assert( ! cooldownYield(cooldownLeft = 20, isDragoon = false, meleeChase = true))
    assert( ! cooldownYield(cooldownLeft = 20, zergRules = false, meleeChase = true))
  }

  test("masonry releases dying hulls without press") {
    assert(cooldownYield(cooldownLeft = 20, anchorIsBuilding = true, meleeChase = false, totalHealth = 60))
    assert( ! cooldownYield(cooldownLeft = 20, anchorIsBuilding = true, meleeChase = false, totalHealth = 100))
  }

  test("unpressed hulls hold even with an empty gun") {
    assert( ! cooldownYield(cooldownLeft = 25, meleeChase = false))
  }

  test("fully healthy means scratched paint on a whole hull") {
    assert(KiteWounds.isFullyHealthy(shieldWound = 0, hitPoints = 100, maxHitPoints = 100, woundBar = 8))
    assert(KiteWounds.isFullyHealthy(shieldWound = 8, hitPoints = 100, maxHitPoints = 100, woundBar = 8))
    assert( ! KiteWounds.isFullyHealthy(shieldWound = 9, hitPoints = 100, maxHitPoints = 100, woundBar = 8))
    assert( ! KiteWounds.isFullyHealthy(shieldWound = 0, hitPoints = 99, maxHitPoints = 100, woundBar = 8))
  }

  test("walk-back paces the cooling hull home by the next volley") {
    // Pixels a hull covers backing off while cooling: full cooldown
    // minus reaction, floored at zero - never negative, never a guess.
    assert(KiteEscape.walkbackPixels(cooldownLeft = 20, topSpeedPixels = 4.0, latencyFrames = 2) == 64.0)
    assert(KiteEscape.walkbackPixels(cooldownLeft = 10, topSpeedPixels = 4.0, latencyFrames = 2) == 24.0)
    assert(KiteEscape.walkbackPixels(cooldownLeft = 4, topSpeedPixels = 4.0, latencyFrames = 2) == 0.0)
    assert(KiteEscape.walkbackPixels(cooldownLeft = 0, topSpeedPixels = 4.0, latencyFrames = 2) == 0.0)
  }

  test("healthy hulls with nothing close hold instead of kiting") {
    assert( ! cooldownYield(cooldownLeft = 20, fullyHealthy = true, foeClose = false, meleeChase = true))
    assert( ! cooldownYield(cooldownLeft = 20, fullyHealthy = true, foeClose = false, hydraClosing = true))
    assert(cooldownYield(cooldownLeft = 20, fullyHealthy = true, foeClose = true, meleeChase = true))
    assert(cooldownYield(cooldownLeft = 20, fullyHealthy = false, foeClose = false, meleeChase = true))
  }

  test("a walled cruise slides square along the wall, never into it") {
    assert(KiteEscape.wallSlideRadians == math.Pi / 2)
    // Free side farther from the foe wins; ties go left.
    assert(KiteEscape.pickWallSlide(leftBlocked = false, rightBlocked = false, leftFarther = true).contains(math.Pi / 2))
    assert(KiteEscape.pickWallSlide(leftBlocked = false, rightBlocked = false, leftFarther = false).contains(-math.Pi / 2))
    // One side blocked: the free side wins whatever the distance says.
    assert(KiteEscape.pickWallSlide(leftBlocked = false, rightBlocked = true, leftFarther = false).contains(math.Pi / 2))
    assert(KiteEscape.pickWallSlide(leftBlocked = true, rightBlocked = false, leftFarther = true).contains(-math.Pi / 2))
    // Boxed: press and volley, there is nowhere to slide to.
    assert(KiteEscape.pickWallSlide(leftBlocked = true, rightBlocked = true, leftFarther = true).isEmpty)
    assert(KiteEscape.pickWallSlide(leftBlocked = true, rightBlocked = true, leftFarther = false).isEmpty)
  }

  test("a flee spot counts only with runway past it (1DragWounded walls and trees)") {
    import Mathematics.Points.{Pixel, Tile}
    assert(KiteEscape.runwayNearTiles == 2.0)
    assert(KiteEscape.runwayFarTiles == 10.0)
    val from = Pixel(0, 0)
    val to = Pixel(10 * 32, 0)
    val clear: Tile => Boolean = _ => true
    assert(KiteEscape.hasRunway(from, to, clear))
    // A wall two tiles past the spot kills the runway (perpendicular wall).
    val wallAt2: Tile => Boolean = t => t.x != 12
    assert( ! KiteEscape.hasRunway(from, to, wallAt2))
    // A tree line four tiles past the spot kills it too.
    val wallAt4: Tile => Boolean = t => t.x != 14
    assert( ! KiteEscape.hasRunway(from, to, wallAt4))
    // A wall right behind the spot kills it as well (no room to run on).
    val wallAt1: Tile => Boolean = t => t.x != 11
    assert( ! KiteEscape.hasRunway(from, to, wallAt1))
    // Six and ten tiles out count the same: the horizon covers the
    // whole escape, not just the wall behind the spot.
    val wallAt6: Tile => Boolean = t => t.x != 16
    assert( ! KiteEscape.hasRunway(from, to, wallAt6))
    val wallAt10: Tile => Boolean = t => t.x != 20
    assert( ! KiteEscape.hasRunway(from, to, wallAt10))
    val wallAt3: Tile => Boolean = t => t.x != 13
    assert( ! KiteEscape.hasRunway(from, to, wallAt3))
  }

  test("a flee spot closer to the chaser than we stand is no escape") {
    import Mathematics.Points.Pixel
    // Fleeing into the mouth is not fleeing: the straight stride must
    // not shorten the gap, or the search looks elsewhere instead.
    // Lateral holds keep the range; only strictly closer fails.
    val me = Pixel(0, 0)
    val away = Pixel(-6 * 32, 0)
    val foe = Pixel(10 * 32, 0)
    assert(KiteEscape.fleesAway(me, away, foe))
    assert(KiteEscape.fleesAway(me, me, foe))
    assert(KiteEscape.fleesAway(me, Pixel(0, 6 * 32), foe))
    assert( ! KiteEscape.fleesAway(me, Pixel(6 * 32, 0), foe))
  }

  test("escape rays ending at the map edge lose to inland rays") {
    // Owner order (1Drag_v_4Zeal): every fast death parked on the east
    // edge (x 116-127) - the farthest ray herded the hull into the wall
    // instead of away from the chase. Edge-adjacent endpoints read as
    // blocked, so the ring picks inland.
    assert(KiteEscape.edgeMarginTiles == 4)
    assert(KiteEscape.clearOfEdge(tileX = 10, tileY = 10, mapTilesW = 128, mapTilesH = 128))
    assert(KiteEscape.clearOfEdge(tileX = 124, tileY = 60, mapTilesW = 128, mapTilesH = 128) == false)
    assert(KiteEscape.clearOfEdge(tileX = 2, tileY = 120, mapTilesW = 128, mapTilesH = 128) == false)
    assert(KiteEscape.clearOfEdge(tileX = 0, tileY = 0, mapTilesW = 128, mapTilesH = 128) == false)
    assert(KiteEscape.clearOfEdge(tileX = 3, tileY = 60, mapTilesW = 128, mapTilesH = 128) == false)
    assert(KiteEscape.clearOfEdge(tileX = 4, tileY = 60, mapTilesW = 128, mapTilesH = 128))
    assert(KiteEscape.clearOfEdge(tileX = 123, tileY = 60, mapTilesW = 128, mapTilesH = 128))
  }

  test("a corridor through a mineral line reads as blocked, around it reads clear") {
    import Mathematics.Points.{Pixel, Tile}
    // Owner order (1Drag_v_4Zeal): the destination ban is not enough -
    // a clear spot past a mineral line still walks the hull through the
    // field. Every tile of the ray must clear every ring.
    val me = Pixel(0, 0)
    val through = Pixel(10 * 32, 0)
    val minerals = Seq(Pixel(5 * 32, 0))
    assert( ! KiteEscape.corridorClear(me, through, minerals, Seq.empty))
    assert(KiteEscape.corridorClear(me, Pixel(0, 10 * 32), minerals, Seq.empty))
    assert(KiteEscape.corridorClear(me, through, Seq.empty, Seq.empty))
    // The scan rejects rays crossing the field even at a clear endpoint.
    val open: Tile => Boolean = _ => true
    val clump = Seq(Pixel(3 * 32, 0))
    assert(KiteEscape.scanEscape(me, Pixel(-20 * 32, 0), 6 * 32.0, open, clump, Seq.empty).forall(p => p.x <= 0))
  }

  test("a pocket mouth reads as a dead end, open ground does not") {
    import Mathematics.Points.{Pixel, Tile}
    // Owner order (1Drag_v_4Zeal): maps hide blind alleys where entering
    // means dying - the backtrack toward the chaser is no escape, so
    // the ring counts onward rays instead of files: one way in is one
    // way out once the chaser covers the mouth. Corridors keep both
    // directions and stay open.
    val open: Tile => Boolean = _ => true
    val westFoe = Pixel(-20 * 32, 0)
    assert(KiteEscape.escapesFrom(Pixel(0, 0), open) == KiteEscape.scanDirs)
    assert(KiteEscape.onwardEscape(Pixel(0, 0), westFoe, open))
    assert(KiteEscape.escapesFrom(Pixel(0, 0), open, away = Some((0.0, 0.0))) == KiteEscape.scanDirs)
    // U-pocket open only south: the single way out points back at the
    // chaser, so nothing leads onward.
    val pocket: Tile => Boolean = t => t.x == 0 && t.y <= 0
    assert(KiteEscape.escapesFrom(Pixel(0, 0), pocket) == 1)
    assert( ! KiteEscape.onwardEscape(Pixel(0, 0), westFoe, pocket))
    // North-south corridor stays open: two ways through, one onward.
    val corridor: Tile => Boolean = t => t.x == 0
    assert(KiteEscape.escapesFrom(Pixel(0, 0), corridor) == 2)
    assert(KiteEscape.onwardEscape(Pixel(0, 0), westFoe, corridor))
  }

  test("mirror blades never kite healthy (4+3Zeal)") {
    // Owner order: a PvP zealot above sixty hit points stands and
    // brawls - kiting a mirror blade donates the trade while the chaser
    // swings for free, only dying blades yield. Non-mirrors keep
    // today's legs: ling surrounds still need the yield.
    assert(KiteWounds.mirrorBladeNoKiteHp == 60)
    assert(KiteWounds.holdsMirrorGround(isZealot = true, foeProtoss = true, totalHp = 60))
    assert(KiteWounds.holdsMirrorGround(isZealot = true, foeProtoss = true, totalHp = 100))
    assert( ! KiteWounds.holdsMirrorGround(isZealot = true, foeProtoss = true, totalHp = 59))
    assert( ! KiteWounds.holdsMirrorGround(isZealot = true, foeProtoss = false, totalHp = 100))
    assert( ! KiteWounds.holdsMirrorGround(isZealot = false, foeProtoss = true, totalHp = 100))
  }

  test("a boxed hull scans the ring and takes the farthest safe ray") {
    import Mathematics.Points.{Pixel, Tile}
    // No straight cruise, no square turn: sample the ring and walk the
    // ray farthest from the chaser - deterministic, so no flap. A full
    // box finds nothing and the press stands its ground.
    assert(KiteEscape.scanDirs == 8)
    val me = Pixel(0, 0)
    val foe = Pixel(20 * 32, 0)
    val open: Tile => Boolean = _ => true
    assert(KiteEscape.scanEscape(me, foe, 6 * 32.0, open).contains(Pixel(-6 * 32, 0)))
    // A wall on the west arm sends the flight north instead (unique max).
    val eastHalf: Tile => Boolean = t => t.x >= 0 && t.y >= 0
    assert(KiteEscape.scanEscape(me, foe, 6 * 32.0, eastHalf).contains(Pixel(0, 6 * 32)))
    // Nothing walkable past the hull: boxed, hold the press.
    // (Coordinate compare, not Tile == : tile hashing folds on the
    // seeded map width, so suites never rely on it.)
    val shut: Tile => Boolean = t => t.x == me.x / 32 && t.y == me.y / 32
    assert(KiteEscape.scanEscape(me, foe, 6 * 32.0, shut).isEmpty)
  }

  test("the ring scan walks around resources, never into them") {
    import Mathematics.Points.{Pixel, Tile}
    // Owner order (1Drag_v_4Zeal): a mineral clump on the best ray must
    // not win the scan - the ring picks the farthest CLEAR ray instead,
    // forcing the flight elsewhere instead of wedging between fields.
    val me = Pixel(0, 0)
    val foe = Pixel(20 * 32, 0)
    val open: Tile => Boolean = _ => true
    val westMinerals = Seq(Pixel(-6 * 32, 0))
    assert(KiteEscape.scanEscape(me, foe, 6 * 32.0, open, westMinerals, Seq.empty).exists(p => p.x < 0 && p.y != 0))
    // A clear best ray still wins (no phantom veto).
    assert(KiteEscape.scanEscape(me, foe, 6 * 32.0, open).contains(Pixel(-6 * 32, 0)))
  }

  test("the sweep ranks walkable tiles by ground road from the foe (1DragWounded)") {
    import Mathematics.Points.{Pixel, Tile}
    // Owner order: air distance lies across walls, so the ring alone
    // picks rays whose ground road runs back through the pocket.
    // The sweep ranks every walkable tile inside eight by its road
    // from the foe - longest wins, air breaks ties, resources veto.
    assert(KiteEscape.sweepTiles == 8)
    val open: Tile => Boolean = _ => true
    val road: (Pixel, Pixel) => Double = (a, b) => if (a.x / 32 <= 0) 1000.0 else 10.0
    val me = Pixel(0, 0)
    val foe = Pixel(20 * 32, 0)
    val pick = KiteEscape.sweepFarthest(me, foe, 6 * 32.0, open, Seq.empty, Seq.empty, road)
    assert(pick.exists(p => p.x / 32 <= 0), pick.toString)
    // No road reader: the ring decides alone, exactly as before.
    assert(KiteEscape.scanEscape(me, foe, 6 * 32.0, open).contains(Pixel(-6 * 32, 0)))
    // Nothing walkable except home: only the home tile ranks.
    val shut: Tile => Boolean = t => t.x == me.x / 32 && t.y == me.y / 32
    assert(KiteEscape.sweepFarthest(me, foe, 6 * 32.0, shut, Seq.empty, Seq.empty, road).exists(_ == Pixel(15, 15)))
    // A mineral clump vetoes the longest road.
    val westMinerals = Seq(Pixel(-6 * 32, 0))
    assert(KiteEscape.sweepFarthest(me, foe, 6 * 32.0, open, westMinerals, Seq.empty, road).forall(p => p.x >= 0))
  }

  test("the kite goal holds seven frames inside two tiles (2Drag_v_3Zeal)") {
    // Owner order: the hull commits to its escape destination instead
    // of re-picking every frame - a goal holds while the hull still
    // walks it (over two tiles out), at most seven frames inside the
    // deadband. Fresh presses re-arm it; jitter never does.
    assert(KiteEscape.kiteGoalFrames == 7)
    assert(KiteEscape.kiteGoalTiles == 2.0)
    assert(KiteEscape.forwardStrides == Seq(12.0, 6.0, 3.0))
    assert(KiteEscape.holdsFleeDirection(fromDistPx = 5.0 * 32, stepDistPx = 6.0 * 32, berthPx = 6.0 * 32))
    assert( ! KiteEscape.holdsFleeDirection(fromDistPx = 5.0 * 32, stepDistPx = 4.0 * 32, berthPx = 6.0 * 32))
    assert( ! KiteEscape.holdsFleeDirection(fromDistPx = 5.0 * 32, stepDistPx = 4.9 * 32, berthPx = 6.0 * 32))
    assert(KiteEscape.holdsFleeDirection(fromDistPx = 7.0 * 32, stepDistPx = 4.0 * 32, berthPx = 6.0 * 32))
  }

  test("the escape cruise reads twelve tiles straight ahead") {
    import Mathematics.Points.{Pixel, Tile}
    // Owner order (watched game): run 12 tiles straight - the horizon
    // IS the check. A wall anywhere on the ray turns the cruise subtly
    // instead of pressing in.
    assert(KiteEscape.escapeStrideTiles == 12.0)
    val from = Pixel(0, 0)
    val to = Pixel(12 * 32, 0)
    val clear: Tile => Boolean = _ => true
    assert(KiteEscape.rayClear(from, to, clear))
    // A wall mid-ray fails the cruise even with open ground behind it.
    val wallAt6: Tile => Boolean = t => t.x != 6
    assert( ! KiteEscape.rayClear(from, to, wallAt6))
    // A wall past the horizon does not: the next stride re-votes.
    val wallAt13: Tile => Boolean = t => t.x != 13
    assert(KiteEscape.rayClear(from, to, wallAt13))
    // Zero-length ray checks the spot itself.
    assert(KiteEscape.rayClear(from, from, clear))
    assert( ! KiteEscape.rayClear(from, from, _ => false))
  }

  test("a blocked cruise turns subtly before it turns square") {
    import Mathematics.Points.Pixel
    // Owner order (watched game): square spins lose the loop - adjust
    // subtly (+-15, +-30, foe-far side first) before squaring. Square is
    // NOT here; the slide below owns it. Deterministic, first clear
    // wins.
    assert(KiteEscape.shallowRadians == math.Pi / 12)
    assert(KiteEscape.shallowSteps == 2)
    val me = Pixel(0, 0)
    val stride = KiteEscape.escapeStrideTiles * 32.0
    val open: Pixel => Boolean = _ => true
    assert(KiteEscape.pickEscapeTurn(me, 0.0, stride, preferLeft = true, open).contains(0.0))
    // Straight blocked, foe-far side (+15) open: takes it, not -15.
    val straightBlocked: Pixel => Boolean = p => p != me.radiateRadians(0.0, stride)
    assert(KiteEscape.pickEscapeTurn(me, 0.0, stride, preferLeft = true, straightBlocked).exists(
      a => math.abs(a - KiteEscape.shallowRadians) < 1e-9))
    // Straight and +15 blocked: -15 (foe-near side still beats +30).
    val plusBlocked: Pixel => Boolean = p =>
      p != me.radiateRadians(0.0, stride) && p != me.radiateRadians(KiteEscape.shallowRadians, stride)
    assert(KiteEscape.pickEscapeTurn(me, 0.0, stride, preferLeft = true, plusBlocked).exists(
      a => math.abs(a + KiteEscape.shallowRadians) < 1e-9))
    // Foe-far side is the right on this seat: straight blocked takes -15 first.
    assert(KiteEscape.pickEscapeTurn(me, 0.0, stride, preferLeft = false, straightBlocked).exists(
      a => math.abs(a + KiteEscape.shallowRadians) < 1e-9))
    // Full fan blocked: None, the square slide owns the frame.
    val shut: Pixel => Boolean = _ => false
    assert(KiteEscape.pickEscapeTurn(me, 0.0, stride, preferLeft = true, shut).isEmpty)
  }

  test("the fan ranks every turn nearest to the previous destination (DragZeal)") {
    // Owner order (DragZeal legs): re-deriving the side every frame
    // from a jittering chaser turns forever - the fan commits to the
    // target it has, so the ladder order below and the ground-distance
    // preference rank the same turns. Straight first, then alternating
    // to the foe-far side; ties keep ladder order, emptiness stays empty.
    import Mathematics.Points.Pixel
    val left = KiteEscape.escapeTurnLadder(preferLeft = true)
    val right = KiteEscape.escapeTurnLadder(preferLeft = false)
    assert(left.head == 0.0 && right.head == 0.0)
    assert(left(1) == KiteEscape.shallowRadians && right(1) == -KiteEscape.shallowRadians)
    assert(left.size == right.size && left.size == 1 + 2 * KiteEscape.shallowSteps)
    val me = Pixel(0, 0)
    val near = Pixel(100, 0)
    val far = Pixel(0, 100)
    assert(KiteEscape.nearestToPrev(Seq((far, 200.0), (near, 50.0))).contains(near))
    assert(KiteEscape.nearestToPrev(Seq((near, 50.0), (far, 50.0))).contains(near))
    assert(KiteEscape.nearestToPrev(Seq.empty).isEmpty)
  }

  test("a one-touch hull never plants into blades inside 3.6 tiles") {
    // Owner order (watched game): below 18 total HP a zealot volley
    // (2x8) kills - kite through the loaded gun on the 12-tile stride
    // instead of planting it. Dragoon range is 4.0: the 3.6 gate keeps
    // the volley while the blades still have to walk.
    assert(KiteWounds.oneTouchHp == 18)
    assert(KiteWounds.oneTouchTiles == 3.6)
    assert(KiteWounds.kitesOneTouch(true, 17, 0, 3.5))
    assert(KiteWounds.kitesOneTouch(true, 17, 0, 3.6))
    assert( ! KiteWounds.kitesOneTouch(true, 17, 0, 3.7))
    assert( ! KiteWounds.kitesOneTouch(true, 18, 0, 3.5))
    // Cooling hulls belong to the wounded bar, open blades to the plant.
    assert( ! KiteWounds.kitesOneTouch(true, 17, 5, 3.5))
    assert( ! KiteWounds.kitesOneTouch(true, 17, 0, 5.0))
    // No duel, no bar.
    assert( ! KiteWounds.kitesOneTouch(false, 17, 0, 3.5))
  }

  test("a volley that kills answers even on one touch") {
    // Owner order (Wounded finisher): withholding the killing shot
    // donates the game for nothing - a dead foe answers nothing, so
    // the one-touch veto yields to the finisher.
    assert(KiteVolley.finisherKills(foeHp = 10, volleyDamage = 10))
    assert(KiteVolley.finisherKills(foeHp = 1, volleyDamage = 20))
    assert( ! KiteVolley.finisherKills(foeHp = 11, volleyDamage = 10))
    assert( ! KiteVolley.finisherKills(foeHp = 100, volleyDamage = 20))
  }

  test("a slowlot safety margin scales with health and commitment (PurpleWave)") {
    // Owner order (1Drag_v_1Zeal, BeDragoonVsSlowlot port): the margin
    // is the threat's walk-in plus a tile, minus half a tile for a
    // committed chaser and half the head-on component - the required
    // margin is a tile whole, growing a quarter tile per 14 hp lost.
    // A healthy hull trades point-blank, a bleeding one walks before
    // the blades arrive. Fast blades bill the volley now, never later.
    assert(KiteSlowlot.slowlotBaseTiles == 1.0)
    assert(KiteSlowlot.slowlotTargetTiles == 0.5)
    assert(KiteSlowlot.slowlotClosingTiles == 0.5)
    assert(KiteSlowlot.slowlotRequiredMaxTiles == 4.0)
    assert(KiteSlowlot.slowlotRequiredStepTiles == 0.25)
    assert(KiteSlowlot.slowlotHitsDivisor == 14)
    assert(KiteSlowlot.slowlotReleaseTiles == 0.5)
    // Full health closing head-on at 2 tiles edge: margin 2.0 holds.
    assert(KiteSlowlot.slowlotMarginTiles(walkTiles = 2.0, targeted = true, closingDot = 1.0) == 2.0)
    // Untargeted passer-by reads a tile farther than it stands.
    assert(KiteSlowlot.slowlotMarginTiles(walkTiles = 2.0, targeted = false, closingDot = 0.0) == 3.0)
    // Required margin: two tiles whole, then +0.25 per 14 hp lost -
    // healthy hulls yield before blades connect, bleeding hulls walk
    // before the blades arrive. The floor is the owner bar (1v1):
    // never take the swing, kite cooling guns from farther out.
    assert(KiteSlowlot.slowlotRequiredTiles(totalHealth = 180) == 2.0)
    assert(KiteSlowlot.slowlotRequiredTiles(totalHealth = 112) == 2.0)
    assert(KiteSlowlot.slowlotRequiredTiles(totalHealth = 100) == 2.25)
    assert(KiteSlowlot.slowlotRequiredTiles(totalHealth = 30) == 3.5)
    // Yield while the margin is blown, hold the side inside the release
    // band, spend once past it - no slowlot in reach reads as infinitely
    // far, so fast blades never yield. The bar sits at two tiles whole:
    // a cooling Healthy hull never lets the blade touch it.
    assert(KiteSlowlot.nextSlowlotHold(held = false, marginTiles = 1.9, totalHealth = 180))
    assert( ! KiteSlowlot.nextSlowlotHold(held = false, marginTiles = 2.6, totalHealth = 180))
    assert(KiteSlowlot.nextSlowlotHold(held = true, marginTiles = 2.4, totalHealth = 180))
    assert( ! KiteSlowlot.nextSlowlotHold(held = true, marginTiles = 2.6, totalHealth = 180))
    assert( ! KiteSlowlot.nextSlowlotHold(held = false, marginTiles = Double.PositiveInfinity, totalHealth = 180))
  }

  test("a glued hull counts as boxed (Drag_v_Zeal body-block)") {
    // Owner order (Drag_v_Zeal loss, #130 stuck 246f with a loaded gun):
    // move orders into a wall of blades go nowhere - trying to move
    // with an unchanged pixel is the fan failing physically instead
    // of geometrically. Same release as the boxed stand: a glued hull
    // shoots or dies either way, and the volley needs no footsteps.
    // Four frames like the formation stall nudge (a step should cover
    // tiles by then); standing hulls without orders keep today's
    // stand (the fallback flag owns them, not this).
    assert(KiteEscape.stuckFrames == 4)
    assert(KiteEscape.stuckToPlant(tryingToMove = true, unchangedFrames = 4))
    assert(KiteEscape.stuckToPlant(tryingToMove = true, unchangedFrames = 40))
    assert( ! KiteEscape.stuckToPlant(tryingToMove = true, unchangedFrames = 3))
    assert( ! KiteEscape.stuckToPlant(tryingToMove = false, unchangedFrames = 40))
  }

  test("a boxed hull releases both holds and spends its volleys (DragZeal pocket)") {
    // Owner order: the fan found no stride, no valve and no 1-tile
    // step - the hull stands where it is. Kiting a blown margin or a
    // surround it cannot leave donates the hull swing by swing for
    // zero volleys; releasing both holds spends loaded volleys from
    // the stand instead. Incoming fire is identical (stationary either
    // way), so the plant strictly dominates the pose.
    assert(KiteSlowlot.updateSlowlotHold(key = -101, marginTiles = 1.0, totalHealth = 180, boxed = false))
    assert( ! KiteSlowlot.updateSlowlotHold(key = -101, marginTiles = 1.0, totalHealth = 180, boxed = true))
    assert(KiteCrowd.updateCrowdedHold(key = -102, near3 = 4, near32 = 4, boxed = false))
    assert( ! KiteCrowd.updateCrowdedHold(key = -102, near3 = 4, near32 = 4, boxed = true))
  }

  test("a slowlot crowd holds the yield until it thins out") {
    // Owner order (Drag_v_Zeal): more than three slow blades inside
    // three tiles keep the hull yielding until at most two stay inside
    // three-two - standing the surround donates the hull one swing at
    // a time. Entry and release are a band, never a line: at three the
    // last verdict stands, so a 2-3-2 flicker never flaps the feet.
    assert(KiteCrowd.nextCrowdedHold(held = false, near3 = 4, near32 = 4))
    assert( ! KiteCrowd.nextCrowdedHold(held = false, near3 = 3, near32 = 4))
    assert(KiteCrowd.nextCrowdedHold(held = true, near3 = 3, near32 = 3))
    assert( ! KiteCrowd.nextCrowdedHold(held = true, near3 = 1, near32 = 2))
    assert( ! KiteCrowd.nextCrowdedHold(held = false, near3 = 0, near32 = 0))
  }

  test("kiting needs a confirmed press inside three and a half tiles") {
    // Owner order: no kite without an enemy this close that can attack
    // us with the bonus - yielding ground to unthreatening proximity
    // donates it for free. Closing hydras press by nature, but a fresh
    // gun with whole shields holds its volley instead of yielding it.
    assert(KitePress.confirmedPressTiles == 3.5)
    assert(KitePress.hydraKiteCooldownFrames == 20)
    assert(KitePress.hydraKiteShieldWound == 8)
    assert(KitePress.confirmsPress(nearestEnemyTiles = 3.5, enemyCanAttackWithBonus = true, hydraClosing = false, cooldownLeft = 30, shieldWound = 80))
    assert(KitePress.confirmsPress(nearestEnemyTiles = 0.0, enemyCanAttackWithBonus = true, hydraClosing = false, cooldownLeft = 30, shieldWound = 80))
    assert( ! KitePress.confirmsPress(nearestEnemyTiles = 3.6, enemyCanAttackWithBonus = true, hydraClosing = false, cooldownLeft = 30, shieldWound = 80))
    assert( ! KitePress.confirmsPress(nearestEnemyTiles = 2.0, enemyCanAttackWithBonus = false, hydraClosing = false, cooldownLeft = 30, shieldWound = 80))
    assert( ! KitePress.confirmsPress(nearestEnemyTiles = Double.PositiveInfinity, enemyCanAttackWithBonus = true, hydraClosing = false, cooldownLeft = 30, shieldWound = 80))
    assert(KitePress.confirmsPress(nearestEnemyTiles = 5.0, enemyCanAttackWithBonus = true, hydraClosing = true, cooldownLeft = 30, shieldWound = 0))
    assert(KitePress.confirmsPress(nearestEnemyTiles = 5.0, enemyCanAttackWithBonus = true, hydraClosing = true, cooldownLeft = 20, shieldWound = 9))
    assert( ! KitePress.confirmsPress(nearestEnemyTiles = 5.0, enemyCanAttackWithBonus = true, hydraClosing = true, cooldownLeft = 20, shieldWound = 8))
    assert( ! KitePress.confirmsPress(nearestEnemyTiles = 5.0, enemyCanAttackWithBonus = true, hydraClosing = true, cooldownLeft = 0, shieldWound = 0))
    assert( ! KitePress.confirmsPress(nearestEnemyTiles = 5.0, enemyCanAttackWithBonus = false, hydraClosing = true, cooldownLeft = 30, shieldWound = 80))
  }

  test("a lone gun kites on a cooling scratched duel, never framed") {
    // Owner order (15Drag_v_16Drag): PvP dragoon, cooldown past twelve,
    // shields scratched, no friendly blades within five tiles - always
    // yields. Zealot-framed hulls keep the mirror hold instead.
    assert(KiteRetreat.loneGunCooldownFrames == 6)
    assert(KiteRetreat.loneGunShieldWound == 18)
    assert(KiteRetreat.loneGunZealotTiles == 5.0)
    assert(KiteRetreat.kitesLoneGun(pvpDuel = true, cooldownLeft = 6, shieldWound = 18, noFriendlyZealots = true))
    assert(KiteRetreat.kitesLoneGun(pvpDuel = true, cooldownLeft = 30, shieldWound = 80, noFriendlyZealots = true))
    assert( ! KiteRetreat.kitesLoneGun(pvpDuel = false, cooldownLeft = 30, shieldWound = 80, noFriendlyZealots = true))
    assert( ! KiteRetreat.kitesLoneGun(pvpDuel = true, cooldownLeft = 5, shieldWound = 80, noFriendlyZealots = true))
    assert( ! KiteRetreat.kitesLoneGun(pvpDuel = true, cooldownLeft = 30, shieldWound = 17, noFriendlyZealots = true))
    assert( ! KiteRetreat.kitesLoneGun(pvpDuel = true, cooldownLeft = 30, shieldWound = 80, noFriendlyZealots = false))
  }

  test("an unthreatening blade never draws a kite past two tiles (DragZeal)") {
    // Owner order (DragZeal, never kite what does not press): a dragoon
    // holds its ground instead of kiting a melee duelist past 2.1 tiles
    // that stands still or looks away past seventy degrees - yielding to
    // a blade that is not closing donates ground for free. Inside the
    // band the blades own the frame (contact is contact); guns and
    // non-dragoons keep today's legs.
    assert(KiteEscape.unthreateningDuelTiles == 2.1)
    assert(KiteEscape.holdsUnthreatening(isDragoon = true, victimMelee = true, distTiles = 2.2, victimStill = true, victimFacingAway = false))
    assert(KiteEscape.holdsUnthreatening(isDragoon = true, victimMelee = true, distTiles = 5.0, victimStill = false, victimFacingAway = true))
    assert( ! KiteEscape.holdsUnthreatening(isDragoon = true, victimMelee = true, distTiles = 2.0, victimStill = true, victimFacingAway = true))
    assert( ! KiteEscape.holdsUnthreatening(isDragoon = true, victimMelee = true, distTiles = 2.2, victimStill = false, victimFacingAway = false))
    assert( ! KiteEscape.holdsUnthreatening(isDragoon = true, victimMelee = false, distTiles = 5.0, victimStill = true, victimFacingAway = true))
    assert( ! KiteEscape.holdsUnthreatening(isDragoon = false, victimMelee = true, distTiles = 5.0, victimStill = true, victimFacingAway = true))
  }

  test("a wounded dragoon yields until loaded or outranged (Drag_v_HydraUpg)") {
    // Owner order (Drag_v_HydraUpg, raised limit): a dragoon under the
    // floor kites while cooling until the gun is loaded or the press
    // falls past its own reach minus three tenths - standing the trade
    // against closing hydras donates the hull, and kiting at the rim
    // wastes the walk-back. Strictly under the floor; the floor itself
    // holds the mirror line like the melee bar beside it. A victim
    // that outranges us never draws the kite (owner order, plant
    // doctrine): kiting a longer gun donates the trade, standing
    // trades it - the duel spends the volley instead.
    val floor = KiteWounds.dragoonWoundedFleeHp
    assert(KiteWounds.dragoonWoundedFleeHydraHp == 120)
    assert(KiteWounds.woundedFleeHp(Protoss.Dragoon) == floor)
    assert(KiteWounds.woundedOutrangeTiles == 0.3)
    assert(KiteWounds.kitesWoundedOutranged(zergRules = true, pvpRules = false, totalHp = floor - 1, cooldownLeft = 5, foeDistTiles = 5.0, ownRangeTiles = 6.0, woundHp = floor, outrangedVictim = false))
    assert(KiteWounds.kitesWoundedOutranged(zergRules = false, pvpRules = true, totalHp = 30, cooldownLeft = 1, foeDistTiles = 2.0, ownRangeTiles = 6.0, woundHp = floor, outrangedVictim = false))
    assert( ! KiteWounds.kitesWoundedOutranged(zergRules = true, pvpRules = false, totalHp = floor, cooldownLeft = 5, foeDistTiles = 5.0, ownRangeTiles = 6.0, woundHp = floor, outrangedVictim = false))
    assert( ! KiteWounds.kitesWoundedOutranged(zergRules = true, pvpRules = false, totalHp = floor - 1, cooldownLeft = 0, foeDistTiles = 5.0, ownRangeTiles = 6.0, woundHp = floor, outrangedVictim = false))
    assert( ! KiteWounds.kitesWoundedOutranged(zergRules = true, pvpRules = false, totalHp = floor - 1, cooldownLeft = 5, foeDistTiles = 5.8, ownRangeTiles = 6.0, woundHp = floor, outrangedVictim = false))
    assert( ! KiteWounds.kitesWoundedOutranged(zergRules = false, pvpRules = false, totalHp = floor - 1, cooldownLeft = 5, foeDistTiles = 5.0, ownRangeTiles = 6.0, woundHp = floor, outrangedVictim = false))
    assert( ! KiteWounds.kitesWoundedOutranged(zergRules = true, pvpRules = false, totalHp = floor - 1, cooldownLeft = 5, foeDistTiles = 5.0, ownRangeTiles = 6.0, woundHp = floor, outrangedVictim = true))
  }

  test("a boxed hull flees its chasers centroid, four tiles straight out") {
    // Owner order (Drag_v_Zeal mill): when no stride fits, the hull
    // takes the centroid of its two nearest foes inside six tiles and
    // walks four tiles straight away from it - any real step beats a
    // frozen hull. Shorter than the cruise on purpose: the fan already
    // proved twelve, six and three blocked.
    import Mathematics.Points.Pixel
    assert(KiteEscape.escapeFallbackTiles == Seq(6.0, 3.0))
    assert(KiteEscape.crowdValveRadiusTiles == 6.0)
    assert(KiteEscape.crowdValveFoes == 2)
    assert(KiteEscape.crowdValveTiles == 4.0)
    val me = Pixel(0, 0)
    val out = KiteEscape.centroidAway(me, Seq(Pixel(3 * 32, 0), Pixel(0, 3 * 32)), 4.0 * 32.0)
    assert(out.x < 0 && out.y < 0)
    assert(math.abs(me.pixelDistance(out) - 4.0 * 32.0) < 32.0)
    val solo = KiteEscape.centroidAway(me, Seq(Pixel(4 * 32, 0)), 4.0 * 32.0)
    assert(solo.x < 0 && math.abs(solo.y) < 8.0)
  }

  test("a held destination stands while the duel still walks near it (1v1 legs)") {
    // Owner order (1v1 obstacle legs): re-picking the escape every
    // frame alternates left/right around a leg when the chaser runs
    // head-on (both sides read equally far), and every switch eats a
    // swing - so the held spot stands while the hull still walks
    // somewhere near it. Arrived means re-pick (a stood-on point is not
    // a destination); turned past the cone means re-pick (the duel faces
    // a new fight); inside the cone means hold.
    import Mathematics.Points.Pixel
    import Micro.Agency.OrderContinue
    assert(KiteEscape.spotArrivedPx == 32.0)
    val me = Pixel(0, 0)
    // Still walking at it, fresh agrees: hold.
    assert(KiteEscape.holdsSpot(Pixel(12 * 32, 0), me, Pixel(12 * 32, 40), OrderContinue.headingConeRadians))
    // Stood on it: release, it is not a destination anymore.
    assert( ! KiteEscape.holdsSpot(Pixel(10, 10), me, Pixel(12 * 32, 0), OrderContinue.headingConeRadians))
    // Duel turned around (fresh points back past the cone): release.
    assert( ! KiteEscape.holdsSpot(Pixel(12 * 32, 0), me, Pixel(-12 * 32, 0), OrderContinue.headingConeRadians))
  }

  test("a last resort steps one tile off the nearest melee") {
    // Owner order (Drag_v_Zeal): when the whole fan finds nothing, the
    // duel still steps - one tile straight away from the nearest blade
    // instead of freezing for the generic Attack to chase with.
    import Mathematics.Points.Pixel
    assert(KiteEscape.fleeMelee(Pixel(0, 0), Pixel(32, 0)) == Pixel(-32, 0))
    assert(KiteEscape.fleeMelee(Pixel(100, 100), Pixel(100, 200)) == Pixel(100, 68))
  }

  test("direct kernel pins: wounds read total HP bands (KiteWounds)") {
    assert(KiteWounds.isSeriouslyWounded(KiteProfiles.Default, totalHealth = 65))
    assert( ! KiteWounds.isSeriouslyWounded(KiteProfiles.Default, totalHealth = 66))
    assert(KiteWounds.isCriticallyWounded(KiteProfiles.Default, totalHealth = 25))
    assert( ! KiteWounds.isCriticallyWounded(KiteProfiles.Default, totalHealth = 26))
    assert(KiteWounds.woundOffsetTiles(KiteProfiles.Default, injury01 = 0.0) == 0.0)
    assert(KiteWounds.woundOffsetTiles(KiteProfiles.Default, injury01 = 1.0) == KiteProfiles.Default.maxOffsetTiles)
    assert(KiteWounds.woundOffsetTiles(KiteProfiles.Default, injury01 = 2.0) == KiteProfiles.Default.maxOffsetTiles)
    assert(KiteWounds.exemptFromVolley(KiteProfiles.Default, totalHealth = 65))
    assert( ! KiteWounds.exemptFromVolley(KiteProfiles.Default, totalHealth = 66))
  }

  test("direct kernel pins: near-dead and wounded read shield bands (KiteWounds)") {
    val duel = KiteProfiles.DragoonVsDragoons
    assert(KiteWounds.isNearDead(duel, shieldPoints = 5, maxShields = 60))
    assert( ! KiteWounds.isNearDead(duel, shieldPoints = 6, maxShields = 60))
    assert( ! KiteWounds.isNearDead(duel, shieldPoints = 5, maxShields = 0))
    assert(KiteWounds.isWounded(shieldPoints = 5, maxShields = 60))
    assert( ! KiteWounds.isWounded(shieldPoints = 60, maxShields = 60))
    assert( ! KiteWounds.isWounded(shieldPoints = 5, maxShields = 0))
    assert(KiteWounds.isFullyHealthy(shieldWound = 0, hitPoints = 100, maxHitPoints = 100, woundBar = 14))
    assert( ! KiteWounds.isFullyHealthy(shieldWound = 15, hitPoints = 100, maxHitPoints = 100, woundBar = 14))
    assert( ! KiteWounds.isFullyHealthy(shieldWound = 0, hitPoints = 99, maxHitPoints = 100, woundBar = 14))
    assert(KiteWounds.mirrorBladeNoKiteHp == 60)
    assert(KiteWounds.oneTouchHp == 18)
    assert(KiteWounds.oneTouchTiles == 3.6)
  }

  test("direct kernel pins: press and kite gates (KitePress)") {
    val duel = KiteProfiles.DragoonVsDragoons
    assert(KitePress.zealotLoadedCooldownFrames == 12)
    assert(KitePress.shouldKite(duel, shieldWound = 15, meleeNearby = true))
    assert( ! KitePress.shouldKite(duel, shieldWound = 14, meleeNearby = true))
    assert( ! KitePress.shouldKite(duel, shieldWound = 80, meleeNearby = false))
    assert(KitePress.kitesWhileCooling(duel, pvp = true, cooldownLeft = 18, enemyPressing = true))
    assert( ! KitePress.kitesWhileCooling(duel, pvp = false, cooldownLeft = 30, enemyPressing = true))
    assert(KitePress.skipKiting(KiteProfiles.Default, minerals = 1000))
    assert( ! KitePress.skipKiting(KiteProfiles.Default, minerals = 999))
    assert(KitePress.contactKiteCooldownFrames == 5)
  }

  test("direct kernel pins: loaded volleys hold, plant and finish (KiteVolley)") {
    val duel = KiteProfiles.DragoonVsDragoons
    assert(KiteVolley.holdsForVolley(duel, cooldownLeft = 10))
    assert( ! KiteVolley.holdsForVolley(duel, cooldownLeft = 11))
    assert(KiteVolley.holdsTheEdge(KiteProfiles.Default, distTiles = 4.0, rangeTiles = 4.0))
    assert( ! KiteVolley.holdsTheEdge(KiteProfiles.Default, distTiles = 3.2, rangeTiles = 4.0))
    assert(KiteVolley.holdsFire(duel, cooldownLeft = 15, hitPoints = 80, enemyClose = false))
    assert( ! KiteVolley.holdsFire(duel, cooldownLeft = 16, hitPoints = 80, enemyClose = false))
    assert( ! KiteVolley.holdsFire(duel, cooldownLeft = 15, hitPoints = 79, enemyClose = false))
    assert( ! KiteVolley.holdsFire(duel, cooldownLeft = 15, hitPoints = 80, enemyClose = true))
    assert(KiteVolley.holdsVolley(duel, cooldownLeft = 20, totalHealth = 81))
    assert( ! KiteVolley.holdsVolley(duel, cooldownLeft = 19, totalHealth = 81))
    assert( ! KiteVolley.holdsVolley(duel, cooldownLeft = 20, totalHealth = 80))
    assert(KiteVolley.finisherKills(foeHp = 16, volleyDamage = 16))
    assert( ! KiteVolley.finisherKills(foeHp = 17, volleyDamage = 16))
    assert(KiteVolley.loadedPlantHp == 40)
    assert(KiteVolley.packPlantMates == 2)
    assert(KiteVolley.plantsWithPack(dragoonMatesCount = 2))
    assert( ! KiteVolley.plantsWithPack(dragoonMatesCount = 1))
    assert(KiteVolley.holdsHealthyGround(fullyHealthy = true, foeClose = false))
    assert( ! KiteVolley.holdsHealthyGround(fullyHealthy = true, foeClose = true))
    assert( ! KiteVolley.holdsHealthyGround(fullyHealthy = false, foeClose = false))
  }

  test("equal line: healthier than the pack average, no melee inside three tiles (KiteVolley)") {
    // Owner order: dragoon-vs-dragoon damage spreads evenly - a hull
    // above the pack average stands its ground instead of kiting,
    // unless enemy melee comes inside three tiles. Strictly above:
    // at the average the hull is the line's wounded edge already.
    assert(KiteVolley.equalLineMeleeTiles == 3.0)
    assert(KiteVolley.holdsEqualLine(totalHealth = 150, matesHpTotal = 100, matesCount = 1, nearestMeleeTiles = 5.0))
    assert(KiteVolley.holdsEqualLine(totalHealth = 100, matesHpTotal = 150, matesCount = 2, nearestMeleeTiles = 3.01))
    assert( ! KiteVolley.holdsEqualLine(totalHealth = 150, matesHpTotal = 100, matesCount = 1, nearestMeleeTiles = 3.0))
    assert( ! KiteVolley.holdsEqualLine(totalHealth = 100, matesHpTotal = 100, matesCount = 1, nearestMeleeTiles = 5.0))
    assert( ! KiteVolley.holdsEqualLine(totalHealth = 150, matesHpTotal = 400, matesCount = 1, nearestMeleeTiles = 5.0))
    assert( ! KiteVolley.holdsEqualLine(totalHealth = 180, matesHpTotal = 0, matesCount = 0, nearestMeleeTiles = 5.0))
  }

  test("direct kernel pins: plant and shot discipline (KiteVolley)") {
    val duel = KiteProfiles.DragoonVsDragoons
    assert(KiteVolley.shouldPlant(duel, cooldownLeft = 6, hasHittable = true, shieldPoints = 10, maxShields = 60, hasMeleeNearby = false))
    assert( ! KiteVolley.shouldPlant(duel, cooldownLeft = 6, hasHittable = true, shieldPoints = 10, maxShields = 60, hasMeleeNearby = true))
    assert(KiteVolley.holdsShot(duel, totalHealth = 100, nearestMeleeTiles = 2.8))
    assert( ! KiteVolley.holdsShot(duel, totalHealth = 60, nearestMeleeTiles = 2.7))
    assert(KiteVolley.plantsFromEdge(duel, totalHealth = 100, nearestMeleeTiles = 7.0, atEdge = false))
    assert(KiteVolley.plantsFromEdge(duel, totalHealth = 60, nearestMeleeTiles = 1.0, atEdge = true))
    assert( ! KiteVolley.plantsFromEdge(duel, totalHealth = 60, nearestMeleeTiles = 1.0, atEdge = false))
  }

  test("direct kernel pins: retreat and near-dead verdicts (KiteRetreat)") {
    val duel = KiteProfiles.DragoonVsDragoons
    assert(KiteRetreat.shouldRetreatRanged(duel, totalHealth = 20, cooldownLeft = 5, enemyInMargin = true, hasMeleeNearby = false))
    assert( ! KiteRetreat.shouldRetreatRanged(duel, totalHealth = 20, cooldownLeft = 5, enemyInMargin = false, hasMeleeNearby = false))
    assert(KiteRetreat.mustFleeContact(duel, cooldownLeft = 15, meleeContact = true, totalHealth = 54))
    assert( ! KiteRetreat.mustFleeContact(duel, cooldownLeft = 14, meleeContact = true, totalHealth = 54))
    assert( ! KiteRetreat.mustFleeContact(duel, cooldownLeft = 15, meleeContact = false, totalHealth = 54))
    assert(KiteRetreat.mustHideFromTemplar(duel, cooldownLeft = 6, templarNear = true))
    assert( ! KiteRetreat.mustHideFromTemplar(duel, cooldownLeft = 5, templarNear = true))
    assert(KiteRetreat.shouldFleeNearDead(duel, shieldPoints = 5, maxShields = 60, enemyInMargin = true, hasMeleeNearby = true))
    assert( ! KiteRetreat.shouldFleeNearDead(duel, shieldPoints = 6, maxShields = 60, enemyInMargin = true, hasMeleeNearby = true))
    assert(KiteRetreat.fleesFirst(duel, totalHealth = 65, nearestMeleeTiles = 7.0))
    assert( ! KiteRetreat.fleesFirst(duel, totalHealth = 66, nearestMeleeTiles = 7.0))
    assert(KiteRetreat.holdsWhenCalm(KiteProfiles.ZealotVsProtoss, framesSinceDamage = 41, totalHp = 42))
    assert( ! KiteRetreat.holdsWhenCalm(KiteProfiles.ZealotVsProtoss, framesSinceDamage = 40, totalHp = 42))
    assert(KiteRetreat.holdsMeleeGround(KiteProfiles.ZealotVsProtoss, totalHealth = 61, cooldownLeft = 22))
    assert( ! KiteRetreat.holdsMeleeGround(KiteProfiles.ZealotVsProtoss, totalHealth = 60, cooldownLeft = 22))
    assert(KiteRetreat.hydraFleeShields == 40)
    assert(KiteRetreat.hydraFleeCooldown == 9)
  }

  test("direct kernel pins: pack stand, trade and leash geometry (KiteRetreat/KiteEscape)") {
    assert(KiteRetreat.standsWithWeakerPack(mateHpTotal = 100, mateCount = 2, myHp = 51))
    assert( ! KiteRetreat.standsWithWeakerPack(mateHpTotal = 100, mateCount = 2, myHp = 50))
    assert( ! KiteRetreat.standsWithWeakerPack(mateHpTotal = 100, mateCount = 0, myHp = 51))
    assert(KiteRetreat.holdsForPack(KiteProfiles.Default, isMelee = true, hasPack = true, nearestMateTiles = 6.1, nearestFoeTiles = 7.0))
    assert( ! KiteRetreat.holdsForPack(KiteProfiles.Default, isMelee = false, hasPack = true, nearestMateTiles = 6.1, nearestFoeTiles = 7.0))
    assert(KiteRetreat.requiresFormation(melee = false))
    assert( ! KiteRetreat.requiresFormation(melee = true))
    assert(KiteEscape.shouldTradeContact(unitTopSpeed = 4.0, fastestBladeSpeed = 4.0))
    assert( ! KiteEscape.shouldTradeContact(unitTopSpeed = 4.1, fastestBladeSpeed = 4.0))
    assert(KiteEscape.shouldRefreshHeading(KiteProfiles.Default, lastFrame = 0, frame = 8))
    assert( ! KiteEscape.shouldRefreshHeading(KiteProfiles.Default, lastFrame = 0, frame = 7))
    assert(KiteEscape.unthreateningStillPx == 1.0)
  }
}
