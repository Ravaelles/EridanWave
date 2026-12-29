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
