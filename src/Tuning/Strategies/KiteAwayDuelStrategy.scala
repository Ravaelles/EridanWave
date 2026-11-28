package Tuning.Strategies

import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import Tuning.{TuneParam, TuningStrategy}

/**
 * Dragoon mirror kite tuning on the dragoon micro map.
 * Thin lambdas assigning the DragoonVsDragoons profile's vars directly
 * - no builders, no call chains; the values stay readable and editable
 * in the profile itself.
 */
class KiteAwayDuelStrategy extends TuningStrategy {

  override def name: String = "KiteAwayDuel"

  private def p = KiteProfiles.DragoonVsDragoons

  override def params: Seq[TuneParam] = Seq(
    TuneParam("KiteProfile.seriousWoundHp", () => p.seriousWoundHp.toString, text => p.seriousWoundHp = text.toDouble.round.toInt, 50, 80, isInt = true),
    TuneParam("KiteProfile.criticalWoundHp", () => p.criticalWoundHp.toString, text => p.criticalWoundHp = text.toDouble.round.toInt, 10, 40, isInt = true),
    TuneParam("KiteProfile.loadedCooldownFrames", () => p.loadedCooldownFrames.toString, text => p.loadedCooldownFrames = text.toDouble.round.toInt, 6, 14, isInt = true),
    TuneParam("KiteProfile.criticalCooldown", () => p.criticalCooldown.toString, text => p.criticalCooldown = text.toDouble.round.toInt, 2, 8, isInt = true),
    TuneParam("KiteProfile.mildCooldown", () => p.mildCooldown.toString, text => p.mildCooldown = text.toDouble.round.toInt, 10, 20, isInt = true),
    TuneParam("KiteProfile.enemyMarginTiles", () => p.enemyMarginTiles.toString, text => p.enemyMarginTiles = text.toDouble, 1.0, 2.5, isInt = false),
    TuneParam("KiteProfile.maxOffsetTiles", () => p.maxOffsetTiles.toString, text => p.maxOffsetTiles = text.toDouble, 0.5, 2.5, isInt = false))

  override def mapFile: String = "maps/ums/rav/protoss/15Drag_v_16Drag.scm"
  override def gamesPerRound: Int = 5
  override def gameTimeoutSeconds: Int = 750

  /** Wins first, then kill margin (preservation is the point of KiteAway). */
  override def fitness(win: Boolean, killed: Int, lost: Int, frames: Int): Double =
    (if (win) 1.0 else 0.0) + 0.02 * (killed - lost)
}
