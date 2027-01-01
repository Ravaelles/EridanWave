package Micro.Agency

/**
 * Per-unit action history (owner order, in-game forensics, Atlantis
 * style): a behavior that owns a single frame is invisible on the HUD,
 * so the label shows the last eight with their frames (89-Walk,
 * 90-Volley) instead of the current one. Change-only like lastAction
 * (a hull holding one verdict keeps one entry, stamped with its first
 * frame), capped so a flap reads as an alternation. Fresh per game
 * with the agent; pure flags for the suite, the agent owns the single
 * write per act.
 */
object AgentActionLog {

  /** History size (owner order, Atlantis UNIT_LOG_SIZE): eight recent behaviors over the unit. */
  val historySize: Int = 8

  def record(log: Vector[(Int, String)], frame: Int, action: String, cap: Int = historySize): Vector[(Int, String)] =
    if (log.lastOption.exists(_._2 == action)) log else (log :+ (frame, action)).takeRight(cap)

  /** HUD label (owner order): frame-prefixed like the Atlantis unit log. */
  def label(frame: Int, action: String): String =
    s"$frame-$action"

  /** Display label for a marker behavior: its class simple name
    * (Scala objects carry a trailing $, stripped here). */
  def labelFor(behavior: AnyRef): String =
    behavior.getClass.getSimpleName.stripSuffix("$")

  /** Recorded label for one act (owner order 2026-12-30): a
    * bare "Fight" never reaches the logs raw - it carries the
    * hull's fight reason parenthesized (`Fight(HugTank)`): the
    * FightOrFlee decider that chose the duel, or the final
    * reason at frame end. Parentheses, not a slash segment:
    * slash-shaped tails split chain signatures in the audit
    * scripts (reason churn reads as behavior churn) while
    * paren suffixes are stripped by their normalizers.
    * Reasons stay single tokens (spaces/slashes fold). */
  def displayAct(value: String, fightReason: String): String =
    if (value != "Fight") value
    else if (fightReason.isEmpty) "Fight(Unreasoned)"
    else "Fight(" + fightReason.replace(' ', '_').replace('/', '_').replace(',', '_') + ")"

  /** High-level posture for one act (or a chain's tail leg, owner
    * order 2026-12-29): the small state vocabulary per-unit logs
    * should read as - GO_TO_SLOT (dressing to formation slots),
    * HOLD_FIRE (planted, standing to shoot), ATTACK (charging /
    * chasing / volleying on the move), REGROUP (leash / rally /
    * assemble), RETREAT (fallback / flee legs), MARCH (plain
    * transit), OTHER (everything else, act text still logged).
    * Diagnostic only: temp-log samples print it beside the raw
    * act so a hull's minute reads as state spans, not leg soup. */

  def postureFor(act: String): String = {
    val segments = act.split("/").filter(_.nonEmpty).toSeq
    val tail = segments.lastOption.getOrElse("")
    tail match {
      case "WalkToSlot" | "Push" | "AttackWalk"                                => "GO_TO_SLOT"
      case "HoldShot" | "Aim"                                                   => "HOLD_FIRE"
      case "Engage" | "ChargeHold" | "Charge" | "Chase" | "Approach" | "Attack" |
           "Potshot" | "Snipe" | "Fight" | "Abuse" | "Scavenge" | "SuperKite" |
           "AlwaysAttack" | "ReaverAlwaysAttack" | "HugTank"                    => "ATTACK"
      case "RallyToPack" | "Assemble" | "Reposition" | "MeleeLeash" | "WalkYield" => "REGROUP"
      case "Retreat" | "Fallback" | "Flee" | "Dodge"                            => "RETREAT"
      case "Walk" | "Move" | "Travel"                                           => "MARCH"
      case _ if tail.endsWith("ToSlot")                                       => "GO_TO_SLOT"
      // Concrete Dodge/Walk/Move legs (owner order 2027-01-01):
      // the case-named legs group by their family prefix.
      case _ if tail.startsWith("Dodge")                                        => "RETREAT"
      case _ if tail.startsWith("Walk")                                         => "MARCH"
      case _ if tail.startsWith("Move")                                         => "MARCH"
      // Retreat AS/CE tails (owner order 2027-01-01): the dull
      // reading ends the chain - the Retreat segment owns it.
      case _ if tail.startsWith("CE:")                                          => "RETREAT"
      case _ if tail.startsWith("Retreat")                                      => "RETREAT"
      // Fight(<reason>) tails read the reason itself: a No vote
      // is not an attack, Dodging/Walking name their posture.
      case _ if tail.startsWith("Fight(") =>
        tail.drop(6).dropRight(1) match {
          case "No"      => "OTHER"
          case "Dodging" => "RETREAT"
          case "Walking" => "MARCH"
          case _         => "ATTACK"
        }
      // Wrapper segments (Fight/<leg>): the Fight segment itself
      // is the posture when no specific leg owns the tail.
      case _                                                                    => if (segments.contains("Fight")) "ATTACK" else "OTHER"
    }
  }

  /** Wrapper-prefix strip for act chains (owner order 2026-12-27):
    * chains habitually open with the Idle and FightOrFlee entry
    * credits ("Idle/FightOrFlee/Fight/Settle") - neither segment
    * ever carries diagnostic value, so a leading Idle and then a
    * leading FightOrFlee come off the front of the log. A chain
    * that is ONLY wrappers keeps its original text (a bare "Idle"
    * frame stays visible instead of logging as empty). */
  def stripWrapperPrefix(chain: String): String = {
    val segments           = chain.split("/").toVector
    val afterIdle          = if (segments.headOption.contains("Idle")) segments.tail else segments
    val afterFightOrFlee   = if (afterIdle.headOption.contains("FightOrFlee")) afterIdle.tail else afterIdle
    // Shuttle wrapper credits (owner order 2026-12-29): every
    // Transport frame opens Transport/BeShuttle/
    // ShuttleDitchPassengers/ before the leg that actually
    // decided - fifty-plus characters of frames the reader must
    // scroll past on every shuttle line. Same optional-head
    // shape as the strips above.
    val afterTransport     = if (afterFightOrFlee.headOption.contains("Transport")) afterFightOrFlee.tail else afterFightOrFlee
    val afterBeShuttle     = if (afterTransport.headOption.contains("BeShuttle")) afterTransport.tail else afterTransport
    val afterDitch         = if (afterBeShuttle.headOption.contains("ShuttleDitchPassengers")) afterBeShuttle.tail else afterBeShuttle
    if (afterDitch.isEmpty) chain else afterDitch.mkString("/")
  }
}
