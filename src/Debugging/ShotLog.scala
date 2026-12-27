package Debugging

import Lifecycle.With
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths, StandardOpenOption}

/**
 * Dragoon shot recorder (owner order 2026-12-27, hold-to-shoot
 * generalization measurement): one CSV row per dragoon shot with an
 * attributed target (shots with no explicit attack order - auto-
 * acquire/hold-fire - and shots whose target died the same frame
 * are skipped, so coverage is duel-map shaped, not universal) at the
 * attack-start stamp (the frame the gun actually starts, from
 * UnitInfo.lastFrameStartingAttack), with the edge distance in
 * tiles, both hit-point bars, and the closing-speed components of
 * both hulls along the gap axis. Answers "from how far, how early,
 * and at what hp cost do we fire" per map/arm without reading
 * replays. Gated by ERIDANWAVE_SHOT_LOG=1; unset writes nothing and
 * costs one lazy boolean read per attack start. Diagnostics never
 * throw into gameplay (all writes inside try/catch, like
 * TempUnitLog).
 */
object ShotLog {

  lazy val enabled: Boolean =
    scala.sys.env.get("ERIDANWAVE_SHOT_LOG").contains("1")

  private val header =
    "frame,shooterId,targetId,targetKind,distTiles,shooterHp,targetHp,enemyApproach,ourApproach,act\n"

  /** Attack-start stamp hook (UnitInfo.update): record dragoon shots only. */
  def noteShot(unit: UnitInfo): Unit = {
    if ( ! enabled) return

    noteShotInner(unit)
  }

  private def noteShotInner(unit: UnitInfo): Unit = {
    try {
      unit match {
        case shooter: FriendlyUnitInfo if Protoss.Dragoon(shooter) =>
          shooter.lastAttackTarget.foreach { target =>
            if (target.alive) {
              val path = Paths.get(With.bwapiData.write + "/shot-log.csv")
              val row =
                s"${With.frame},${shooter.id},${target.id}," +
                  s"${target.unitClass.toString.replace(',', ';')}," +
                  s"${round2(shooter.pixelDistanceEdge(target) / 32.0)}," +
                  s"${shooter.totalHealth},${target.totalHealth}," +
                  s"${round2(target.speedApproaching(shooter.pixel))}," +
                  s"${round2(shooter.speedApproaching(target.pixel))}," +
                  s"${shooter.agent.lastAction.getOrElse("-").replace(',', ';')}\n"
              synchronized {
                // Header decision inside the lock so the one-header
                // guarantee is atomic with the append.
                val prefix =
                  if (Files.exists(path)) "" else header
                Files.write(
                  path,
                  (prefix + row).getBytes(StandardCharsets.UTF_8),
                  StandardOpenOption.CREATE, StandardOpenOption.APPEND)
              }
            }
          }
        case _ => ()
      }
    } catch { case _: Exception => }
  }

  private def round2(x: Double): Double = math.round(x * 100.0) / 100.0

  def reset(): Unit = synchronized {
    if (enabled) {
      try Files.deleteIfExists(Paths.get(With.bwapiData.write + "/shot-log.csv"))
      catch { case _: Exception => }
    }
  }
}
