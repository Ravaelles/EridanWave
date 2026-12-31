package Tactic.Squads

import org.scalatest.funsuite.AnyFunSuite

class SquadDarkTemplarSuite extends AnyFunSuite {

  private case class FakeTarget(name: String, completion: Int, distance: Int, health: Int)

  test("a detector sees an entrance at sight range plus the 64px margin") {
    assert(SquadDarkTemplar.detectorSeesEntrance(distancePx = 384, sightPx = 320))
    assert(SquadDarkTemplar.detectorSeesEntrance(distancePx = 0, sightPx = 320))
    assert( ! SquadDarkTemplar.detectorSeesEntrance(distancePx = 385, sightPx = 320))
  }

  test("a division is vulnerable only with ground foes, no detector, depth and no enemy base under it") {
    def vulnerable(hasGround: Boolean = true, hasDetector: Boolean = false, proximity: Double = 0.5, onEnemyBase: Boolean = false) =
      SquadDarkTemplar.isVulnerableDivision(hasGround, hasDetector, proximity, onEnemyBase)
    assert(vulnerable())
    assert( ! vulnerable(hasGround = false))
    assert( ! vulnerable(hasDetector = true))
    assert( ! vulnerable(onEnemyBase = true))
    assert( ! vulnerable(proximity = 0.3))
    assert(vulnerable(proximity = 0.31))
    assert( ! vulnerable(proximity = 0.0))
  }

  test("the backstab window is early PvP with no mobile detector near the front") {
    def window(protoss: Boolean = true, minute: Double = 3.0, proximities: Seq[Double] = Seq.empty) =
      SquadDarkTemplar.inBackstabWindow(protoss, minute, proximities)
    assert(window())
    assert(window(minute = 8.99))
    assert(window(proximities = Seq(0.49, 0.1)))
    assert( ! window(minute = 9.0))
    assert( ! window(minute = 12.0))
    assert( ! window(proximities = Seq(0.5)))
    assert( ! window(proximities = Seq(0.9)))
    assert( ! window(protoss = false))
  }

  test("berserk needs a safely reachable miner and no static-detector punishment while fleeing is on") {
    val inf = Double.PositiveInfinity
    def berserk(miner: Double, detector: Double = inf, threat: Double = inf, canFlee: Boolean = true, statics: Int = 0) =
      SquadDarkTemplar.berserkVerdict(miner, detector, threat, canFlee, statics)
    // miner within 256px, but fleeing is kept when a completed static detector exists
    assert(berserk(miner = 255))
    assert( ! berserk(miner = 255, statics = 1))
    assert(berserk(miner = 255, statics = 1, canFlee = false))
    // the 256px clause isolated: detector/threat too close for the +64px clauses
    assert(berserk(miner = 255, detector = 191, threat = 191))
    assert( ! berserk(miner = 256, detector = 191, threat = 191))
    // miner closer than the nearest detector/threat by the 64px margin
    assert(berserk(miner = 500, detector = 437, threat = 437))
    assert( ! berserk(miner = 501, detector = 437, threat = 437))
    assert(berserk(miner = 500, detector = 437, threat = 10000, canFlee = false, statics = 2))
    assert(berserk(miner = 500, detector = 436, threat = 450, canFlee = false, statics = 2))
    assert( ! berserk(miner = 500, detector = 436, threat = 436, canFlee = false, statics = 2))
    // nothing reachable at all
    assert( ! berserk(miner = 2100, detector = 2000, threat = 2000, canFlee = false, statics = 2))
    assert( ! berserk(miner = inf, detector = inf, threat = inf, canFlee = false, statics = 0))
  }

  test("travel cost discounts a DT already ordered to the base by a quarter") {
    assert(SquadDarkTemplar.travelCost(100.0, alreadyOrderedToBase = true) == 75.0)
    assert(SquadDarkTemplar.travelCost(100.0, alreadyOrderedToBase = false) == 100.0)
    assert(SquadDarkTemplar.travelCost(33.0, alreadyOrderedToBase = true) == 24.75)
    assert(SquadDarkTemplar.travelCost(0.0, alreadyOrderedToBase = true) == 0.0)
  }

  test("backstab expansions are picked in order, none past the end") {
    val candidates = Seq("natural-ish", "third", "fourth")
    assert(SquadDarkTemplar.pickBackstabExpansion(0, candidates).contains("natural-ish"))
    assert(SquadDarkTemplar.pickBackstabExpansion(1, candidates).contains("third"))
    assert(SquadDarkTemplar.pickBackstabExpansion(2, candidates).contains("fourth"))
    assert(SquadDarkTemplar.pickBackstabExpansion(3, candidates).isEmpty)
    assert(SquadDarkTemplar.pickBackstabExpansion(0, Seq.empty).isEmpty)
  }

  test("target tiers: mobile detection means workers only, unattackable tiers fall through") {
    def tier(hasMobile: Boolean = false, workers: Seq[String] = Seq.empty, engaged: Seq[String] = Seq.empty,
             killable: Seq[String] = Seq.empty, makers: Seq[String] = Seq.empty, townHalls: Seq[String] = Seq.empty,
             canAttack: String => Boolean = _ => true) =
      SquadDarkTemplar.pickTargetTier(hasMobile, workers, engaged, killable, makers, townHalls, canAttack)
    assert(tier(hasMobile = true, workers = Seq("w1"), engaged = Seq("e1")) == Seq("w1"))
    assert(tier(hasMobile = true, workers = Seq("w1"), engaged = Seq("e1"), canAttack = _ != "w1") == Seq("e1"))
    assert(tier(engaged = Seq("e1", "e2")) == Seq("e1", "e2"))
    assert(tier(killable = Seq("k1")) == Seq("k1"))
    assert(tier(makers = Seq("m1")) == Seq("m1"))
    assert(tier(workers = Seq("w1")) == Seq("w1"))
    assert(tier(townHalls = Seq("t1")) == Seq("t1"))
    assert(tier().isEmpty)
    // the filter applies inside the chosen tier, not only between tiers
    assert(tier(engaged = Seq("e1", "e2"), canAttack = _ != "e1") == Seq("e2"))
    // a tier whose every member is unattackable falls through to the next tier
    assert(tier(engaged = Seq("e1"), killable = Seq("k1"), canAttack = _ != "e1") == Seq("k1"))
  }

