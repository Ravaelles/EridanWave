package Micro.Actions.Protoss.Zealot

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
   * lost grind donates the ball. With bases the per-hull verdict
   * stands - reinforcements and cannons can still save a rout.
   * Share is global skim (us over us-plus-foe), read like the local
   * grind on single-battle duel maps. The floor sits at 47.5% skim -
   * five percent relatively below parity - fights at the floor,
   * fallbacks below it. */
  val fightShareFloor: Double = 0.475

  /** Fallback permission (pure flags for the suite): with bases a
   * blade always may fall back; on baseless maps only past the
   * floor above. The baseless limiter is the one sanctioned
   * map-shape read (conventions rule 31) - the seam feeds it as
   * a situation (no bases exist), never as a map-type flag. */
  def fallbackAllowed(baselessDuel: Boolean, armyShare: Double): Boolean =
    ! baselessDuel || armyShare < fightShareFloor

  /**
   * Fallback reasons that stay per-hull on baseless maps (owner order, 4+3Zeal):
   * a mobbed or dying blade's mirror-duel verdict routes only itself -
   * the army OR never opens on these, or one hull's one-frame vote walks
   * six fighting hulls home (f316: six +Committed hulls withdrew on one
   * 6hp hull's single-frame FallbackDying, its gun loaded 59f unfired)
   * and donates the grind. Strings match FightRules.zealotDuel verbatim,
   * the way the trace reads them.
   */
  val perHullFallbackReasons: Set[String] = Set("FallbackOutnumbered", "FallbackDying")

  /** Attackers on one hull that rout it (owner order): one limit
   * on every map (conventions rule 31) - four blades to rout,
   * never two. The margin was tuned on baseless grinds where a
   * routing blade donates its swings walking home; ladder blades
   * hold the same line now. */
  val outnumberedLimit: Int = 3

  def outnumberedBy(attackers: Int): Boolean =
    attackers > outnumberedLimit

  /** Hull hp that reads dying (owner order): below this a bleeding
   * blade runs - one bar on every map (rule 31), the tolerant
   * baseless margin ladder adopts. */
  val dyingBelowHp: Int = 7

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
    baselessDuel: Boolean = false,
    armyShare   : Double = 0.0)

  /** First matching rule wins, in the historical priority order. */
  def decide(f: DuelFacts): DuelVerdict = {
    if (f.outnumbered && fallbackAllowed(f.baselessDuel, f.armyShare))   FallbackOutnumbered
    else if (f.dying && fallbackAllowed(f.baselessDuel, f.armyShare))    FallbackDying
    else if (f.duelling)      EngageEven
    else if (f.outnumbering)  EngageAsNumerous
    else                      Undecided
  }
}
