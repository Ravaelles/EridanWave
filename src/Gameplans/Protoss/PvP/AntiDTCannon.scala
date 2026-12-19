package Gameplans.Protoss.PvP

import Mathematics.Points.Pixel

/**
 * Anti-DT cannon doctrine (pure numbers and flags, no game access):
 * where the choke cannon sits and when the emergency Forge jumps the
 * queue. Pinned by AntiDTCannonSuite; the game-coupled callers
 * (PvPIdeas.requestChokeCannon, urgentForgeVsDT) only translate live
 * state into these predicates, so no two paths can disagree about the
 * anchor or the order again.
 */
object AntiDTCannon {

  /** Choke cannon anchor, in tiles off the main choke toward the main
   * (owner order 2026-12-17: seven, not two - the cannon's own range
   * reaches the choke center exactly from here, deeper in the
   * mineral cover and harder to snipe from the mouth). Placement
   * stays inside the anchor disc below (chokeCannonNearTiles);
   * only a map with no slot in the disc falls back to the closest
   * slot the base offers (never nothing). */
  val chokeCannonTiles: Double = 7.0

  /** Hall cannon offset, in tiles from the main hall toward the choke:
   * between the minerals and the choke, at the front of the base -
   * never at its back. */
  val hallFrontTiles: Double = 2.5

  /** Front anchor (pure pixels): the hall pushed toward the choke. */
  def frontAnchor(hall: Pixel, choke: Pixel, tiles: Double): Pixel =
    hall.project(choke, tiles * 32.0)

  /** Absolute-first Forge (pure flags): DT likely and no Forge started -
   * 150 minerals, every frame behind army pumps risks the game. */
  def urgentForgeNow(dtLikely: Boolean, haveForge: Boolean): Boolean =
    dtLikely && ! haveForge

  /** Our Citadel follows the Forge on a mirror race (pure flags): never
   * before the Forge exists - defense first, race second. */
  def urgentCitadelNow(dtLikely: Boolean, onDTPlan: Boolean, haveForge: Boolean, haveCitadel: Boolean): Boolean =
    dtLikely && onDTPlan && haveForge && ! haveCitadel

  /** Our Archives follows the Citadel on a mirror race (pure flags). */
  def urgentArchivesNow(dtLikely: Boolean, onDTPlan: Boolean, haveForge: Boolean, haveCitadel: Boolean, haveArchives: Boolean): Boolean =
    dtLikely && onDTPlan && haveForge && haveCitadel && ! haveArchives

  /**
   * Cannons queue with the Forge (pure flags, owner order 2026-12-10 vs
   * MegaBot): a paced cannonMinStartFrame kept a funded cannon out for
   * twenty-five seconds while a far expectedArrival held the queue - so
   * whenever the Forge is ordered for anti-DT or already standing, power
   * and cannons start now instead of on an arrival estimate. Mere
   * suspicion without a Forge order keeps the old pacing.
   */
  def orderCannonsNow(doForgeCannon: Boolean, haveForge: Boolean, dtLikely: Boolean): Boolean =
    doForgeCannon && (haveForge || dtLikely)

  /**
   * DT cannon ready-by time, in frames (owner order, BetaStar
   * f4809): the single late Photon Cannon stands by four-thirty
   * game time (4*60*24 + 30*24). Everything DT-cannon orders
   * walk back from here - no early urgent spam.
   */
  val dtCannonReadyByFrames: Int = 6480

  /** Travel buffer inside the ladder arithmetic, in frames:
    * ten seconds for probe travel and pylon power to land. */
  val dtTravelBufferFrames: Int = 240

  /**
   * Forge order frame (pure frames for the suite, owner order):
   * ready-by minus Forge build, minus cannon build, minus the
   * travel buffer - clamped at zero. The ONE late Forge of the
   * DT ladder starts here, never on first suspicion.
   */
  def forgeOrderFrame(readyByFrame: Int, forgeBuildFrames: Int, cannonBuildFrames: Int, travelBufferFrames: Int): Int =
    math.max(0, readyByFrame - forgeBuildFrames - cannonBuildFrames - travelBufferFrames)

