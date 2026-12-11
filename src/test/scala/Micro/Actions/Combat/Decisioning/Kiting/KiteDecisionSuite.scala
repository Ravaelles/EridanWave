package Micro.Actions.Combat.Decisioning.Kiting

import Micro.Actions.Combat.Decisioning.Combat.{FightPhase, FightPhaseKernel, FightSnapshot}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Kite verdict, one decision per question (rule 11): the whole old
 * run() ladder, moved verbatim into a pure kernel over an explicit
 * snapshot. Duel permission (reach/arrival/outlier/drill/screen) and
 * the worth veto stay in the stage gate; this answers only whether
 * THIS hull yields THIS frame, and as what. Every row pins one old
 * branch, in the old order.
 */
class KiteDecisionSuite extends AnyFunSuite {

  private val dragoon = KiteProfiles.DragoonVsZerg
  private val zealot = KiteProfiles.ZealotVsZerg

  private var nextUnitId = 10000

  private def base: KiteSituation = {
    nextUnitId += 1
    KiteSituation(
      unitId = nextUnitId,
    isDragoon = true,
    isMelee = false,
    raceZerg = true,
    raceTerran = false,
    foeZergUnits = true,
    foeProtossDuelists = false,
    pureProtossLobby = false,
    meleeChase = true,
    gunsNear = true,
    hydraClosing = true,
    meleeNearMargin = false,
    hasMeleeNearby = true,
    enemyInMargin = true,
    meleeContactHold = false,
    meleeWithinRim = false,
    meleeWithin2Tiles = false,
    contactCloseKite = false,
    meleeClose27 = false,
    meleeVeryClose25 = false,
    meleeInContactRadius = false,
    nearestEnemyTiles = 3.0,
    enemyCanAttackWithBonus = true,
    ownRangeTiles = 4.0,
    noFriendlyZealots = false,
    clearWithin2Tiles = true,
    nothingReachesWithBonus = true,
    victimInRange = false,
    preyVictim = false,
    outrangedVictim = false,
    fullyHealthy = false,
    cooldownLeft = 20,
    shieldWound = 30,
    shieldPoints = 50,
    maxShields = 80,
    totalHealth = 150,
    hitPoints = 100,
    hasHittable = false,
    hasVictim = true,
    nearestMeleeTiles = 3.0,
    edgeTiles = 3.3,
    atEdge = false,
    fastestBladeSpeed = 2.0,
    unitTopSpeed = 2.0,
    dragoonMatesHpTotal = 0,
    dragoonMatesCount = 0,
    hasDesignatedChaser = false,
    chaserGapPx = 0.0,
    chaserRangePx = 0.0,
    chaserClosingPxPerFrame = 0.0,
    chaserFacingUs = false,
    isVultureChaser = false,
    chaserTopSpeedPxPerFrame = 0.0,
    ownRangeVsChaserPx = 0.0,
    brakingGlidePx = 16.0,
    latencyFrames = 2,
    templarNear = false,
    anchorIsBuilding = false,
    foeSlowLingInMargin = false,
    foeSpeedLingInMargin = false,
    foeZealotsInMargin = 0,
    matesInMargin = 0,
    packIntact = false,
    attackingMelee = false,
    victimStill = false,
    victimFacingAway = false,
    framesSinceDamage = 0,
    zealotPackHpTotal = 0,
    zealotPackCount = 0)
  }

  test("a fresh gun with whole shields holds against closing hydras") {
    // Owner order composes: a closing hydra presses by nature, but a
    // gun twenty frames from firing with unscratched shields holds its
    // volley instead of yielding it - the cooldown and shield floors
    // own the exception, not the press alone.
    val f = base.copy(
      cooldownLeft = 20,
      totalHealth = 180,
      hitPoints = 100,
      shieldWound = 0,
      shieldPoints = 80,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      meleeContactHold = true,
      gunsNear = false,
      hydraClosing = true,
      hasHittable = false,
      nearestEnemyTiles = 5.0,
      hasMeleeNearby = false,
      enemyInMargin = true,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)

    // Either floor alone re-arms the press: a cooling gun yields,
    // and so does a scratched one on a fresh gun.
    assert(KiteDecision.decide(dragoon, zealot, f.copy(cooldownLeft = 21)) == Kite(packMeleeNearby = false))
    assert(KiteDecision.decide(dragoon, zealot, f.copy(shieldWound = 9, shieldPoints = 71)) == Kite(packMeleeNearby = false))
  }

  test("healthy hulls with nothing close hold instead of kiting") {
    // Same bar, same health, but the duel is out of contact reach and
    // the wound is a scratch: a fresh hull keeps its volleys and its
    // ground instead of kiting, and the old ladder is gated the same
    // way - no Kite from any branch.
    val f = base.copy(
      cooldownLeft = 20,
      totalHealth = 175,
      hitPoints = 100,
      shieldWound = 5,
      shieldPoints = 75,
      hasVictim = true,
      victimInRange = false,
      nothingReachesWithBonus = true,
      fullyHealthy = true,
      meleeChase = true,
      meleeContactHold = false,
      gunsNear = false,
      hydraClosing = true,
      hasHittable = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a cooling gun without a confirmed press stands down past the rim") {
    val rim = base.copy(
      cooldownLeft = 9,
      totalHealth = 180,
      hitPoints = 100,
      shieldWound = 20,
      shieldPoints = 60,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      nearestEnemyTiles = 5.0,
      hasMeleeNearby = false,
      enemyInMargin = false,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, rim) == HoldGround)
    // One frame later the bar owns it, sturdy or not.
    assert(KiteDecision.decide(dragoon, zealot, rim.copy(cooldownLeft = 10)) == StandDown)
  }

