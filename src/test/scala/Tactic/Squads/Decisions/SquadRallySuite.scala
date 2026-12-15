package Tactic.Squads.Decisions

import Mathematics.Points.Pixel
import org.scalatest.funsuite.AnyFunSuite

class SquadRallySuite extends AnyFunSuite {

  private val centroid = Pixel(1000, 1000)
  private val terminus = Pixel(3000, 3000)

  test("a far lonely hull rejoins the pack instead of milling (owner order)") {
    // Further than six tiles from the centroid with fewer than two
    // warrior mates nearby the hull walks home to the pack - company
    // nearby or a shorter leg keeps its own leg.
    assert(SquadRally.rallyPackTiles == 6.0)
    assert(SquadRally.rallyPackMates == 2)
    assert(SquadRally.rallyPackMateTiles == 2.0)
    assert(SquadRally.shouldRallyPack(distTiles = 6.01, matesNear = 0))
    assert(SquadRally.shouldRallyPack(distTiles = 20.0, matesNear = 1))
    assert( ! SquadRally.shouldRallyPack(distTiles = 6.0, matesNear = 0))
    assert( ! SquadRally.shouldRallyPack(distTiles = 20.0, matesNear = 2))
    assert( ! SquadRally.shouldRallyPack(distTiles = 20.0, matesNear = 5))
    assert( ! SquadRally.shouldRallyPack(distTiles = 0.0, matesNear = 0))
  }

  test("far off-slot chasers rally the pack, company or not") {
    // Owner order: past eight tiles from the centroid and four from
    // its station the hull rallies instead of chasing - a group chase
    // never rallies on company alone. Contact still duels and firing
    // guns still spend: the caller keeps those frames, this kernel
    // only reads distances.
    assert(SquadRally.rallyFarTiles == 8.0)
    assert(SquadRally.rallySlotTiles == 4.0)
    assert(SquadRally.shouldRallyFar(distCentroidTiles = 8.01, distSlotTiles = 4.01))
    assert(SquadRally.shouldRallyFar(distCentroidTiles = 20.0, distSlotTiles = 20.0))
    assert( ! SquadRally.shouldRallyFar(distCentroidTiles = 8.0, distSlotTiles = 4.01))
    assert( ! SquadRally.shouldRallyFar(distCentroidTiles = 8.01, distSlotTiles = 4.0))
    assert( ! SquadRally.shouldRallyFar(distCentroidTiles = 0.0, distSlotTiles = 20.0))
    assert( ! SquadRally.shouldRallyFar(distCentroidTiles = 20.0, distSlotTiles = 0.0))
  }

  test("stragglers never rally home anymore, they walk their terminus") {
    // Owner order 2026-12-10: Rally into Pack is disabled - a lagging
    // hull walks its slot or goal instead of rejoining the centroid.
    assert(SquadRally.rallyFor(Pixel(1000, 1200), centroid, terminus) == terminus)
  }

  test("unit inside rally radius keeps its terminus") {
    assert(SquadRally.rallyFor(Pixel(1050, 1050), centroid, terminus) == terminus)
  }

  test("unit exactly at the radius boundary keeps its terminus") {
    assert(SquadRally.rallyFor(Pixel(1000 + SquadRally.rallyRadiusPixels, 1000), centroid, terminus) == terminus)
  }

  test("unit sitting on the centroid keeps its terminus") {
    assert(SquadRally.rallyFor(centroid, centroid, terminus) == terminus)
  }

  test("isRallying never fires anymore") {
    // Owner order 2026-12-10: Rally into Pack is disabled.
    assert( ! SquadRally.isRallying(Pixel(1000, 1200), centroid))
    assert( ! SquadRally.isRallying(Pixel(1050, 1050), centroid))
  }

  test("slow hulls walk their terminus like everyone else") {
    // Owner order 2026-12-10: the long leash retires with the rally.
    assert(SquadRally.rallyRadiusFor(slow = false) == SquadRally.rallyRadiusPixels)
    assert(SquadRally.rallyRadiusFor(slow = true) == SquadRally.rallyRadiusPixels + 5 * 32)
    // 200px out used to rally a normal unit; now nobody rallies.
    assert( ! SquadRally.isRallying(Pixel(1000, 1200), centroid, SquadRally.rallyRadiusFor(slow = false)))
    assert( ! SquadRally.isRallying(Pixel(1000, 1200), centroid, SquadRally.rallyRadiusFor(slow = true)))
    // Past the long leash nobody rejoins either.
    assert( ! SquadRally.isRallying(Pixel(1000, 1300), centroid, SquadRally.rallyRadiusFor(slow = true)))
    assert(SquadRally.rallyFor(Pixel(1000, 1200), centroid, terminus, SquadRally.rallyRadiusFor(slow = true)) == terminus)
  }

