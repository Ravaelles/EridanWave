package Information.Scouting

import Debugging.CherryVis.CherryVis
import Lifecycle.With
import Macro.Facts.MacroFacts
import ProxyBwapi.Races.Protoss
import Utilities.Latch

/**
 * Enemy-DT timeline (owner order vs BetaStar): one greppable
 * `ENEMY_DT:... at <frame>` line per link of the anti-DT chain -
 * detection, suspicion, Forge, cannon request, warp, completion -
 * on the CherryVis channel beside SneakyWatch's `WeDetected:`.
 * The chain used to lose minutes somewhere between seeing the
 * blade and the cannon warping in, with no record of which link
 * waited; these stamps split sighting, ordering and building so
 * the next game names the guilty gap instead of the whole chain.
 * Each event fires once per game (Latch, reset per game). The
 * poller is idempotent: SneakyWatch ticks it on the scouting
 * cadence and PvPIdeas.urgentForgeVsDT on the per-frame macro
 * cadence, whichever stamp comes first wins.
 */
object EnemyDTLog {

  val detectedEvent        = "Detected DT"
  val suspectedEvent       = "Suspected DT"
  val forgeStartedEvent    = "Forge started"
  val forgeFinishedEvent   = "Forge finished"
  val cannonRequestedEvent = "Cannon requested"
  val cannonWarpEvent      = "Cannon started warping"
  val cannonFinishedEvent  = "Cannon finished"

  /** Every timeline event, in chain order (the suite pins the
    * spellings - they are the grep contract). */
  val events: Seq[String] = Seq(
    detectedEvent,
    suspectedEvent,
    forgeStartedEvent,
    forgeFinishedEvent,
    cannonRequestedEvent,
    cannonWarpEvent,
    cannonFinishedEvent)

  /** One timeline line (pure for the suite). */
  def line(event: String, frame: Int): String = s"ENEMY_DT:$event at $frame"

  private val detected        = new Latch
  private val suspected       = new Latch
  private val forgeStarted    = new Latch
  private val forgeFinished   = new Latch
  private val cannonRequested = new Latch
  private val cannonWarping   = new Latch
  private val cannonFinished  = new Latch

  private def fire(latch: Latch, event: String): Unit = {
    if ( ! latch.peek(0)) {
      latch(0, fires = true, releases = false)
      CherryVis.log(line(event, With.frame))
    }
  }

  /** An urgent choke cannon entered the build queue (the PvPIdeas
    * request seams note it; the once-per-game latch keeps the
    * stamp at the first request frame). */
  def noteCannonRequested(): Unit = fire(cannonRequested, cannonRequestedEvent)

  /** Poll the chain links (read-only; safe from any cadence). */
  def tick(): Unit = {
    if ( ! detected.peek(0) && With.units.enemy.exists(e => e.visible && Protoss.DarkTemplar(e)))
      fire(detected, detectedEvent)
    if ( ! suspected.peek(0) && MacroFacts.enemyDarkTemplarLikely)
      fire(suspected, suspectedEvent)
    if ( ! forgeStarted.peek(0) && With.units.ours.exists(u => Protoss.Forge(u) && ! u.complete))
      fire(forgeStarted, forgeStartedEvent)
    if ( ! forgeFinished.peek(0) && With.units.ours.exists(u => Protoss.Forge(u) && u.complete))
      fire(forgeFinished, forgeFinishedEvent)
    if ( ! cannonWarping.peek(0) && With.units.ours.exists(u => Protoss.PhotonCannon(u) && ! u.complete))
      fire(cannonWarping, cannonWarpEvent)
    if ( ! cannonFinished.peek(0) && With.units.ours.exists(u => Protoss.PhotonCannon(u) && u.complete))
      fire(cannonFinished, cannonFinishedEvent)
  }
}