  test("wounded hulls without a confirmed press hold") {
    // Seventy health yields, a hundred holds the rim, sixty at six
    // still holds it (the wounded bar starts at seven).
    val base7 = base.copy(
      cooldownLeft = 8,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      nearestEnemyTiles = 5.0,
      hasMeleeNearby = false,
      enemyInMargin = false,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, base7.copy(totalHealth = 70, hitPoints = 0, shieldWound = 10, shieldPoints = 70)) == StandDown)
    assert(KiteDecision.decide(dragoon, zealot, base7.copy(totalHealth = 100, hitPoints = 40, shieldWound = 10, shieldPoints = 70)) == HoldGround)
    // Holed hulls yield instead (owner order, 16Drag_v_16Drag A/B 2W/0L):
    // sixty total HP with six on the gun kites out instead of holding
    // the rim - standing donated fuller trades in pack fights.
    assert(KiteDecision.decide(dragoon, zealot, base7.copy(cooldownLeft = 6, totalHealth = 60, hitPoints = 0, shieldWound = 20, shieldPoints = 60)) == StandDown)
  }

  test("closing hydras do not press a fresh healthy hull") {
    // 2DragUpg_v_3HydraUpg: three hydras, zero blades - the melee-only
    // exemptions never fire, so only the bar moves the hull. The bar
    // fires, but the exception needs a cooling gun or a scratch: a
    // fresh healthy hull holds instead of yielding the opening.
    val f = base.copy(
      cooldownLeft = 20,
      totalHealth = 180,
      hitPoints = 100,
      shieldWound = 0,
      shieldPoints = 80,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = true,
      hasHittable = true,
      nearestEnemyTiles = 5.0,
      hasMeleeNearby = false,
      enemyInMargin = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      atEdge = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
    assert(KiteDecision.decide(dragoon, zealot, f.copy(cooldownLeft = 21)) == Kite(packMeleeNearby = false))
    assert(KiteDecision.decide(dragoon, zealot, f.copy(shieldWound = 9, shieldPoints = 71)) == Kite(packMeleeNearby = false))
  }

  test("a duel without a confirmed press stands down whatever the lobby says") {
    // The mirror fresh-hold reads the lobby; on UMS the lobby lies
    // (Protoss slot, Zerg warriors), so a marked PvZ hull would stand
    // on shields alone. The bar overrules it (healthy hulls hold
    // instead - pinned beside this one).
    val f = base.copy(
      pureProtossLobby = true,
      cooldownLeft = 20,
      totalHealth = 160,
      hitPoints = 100,
      shieldWound = 20,
      shieldPoints = 60,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      nearestEnemyTiles = 5.0,
      hasMeleeNearby = true,
      enemyInMargin = true,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("an AlwaysAttack prey on the pick stands the duel down from the bar") {
    val f = base.copy(
      cooldownLeft = 20,
      totalHealth = 180,
      hitPoints = 100,
      shieldWound = 0,
      shieldPoints = 80,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      preyVictim = true,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldGround)
  }

  test("a victim that outranges us stands the duel down from the bar") {
    val f = base.copy(
      cooldownLeft = 20,
      totalHealth = 180,
      hitPoints = 100,
      shieldWound = 0,
      shieldPoints = 80,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      outrangedVictim = true,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldGround)
  }

  test("masonry holds healthy hulls but releases the dying") {
    val standing = base.copy(
      nearestEnemyTiles = 5.0,
      cooldownLeft = 20,
      totalHealth = 100,
      hitPoints = 20,
      shieldWound = 0,
      shieldPoints = 80,
      hasVictim = true,
      victimInRange = true,
      anchorIsBuilding = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      atEdge = false)
    assert(KiteDecision.decide(dragoon, zealot, standing) == StandDown)
    val fleeing = standing.copy(
      nearestEnemyTiles = 3.0,
      totalHealth = 60, hitPoints = 0, shieldWound = 20, shieldPoints = 60)
    assert(KiteDecision.decide(dragoon, zealot, fleeing) == Kite(packMeleeNearby = false))
  }

  test("pressed PvZ dragoons kite instead of standing the surround down") {
    assert(KiteDecision.decide(dragoon, zealot, base) == Kite(packMeleeNearby = true))
  }

  test("cooling Templar press always yields, loaded guns never reach it") {
    assert(KiteDecision.decide(dragoon, zealot, base.copy(templarNear = true)) == Kite(packMeleeNearby = true))
  }

  test("cooling bleeding contact always yields") {
    val f = base.copy(
      nearestEnemyTiles = 2.0,
      meleeInContactRadius = true,
      meleeWithinRim = true,
      meleeWithin2Tiles = true,
      totalHealth = 40,
      hitPoints = 10,
      shieldWound = 50,
      shieldPoints = 30)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("pure-Terran non-dragoons keep the old stand-down") {
    val f = base.copy(
      isDragoon = false,
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("fresh PvP hulls hold their loaded volleys, contact or not") {
    val f = base.copy(
      foeZergUnits = false,
      foeProtossDuelists = true,
      cooldownLeft = 5,
      shieldWound = 20,
      shieldPoints = 60,
      totalHealth = 160,
      hitPoints = 100,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("cooling-but-healthy PvP hulls hold their volleys in range") {
    val f = base.copy(
      foeZergUnits = false,
      foeProtossDuelists = true,
      cooldownLeft = 25,
      totalHealth = 100,
      hitPoints = 100,
      shieldWound = 20,
      shieldPoints = 60,
      hasHittable = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("loaded hittable volleys plant instead of entering the kite") {
    val f = base.copy(
      cooldownLeft = 5,
      shieldWound = 10,
      shieldPoints = 70,
      totalHealth = 180,
      hitPoints = 100,
      hasHittable = true,
      victimInRange = true,
      nearestMeleeTiles = 5.0,
      atEdge = true,
      gunsNear = true,
      hydraClosing = false,
      meleeChase = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldVolley)
  }

  test("dying volleys spend the last shot before running") {
    val f = base.copy(
      cooldownLeft = 0,
      shieldPoints = 3,
      shieldWound = 77,
      totalHealth = 103,
      hitPoints = 23,
      hasHittable = true,
      victimInRange = true,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      nearestMeleeTiles = 5.0,
      atEdge = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldVolley)
  }

  test("sturdy hulls hold the rim when the victim stays in range") {
    // Below both bars only (cooldown 9, marked hull): at ten plus the
    // bar owns the frame, at seven plus only wounds below eighty do.
    // The wound also lifts SteadyGround, which pins fresh shields.
    val f = base.copy(
      cooldownLeft = 9,
      totalHealth = 180,
      hitPoints = 100,
      shieldWound = 20,
      shieldPoints = 60,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldGround)
  }

  test("a reaching foe past three and a half never kites the rim") {
    // Below both bars only, like the sturdy hold above (cooldown 6:
    // the wounded bar starts at seven). Seventy health at six yields
    // instead (owner order, 16Drag_v_16Drag A/B 2W/0L): a holed hull
    // spends nothing holding the rim in a pack fight.
    val held = base.copy(
      cooldownLeft = 6,
      totalHealth = 70,
      hitPoints = 0,
      shieldWound = 10,
      shieldPoints = 70,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      nearestEnemyTiles = 4.0,
      nearestMeleeTiles = 5.0)
    assert(KiteDecision.decide(dragoon, zealot, held) == StandDown)
    val fled = held.copy(nothingReachesWithBonus = false)
    assert(KiteDecision.decide(dragoon, zealot, fled) == StandDown)
  }

  test("no victim in range means no rim hold") {
    val f = base.copy(
      cooldownLeft = 20,
      totalHealth = 180,
      hitPoints = 100,
      shieldWound = 0,
      shieldPoints = 80,
      hasVictim = true,
      victimInRange = false,
      nothingReachesWithBonus = true,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      nearestEnemyTiles = 5.0,
      hasMeleeNearby = false,
      enemyInMargin = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a far press without pack contact stands down") {
    // Same as base (press at three tiles, pack clean): the yield owns no pack carriage.
    assert(KiteDecision.decide(dragoon, zealot, base.copy(hasMeleeNearby = false, enemyInMargin = false, nearestEnemyTiles = 5.0, hydraClosing = false)) == StandDown)
  }

  test("near-dead hulls kite on melee contact alone") {
    val f = base.copy(
      nearestEnemyTiles = 1.5,
      cooldownLeft = 10,
      shieldPoints = 3,
      shieldWound = 77,
      totalHealth = 53,
      hitPoints = 3,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = true,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      hasHittable = false,
      victimInRange = false,
      hasDesignatedChaser = false,
      nearestMeleeTiles = 1.5)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("closing guns past three and a half never press a healthy hull") {
    val f = base.copy(
      hydraClosing = false,
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      cooldownLeft = 20,
      shieldWound = 30,
      shieldPoints = 50,
      totalHealth = 170,
      hitPoints = 100,
      hasHittable = false,
      nearestEnemyTiles = 4.5,
      victimInRange = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeContactHold = false,
      contactCloseKite = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nothingReachesWithBonus = true,
      hasDesignatedChaser = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      fastestBladeSpeed = 0.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("pack pressure without contact stands down past three and a half") {
    val f = base.copy(
      totalHealth = 200,
      shieldWound = 30,
      shieldPoints = 50,
      cooldownLeft = 20,
      hasHittable = false,
      nearestEnemyTiles = 4.0,
      victimInRange = false,
      meleeNearMargin = false,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = false,
      contactCloseKite = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nothingReachesWithBonus = true,
      hasDesignatedChaser = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      fastestBladeSpeed = 0.0,
      hasVictim = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a committed chaser met with a nearly-ready gun holds to shoot") {
    val f = base.copy(
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      totalHealth = 20,
      hitPoints = 20,
      shieldWound = 70,
      shieldPoints = 10,
      cooldownLeft = 5,
      hasHittable = false,
      victimInRange = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeContactHold = false,
      contactCloseKite = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      hasDesignatedChaser = true,
      chaserGapPx = 50.0,
      chaserRangePx = 128.0,
      chaserClosingPxPerFrame = 3.0,
      chaserFacingUs = true,
      isVultureChaser = true,
      chaserTopSpeedPxPerFrame = 8.0,
      ownRangeVsChaserPx = 128.0,
      nearestMeleeTiles = Double.PositiveInfinity,
      atEdge = true,
      clearWithin2Tiles = false,
      hasVictim = true,
      fastestBladeSpeed = 0.0,
      nothingReachesWithBonus = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldShot)
  }

  test("masonry anchors never draw a kite") {
    val f = base.copy(
      nearestEnemyTiles = 5.0,
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = false,
      pureProtossLobby = true,
      cooldownLeft = 15,
      shieldWound = 77,
      shieldPoints = 3,
      maxShields = 80,
      totalHealth = 20,
      hitPoints = 17,
      hasHittable = true,
      victimInRange = true,
      anchorIsBuilding = true,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeContactHold = false,
      contactCloseKite = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      hasDesignatedChaser = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      atEdge = true,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = true,
      hasVictim = true,
      fastestBladeSpeed = 0.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("unpressed dragoons stand their ground") {
    val f = base.copy(
      nearestEnemyTiles = Double.PositiveInfinity,
      shieldWound = 10,
      shieldPoints = 70,
      totalHealth = 170,
      hitPoints = 100,
      cooldownLeft = 20,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeContactHold = false,
      contactCloseKite = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nothingReachesWithBonus = true,
      victimInRange = false,
      hasHittable = false,
      hasDesignatedChaser = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      atEdge = false,
      fastestBladeSpeed = 0.0)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("mirror dragoons above their pack average hold the line") {
    val f = base.copy(
      nearestEnemyTiles = 5.0,
      foeZergUnits = false,
      foeProtossDuelists = true,
      raceZerg = false,
      cooldownLeft = 20,
      shieldWound = 30,
      shieldPoints = 50,
      totalHealth = 150,
      hitPoints = 100,
      dragoonMatesHpTotal = 200,
      dragoonMatesCount = 1,
      meleeChase = true,
      gunsNear = true,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeContactHold = false,
      contactCloseKite = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      hasHittable = false,
      victimInRange = false,
      hasDesignatedChaser = false,
      nearestMeleeTiles = 5.0,
      atEdge = false,
      nothingReachesWithBonus = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("slow lings press a fresh-enough zealot into kiting") {
    val f = base.copy(
      nearestEnemyTiles = 1.5,
      isDragoon = false,
      isMelee = true,
      raceZerg = true,
      raceTerran = false,
      foeZergUnits = true,
      foeProtossDuelists = false,
      pureProtossLobby = false,
      cooldownLeft = 10,
      shieldWound = 20,
      shieldPoints = 40,
      maxShields = 60,
      totalHealth = 100,
      hitPoints = 60,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = true,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = false,
      victimInRange = false,
      hasHittable = false,
      hasVictim = true,
      nearestMeleeTiles = 1.5,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 2.0,
      foeSlowLingInMargin = true,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = true,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0,
      hasDesignatedChaser = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("fresh zealots hold their ground against lings") {
    val f = base.copy(
      nearestEnemyTiles = 1.5,
      isDragoon = false,
      isMelee = true,
      raceZerg = true,
      raceTerran = false,
      foeZergUnits = true,
      foeProtossDuelists = false,
      pureProtossLobby = false,
      cooldownLeft = 5,
      shieldWound = 5,
      shieldPoints = 55,
      maxShields = 60,
      totalHealth = 115,
      hitPoints = 60,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = true,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = false,
      victimInRange = false,
      hasHittable = false,
      hasVictim = true,
      nearestMeleeTiles = 1.5,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 2.0,
      foeSlowLingInMargin = true,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = true,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0,
      hasDesignatedChaser = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("cooling dragoons yield to a ling inside 3.3 tiles, healthy and outranging or not") {
    // Drag_v_LingsUpg: a fresh hull with a mid-cooldown gun and a
    // ling closing inside the press radius never stands the trade -
    // no health gate, no facing dismissal, no chase band. The radius
    // is the gate.
    val f = base.copy(
      cooldownLeft = 7,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      nearestMeleeTiles = 3.0,
      lingClose33 = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("wounded dragoons kite melee inside 3.7 tiles until the gun loads") {
    // Drag_v_LingsUpg: a hull down to sixty hit points with a cooling
    // gun and melee inside 3.7 tiles yields until loaded - standing
    // nearly dead donates the hull. Below the ling-press bar (cd 5
    // < 7, no ling in 3.3), so only the wounded bar can fire here.
    val f = base.copy(
      cooldownLeft = 5,
      shieldWound = 70,
      shieldPoints = 10,
      maxShields = 80,
      totalHealth = 60,
      hitPoints = 50,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      nearestMeleeTiles = 3.0,
      lingClose33 = false,
      meleeClose37 = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("wounded mirror dragoons kite melee inside 3.7 tiles until the gun loads") {
    // 1DragWounded_v_1Zeal: same shape as the PvZ wounded duel, mirror
    // seat - a dying hull yields closing blades until loaded instead of
    // trading standing. Below the mirror press (cd 5 < 7), so only the
    // wounded bar can fire here.
    val mirror = KiteProfiles.DragoonVsDragoons
    val f = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 5,
      shieldWound = 70,
      shieldPoints = 10,
      maxShields = 80,
      totalHealth = 60,
      hitPoints = 50,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      nearestMeleeTiles = 3.0,
      lingClose33 = false,
      meleeClose34 = false,
      meleeClose37 = true)
    assert(KiteDecision.decide(mirror, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("a duo's loaded hull plants with its one live mate instead of kiting alone") {
    // Owner order (2Drag_v_3Zeal): one mate is the whole pack - the duo
    // spends loaded volleys together so the math flips instead of
    // donating one hull at a time. Mateless, crowded and held-margin
    // hulls keep their frames, and the loaded-gun floor still binds
    // near-dead hulls.
    val duo = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 0,
      shieldWound = 55,
      shieldPoints = 25,
      maxShields = 80,
      totalHealth = 45,
      hitPoints = 20,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestEnemyTiles = 1.0,
      nearestMeleeTiles = 1.0,
      lingClose33 = false,
      meleeClose34 = true,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 1,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = true,
      dragoonMatesCount = 1,
      dragoonMatesHpTotal = 100,
      crowdedHold = false,
      marginHold = false,
      finisherReady = false)
    assert(KiteDecision.decide(dragoon, zealot, duo) == HoldVolley)
    assert(KiteDecision.decide(dragoon, zealot, duo.copy(dragoonMatesCount = 0)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, duo.copy(dragoonMatesCount = 2)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, duo.copy(crowdedHold = true)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, duo.copy(marginHold = true)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, duo.copy(totalHealth = 39, hitPoints = 14)) == Kite(packMeleeNearby = true))
  }

  test("a fresh loaded gun plants instead of kiting in the mirror (2Drag_v_3Zeal)") {
    // Owner order: shields at most scratched and the gun loaded means
    // shoot, never kite - holds and margins notwithstanding. Hydras and
    // lings keep their own frames; past the shield bar the wound ladder
    // owns the frame again.
    val fresh = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 0,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestEnemyTiles = 1.0,
      nearestMeleeTiles = 1.0,
      lingClose33 = false,
      meleeClose34 = true,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 1,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = true,
      dragoonMatesCount = 0,
      dragoonMatesHpTotal = 0,
      crowdedHold = false,
      marginHold = false,
      finisherReady = false)
    assert(KiteDecision.decide(dragoon, zealot, fresh) == HoldVolley)
    assert(KiteDecision.decide(dragoon, zealot, fresh.copy(crowdedHold = true)) == HoldVolley)
    assert(KiteDecision.decide(dragoon, zealot, fresh.copy(marginHold = true)) == HoldVolley)
    assert(KiteDecision.decide(dragoon, zealot, fresh.copy(shieldWound = 41, shieldPoints = 39, totalHealth = 139, hitPoints = 100, marginHold = true)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, fresh.copy(cooldownLeft = 11)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, fresh.copy(hasHittable = false)) == Kite(packMeleeNearby = true))
  }

  test("cooling PvP dragoons yield to melee inside 3.4 tiles, fresh and loaded or not") {
    // Dragoons_v_Zealots: a fresh mirror hull with a mid-cooldown gun
    // and blades closing inside the press radius always yields -
    // standing lets blades close for free. Same seat as the ling
    // press: above the lobby hold, steady ground, plants and the rim.
    val f = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 7,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      nearestMeleeTiles = 3.0,
      lingClose33 = false,
      meleeClose34 = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("lone PvP guns kite on a cooling scratched duel, framed hulls hold") {
    // Owner order (15Drag_v_16Drag): a PvP dragoon past six frames
    // with scratched shields and no friendly blades within five tiles
    // always yields - the pack cannot afford the even trade alone.
    // Zealot-framed hulls keep the mirror hold instead, and the bar
    // outranks the lobby the way the presses do.
    val f = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = true,
      cooldownLeft = 15,
      shieldWound = 30,
      shieldPoints = 50,
      maxShields = 80,
      totalHealth = 150,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      noFriendlyZealots = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = false))
    assert(KiteDecision.decide(dragoon, zealot, f.copy(noFriendlyZealots = false)) == StandDown)
    assert(KiteDecision.decide(dragoon, zealot, f.copy(cooldownLeft = 5)) == StandDown)
    assert(KiteDecision.decide(dragoon, zealot, f.copy(shieldWound = 17, shieldPoints = 63, totalHealth = 163)) == StandDown)
  }
  test("a fresh dragoon kites a closing ling at 4.5 while cooling") {
    // Owner order (Drag_v_LingsUpg): the ling absolute owns every
    // cooling frame under a ling press, fresh shields or not - waiting
    // for contact donates the surround. Only full shields with triple
    // local eval stand the trade instead.
    val f = base.copy(
      nearestEnemyTiles = 4.5,
      cooldownLeft = 7,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      lingChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nearestMeleeTiles = 4.5,
      lingClose33 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = false))
  }

  test("a closing ling at 4.5 kites a cooling dragoon, wounded or not") {
    // Same band, gun empty and hull marked: the ling absolute owns
    // the frame the same way - health never stands the trade.
    val f = base.copy(
      cooldownLeft = 20,
      shieldWound = 30,
      shieldPoints = 50,
      maxShields = 80,
      totalHealth = 150,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = true,
      lingChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      nearestEnemyTiles = 4.5,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nearestMeleeTiles = 4.5,
      lingClose33 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = true,
      attackingMelee = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = false))
  }

  test("a ling at 3.0 that looks away still presses a cooling dragoon") {
    // "Whatever the chase says": the radius is the gate, not the
    // facing read - a blade showing its back at 3.0 still kills.
    val f = base.copy(
      cooldownLeft = 7,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 3.0,
      lingClose33 = true,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = true))
  }

  test("a closing hydra at 3.8 presses a cooling dragoon") {
    // Range 6 answers range 5: the victim does not outrange us, so the
    // cooldown bar owns the frame - the wound ladder never gets a vote
    // against closing guns, sturdy or not.
    val f = base.copy(
      cooldownLeft = 12,
      shieldWound = 50,
      shieldPoints = 30,
      maxShields = 80,
      totalHealth = 130,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = true,
      hasHittable = true,
      nearestEnemyTiles = 3.8,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 5.3,
      atEdge = false,
      lingClose33 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = false))
  }

  test("without Singularity an outranging hydra holds the plant instead") {
    // Range 4 answers range 5: the victim outranges us, so the bar
    // stands down and the edge plant spends the volley - kiting a
    // longer gun donates the trade, standing trades it. Frail hull
    // so the rim never claims it first.
    val f = base.copy(
      cooldownLeft = 12,
      shieldWound = 70,
      shieldPoints = 10,
      maxShields = 80,
      totalHealth = 80,
      hitPoints = 70,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = true,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = true,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 3.3,
      atEdge = false,
      lingClose33 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldVolley)
  }

  test("a loaded dragoon plants its volley at a hydra in range first") {
    // Cooldown discipline: a gun five frames from firing spends the
    // volley before any press walks it out - the press owns cooling
    // frames, never a loaded one.
    val f = base.copy(
      cooldownLeft = 5,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 150,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = true,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 3.3,
      atEdge = true,
      lingClose33 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldVolley)
  }

  test("a hydra press at 3.8 presses the duel") {
    // The asked combo: far lings plus a closing hydra - the press
    // comes from the hydra alone, the pack out of reach changes
    // nothing about this hull's frame. With Singularity the bar
    // owns it outright.
    val f = base.copy(
      cooldownLeft = 12,
      shieldWound = 70,
      shieldPoints = 10,
      maxShields = 80,
      totalHealth = 80,
      hitPoints = 70,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = true,
      hasHittable = true,
      nearestEnemyTiles = 3.8,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 4.5,
      edgeTiles = 5.3,
      atEdge = false,
      lingClose33 = false,
      foeSlowLingInMargin = true,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = false))
  }

  test("a fresh mirror hull holds against a zealot at 4.5 outside the press") {
    // Boundary pin for the 3.4 press: outside the radius the lobby
    // hold stands a fresh hull - the press band ends where the
    // mirror's own patience begins.
    val f = base.copy(
      nearestEnemyTiles = 4.5,
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = true,
      cooldownLeft = 7,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 4.5,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 1,
      attackingMelee = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a closing zealot at 4.5 stands a cooling mirror hull down") {
    // Same band, gun empty: the chase press overrules the lobby's
    // patience - a closing blade at seven tiles against a twenty-frame
    // gun is distance lost for free.
    val f = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 20,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      nearestEnemyTiles = 4.5,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 4.5,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 1,
      attackingMelee = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a fresh lobby still stands a cooling hull against a closing zealot at 4.5") {
    // Lobby precedence outside the press band: the same press shape
    // with the lobby on stands the fresh hull down - the 3.4 radius
    // is where the press starts, not the chase band.
    val f = base.copy(
      nearestEnemyTiles = 4.5,
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = true,
      cooldownLeft = 20,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 4.5,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 1,
      attackingMelee = true)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a healthy mirror hull holds its volleys against a dragoon at 5.0 with charge") {
    // Singularity on (range 6): the victim sits inside our reach, the
    // gun cools, nobody presses - a mirror hull waits for its volley
    // instead of donating ground. No melee, no chase, no press.
    val f = base.copy(
      nearestEnemyTiles = 5.0,
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 19,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 5.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a healthy mirror hull holds against an outranging dragoon at 5.0 without charge") {
    // Singularity off (range 4): the foe outranges us, so there is no
    // volley to wait for and no duel to kite - the hull holds instead
    // of walking into a longer gun.
    val f = base.copy(
      nearestEnemyTiles = 5.0,
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 19,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = false,
      outrangedVictim = true,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a closing marine at 4.0 stands a cooling dragoon down") {
    // Terran bio: guns closing through the chase press a cooling gun
    // exactly like hydras do - the matchup gate differs, the shape
    // does not.
    val f = base.copy(
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      foeProtossDuelists = false,
      pureProtossLobby = false,
      cooldownLeft = 15,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      hasHittable = false,
      nearestEnemyTiles = 4.0,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 3.3,
      atEdge = false,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a loaded dragoon plants its volley at a marine in reach first") {
    // Same bio duel, gun loaded: the volley spends before any press
    // walks it out - presses own cooling frames, never loaded ones.
    val f = base.copy(
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      foeProtossDuelists = false,
      pureProtossLobby = false,
      cooldownLeft = 5,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 150,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 3.3,
      atEdge = true,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldVolley)
  }

  test("a closing firebat at 3.0 presses a cooling dragoon") {
    // Short-range bio closing in: a firebat cannot be outranged, only
    // outrun - while it closes, the dragoon yields like against any
    // melee press.
    val f = base.copy(
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      foeProtossDuelists = false,
      pureProtossLobby = false,
      cooldownLeft = 15,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 3.0,
      edgeTiles = 3.3,
      atEdge = false,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == Kite(packMeleeNearby = false))
  }

  test("a holding firebat at 3.0 never moves a cooling dragoon") {
    // The same firebat standing its ground: it cannot reach us, so
    // there are free volleys to spend - no press, no chase, no kite.
    val f = base.copy(
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      foeProtossDuelists = false,
      pureProtossLobby = false,
      cooldownLeft = 15,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      fullyHealthy = false,
      hasVictim = true,
      victimInRange = true,
      outrangedVictim = false,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 3.0,
      edgeTiles = 3.3,
      atEdge = true,
      fastestBladeSpeed = 0.0,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      attackingMelee = false)
    assert(KiteDecision.decide(dragoon, zealot, f) == StandDown)
  }

  test("a pressed dragoon flows from verdict to Kite phase") {
    // Acceptance over the whole kite-detection chain: the mirror
    // press situation must come out of the verdict as Kite AND rank
    // as the Kite phase - the unit gets the order, not just a kernel
    // row. Pre-fix the verdict stood down here, so the chain never
    // reached the phase.
    val f = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      cooldownLeft = 7,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = false,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = false,
      nearestMeleeTiles = 3.0,
      lingClose33 = false,
      meleeClose34 = true,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 1,
      attackingMelee = true)
    val verdict = KiteDecision.decide(dragoon, zealot, f)
    assert(verdict == Kite(packMeleeNearby = true))
    val snapshot = FightSnapshot(
      canAct = true,
      dodgeNeeded = false,
      marchOwnsFeet = false,
      crucialVictimArmed = false,
      retreatOrdered = false,
      loadedShot = false,
      kiteWanted = verdict != StandDown,
      dressHolds = false,
      closeCalled = true,
      searchWanted = false,
      forcedDuel = false,
      drillStandsDown = false)
    assert(FightPhaseKernel.phaseFor(snapshot) == FightPhase.Kite)
  }

  test("a calm dragoon flows from verdict to March phase") {
    // The other side of the chain: no press, no victim in reach -
    // the verdict stands down and the phase kernel falls through to
    // March. Pins the wiring both ways, not just the kite direction.
    val f = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = true,
      cooldownLeft = 0,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = false,
      victimInRange = false,
      nothingReachesWithBonus = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeNearMargin = false,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      clearWithin2Tiles = true,
      nearestMeleeTiles = Double.PositiveInfinity,
      edgeTiles = 5.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      lingClose33 = false,
      meleeClose34 = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      attackingMelee = false)
    val verdict = KiteDecision.decide(dragoon, zealot, f)
    assert(verdict == StandDown)
    val snapshot = FightSnapshot(
      canAct = true,
      dodgeNeeded = false,
      marchOwnsFeet = false,
      crucialVictimArmed = false,
      retreatOrdered = false,
      loadedShot = false,
      kiteWanted = verdict != StandDown,
      dressHolds = false,
      closeCalled = false,
      searchWanted = false,
      forcedDuel = false,
      drillStandsDown = false)
    assert(FightPhaseKernel.phaseFor(snapshot) == FightPhase.March)
  }

  test("an early hold latches through the chase and releases on a turned back") {
    // Owner order (1Drag_v_1Zeal): walking out to meet a closing
    // chaser donates the duel - the hold plants before arrival and
    // stands through the chase, then releases when the chaser stops
    // or turns away out of range instead of parking on the frame.
    // A beaten hull: no fresh-ground StandDown, the latch owns it.
    val approach = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      totalHealth = 90,
      hitPoints = 40,
      shieldWound = 50,
      shieldPoints = 30,
      cooldownLeft = 10,
      hasHittable = false,
      hasVictim = true,
      victimInRange = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeContactHold = false,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasDesignatedChaser = true,
      chaserGapPx = 300.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 4.0,
      chaserFacingUs = true,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 4.0,
      ownRangeVsChaserPx = 128.0,
      nearestMeleeTiles = Double.PositiveInfinity,
      brakingGlidePx = 16.0,
      latencyFrames = 2)
    assert(KiteDecision.decide(dragoon, zealot, approach) == HoldShot)
    // Same hull, cold gun halfway in: the old race declines the shot,
    // the latch holds - a spent volley mid-chase must not turn the
    // hold into a walk-out. No re-vote needed.
    assert(KiteDecision.decide(dragoon, zealot, approach.copy(chaserGapPx = 200.0, cooldownLeft = 60)) == HoldShot)
    // Turned away and stopped out of range: releases back to the kite.
    val turned = approach.copy(chaserClosingPxPerFrame = 0.0, chaserFacingUs = false)
    assert(KiteDecision.decide(dragoon, zealot, turned) != HoldShot)
  }

  test("vultures keep their own doctrine, never the early hold") {
    // Owner order: the vulture branch answers every vulture chase
    // verbatim - a cold gun against a closing head-on vulture kites
    // instead of holding, exactly like yesterday, even though the
    // early-hold race would plant it.
    val chase = base.copy(
      raceZerg = false,
      raceTerran = true,
      foeZergUnits = false,
      totalHealth = 90,
      hitPoints = 40,
      shieldWound = 50,
      shieldPoints = 30,
      hasHittable = false,
      hasVictim = true,
      victimInRange = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasDesignatedChaser = true,
      chaserGapPx = 300.0,
      chaserRangePx = 160.0,
      chaserClosingPxPerFrame = 4.0,
      chaserFacingUs = true,
      isVultureChaser = true,
      chaserTopSpeedPxPerFrame = 8.0,
      ownRangeVsChaserPx = 128.0,
      cooldownLeft = 60,
      nearestMeleeTiles = Double.PositiveInfinity)
    assert(KiteDecision.decide(dragoon, zealot, chase) != HoldShot)
  }

  test("a vulture interlude clears the early hold, never bridges it") {
    // Owner order (stale-latch bug): the latch is evaluated every frame
    // - a vulture interlude clears it instead of bridging the old hold
    // into the next duel. Same hull throughout, no re-fire on return.
    val latched = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      totalHealth = 90,
      hitPoints = 40,
      shieldWound = 50,
      shieldPoints = 30,
      cooldownLeft = 10,
      hasHittable = false,
      hasVictim = true,
      victimInRange = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeContactHold = false,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasDesignatedChaser = true,
      chaserGapPx = 300.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 4.0,
      chaserFacingUs = true,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 4.0,
      ownRangeVsChaserPx = 128.0,
      nearestMeleeTiles = Double.PositiveInfinity,
      brakingGlidePx = 16.0,
      latencyFrames = 2)
    assert(KiteDecision.decide(dragoon, zealot, latched) == HoldShot)
    val vulture = latched.copy(isVultureChaser = true, raceTerran = true, chaserTopSpeedPxPerFrame = 8.0)
    assert(KiteDecision.decide(dragoon, zealot, vulture) != HoldShot)
    val returned = latched.copy(chaserGapPx = 200.0, cooldownLeft = 60)
    assert(KiteDecision.decide(dragoon, zealot, returned) != HoldShot)
  }

  test("losing the chaser clears the early hold") {
    // Owner order: a dead or lost chaser releases the hold outright -
    // the next duel re-earns it instead of inheriting a stale plant.
    val latched = base.copy(
      raceZerg = false,
      raceTerran = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      totalHealth = 90,
      hitPoints = 40,
      shieldWound = 50,
      shieldPoints = 30,
      cooldownLeft = 10,
      hasHittable = false,
      hasVictim = true,
      victimInRange = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeContactHold = false,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasDesignatedChaser = true,
      chaserGapPx = 300.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 4.0,
      chaserFacingUs = true,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 4.0,
      ownRangeVsChaserPx = 128.0,
      nearestMeleeTiles = Double.PositiveInfinity,
      brakingGlidePx = 16.0,
      latencyFrames = 2)
    assert(KiteDecision.decide(dragoon, zealot, latched) == HoldShot)
    val lost = latched.copy(hasDesignatedChaser = false, chaserClosingPxPerFrame = 0.0, chaserFacingUs = false)
    assert(KiteDecision.decide(dragoon, zealot, lost) != HoldShot)
    val returned = latched.copy(chaserGapPx = 200.0, cooldownLeft = 60)
    assert(KiteDecision.decide(dragoon, zealot, returned) != HoldShot)
  }

  test("a loaded healthy dragoon with a hittable victim plants instead of kiting (1Drag_v_1Zeal)") {
    // Owner order: cooldown zero and hull whole means the gun shoots -
    // the melee press below would kite a loaded gun out of a volley it
    // could fire point-blank, and the waste ledger never sees it.
    // Hittable only: planting what the gun cannot see never fires, so
    // the duel below owns those frames instead.
    val pvp = KiteProfiles.DragoonVsZealots
    val f = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = true,
      lingClose33 = false,
      meleeClose34 = true,
      meleeClose37 = true,
      nearestEnemyTiles = 1.5,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = false,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = true,
      victimInRange = true,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 0,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      hasHittable = true,
      hasVictim = true,
      nearestMeleeTiles = 1.5,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      unitTopSpeed = 2.0,
      dragoonMatesHpTotal = 0,
      dragoonMatesCount = 0,
      hasDesignatedChaser = false,
      chaserGapPx = 0.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 0.0,
      chaserFacingUs = false,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 0.0,
      ownRangeVsChaserPx = 0.0,
      brakingGlidePx = 16.0,
      latencyFrames = 2,
      templarNear = false,
      anchorIsBuilding = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = false,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0)
    assert(KiteDecision.decide(pvp, zealot, f) == HoldVolley)
  }

  test("a fresh loaded gun plants through a blown slowlot margin (2Drag_v_3Zeal)") {
    // Owner order overrides the yield below: shields at most scratched
    // and the gun loaded means shoot, never kite - a hull that can
    // spend its volley spends it instead of yielding ground it could
    // shoot from, the blown margin notwithstanding. Kiting a loaded
    // fresh gun donated the 2v3 grind one volley at a time.
    val pvp = KiteProfiles.DragoonVsZealots
    val held = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = true,
      lingClose33 = false,
      meleeClose34 = true,
      meleeClose37 = true,
      nearestEnemyTiles = 1.5,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = false,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = true,
      victimInRange = true,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 0,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      hasHittable = true,
      hasVictim = true,
      marginHold = true,
      nearestMeleeTiles = 1.5,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      unitTopSpeed = 2.0,
      dragoonMatesHpTotal = 0,
      dragoonMatesCount = 0,
      hasDesignatedChaser = false,
      chaserGapPx = 0.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 0.0,
      chaserFacingUs = false,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 0.0,
      ownRangeVsChaserPx = 0.0,
      brakingGlidePx = 16.0,
      latencyFrames = 2,
      templarNear = false,
      anchorIsBuilding = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = false,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0)
    assert(KiteDecision.decide(pvp, zealot, held) == HoldVolley)
  }

  test("a killing volley plants through a blown margin and a crowd (Drag_v_Zeal)") {
    // Owner order (Drag_v_Zeal grind): the pack whittled the focus to
    // 6hp and the margin blew - kiting the kill donates it (shields
    // regen, the cycle never reopens), while a dead foe answers
    // nothing, so the plant spends through both vetoes. Loaded gun
    // and hittable victim still required; the margin and the crowd
    // keep every non-killing volley kiting.
    val pvp = KiteProfiles.DragoonVsZealots
    val held = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = true,
      lingClose33 = false,
      meleeClose34 = true,
      meleeClose37 = true,
      nearestEnemyTiles = 1.5,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = false,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = true,
      victimInRange = true,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 0,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      hasHittable = true,
      hasVictim = true,
      marginHold = true,
      crowdedHold = true,
      finisherReady = true)
    assert(KiteDecision.decide(pvp, zealot, held) == HoldVolley)
  }

  test("a formed pack plants through a blown margin, and so does a fresh duelist (2Drag_v_3Zeal)") {
    // Owner order (Drag_v_Zeal grind): the press is shared across live
    // mates and their volleys finish what one hull starts, so a blown
    // margin with two live dragoon mates plants instead of kiting.
    // Owner order (2Drag_v_3Zeal): a fresh hull plants through the same
    // margin alone - shields at most scratched and the gun loaded means
    // shoot, never kite, with or without mates, holds notwithstanding.
    // The crowd veto stays for cooling and wounded hulls; fresh guns
    // spend through it like the margin.
    val pvp = KiteProfiles.DragoonVsZealots
    val packed = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = true,
      lingClose33 = false,
      meleeClose34 = true,
      meleeClose37 = true,
      nearestEnemyTiles = 1.5,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = false,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = true,
      victimInRange = true,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 0,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      hasHittable = true,
      hasVictim = true,
      marginHold = true,
      crowdedHold = false,
      finisherReady = false,
      dragoonMatesCount = 2)
    assert(KiteDecision.decide(pvp, zealot, packed) == HoldVolley)
    // One mate is no pack for the wounded, but a fresh hull plants with
    // or without mates: shields at most scratched and the gun loaded
    // means shoot, never kite (owner order, 2Drag_v_3Zeal).
    assert(KiteDecision.decide(pvp, zealot, packed.copy(dragoonMatesCount = 1)) == HoldVolley)
    // A fresh gun spends through the crowd the same way: the surround
    // veto stays for cooling and wounded hulls, never for a loaded one.
    assert(KiteDecision.decide(pvp, zealot, packed.copy(crowdedHold = true)) == HoldVolley)
  }

  test("a standing blade past two tiles never draws a kite (DragZeal)") {
    // Owner order (DragZeal, melee only, past 2.1 tiles): a blade that
    // stands still or looks away past seventy degrees is not pressing -
    // the duel below owns the frame instead of yielding ground for
    // free. Cooling guns stand down (the duel shoots or closes); loaded
    // guns still plant above, so the volley is never wasted. Inside
    // the band, ranged victims and non-dragoons keep today's legs.
    val pvp = KiteProfiles.DragoonVsZealots
    val duel = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = true,
      lingClose33 = false,
      meleeClose34 = true,
      meleeClose37 = true,
      nearestEnemyTiles = 3.0,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = false,
      clearWithin2Tiles = true,
      nothingReachesWithBonus = true,
      victimInRange = true,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 20,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      hasHittable = true,
      hasVictim = true,
      attackingMelee = true,
      marginHold = false,
      crowdedHold = false,
      finisherReady = false,
      victimStill = true,
      victimFacingAway = false)
    assert(KiteDecision.decide(pvp, zealot, duel) == StandDown)
    // A turning blade draws the kite again, and so does contact.
    assert(KiteDecision.decide(pvp, zealot, duel.copy(victimStill = false, victimFacingAway = false)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(pvp, zealot, duel.copy(nearestEnemyTiles = 2.0)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(pvp, zealot, duel.copy(attackingMelee = false)) == Kite(packMeleeNearby = true))
    // A blown margin owns the frame even when the blade stands still:
    // a zealot planted at 2.2 is mid-swing, not disengaged - the kite
    // holds until the press falls past the release, never stands down
    // into the swing.
    assert(KiteDecision.decide(pvp, zealot, duel.copy(marginHold = true, nearestEnemyTiles = 2.2)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(pvp, zealot, duel.copy(crowdedHold = true, nearestEnemyTiles = 2.2)) == Kite(packMeleeNearby = true))
  }

  test("a fresh loaded gun plants through a slowlot crowd (2Drag_v_3Zeal)") {
    // Owner order overrides the yield below: shields at most scratched
    // and the gun loaded means shoot, never kite - a hull that can
    // spend its volley spends it instead of yielding ground it could
    // shoot from. Cooling and wounded hulls keep the kite; fresh guns
    // spend through the crowd like the margin.
    val pvp = KiteProfiles.DragoonVsZealots
    val crowded = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      cooldownLeft = 0,
      shieldPoints = 60,
      totalHealth = 160,
      hasHittable = true,
      hasVictim = true,
      victimInRange = true,
      crowdedHold = true)
    assert(KiteDecision.decide(pvp, zealot, crowded) == HoldVolley)
  }

  test("a loaded gun with nothing hittable never plants into an approach (1Drag_v_1Zeal)") {
    // Same duel but the victim is a memory the gun cannot see: planting
    // would hold for a volley that never leaves, so the duel below owns
    // the approach instead - the kite verdict stands.
    val pvp = KiteProfiles.DragoonVsZealots
    val ghost = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = false,
      meleeChase = true,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = true,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = true,
      meleeClose27 = true,
      meleeVeryClose25 = true,
      meleeInContactRadius = true,
      lingClose33 = false,
      meleeClose34 = true,
      meleeClose37 = true,
      nearestEnemyTiles = 1.5,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = false,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = true,
      victimInRange = false,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 0,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      hasHittable = false,
      hasVictim = true,
      nearestMeleeTiles = 1.5,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      unitTopSpeed = 2.0,
      dragoonMatesHpTotal = 0,
      dragoonMatesCount = 0,
      hasDesignatedChaser = false,
      chaserGapPx = 0.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 0.0,
      chaserFacingUs = false,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 0.0,
      ownRangeVsChaserPx = 0.0,
      brakingGlidePx = 16.0,
      latencyFrames = 2,
      templarNear = false,
      anchorIsBuilding = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = false,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0)
    assert(KiteDecision.decide(pvp, zealot, ghost) == Kite(packMeleeNearby = true))
  }

  test("a cooling dragoon in contact kites through fresh shields and plants (1Drag_v_1Zeal)") {
    // Owner order: cooldown>=5 plus melee inside 2.8 always kites - the
    // contact lock sits above every plant and hold, so a fresh,
    // loaded-enough hull with a gun nearby holds its volley only on
    // paper; live it keeps kiting instead of standing into contact.
    val pvp = KiteProfiles.DragoonVsZealots
    val pressed = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = false,
      pureProtossLobby = true,
      meleeChase = false,
      gunsNear = true,
      hydraClosing = false,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = true,
      contactCloseKite = false,
      meleeClose27 = true,
      meleeClose28 = true,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      lingClose33 = false,
      meleeClose34 = true,
      meleeClose37 = true,
      nearestEnemyTiles = 1.5,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = true,
      clearWithin2Tiles = false,
      nothingReachesWithBonus = false,
      victimInRange = false,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = false,
      cooldownLeft = 8,
      shieldWound = 10,
      shieldPoints = 70,
      maxShields = 80,
      totalHealth = 170,
      hitPoints = 100,
      hasHittable = true,
      hasVictim = true,
      nearestMeleeTiles = 1.5,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      unitTopSpeed = 2.0,
      dragoonMatesHpTotal = 0,
      dragoonMatesCount = 0,
      hasDesignatedChaser = false,
      chaserGapPx = 0.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 0.0,
      chaserFacingUs = false,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 0.0,
      ownRangeVsChaserPx = 0.0,
      brakingGlidePx = 16.0,
      latencyFrames = 2,
      templarNear = false,
      anchorIsBuilding = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = false,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0)
    assert(KiteDecision.decide(pvp, zealot, pressed) == Kite(packMeleeNearby = true))
  }

  test("a fresh hull holds the shot for a committed head-on chaser (1Drag_v_1Zeal)") {
    // Owner order: walking out to meet a committed run donates the
    // duel - a fresh loaded hull with a chaser closing head-on plants
    // before arrival instead of marching into it. The fresh shields
    // below never stand a committed chase down: the hold outranks
    // every fresh-ground StandDown, the contact bar above keeps
    // cooling contact kiting as before.
    val pvp = KiteProfiles.DragoonVsZealots
    val opening = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      meleeNearMargin = false,
      hasMeleeNearby = false,
      enemyInMargin = true,
      meleeContactHold = false,
      meleeWithinRim = false,
      meleeWithin2Tiles = false,
      contactCloseKite = false,
      meleeClose27 = false,
      meleeVeryClose25 = false,
      meleeInContactRadius = false,
      lingClose33 = false,
      meleeClose34 = false,
      meleeClose37 = false,
      nearestEnemyTiles = 9.0,
      enemyCanAttackWithBonus = true,
      noFriendlyZealots = true,
      clearWithin2Tiles = true,
      nothingReachesWithBonus = true,
      victimInRange = false,
      preyVictim = false,
      outrangedVictim = false,
      fullyHealthy = true,
      cooldownLeft = 0,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      hasHittable = false,
      hasVictim = true,
      nearestMeleeTiles = 9.0,
      edgeTiles = 3.3,
      atEdge = false,
      fastestBladeSpeed = 0.0,
      unitTopSpeed = 2.0,
      dragoonMatesHpTotal = 0,
      dragoonMatesCount = 0,
      hasDesignatedChaser = true,
      chaserGapPx = 300.0,
      chaserRangePx = 0.0,
      chaserClosingPxPerFrame = 4.0,
      chaserFacingUs = true,
      isVultureChaser = false,
      chaserTopSpeedPxPerFrame = 4.0,
      ownRangeVsChaserPx = 128.0,
      brakingGlidePx = 16.0,
      latencyFrames = 2,
      templarNear = false,
      anchorIsBuilding = false,
      foeSlowLingInMargin = false,
      foeSpeedLingInMargin = false,
      foeZealotsInMargin = 0,
      matesInMargin = 0,
      packIntact = false,
      attackingMelee = false,
      framesSinceDamage = 0,
      zealotPackHpTotal = 0,
      zealotPackCount = 0)
    assert(KiteDecision.decide(pvp, zealot, opening) == HoldShot)
  }

  test("a squad-ordered blade yields even fresh and loaded (10Zeal_v_Lings)") {
    // Owner order: the pack clock fires every blade at once - a forced
    // step-off owns the frame outright instead of re-deriving the duel
    // per hull. Fresh shields, loaded gun, live contact: still kites,
    // because simultaneity is the doctrine and the unanimous release
    // re-arms every gun as one. Without the order the same frame
    // stands down (no cooldown, whole shields).
    val contact = base.copy(
      isDragoon = false,
      isMelee = true,
      meleeNearMargin = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      nearestEnemyTiles = 1.0,
      nearestMeleeTiles = 1.0,
      hasDesignatedChaser = false,
      cooldownLeft = 0,
      shieldWound = 0,
      shieldPoints = 80,
      totalHealth = 160,
      foeSlowLingInMargin = true,
      attackingMelee = true)
    assert(KiteDecision.decide(dragoon, zealot, contact) == StandDown)
    assert(KiteDecision.decide(dragoon, zealot, contact.copy(squadKiteOrdered = true)) == Kite(packMeleeNearby = true))
  }

  test("full shields with triple local eval stand the ling press down") {
    // Owner order (Drag_v_LingsUpg): the only stand in the absolute -
    // an overwhelming pack spends its volleys instead of yielding
    // ground to a cleanup. Anything less kites.
    val f = base.copy(
      cooldownLeft = 20,
      shieldWound = 0,
      shieldPoints = 80,
      maxShields = 80,
      totalHealth = 180,
      hitPoints = 100,
      fullyHealthy = true,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      lingChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = false,
      hasMeleeNearby = true,
      enemyInMargin = true,
      nearestMeleeTiles = 3.0,
      lingClose33 = true,
      localSkimRatio = 3.0)
    // The hold keeps the firing position instead of yielding it -
    // standing the trade is the point, not the verdict shape.
    assert(KiteDecision.decide(dragoon, zealot, f) == HoldGround)
    // A scratch short of triple, or full shields at even odds:
    // the absolute owns every cooling frame.
    assert(KiteDecision.decide(dragoon, zealot, f.copy(localSkimRatio = 2.99)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, f.copy(shieldWound = 1, shieldPoints = 79)) == Kite(packMeleeNearby = true))
    assert(KiteDecision.decide(dragoon, zealot, f.copy(cooldownLeft = 30, localSkimRatio = 2.5)) == Kite(packMeleeNearby = true))
  }

  test("loaded guns ignore the ling absolute and plant") {
    // The plant owns loaded guns: six frames and under the absolute
    // stands down instead of kiting the volley away.
    val f = base.copy(
      cooldownLeft = 6,
      shieldWound = 20,
      shieldPoints = 60,
      maxShields = 80,
      totalHealth = 160,
      hitPoints = 100,
      hasVictim = true,
      victimInRange = true,
      nothingReachesWithBonus = true,
      meleeChase = true,
      lingChase = true,
      gunsNear = false,
      hydraClosing = false,
      hasHittable = true,
      hasMeleeNearby = true,
      enemyInMargin = true,
      nearestMeleeTiles = 3.0,
      lingClose33 = true)
    assert(KiteDecision.decide(dragoon, zealot, f) != Kite(packMeleeNearby = true))
  }

  test("a healthy cooling gun holds its formation slot instead of kiting") {
    // Owner order: past twelve frames on the gun with sixty-plus total
    // HP and no melee inside 2.3 tiles the hull stands its slot down -
    // ten frames per volley in line beat ten frames running from it.
    // KiteAway routes to Formation here, to Reposition everywhere the
    // wound bars own. Longer guns and closing hydras keep their frames.
    assert(KiteDecision.formationHoldCooldown == 12)
    assert(KiteDecision.formationHoldHp == 60)
    assert(KiteDecision.formationHoldMeleeTiles == 2.3)
    assert(KiteDecision.holdsCoolingFormation(pvzDuel = true, pvpRules = false, hasVictim = true, cooldownLeft = 13, totalHp = 60, nearestMeleeTiles = 2.31, outrangedVictim = false, hydraClosing = false))
    assert(KiteDecision.holdsCoolingFormation(pvzDuel = false, pvpRules = true, hasVictim = true, cooldownLeft = 30, totalHp = 180, nearestMeleeTiles = 10.0, outrangedVictim = false, hydraClosing = false))
    assert( ! KiteDecision.holdsCoolingFormation(pvzDuel = true, pvpRules = false, hasVictim = true, cooldownLeft = 12, totalHp = 60, nearestMeleeTiles = 2.31, outrangedVictim = false, hydraClosing = false))
    assert( ! KiteDecision.holdsCoolingFormation(pvzDuel = true, pvpRules = false, hasVictim = true, cooldownLeft = 13, totalHp = 59, nearestMeleeTiles = 2.31, outrangedVictim = false, hydraClosing = false))
    assert( ! KiteDecision.holdsCoolingFormation(pvzDuel = true, pvpRules = false, hasVictim = true, cooldownLeft = 13, totalHp = 60, nearestMeleeTiles = 2.3, outrangedVictim = false, hydraClosing = false))
    assert( ! KiteDecision.holdsCoolingFormation(pvzDuel = true, pvpRules = false, hasVictim = false, cooldownLeft = 13, totalHp = 60, nearestMeleeTiles = 2.31, outrangedVictim = false, hydraClosing = false))
    assert( ! KiteDecision.holdsCoolingFormation(pvzDuel = true, pvpRules = false, hasVictim = true, cooldownLeft = 13, totalHp = 60, nearestMeleeTiles = 2.31, outrangedVictim = true, hydraClosing = false))
    assert( ! KiteDecision.holdsCoolingFormation(pvzDuel = true, pvpRules = false, hasVictim = true, cooldownLeft = 13, totalHp = 60, nearestMeleeTiles = 2.31, outrangedVictim = false, hydraClosing = true))
    assert( ! KiteDecision.holdsCoolingFormation(pvzDuel = false, pvpRules = false, hasVictim = true, cooldownLeft = 13, totalHp = 60, nearestMeleeTiles = 2.31, outrangedVictim = false, hydraClosing = false))
  }

  test("a stripped-shield mirror dragoon yields instead of standing") {
    // Owner order (15Drag_v_16Drag): down to near-dead shields with an
    // emptying gun the hull is one trade from death - the holds above
    // only stand healthy guns, so the stripped hull kites. Pure mirror
    // only; loaded guns still spend first (a stripped hull never holds
    // one, so the plants keep their frames).
    assert(KiteDecision.strippedKiteCooldownFrames == 8)
    val mirror = KiteProfiles.DragoonVsDragoons.nearDeadShields
    assert(KiteDecision.kitesStrippedShields(isDragoon = true, mirrorDuel = true, shieldPoints = 5, maxShields = 80, nearDeadShields = mirror, cooldownLeft = 8, hasVictim = true))
    assert(KiteDecision.kitesStrippedShields(isDragoon = true, mirrorDuel = true, shieldPoints = 0, maxShields = 80, nearDeadShields = mirror, cooldownLeft = 30, hasVictim = true))
    assert( ! KiteDecision.kitesStrippedShields(isDragoon = true, mirrorDuel = true, shieldPoints = 6, maxShields = 80, nearDeadShields = mirror, cooldownLeft = 8, hasVictim = true))
    assert( ! KiteDecision.kitesStrippedShields(isDragoon = true, mirrorDuel = true, shieldPoints = 5, maxShields = 80, nearDeadShields = mirror, cooldownLeft = 7, hasVictim = true))
    assert( ! KiteDecision.kitesStrippedShields(isDragoon = true, mirrorDuel = true, shieldPoints = 5, maxShields = 80, nearDeadShields = mirror, cooldownLeft = 8, hasVictim = false))
    assert( ! KiteDecision.kitesStrippedShields(isDragoon = true, mirrorDuel = false, shieldPoints = 5, maxShields = 80, nearDeadShields = mirror, cooldownLeft = 8, hasVictim = true))
    assert( ! KiteDecision.kitesStrippedShields(isDragoon = false, mirrorDuel = true, shieldPoints = 5, maxShields = 80, nearDeadShields = mirror, cooldownLeft = 8, hasVictim = true))

    // End to end: the stripped mirror hull kites where the healthy one
    // holds its slot - the same frame the formation hold owns above.
    val stripped = base.copy(
      raceZerg = false,
      foeZergUnits = false,
      foeProtossDuelists = true,
      pureProtossLobby = true,
      meleeChase = false,
      gunsNear = false,
      hydraClosing = false,
      hasMeleeNearby = false,
      enemyInMargin = false,
      meleeContactHold = false,
      meleeClose28 = false,
      meleeClose34 = false,
      meleeClose37 = false,
      contactCloseKite = false,
      nearestEnemyTiles = 8.0,
      enemyCanAttackWithBonus = false,
      hasHittable = false,
      hasVictim = true,
      cooldownLeft = 10,
      shieldWound = 75,
      shieldPoints = 5,
      totalHealth = 85,
      hitPoints = 80,
      fullyHealthy = false,
      nearestMeleeTiles = 8.0)
    assert(KiteDecision.decide(KiteProfiles.DragoonVsDragoons, KiteProfiles.ZealotVsProtoss, stripped) == Kite(packMeleeNearby = false))
    assert(KiteDecision.decide(KiteProfiles.DragoonVsMixed, KiteProfiles.ZealotVsProtoss, stripped) == StandDown)
  }
}