  /** Cannon start frame (pure frames): the Forge completes,
    * the single cannon warps - ready-by minus its own build. */
  def cannonStartFrame(forgeOrderFrame: Int, forgeBuildFrames: Int): Int =
    forgeOrderFrame + forgeBuildFrames

  /**
   * DT ladder open (pure flags/frames for the suite): hard
   * evidence or suspicion, at or past the Forge order frame.
   * Before the frame the ladder orders nothing - the observer
   * shortcut stays suppressed by the branch return, the Robo
   * money waits for confirmation further down.
   */
  def ladderActive(hardEvidence: Boolean, suspected: Boolean, frame: Int, orderFrame: Int): Boolean =
    (hardEvidence || suspected) && frame >= orderFrame

  /**
   * DT suspicion from memory (pure flags, owner order 2026-12-08 vs
   * BetaStar): a recent DT rush fingerprint against this enemy means
   * the next game opens suspected - scouting a hidden Archives is
   * not required, the track record is. Gated on vs-Protoss so a
   * Protoss fingerprint never orders a Forge into a Terran/Zerg game.
   */
  def suspectByHistory(recentDT: Boolean, vsProtoss: Boolean): Boolean =
    vsProtoss && recentDT

  /** Clock floor for the backbone suspicion, in minutes. */
  val suspectMinutes: Double = 4.0

  /** Backbone size that smells like enemy tech instead of enemy army. */
  val suspectArmyUnits: Double = 160.0

  /**
   * DT suspicion from clock + backbone (pure numbers, owner order
   * 2026-12-08 vs BetaStar): past four minutes with a 160-strong
   * backbone the enemy is not matching army - they are teching, and
   * in PvP that tech is Dark Templar. Mandatory Forge, no scout
   * required. Gated on vs-Protoss like the history clause.
   */
  def suspectByClockAndArmy(minutes: Double, armyUnits: Double, vsProtoss: Boolean): Boolean =
    vsProtoss && minutes >= suspectMinutes && armyUnits >= suspectArmyUnits

  /** Absent-army clock floor, in seconds (owner order): past this
    * with no army to show, the enemy is teching, not macroing. */
  val absentArmySeconds: Double = 270.0

  /** Absent-army ceiling, in enemy combat units (owner order):
    * at most this many visible warriors past the floor reads as
    * a tech build, whatever the scout never reached. */
  val absentArmyMaxUnits: Int = 2

  /**
   * DT suspicion from an absent army (pure numbers, owner order):
   * past 270 seconds the enemy shows at most two combat units -
   * they are teching, and in PvP that tech is Dark Templar.
   * Gated on this opponent's DT history: a clean record never
   * orders the Forge on absence alone, an unscouted scout
   * never has to reach the enemy base to trip it. Gated on
   * vs-Protoss like the other suspicion clauses.
   */
  def suspectByAbsentArmy(seconds: Double, enemyCombatUnits: Int, recentDT: Boolean, vsProtoss: Boolean): Boolean =
    vsProtoss && recentDT && seconds >= absentArmySeconds && enemyCombatUnits <= absentArmyMaxUnits

  /**
   * Emergency cannon (pure flags, owner order 2026-12-09 vs MegaBot):
   * a seen enemy blade - or hard build signs of one (DT-rush print,
   * a seen Citadel or Archives) - with no cannon extant at all orders
   * the whole set now - Forge, pylon and cannons with minStartFrame
   * zero, ahead of our own Citadel/Archives/Templar (defense first,
   * race second); funding cancels stay narrow
   * (fundingCancelAllowed below). Mere suspicion never fires
   * this: clock/history opens the Forge through the normal paced
   * branches, only hard evidence jumps the queue. Unseen
   * mineral-line contact counts as hard
   * evidence (owner order, BetaStar k0 shutout): miners bleeding with
   * no visible enemy near is a cloaked killer - in a mirror, Dark
   * Templar never sighted because nothing reveals it.
   */
  def emergencyCannonNow(enemyDTShown: Boolean, haveAnyCannon: Boolean, dtBuildSigns: Boolean = false, dtContactSigns: Boolean = false): Boolean =
    (enemyDTShown || dtBuildSigns || dtContactSigns) && ! haveAnyCannon