  test("the rally only walks clear ground, never through contact") {
    // Owner order: with an enemy warrior inside five tiles the duel
    // owns the frame - the walk home never crosses contact, whichever
    // leg asks (march or dress read the same radius).
    assert(SquadRally.rallyFoeTiles == 5.0)
    assert(SquadRally.rallyClear(nearestFoeTiles = 5.01))
    assert(SquadRally.rallyClear(nearestFoeTiles = 20.0))
    assert( ! SquadRally.rallyClear(nearestFoeTiles = 5.0))
    assert( ! SquadRally.rallyClear(nearestFoeTiles = 0.0))
  }

  test("past eight tiles only survival, retreat, always-attack and rally claim") {
    // Owner order: the far hull rallies instead of dueling - march
    // feet aside, the dispatch keeps nothing but the critical legs.
    // Squadless hulls and marching gaits keep today's dispatch.
    assert(SquadRally.clampsFar(hasPack = true, walkTechnique = false, distTiles = 8.01))
    assert(SquadRally.clampsFar(hasPack = true, walkTechnique = false, distTiles = 100.0))
    assert( ! SquadRally.clampsFar(hasPack = true, walkTechnique = false, distTiles = 8.0))
    assert( ! SquadRally.clampsFar(hasPack = true, walkTechnique = false, distTiles = 0.0))
    assert( ! SquadRally.clampsFar(hasPack = false, walkTechnique = false, distTiles = 100.0))
    assert( ! SquadRally.clampsFar(hasPack = true, walkTechnique = true, distTiles = 100.0))
  }

  test("an attacking pack never rallies home, it rejoins the bite") {
    // Owner order: when the squad fights with consensus and a live
    // hittable duel, stragglers advance instead of walking home and
    // nobody poses - half the pack must never rally while the other
    // half duels. Without consensus the line forms; without contact
    // there is nothing to join.
    assert(SquadRally.packAttacking(fightConsensus = true, squadHasHittableDuel = true))
    assert( ! SquadRally.packAttacking(fightConsensus = true, squadHasHittableDuel = false))
    assert( ! SquadRally.packAttacking(fightConsensus = false, squadHasHittableDuel = true))
    assert( ! SquadRally.packAttacking(fightConsensus = false, squadHasHittableDuel = false))
  }

  test("a scattered hull force-rallies past eight with no company inside four") {
    // Owner order (Crona scatter): past eight tiles from the centroid
    // with fewer than two warrior mates inside four tiles the hull
    // walks the centroid - second only to survival and retreat, ahead
    // of every attack. A retreating hull walks its own way out.
    assert(SquadRally.forceRallyTiles == 8.0)
    assert(SquadRally.forceRallyMateTiles == 4.0)
    assert(SquadRally.forceRallyMates == 2)
    assert(SquadRally.forceRallyPack(distCentroidTiles = 8.01, matesNear4 = 0, retreating = false))
    assert(SquadRally.forceRallyPack(distCentroidTiles = 30.0, matesNear4 = 1, retreating = false))
    assert( ! SquadRally.forceRallyPack(distCentroidTiles = 8.0, matesNear4 = 0, retreating = false))
    assert( ! SquadRally.forceRallyPack(distCentroidTiles = 30.0, matesNear4 = 2, retreating = false))
    assert( ! SquadRally.forceRallyPack(distCentroidTiles = 30.0, matesNear4 = 5, retreating = false))
    assert( ! SquadRally.forceRallyPack(distCentroidTiles = 0.0, matesNear4 = 0, retreating = false))
    assert( ! SquadRally.forceRallyPack(distCentroidTiles = 30.0, matesNear4 = 0, retreating = true))
  }

  test("drifters at six tenths close ranks") {    assert(SquadRally.shouldJoinAlly(0.6))
    assert(SquadRally.shouldJoinAlly(5.0))
    assert( ! SquadRally.shouldJoinAlly(0.59))
    assert( ! SquadRally.shouldJoinAlly(0.0))
  }

