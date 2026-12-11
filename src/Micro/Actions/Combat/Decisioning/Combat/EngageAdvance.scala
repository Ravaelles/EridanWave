package Micro.Actions.Combat.Decisioning.Combat

import Micro.Actions.Combat.Decisioning.Kiting.KiteVolley
import Tactic.Squads.Decisions.MotionVerdict

/**
 * Engage advance for postureless squads (pure modes, no game access):
 * the duel reads the latched feet-owner instead of the raw consensus,
 * so a held duel rides through the sim seesaw instead of flapping the
 * march and the duel every other frame (StandAndFire/March till death).
 * Withdraw never duels on the way out; Dress and the open march keep
 * the old consensus gate untouched.
 */
object EngageAdvance {

  /**
   * Forming leash, in tiles of edge distance (owner order, 4+3Zeal):
   * while the squad drills, a zealot past two tenths from every other
   * live zealot holds for the pack instead of walking ten tiles ahead
   * alone - a split line donates its vanguard, and the centroid never
   * catches a tenth-tile gap. Two live zealots minimum: a lone blade
   * has no line to hold.
   */
  val formingZealotLeashTiles: Double = 0.2

  /** Forming leash (pure flags for the suite, owner order): drilling
   * with two live zealots and no other zealot this close means hold -
   * the duel never walks a lone blade out while the pack drills. */
  def holdsFormingLeash(isZealot: Boolean, drilling: Boolean, liveZealots: Int, nearestZealotEdgeTiles: Double): Boolean =
    isZealot && drilling && liveZealots >= 2 && nearestZealotEdgeTiles > formingZealotLeashTiles

  /**
   * Fought-recently window, in frames (owner order, 4+3Zeal): an
   * attack this recent means the pack is mid-grind - Close would only
   * re-plan a duel that already shoots, churning orders while the foe
   * answers. The duel-wide version of the idle blade's pack window:
   * thirty frames like the ledger it shadows.
   */
  val packFoughtWindowFrames: Int = 30

  /** Fought-recently gate (pure flags for the suite, owner order): a
   * squad that attacked inside the window keeps fighting - Close, a
   * closing planner, never owns a mid-grind frame. */
  def blocksCloseOnRecentAttack(framesSinceSquadAttack: Int): Boolean =
    framesSinceSquadAttack <= packFoughtWindowFrames

  def posturelessAdvance(held: MotionVerdict.Mode, fightConsensus: Boolean, marchHome: Boolean): Boolean =
    held match {
      case MotionVerdict.Duel     => ! marchHome
      case MotionVerdict.Withdraw => false
      case _                      => fightConsensus && ! marchHome
    }

  /**
   * Outlier rally yields on a held withdraw (pure mode, no game access):
   * the bus latched the feet to the retreat, so the march home owns the
   * frame - rallying to the live centroid behind its back re-aims every
   * switch and stands the hull under fire (Zeal_v_Zeal--2 f249-275:
   * Retreat/AdvanceGate flap at 50/50, 2 kills vs 10 when the same map
   * fought instead of withdrawing). Drill, duel and open-march holds
   * keep the rally untouched.
   */
  def outlierRallyStandsDown(held: MotionVerdict.Mode): Boolean =
    held == MotionVerdict.Withdraw

  /**
   * Arrived holds break on live contact (pure mode, no game access):
   * a hull that reached its drill terminus or its rally home holds
   * only pre-contact - standing on HoldPosition while lings chew it
   * donates the hull (Drag_v_LingsUpg DEATHWATCH: holds at f12/f29 with
   * AttackUnit orders from f15). Under live fire the feet keep moving
   * (march at the terminus, walk through home); the duel takes over
   * once the squad releases the drill. A hull that has not moved for
   * two frames never holds either (owner order): parking it on Hold
   * freezes stale termini and pockets into timeouts instead.
   * Immobile hulls keep today's hold (callers fold canMove in).
   */
  def shouldHoldOnArrival(hasLiveContact: Boolean, movedRecently: Boolean, outgunsBadly: Boolean, armedNear: Boolean): Boolean =
    ! hasLiveContact && movedRecently && ! outgunsBadly && armedNear