  /**
   * Suspicion cannon (pure flags, owner order vs BetaStar):
   * suspected DT with no complete cannon at the main orders the
   * emergency Forge/pylon/choke-cannon set ahead of any Robo
   * chain - one eye cannot cover the mineral line, and the
   * Robo+Observatory+Observer chain (two specialist buildings
   * plus a slow unit) finishes long after the first swipe.
   * Hard evidence keeps the emergency branch above; mere
   * suspicion still builds one gun at the main choke first.
   */
  def suspicionCannonNow(dtLikely: Boolean, haveMainCannon: Boolean): Boolean =
    dtLikely && ! haveMainCannon

  /**
   * Robo spend gate (pure flags, owner order): Robotics and
   * Observatory money waits for a confirmed Dark Templar or a
   * seen Templar Archives - suspicion alone funds the cannon
   * first (one building beside the main choke), never the
   * two-building chain, unless the chain is already standing.
   */
  def roboOkForDt(confirmedDarkTemplar: Boolean, templarArchivesShown: Boolean): Boolean =
    confirmedDarkTemplar || templarArchivesShown

  /**
   * Emergency refund set (pure classes, owner order 2026-12-14, BetaStar
   * 2026-11-25 game): when the wallet is short the emergency cancels
   * these morphing sinks to fund the Forge and the first cannon - but
   * never the Observatory or the Observers. One eye is the fallback
   * when the ordered cannon never breaks ground (243 cancelled
   * Observers, zero cannons, DT already inside); the funders below
   * still pay, the eyes never do. The DT line (Citadel, Archives, own
   * blades) is not cancelled either - it is demoted instead: cannons
   * first, observers second, Templars last (the request order below
   * already gates the race behind the Forge; no refund touches it).
   */
  def emergencyCancelSet: Seq[ProxyBwapi.UnitClasses.UnitClass] = Seq(
    ProxyBwapi.Races.Protoss.Probe,
    ProxyBwapi.Races.Protoss.Gateway,
    ProxyBwapi.Races.Protoss.Zealot,
    ProxyBwapi.Races.Protoss.Dragoon)

  /** Choke cannon placement disc, in Chebyshev tiles around the
    * anchor (owner order, BetaStar): the gun sits as close to the
    * seven-tile anchor as the map allows - powered slots deep
    * inside the base must not win over the anchor disc, because a
    * blade walks past a base cannon to the mineral line and the
    * other buildings. The caller falls back to the unconstrained
    * query when the disc holds no slot at all (never nothing). */
  val chokeCannonNearTiles: Int = 4

  /**
   * Emergency funding cancel (pure flags for the suite, owner
   * order, BetaStar f4674 churn): cancel army/tech sinks to fund
   * the Forge and the first cannon ONLY in the narrow emergency -
   * a Dark Templar physically seen (shown or visible; suspicion,
   * fingerprints and build signs never fund cancels), no Photon
   * Cannon of ours at all, and no Photon Cannon in production
   * (queued or morphing). Every other cancel in the DT window -
   * trainees, upgrades, the Citadel line - was churn: the wallet
   * refilled, the sim restarted the same orders, and the line
   * paid production time for nothing while the blade worked.
   * Callers evaluate this BEFORE queueing the cannon request, so
   * the window closes the same tick the cannon enters the queue.
   */
  def fundingCancelAllowed(dtPhysicallySeen: Boolean, haveAnyCannon: Boolean, cannonInProduction: Boolean): Boolean =
    dtPhysicallySeen && ! haveAnyCannon && ! cannonInProduction

  /**
   * Cannon-intent cancel block (pure flags for the suite, owner
   * order): in a Protoss mirror with a Photon Cannon pending in
   * the producer queue, NO cancel orders land at all - whatever
   * the branch, whatever the bank. The funding cancels above run
   * before the cannon queues, so they still pass this seam; once
   * the gun is pending the queue is untouchable until it leaves.
   */
  def cannonIntentBlocksCancel(vsProtoss: Boolean, cannonPending: Boolean): Boolean =
    vsProtoss && cannonPending
}
