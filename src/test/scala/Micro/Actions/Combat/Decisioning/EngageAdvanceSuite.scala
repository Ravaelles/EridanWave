package Micro.Actions.Combat.Decisioning

import Tactic.Squads.Decisions.MotionVerdict
import org.scalatest.funsuite.AnyFunSuite
import Micro.Actions.Combat.Decisioning.Combat.EngageAdvance

class EngageAdvanceSuite extends AnyFunSuite {

  test("a held duel advances through a dead consensus, never marching home") {
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = false, marchHome = false))
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Duel, fightConsensus = true, marchHome = true))
  }

  test("a held retreat never duels on the way out") {
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Withdraw, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Withdraw, fightConsensus = false, marchHome = false))
  }

  test("dress and the open march keep the old consensus gate") {
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Dress, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Dress, fightConsensus = false, marchHome = false))
    assert(EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = true, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = false, marchHome = false))
    assert( ! EngageAdvance.posturelessAdvance(MotionVerdict.Advance, fightConsensus = true, marchHome = true))
  }

  test("the outlier rally stands down on a held withdraw, never on drill or duel holds") {
    assert(EngageAdvance.outlierRallyStandsDown(MotionVerdict.Withdraw))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Duel))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Dress))
    assert( ! EngageAdvance.outlierRallyStandsDown(MotionVerdict.Advance))
  }

  test("arrived holds break on live contact (Drag_v_LingsUpg f12/f29 HoldPosition with AttackUnit f15+)") {
    // A hull that reached its drill terminus or its rally home holds
    // only pre-contact - standing on HoldPosition while lings chew it
    // donates the hull. Under live fire the feet keep moving instead.
    assert(EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = false, armedNear = true))
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = true, movedRecently = true, outgunsBadly = false, armedNear = true))
  }

  test("arrived holds break when the hull sat still (owner order: no Hold parking)") {
    // Even pre-contact, a hull that has not moved for two frames must
    // not be parked on HoldPosition - the march owns the feet instead,
    // or a stale terminus (or a pocket) freezes the army into a timeout.
    // Immobile hulls keep today's hold: the gate is about feet that
    // could walk (callers fold canMove into movedRecently).
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = false, outgunsBadly = false, armedNear = true))
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = true, movedRecently = false, outgunsBadly = false, armedNear = true))
  }

  test("arrived holds break on outgunning odds or an empty belt (owner order: +150% or 15 tiles clear)") {
    // Holding a won fight donates nothing - at half as much again our
    // skim the line walks instead of posing. And with no armed enemy
    // inside fifteen tiles there is nothing to brace for, so the march
    // owns the feet even pre-contact.
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = true, armedNear = true))
    assert( ! EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = false, armedNear = false))
    assert(EngageAdvance.shouldHoldOnArrival(hasLiveContact = false, movedRecently = true, outgunsBadly = false, armedNear = true))
  }

  test("outgunning reads the local forecast, never ghosts") {
    assert(EngageAdvance.outgunsBadly(usSkim = 150.0, foeSkim = 100.0))
    assert(EngageAdvance.outgunsBadly(usSkim = 200.0, foeSkim = 100.0))
    assert( ! EngageAdvance.outgunsBadly(usSkim = 149.0, foeSkim = 100.0))
    assert( ! EngageAdvance.outgunsBadly(usSkim = 0.0, foeSkim = 0.0))
    assert(EngageAdvance.outgunsBadly(usSkim = 10.0, foeSkim = 0.0))
    assert( ! EngageAdvance.outgunsBadly(usSkim = 100.0, foeSkim = 200.0))
  }

  test("targetless UMS hulls walk the nearest visible enemy down (Drag_v_LingsUpg mill)") {
    // No pick while a ling stands visible means the march owns feet
    // that belong to the fight - the pack milled at the terminus and
    // roamed ghosts instead of engaging. Ladder columns ride the
    // march; the dress, the duel and retreats keep theirs.
    assert(EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = true,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = false, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = false, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = false, dressEligible = false, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = true, retreating = false))
    assert( ! EngageAdvance.shouldChaseVisible(
      umsMode = true, isWarrior = true, hasTarget = false,
      hasVisibleEnemy = true, dressEligible = false, retreating = true))
  }

  test("a hull closing on a threatening foe braces instead of marching (1Drag_v_1Zeal f3-23)") {
    // Walking into a foe that faces us or holds us targeted donates the
    // exchange - the foe hits us either way, so the hull braces and lets
    // the duel own the frame instead of marching closer.
    assert(EngageAdvance.entersBrace(
      closingOnFoe = true, displaced = true, foeFacingUs = true,
      foeTargetingUs = false, foeClosingOnUs = true, inContact = false))
    assert(EngageAdvance.entersBrace(
      closingOnFoe = true, displaced = true, foeFacingUs = false,
      foeTargetingUs = true, foeClosingOnUs = false, inContact = false))
    assert( ! EngageAdvance.entersBrace(
      closingOnFoe = false, displaced = true, foeFacingUs = true,
      foeTargetingUs = false, foeClosingOnUs = true, inContact = false))
    assert( ! EngageAdvance.entersBrace(
      closingOnFoe = true, displaced = false, foeFacingUs = true,
      foeTargetingUs = false, foeClosingOnUs = true, inContact = false))
    assert( ! EngageAdvance.entersBrace(
      closingOnFoe = true, displaced = true, foeFacingUs = false,
      foeTargetingUs = false, foeClosingOnUs = true, inContact = false))
    assert( ! EngageAdvance.entersBrace(
      closingOnFoe = true, displaced = true, foeFacingUs = true,
      foeTargetingUs = false, foeClosingOnUs = true, inContact = true))
  }

  test("a camping facer never braces the march (anti-stall: facing without closing is no attack)") {
    // A foe that faces our way but neither closes nor holds us targeted
    // never attacks us, so bracing it would statue the march into a
    // timeout - the hull keeps marching to kill the camper.
    assert( ! EngageAdvance.entersBrace(
      closingOnFoe = true, displaced = true, foeFacingUs = true,
      foeTargetingUs = false, foeClosingOnUs = false, inContact = false))
  }

  test("the brace stands only while the threat stands (1Drag_v_1Zeal)") {
    // A foe that turns, drops us, or reaches contact hands the feet back;
    // the attack window and a retreat own those frames instead.
    assert( ! EngageAdvance.releasesBrace(
      foeFacingUs = true, foeTargetingUs = false, foeClosingOnUs = true,
      inContact = false, attackWindow = false, retreating = false))
    assert(EngageAdvance.releasesBrace(
      foeFacingUs = false, foeTargetingUs = false, foeClosingOnUs = false,
      inContact = false, attackWindow = false, retreating = false))
    assert(EngageAdvance.releasesBrace(
      foeFacingUs = true, foeTargetingUs = true, foeClosingOnUs = true,
      inContact = true, attackWindow = false, retreating = false))
    assert(EngageAdvance.releasesBrace(
      foeFacingUs = true, foeTargetingUs = false, foeClosingOnUs = true,
      inContact = false, attackWindow = true, retreating = false))
    assert(EngageAdvance.releasesBrace(
      foeFacingUs = true, foeTargetingUs = false, foeClosingOnUs = true,
      inContact = false, attackWindow = false, retreating = true))
  }

  test("within two and a half tiles the hull attacks instead of marching (1Drag_v_1Zeal)") {
    // Closing the last tiles deliberately starts the firing solution,
    // while a march move to a slot or terminus only sidesteps it: any
    // victim the gun can reach inside two and a half tiles earns the
    // attack order, not the march.
    assert(EngageAdvance.forcesAttackWindow(tilesBeyondRange = 2.5, totalHealth = 180))
    assert(EngageAdvance.forcesAttackWindow(tilesBeyondRange = 1.1, totalHealth = 180))
    assert(EngageAdvance.forcesAttackWindow(tilesBeyondRange = 0.0, totalHealth = 40))
    assert(EngageAdvance.forcesAttackWindow(tilesBeyondRange = -2.0, totalHealth = 180))
    assert( ! EngageAdvance.forcesAttackWindow(tilesBeyondRange = 2.6, totalHealth = 180))
  }

  test("the duel owns contact inside our reach plus two (AdvanceGate/ForceAttack flap)") {
    // Owner order: AdvanceGate marched while ForceAttack attacked the
    // same foe every other frame, donating the firing solution both
    // ways. With any live visible warrior inside our reach plus two
    // tiles the duel (Volley, Kite, Close) owns the frame - the march
    // and the forced attack both stand down instead of overwriting it.
    assert(EngageAdvance.contactDuelTiles == 2.0)
    assert(EngageAdvance.duelOwnsContact(foeInRangePlus2 = true))
    assert( ! EngageAdvance.duelOwnsContact(foeInRangePlus2 = false))
  }

  test("a wounded hull never force-attacks into blades (1DragWounded_v_1Zeal f11)") {
    // f11 forced close-in walked a ~26hp dragoon at the zealot and it
    // died by ~f100 without a shot - below the trade bar a hull kites
    // instead of closing (same bar the loaded plant stands on).
    assert( ! EngageAdvance.forcesAttackWindow(tilesBeyondRange = 1.0, totalHealth = 39))
    assert( ! EngageAdvance.forcesAttackWindow(tilesBeyondRange = 0.0, totalHealth = 25))
    assert(EngageAdvance.forcesAttackWindow(tilesBeyondRange = 0.5, totalHealth = 40))
  }

  test("cooling guns never close, blades close between swings (1Drag_v_1Zeal)") {
    // A ranged hull with frames left on the gun holds or yields instead
    // of walking the duel in - the charge would meet the blades with
    // nothing loaded while the kite verdict stands down. Blades keep
    // closing between swings: stepping in is their only shot.
    assert(EngageAdvance.closesWhileCooling(isMelee = false, cooldownLeft = 0))
    assert( ! EngageAdvance.closesWhileCooling(isMelee = false, cooldownLeft = 1))
    assert( ! EngageAdvance.closesWhileCooling(isMelee = false, cooldownLeft = 30))
    assert(EngageAdvance.closesWhileCooling(isMelee = true, cooldownLeft = 0))
    assert(EngageAdvance.closesWhileCooling(isMelee = true, cooldownLeft = 30))
  }

  test("the forced attack owns only approaches the march releases (fight leg, not march)") {
    // Owner order: ForceAttack is a fight leg, never a march leg - it
    // fires where the march yields the approach (no duel advance, or
    // Close squad-vetoed while the duel still advances), never into
    // prey drives, aiming volleys or masonry the blades chew instead.
    assert(EngageAdvance.claimsForcedApproach(advance = false, duelCannotClose = false, preyDriven = false, aimingVolley = false, meleeStatic = false))
    assert(EngageAdvance.claimsForcedApproach(advance = true, duelCannotClose = true, preyDriven = false, aimingVolley = false, meleeStatic = false))
    assert( ! EngageAdvance.claimsForcedApproach(advance = true, duelCannotClose = false, preyDriven = false, aimingVolley = false, meleeStatic = false))
    assert( ! EngageAdvance.claimsForcedApproach(advance = false, duelCannotClose = false, preyDriven = true, aimingVolley = false, meleeStatic = false))
    assert( ! EngageAdvance.claimsForcedApproach(advance = false, duelCannotClose = false, preyDriven = false, aimingVolley = true, meleeStatic = false))
    assert( ! EngageAdvance.claimsForcedApproach(advance = false, duelCannotClose = false, preyDriven = false, aimingVolley = false, meleeStatic = true))
  }

  test("a healthy hull never statues in contact while its duel is vetoed (Drag_v_Lings f349)") {
    // Owner order (unit-state follow-up N1): with the squad vetoing
    // Close (forming drill) and a live foe in the contact band, no leg
    // closes - the window excludes contact while the duel is allowed,
    // but a vetoed duel owns nothing, so the window covers the veto
    // instead of standing. Wounded, retreating, one-touch and far hulls
    // keep their holds - the window is a healthy contact cover, never a
    // chase.
    def window(contactDuel: Boolean, closeVetoed: Boolean) = EngageAdvance.forcesDuelWindow(
      isWarrior = true, retreating = false, oneTouchVeto = false,
      tilesBeyondRange = 0.6, totalHealth = 180,
      contactDuel = contactDuel, closeVetoed = closeVetoed)
    assert(window(contactDuel = true, closeVetoed = true))
    assert( ! window(contactDuel = true, closeVetoed = false))
    assert(window(contactDuel = false, closeVetoed = true))
    assert(window(contactDuel = false, closeVetoed = false))
    assert( ! EngageAdvance.forcesDuelWindow(
      isWarrior = true, retreating = false, oneTouchVeto = false,
      tilesBeyondRange = 3.0, totalHealth = 180,
      contactDuel = false, closeVetoed = true))
    assert( ! EngageAdvance.forcesDuelWindow(
      isWarrior = true, retreating = false, oneTouchVeto = false,
      tilesBeyondRange = 0.6, totalHealth = 39,
      contactDuel = true, closeVetoed = true))
  }

  test("a closing designated duel belongs to the duel, never the march (4+3Zeal)") {
    // Owner order: a designated foe inside the chase band while the gap
    // shrinks is a meeting engagement, not a march - the duel owns those
    // shrinks is a meeting engagement, not a march - the duel owns those
    // frames instead of dressing through them. Designation lives in the
    // caller (only a live visible pick reaches the kernel); a static
    // sighting keeps the old pack-arrival gate: only a closing foe
    // proves the duel instead of a screen, and in-reach foes belong
    // to the volley.
    assert(EngageAdvance.closesDesignated(beyondTiles = 3.0, chaseTiles = 7.0, closingTilesPerFrame = 0.1))
    assert(EngageAdvance.closesDesignated(beyondTiles = 0.6, chaseTiles = 7.0, closingTilesPerFrame = 0.1))
    assert( ! EngageAdvance.closesDesignated(beyondTiles = 0.0, chaseTiles = 7.0, closingTilesPerFrame = 0.1))
    assert( ! EngageAdvance.closesDesignated(beyondTiles = 7.1, chaseTiles = 7.0, closingTilesPerFrame = 0.1))
    assert( ! EngageAdvance.closesDesignated(beyondTiles = 3.0, chaseTiles = 7.0, closingTilesPerFrame = 0.0))
    assert( ! EngageAdvance.closesDesignated(beyondTiles = 3.0, chaseTiles = 7.0, closingTilesPerFrame = -0.1))
  }

  test("a drilling zealot holds inside two tenths of another live zealot (4+3Zeal)") {
    // Owner order: while the squad drills, no zealot walks ten tiles
    // ahead alone - past the leash from every other live zealot it
    // holds for the pack. A lone blade has no line to hold.
    assert(EngageAdvance.formingZealotLeashTiles == 0.2)
    assert(EngageAdvance.holdsFormingLeash(isZealot = true, drilling = true, liveZealots = 2, nearestZealotEdgeTiles = 0.21))
    assert(EngageAdvance.holdsFormingLeash(isZealot = true, drilling = true, liveZealots = 7, nearestZealotEdgeTiles = 5.0))
    assert( ! EngageAdvance.holdsFormingLeash(isZealot = true, drilling = true, liveZealots = 2, nearestZealotEdgeTiles = 0.2))
    assert( ! EngageAdvance.holdsFormingLeash(isZealot = true, drilling = true, liveZealots = 1, nearestZealotEdgeTiles = 5.0))
    assert( ! EngageAdvance.holdsFormingLeash(isZealot = true, drilling = false, liveZealots = 2, nearestZealotEdgeTiles = 5.0))
    assert( ! EngageAdvance.holdsFormingLeash(isZealot = false, drilling = true, liveZealots = 2, nearestZealotEdgeTiles = 5.0))
  }

  test("a fought pack never replans through Close (4+3Zeal)") {
    // Owner order: an attack inside thirty frames means the pack is
    // mid-grind - Close would only re-plan a duel that already shoots,
    // churning orders while the foe answers.
    assert(EngageAdvance.packFoughtWindowFrames == 30)
    assert(EngageAdvance.blocksCloseOnRecentAttack(framesSinceSquadAttack = 0))
    assert(EngageAdvance.blocksCloseOnRecentAttack(framesSinceSquadAttack = 30))
    assert( ! EngageAdvance.blocksCloseOnRecentAttack(framesSinceSquadAttack = 31))
  }

  test("a forming gun closes at quarter pace, duels at full speed (15Drag_v_16Drag)") {
    // Owner order: UMS guns closing from past the contact band while
    // the squad forms advance one step in four - holds own the rest
    // and auto-fire receives. Contact duels, blades, rejoining
    // stragglers, lone hulls and formed squads keep today's walk.
    assert(EngageAdvance.approachPaceFrames == 4)
    assert(EngageAdvance.approachPaceBandTiles == 2.0)
    assert(EngageAdvance.pacesApproach(umsMode = true, isMelee = false, forming = true, rejoining = false, beyondTiles = 2.01, frame = 1, unitId = 0))
    assert(EngageAdvance.pacesApproach(umsMode = true, isMelee = false, forming = true, rejoining = false, beyondTiles = 20.0, frame = 2, unitId = 0))
    assert( ! EngageAdvance.pacesApproach(umsMode = true, isMelee = false, forming = true, rejoining = false, beyondTiles = 2.01, frame = 0, unitId = 0))
    assert( ! EngageAdvance.pacesApproach(umsMode = true, isMelee = false, forming = true, rejoining = false, beyondTiles = 2.0, frame = 1, unitId = 0))
    assert( ! EngageAdvance.pacesApproach(umsMode = true, isMelee = false, forming = true, rejoining = true, beyondTiles = 20.0, frame = 1, unitId = 0))
    assert( ! EngageAdvance.pacesApproach(umsMode = true, isMelee = true, forming = true, rejoining = false, beyondTiles = 20.0, frame = 1, unitId = 0))
    assert( ! EngageAdvance.pacesApproach(umsMode = true, isMelee = false, forming = false, rejoining = false, beyondTiles = 20.0, frame = 1, unitId = 0))
    assert( ! EngageAdvance.pacesApproach(umsMode = false, isMelee = false, forming = true, rejoining = false, beyondTiles = 20.0, frame = 1, unitId = 0))
  }
}
