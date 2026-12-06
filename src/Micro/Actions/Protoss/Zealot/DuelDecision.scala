package Micro.Actions.Protoss.Zealot

import Utilities.?

/**
 * Zealot duel verdict: four branches that used to write fightReason and
 * shouldFight each on their own now flow through one decision. Pure
 * priority, so the duel table can be argued with in a test; the game
 * readings stay in BeZealotVsZealot.
 */
object DuelDecision {

  /** Army share that still fights (owner order, 4+3Zeal_v_4+3Zeal):
   * a blade holds the line while our skim share beats this, even
   * mobbed or bleeding - a routing blade never escapes on a baseless
   * map (same speed, no cannons), it just donates swings walking
   * home. Past minus five percent the fallback resumes: feeding a
   * lost grind donates the ball. Ladder keeps the old per-hull
   * verdict - reinforcements and cannons can still save a rout.
   * Share is global skim (us over us-plus-foe), read like the local
   * grind on single-battle duel maps. The floor sits at 47.5% skim -
   * five percent relatively below parity - fights at the floor,
   * fallbacks below it. */
  val fightShareFloor: Double = 0.475

  /** Fallback permission (pure flags for the suite): ladder blades
   * always may, UMS blades only past the floor above. */
  def fallbackAllowed(umsDuel: Boolean, armyShare: Double): Boolean =
    ! umsDuel || armyShare < fightShareFloor

  /**
   * Fallback reasons that stay per-hull on UMS (owner order, 4+3Zeal):
   * a mobbed or dying blade's mirror-duel verdict routes only itself -
   * the army OR never opens on these, or one hull's one-frame vote walks
   * six fighting hulls home (f316: six +Committed hulls withdrew on one
   * 6hp hull's single-frame FallbackDying, its gun loaded 59f unfired)
   * and donates the grind. Strings match FightRules.zealotDuel verbatim,
   * the way the trace reads them.
   */
  val perHullFallbackReasons: Set[String] = Set("FallbackOutnumbered", "FallbackDying")

  /** Attackers on one hull that rout it (ladder): two blades on you is a donation. */
  val outnumberedLadder: Int = 1

  /** UMS double fight margin (owner order): micro maps tolerate twice
    * the press - four blades to rout, never two. Retreats still fire
    * when truly mobbed, at double the count. */
  val outnumberedUms: Int = 3

  def outnumberedLimit(umsMode: Boolean): Int =
    ?(umsMode, outnumberedUms, outnumberedLadder)

  def outnumberedBy(attackers: Int, umsMode: Boolean): Boolean =
    attackers > outnumberedLimit(umsMode)

  /** Hull hp that reads dying (ladder): below this a bleeding blade runs. */
  val dyingHpLadder: Int = 14

  /** UMS double fight margin (owner order): half the hp to call it dying. */
  val dyingHpUms: Int = 7

  def dyingBelowHp(umsMode: Boolean): Int =
    ?(umsMode, dyingHpUms, dyingHpLadder)

  sealed trait DuelVerdict

  case object FallbackOutnumbered extends DuelVerdict

  case object FallbackDying extends DuelVerdict

  case object EngageEven extends DuelVerdict

  case object EngageAsNumerous extends DuelVerdict

  case object Undecided extends DuelVerdict

  final case class DuelFacts(
    outnumbered : Boolean,
    dying       : Boolean,
    duelling    : Boolean,
    outnumbering: Boolean,
    umsDuel     : Boolean = false,
    armyShare   : Double = 0.0)

  /** First matching rule wins, in the historical priority order. */
  def decide(f: DuelFacts): DuelVerdict = {
    if (f.outnumbered && fallbackAllowed(f.umsDuel, f.armyShare))        FallbackOutnumbered
    else if (f.dying && fallbackAllowed(f.umsDuel, f.armyShare))         FallbackDying
    else if (f.duelling)      EngageEven
    else if (f.outnumbering)  EngageAsNumerous
    else                      Undecided
  }
}