  test("the rejoin commits only inside a packed pack") {
    // Owner order, outlier-rally retry: on a scattered line the walk
    // home is the v2 donation, so only a compact pack rallies.
    assert(SquadRally.packCompact(0.0))
    assert(SquadRally.packCompact(8.0))
    assert( ! SquadRally.packCompact(8.01))
  }

  test("a retreating warrior never rallies, others keep their legs") {
    assert(SquadRally.mayRally(isWarrior = true, wantsFight = true))
    assert( ! SquadRally.mayRally(isWarrior = true, wantsFight = false))
    assert(SquadRally.mayRally(isWarrior = false, wantsFight = false))
  }

  test("flying support never rejoins the pack") {
    // Owner order: a Shuttle or Observer pulled back to its nearest ally
    // ping-pongs against its own flee and dies standing - support hulls
    // hold while their brains work.
    assert(SquadRally.mayJoin(isWarrior = true, flying = false, wantsFight = true))
    assert(SquadRally.mayJoin(isWarrior = true, flying = true, wantsFight = true))
    assert( ! SquadRally.mayJoin(isWarrior = false, flying = true, wantsFight = true))
    assert( ! SquadRally.mayJoin(isWarrior = false, flying = true, wantsFight = false))
    assert(SquadRally.mayJoin(isWarrior = false, flying = false, wantsFight = true))
  }

  test("the rally latch stays disengaged") {
    // Owner order 2026-12-10: Rally into Pack is disabled - the latch
    // never engages, whatever the distance.
    val id = 424242
    assert( ! SquadRally.isRallyingLatched(id, 3.0, 4.0))
    assert( ! SquadRally.isRallyingLatched(id, 5.0, 4.0))
    assert( ! SquadRally.isRallyingLatched(id, 4.2, 4.0))
  }

  test("the escort anchor sits behind the pack away from the threat") {
    assert(SquadRally.templarBehindTiles == 3.0)
    assert(SquadRally.templarAnchor(Pixel(0, 0), Some(Pixel(320, 0))) == Pixel(-96, 0))
    assert(SquadRally.templarAnchor(Pixel(100, 100), Some(Pixel(100, 100))) == Pixel(100, 100))
    assert(SquadRally.templarAnchor(Pixel(100, 100), None) == Pixel(100, 100))
    assert(SquadRally.templarAnchor(Pixel(0, 0), Some(Pixel(0, 320)), 2.0) == Pixel(0, -64))
  }

  test("loaded casters push with the spearhead instead of dressing behind it") {
    assert(SquadRally.templarPushEnergy == 120)
    assert( ! SquadRally.shouldPush(0))
    assert( ! SquadRally.shouldPush(119))
    assert(SquadRally.shouldPush(120))
    assert(SquadRally.shouldPush(200))
  }

  test("the rally holds its side: release on contact or arrival, never on breathing") {
    // Owner order (walk-stop-walk march flap): once rallying, the hull
    // keeps walking home until an enemy warrior closes inside fifteen
    // or it arrives inside six of the centroid - a breathing destination
    // never trades the walk for a slot mid-stride.
    assert(SquadRally.rallyArriveTiles == 6.0)
    assert(SquadRally.rallyFoeReleaseTiles == 15.0)
    val u = 901001
    assert(SquadRally.rallyHeld(u, distCentroidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    assert(SquadRally.rallyHeld(u, distCentroidTiles = 7.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    assert( ! SquadRally.rallyHeld(u, distCentroidTiles = 5.9, matesNear = 0, distSlotTiles = 0.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    val v = 901002
    assert( ! SquadRally.rallyHeld(v, distCentroidTiles = 6.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = Double.PositiveInfinity, targetsInRangeEmpty = true))
    assert(SquadRally.rallyHeld(v, distCentroidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = 15.1, targetsInRangeEmpty = true))
    assert( ! SquadRally.rallyHeld(v, distCentroidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = 14.9, targetsInRangeEmpty = true))
    assert( ! SquadRally.rallyHeld(v, distCentroidTiles = 40.0, matesNear = 0, distSlotTiles = 40.0, nearestFoeTiles = 14.9, targetsInRangeEmpty = true))
  }
}