  test("targets rank by completion, then distance, then health, stably") {
    def rank(targets: Seq[FakeTarget]) = SquadDarkTemplar.rankTargets(targets,
      remainingCompletionFrames = (t: FakeTarget) => t.completion,
      distancePx = (t: FakeTarget) => t.distance.toDouble,
      health = (t: FakeTarget) => t.health).map(_.name)
    val targets = Seq(
      FakeTarget("late-far-weak", completion = 100, distance = 500, health = 10),
      FakeTarget("soon-far",      completion = 5,   distance = 500, health = 500),
      FakeTarget("soon-near",     completion = 5,   distance = 10,  health = 999),
      FakeTarget("soon-near-hurt", completion = 5,  distance = 10,  health = 50))
    assert(rank(targets) == Seq("soon-near-hurt", "soon-near", "soon-far", "late-far-weak"))
    val tied = Seq(FakeTarget("first", 5, 10, 100), FakeTarget("second", 5, 10, 100))
    assert(rank(tied) == Seq("first", "second"))
    assert(rank(Seq.empty).isEmpty)
  }

  test("raid terminus spreads sibling DTs along the mineral line instead of one shared pixel") {
    import Mathematics.Points.Pixel
    val heart = Pixel(0, 0)
    // mineral centroid due east of the heart: siblings step north along the line
    assert(SquadDarkTemplar.raidTerminus(heart, Some(Pixel(300, 0)), ordinal = 0) == Pixel(300, 0))
    assert(SquadDarkTemplar.raidTerminus(heart, Some(Pixel(300, 0)), ordinal = 1) == Pixel(300, 96))
    assert(SquadDarkTemplar.raidTerminus(heart, Some(Pixel(300, 0)), ordinal = 2) == Pixel(300, 192))
    // no minerals scouted: fall back to the heart, still spread per ordinal
    assert(SquadDarkTemplar.raidTerminus(heart, None, ordinal = 0) == Pixel(0, 0))
    assert(SquadDarkTemplar.raidTerminus(heart, None, ordinal = 2) == Pixel(0, 192))
    // centered offsets (review fix): four siblings sit symmetrically
    // around the centroid instead of marching one side off the line
    val centered = (0 until 4).map(k =>
      SquadDarkTemplar.raidTerminus(heart, Some(Pixel(300, 0)), ordinal = k, siblingCount = 4))
    assert(centered == Seq(Pixel(300, -144), Pixel(300, -48), Pixel(300, 48), Pixel(300, 144)))
    // a lone raider keeps the centroid pixel
    assert(SquadDarkTemplar.raidTerminus(heart, Some(Pixel(300, 0)), ordinal = 0, siblingCount = 1) == Pixel(300, 0))
  }

  test("sibling ordinals rank by unit id, stable however assignment order shuffles") {
    // Review fix: ordinals used to come from assignment order, so
    // two DTs crossing in distance-to-heart swapped termini,
    // rotated targets and arrival latches mid-raid. Rank by id
    // (the BeCorsair stable-pick pattern) keeps each hull's ground.
    assert(SquadDarkTemplar.stableOrdinals(Seq(30, 10, 20)) == Map(10 -> 0, 20 -> 1, 30 -> 2))
    assert(SquadDarkTemplar.stableOrdinals(Seq(20, 30, 10)) == Map(10 -> 0, 20 -> 1, 30 -> 2))
    assert(SquadDarkTemplar.stableOrdinals(Seq(7)) == Map(7 -> 0))
    assert(SquadDarkTemplar.stableOrdinals(Seq.empty).isEmpty)
  }

  test("ranked raid targets rotate per sibling so two DTs do not stack on one worker") {
    val targets = Seq("w1", "w2", "w3")
    assert(SquadDarkTemplar.rotateTargets(targets, by = 0) == targets)
    assert(SquadDarkTemplar.rotateTargets(targets, by = 1).head == "w2")
    assert(SquadDarkTemplar.rotateTargets(targets, by = 3) == targets)
    assert(SquadDarkTemplar.rotateTargets(Seq.empty[String], by = 2).isEmpty)
  }

  test("with no raid-worthy base known the DTs still march on the enemy main (owner order 2026-12-31)") {
    // BetaStar trace f8938-10530: no base passed the raid
    // filters (detector-guarded entrance), the squad lock never
    // acquired, and the blade milled around our own main choke
    // for ~1600 frames instead of walking to the enemy.
    def fallback(raidWorthyBases: Int = 0, enemyMainKnown: Boolean = true, divisions: Int = 0,
                 island: Boolean = false, backstabWait: Boolean = false): Boolean =
      SquadDarkTemplar.raidFallbackApplies(raidWorthyBases, enemyMainKnown, divisions, island, backstabWait)
    assert(fallback())
    assert( ! fallback(raidWorthyBases = 1))
    assert( ! fallback(raidWorthyBases = 3))
    assert( ! fallback(enemyMainKnown = false))
    // Division precedence + island/backstab guards (review fix):
    // a harvestable division outranks the guessed main, island
    // mains and backstab holds are never fallback targets.
    assert( ! fallback(divisions = 1))
    assert( ! fallback(island = true))
    assert( ! fallback(backstabWait = true))
  }
}
