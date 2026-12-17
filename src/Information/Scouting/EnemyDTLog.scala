package Information.Scouting

import Debugging.CherryVis.CherryVis
import Information.Geography.Chokes
import Lifecycle.With
import Macro.Facts.MacroFacts
import Mathematics.Points.Tile
import Mathematics.Shapes.Pylons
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
  val forgeBuilderEvent    = "Forge builder dispatched"
  val forgeStartedEvent    = "Forge started"
  val forgeFinishedEvent   = "Forge finished"
  val cannonRequestedEvent = "Cannon requested"
  val cannonQueuedEvent    = "Cannon queued"
  val cannonBuilderEvent   = "Cannon builder dispatched"
  val cannonWarpEvent      = "Cannon started warping"
  val cannonFinishedEvent  = "Cannon finished"
  val chokePylonWarpEvent  = "Choke pylon warping"
  val chokePylonPowerEvent = "Choke pylon powered"

  /** Every timeline event, in chain order (the suite pins the
    * spellings - they are the grep contract). */
  val events: Seq[String] = Seq(
    detectedEvent,
    suspectedEvent,
    forgeBuilderEvent,
    forgeStartedEvent,
    forgeFinishedEvent,
    cannonRequestedEvent,
    cannonQueuedEvent,
    cannonBuilderEvent,
    cannonWarpEvent,
    cannonFinishedEvent,
    chokePylonWarpEvent,
    chokePylonPowerEvent)

  /** One timeline line (pure for the suite). */
  def line(event: String, frame: Int): String = s"ENEMY_DT:$event at $frame"

  private val detected        = new Latch
  private val suspected       = new Latch
  private val forgeBuilder    = new Latch
  private val forgeStarted    = new Latch
  private val forgeFinished   = new Latch
  private val cannonRequested = new Latch
  private val cannonQueued    = new Latch
  private val cannonBuilder   = new Latch
  private val cannonWarping   = new Latch
  private val cannonFinished  = new Latch
  private val chokePylonWarp  = new Latch
  private val chokePylonPower = new Latch

  // Choke cannon anchor tile (mirrors PvPIdeas.chokeCannonTile):
  // main choke pushed 2 tiles toward the main heart. Cached -
  // geography is static within a game.
  private var anchorTileCache: Option[Tile] = None
  private def chokeAnchorTile: Option[Tile] = {
    if (anchorTileCache.isEmpty)
      anchorTileCache = Chokes.mainChoke.map(choke =>
        choke.pixelCenter.project(With.geography.ourMain.heart.center, 64.0).walkableTile)
    anchorTileCache
  }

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
    // PvP only (owner order): enemy Dark Templars exist only in
    // the mirror - other matchups never mint the timeline.
    if ( ! With.enemies.exists(_.isProtoss)) return
    if ( ! detected.peek(0) && With.units.enemy.exists(e => e.visible && Protoss.DarkTemplar(e)))
      fire(detected, detectedEvent)
    if ( ! suspected.peek(0) && MacroFacts.enemyDarkTemplarLikely)
      fire(suspected, suspectedEvent)
    // Builder dispatch (owner order): the link between request
    // and warp the first stamps could not see - a dispatched
    // builder stamps here however the warp later fares.
    if ( ! forgeBuilder.peek(0) && With.units.ours.exists(u =>
      u.squadIntent.toBuild.exists(_.unitClass == Protoss.Forge)))
      fire(forgeBuilder, forgeBuilderEvent)
    if ( ! cannonQueued.peek(0) && With.macroSim.queue.exists(_._1.unit.contains(Protoss.PhotonCannon)))
      fire(cannonQueued, cannonQueuedEvent)
    if ( ! cannonBuilder.peek(0) && With.units.ours.exists(u =>
      u.squadIntent.toBuild.exists(_.unitClass == Protoss.PhotonCannon)))
      fire(cannonBuilder, cannonBuilderEvent)
    if ( ! forgeStarted.peek(0) && With.units.ours.exists(u => Protoss.Forge(u) && ! u.complete))
      fire(forgeStarted, forgeStartedEvent)
    if ( ! forgeFinished.peek(0) && With.units.ours.exists(u => Protoss.Forge(u) && u.complete))
      fire(forgeFinished, forgeFinishedEvent)
    if ( ! cannonWarping.peek(0) && With.units.ours.exists(u => Protoss.PhotonCannon(u) && ! u.complete))
      fire(cannonWarping, cannonWarpEvent)
    if ( ! cannonFinished.peek(0) && With.units.ours.exists(u => Protoss.PhotonCannon(u) && u.complete))
      fire(cannonFinished, cannonFinishedEvent)
    // Choke pylon coverage (diagnostic for the no-site series):
    // is any pylon warping / complete inside the anchor's psi
    // field (exact production points2 grid) at all?
    if ( ! chokePylonWarp.peek(0) || ! chokePylonPower.peek(0)) {
      chokeAnchorTile.foreach { anchor =>
        val covering = With.units.ours.filter(u => Protoss.Pylon(u) &&
          Pylons.tiles2(u.tileTopLeft).contains(anchor))
        if ( ! chokePylonWarp.peek(0) && covering.exists(u => ! u.complete))
          fire(chokePylonWarp, chokePylonWarpEvent)
        if ( ! chokePylonPower.peek(0) && covering.exists(u => u.complete))
          fire(chokePylonPower, chokePylonPowerEvent)
      }
    }
  }
}
