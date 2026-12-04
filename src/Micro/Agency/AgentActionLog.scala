package Micro.Agency

/**
 * Per-unit action history (owner order, in-game forensics): a behavior
 * that owns a single frame is invisible on the HUD, so the label shows
 * the last five instead of the current one. Change-only like lastAction
 * (a hull holding one verdict keeps one entry), capped so a flap reads
 * as an alternation. Fresh per game with the agent; pure flags for the
 * suite, the agent owns the single write per act.
 */
object AgentActionLog {

  /** History size (owner order): five recent behaviors over the unit. */
  val historySize: Int = 5

  def record(log: Vector[String], action: String, cap: Int = historySize): Vector[String] =
    if (log.lastOption.contains(action)) log else (log :+ action).takeRight(cap)
}