  /**
   * Outgun release (pure numbers for the suite): at half as much again
   * our skim the line walks instead of posing - holding a won fight
   * donates nothing, and an empty belt needs no brace. No battle read
   * counts as no odds either way.
   */
  val outgunRatio: Double = 1.5
  def outgunsBadly(usSkim: Double, foeSkim: Double): Boolean =
    usSkim > 0 && (foeSkim <= 0 || usSkim / foeSkim >= outgunRatio)

  /**
   * Visible chase (pure modes for the suite): on UMS a targetless
   * warrior with a visible enemy walks the nearest one down instead of
   * marching at the squad goal or roaming ghosts - the duel declined,
   * the dress does not own the frame. Ladder columns ride the march;
   * retreating hulls keep theirs.
   */
  def shouldChaseVisible(
    umsMode: Boolean,
    isWarrior: Boolean,
    hasTarget: Boolean,
    hasVisibleEnemy: Boolean,
    dressEligible: Boolean,
    retreating: Boolean): Boolean =
    umsMode && isWarrior && ! hasTarget && hasVisibleEnemy && ! dressEligible && ! retreating

  /** Forced approach ownership (pure flags for the suite, owner order):
   * ForceAttack is a fight leg, never a march leg - it owns only the
   * approaches the march releases: no duel advance, or Close
   * squad-vetoed while the duel still advances. Prey drives, aiming
   * volleys and masonry the blades chew keep their frames instead.
   */
  def claimsForcedApproach(
    advance: Boolean,
    duelCannotClose: Boolean,
    preyDriven: Boolean,
    aimingVolley: Boolean,
    meleeStatic: Boolean): Boolean =
    (! advance || duelCannotClose) && ! preyDriven && ! aimingVolley && ! meleeStatic

  /** Forced attack band, in tiles beyond attack range: inside it the
   * hull attacks its nearest victim instead of marching - closing the
   * last tiles deliberately starts the firing solution, while a march
   * move to a slot or terminus only sidesteps it. Any victim the gun
   * can reach inside two and a half tiles earns the attack order, not
   * the march. Only hulls healthy enough to trade contact (the
   * kite-ban bar - a wounded hull walking into blades donates instead
   * of fighting, 1DragWounded f11 closein dead by f100 without a shot). */
  val forcedAttackTiles: Double = 2.5

  /**
   * Forced-duel window (pure flags for the suite, owner order): a
   * healthy warrior with a hittable victim inside the forced band,
   * outside the contact the allowed duel already owns. When the squad
   * vetoes Close (forming drill) the duel owns nothing, so the window
   * covers the vetoed contact band instead of stranding the hull
   * (Drag_v_Lings f349: 4400 terminal-declined frames). One-touch,
   * retreating and far hulls keep their holds - the window is a
   * healthy contact cover, never a chase.
   */
  def forcesDuelWindow(
    isWarrior: Boolean,
    retreating: Boolean,
    oneTouchVeto: Boolean,
    tilesBeyondRange: Double,
    totalHealth: Int,
    contactDuel: Boolean,
    closeVetoed: Boolean): Boolean =
    isWarrior && ! retreating && ! oneTouchVeto &&
      tilesBeyondRange <= forcedAttackTiles && totalHealth >= KiteVolley.loadedPlantHp &&
      (! contactDuel || closeVetoed)

  def forcesAttackWindow(tilesBeyondRange: Double, totalHealth: Int): Boolean =
    tilesBeyondRange <= forcedAttackTiles && totalHealth >= KiteVolley.loadedPlantHp

  /** Contact-duel band, in tiles: with a live visible warrior this far
    * past our own reach the duel owns the frame - the march and the
    * forced attack below both stand down instead of overwriting dueling
    * orders every other frame (1Drag_v_1Zeal AdvanceGate/ForceAttack
    * flap). Any enemy inside our reach plus two tiles bills the duel,
    * never the march. */
  val contactDuelTiles: Double = 2.0

  /** Approach pace, in frames (owner order, 15Drag_v_16Drag): a far
    * approach walks one step in this many - holds own the rest, and a
    * hold auto-fires the moment the foe walks in, so receiving costs
    * nothing while lunging across the map costs the concave. */
  val approachPaceFrames: Int = 4

  /** Paced-approach band, in tiles beyond our reach (owner order,
    * 15Drag_v_16Drag): past the contact band the walk is an approach,
    * never a duel - the duel keeps full speed inside it. */
  val approachPaceBandTiles: Double = 2.0

  /**
   * Paced approach (pure flags for the suite, owner order,
   * 15Drag_v_16Drag): UMS guns closing from past the contact band
   * while the squad forms advance at quarter pace - one step in four,
   * holds otherwise. Blades run their contact down at full speed (they
   * only bill it there), rejoining stragglers catch up unpaced, lone
   * hulls and formed squads keep today's walk, and contact duels never
   * pace.
   */
  def pacesApproach(
    umsMode: Boolean,
    isMelee: Boolean,
    forming: Boolean,
    rejoining: Boolean,
    beyondTiles: Double,
    frame: Int,
    unitId: Int): Boolean =
    umsMode && ! isMelee && forming && ! rejoining && beyondTiles > approachPaceBandTiles &&
      (frame + unitId) % approachPaceFrames != 0

  /**
   * Duel owns contact (pure flags for the suite): a foe inside our
   * reach plus the contact band hands every foot to the duel - march
   * and forced-attack legs read this one verdict instead of racing the
   * duel frame by frame.
   */
  def duelOwnsContact(foeInRangePlus2: Boolean): Boolean = foeInRangePlus2

  /** Closing designated duel (owner order, 4+3Zeal): the duel owns a
   * designated foe inside the chase band while the gap shrinks - a
   * meeting engagement is never a march, whatever the lobby says.
   * Designation lives in the caller (a live visible target is the
   * pick, a fog memory never proves the duel). Static sightings keep
   * the old pack-arrival gate: only a closing foe proves the duel
   * instead of a screen. Distances in tiles, closing positive toward
   * each other. */
  def closesDesignated(beyondTiles: Double, chaseTiles: Double, closingTilesPerFrame: Double): Boolean =
    beyondTiles > 0.0 && beyondTiles <= chaseTiles && closingTilesPerFrame > 0.0

  /** Cooling guns never close (owner order, 1Drag_v_1Zeal): a ranged
    * hull with frames left on the gun holds or yields instead of
    * walking the duel in - the charge would meet the blades with
    * nothing loaded while the kite verdict below stands down. Blades
    * keep closing between swings: stepping in is their only shot. */
  def closesWhileCooling(isMelee: Boolean, cooldownLeft: Int): Boolean =
    isMelee || cooldownLeft <= 0

  /**
   * Brace entry (pure flags, owner order, 1Drag_v_1Zeal): a hull closing
   * on the foe and displacing while the foe faces it or holds it
   * targeted braces instead of marching - the foe hits it either way,
   * so walking closer only donates distance. Contact never braces:
   * inside range the duel owns the frame. A facing foe that neither
   * closes nor targets never attacks, so bracing it would statue the
   * march into a timeout - the hull keeps marching to kill the camper.
   */
  def entersBrace(
    closingOnFoe: Boolean,
    displaced: Boolean,
    foeFacingUs: Boolean,
    foeTargetingUs: Boolean,
    foeClosingOnUs: Boolean,
    inContact: Boolean): Boolean =
    closingOnFoe && displaced &&
      (foeTargetingUs || (foeFacingUs && foeClosingOnUs)) && ! inContact

  /**
   * Brace release (pure flags): the brace stands only while the threat
   * stands - a foe that turns and drops us, contact, the attack window
   * and a retreat all hand the feet back to whoever owns those frames.
   */
  def releasesBrace(
    foeFacingUs: Boolean,
    foeTargetingUs: Boolean,
    foeClosingOnUs: Boolean,
    inContact: Boolean,
    attackWindow: Boolean,
    retreating: Boolean): Boolean =
    ! (foeTargetingUs || (foeFacingUs && foeClosingOnUs)) ||
      inContact || attackWindow || retreating
}
