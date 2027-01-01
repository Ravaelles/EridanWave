package Lifecycle

import Debugging.CherryVis.CherryVis
import ProxyBwapi.Races.Protoss
import Performance.Tasks.TimedTask
import Utilities.UnitFilters.{IsWarrior, IsWorker}
import Utilities.Time.Seconds

class GG extends TimedTask {

  def enabled: Boolean = With.configuration.enableChat

  // One-shot surrender latch (review fix): leaveGame/chat fire once;
  // without it the crushed-position condition resends every tick
  // until the engine ends the game.
  private var surrenderSent: Boolean = false

  override def onRun(budgetMs: Long): Unit = {
    // Global GG (owner order 2026-12-26, adapted from Atlantis' GG
    // commander): when the position is already crushed - enemy
    // army overwhelming ours by count and strength - leave the
    // game as a defeat immediately instead of spending minutes
    // of local compute waiting for the mop-up. Not gated on
    // enableSurrenders: it is a competition shortcut, everywhere
    // EXCEPT UMS (review fix): baseless duel maps field zero
    // workers by design, and leaving one concedes a winnable map.
    // Enemy combat counts only likelyStillThere hulls - last-known
    // fog ghosts must not inflate the fifteen-unit floor.
    val enemyCombatUnits = With.units.enemy.count(e =>
      e.alive && e.likelyStillThere && IsWarrior(e))
    val reliableStrength = Information.Battles.Army.strengthReliable
    val workers = With.units.countOurs(IsWorker)
    val ourCombatUnits = With.units.countOurs(IsWarrior)
    // Cannon veto (owner order 2027-01-01): with even one
    // Photon Cannon standing or warping in, no GG at all -
    // on either surrender path (any construction state counts).
    val ownPhotonCannons = With.units.ours.count(u =>
      u.alive && Protoss.PhotonCannon(u))
    val gg = ownPhotonCannons == 0 && ! With.umsMode && With.frame >= Seconds(400)() && GG.ggApplies(
      frame = With.frame,
      armyStrengthReliable = reliableStrength,
      workers = workers,
      enemyCombatUnits = enemyCombatUnits,
      ourCombatUnits = ourCombatUnits,
      ownPhotonCannons = ownPhotonCannons)
    val annihilated = ownPhotonCannons == 0 && ! With.umsMode && ! With.configuration.humanMode &&
      With.configuration.enableSurrenders &&
      With.self.supplyUsed400 == 0 &&
      With.self.minerals < 50 &&
      With.units.existsEnemy(IsWorker) &&
      With.units.existsEnemy(_.unitClass.isResourceDepot)
    if (gg && ! With.configuration.humanMode) {
      surrender(GG.ggCrushedMessage(
        armyStrengthReliable = reliableStrength,
        workers = workers,
        enemyCombatUnits = enemyCombatUnits,
        ourCombatUnits = ourCombatUnits))
    } else if (annihilated) {
      surrender(GG.ggAnnihilatedMessage)
    }
    if (With.frame == Seconds(5)()) {
      if (With.configuration.humanMode) {
        chat("Good luck, " + With.enemy.name + ", and have fun!")
      } else {
        With.history.message.foreach(chat)
      }
    }
  }
  
  private def surrender(reason: String): Unit = {
    if (surrenderSent) return

    surrenderSent = true
    // Recorded to the CherryVis global logs (owner order
    // 2027-01-01): the trace shows the crush read that ended
    // the game, not just the chat gg.
    CherryVis.logStrategic(reason)
    chat("gg")
    With.game.leaveGame()
  }

  def debugChat(text: String): Unit = {
    if (With.configuration.debugging) {
      chat(text)
    }
  }
  
  def chat(text: String): Unit = {
    if (enabled) {
      With.game.sendText(text)
    }
  }
  
  def onEnd(isWinner: Boolean): Unit = {
    chat(
      if (With.configuration.humanMode)
        f"Good game, ${With.enemy.name}!"
      else if (isWinner)
        "Good game! I still think you're beautiful."
      else
        "Good game! Let's pretend this never happened.")
  }
}

object GG {

  /** GG lines (owner order 2026-12-26, from Atlantis' GG commander):
    * time floor, crushed-strength ceiling, worker alternative,
    * enemy-army floor, ogre ratio, own-army-plus-workers ceiling. */
  val ggMinFrameSeconds: Int = 400
  val ggMaxArmyStrength: Double = 8.0
  val ggMaxWorkers: Int = 10
  val ggMinEnemyCombatUnits: Int = 15
  val ggEnemyRatio: Int = 8
  val ggMaxOwnUnits: Int = 30

  /** GG kernel (pure numbers for the suite): past four hundred
    * seconds, crushed (strength at most 8, or at most ten workers
    * left), the enemy fields at least fifteen combat units and
    * eight times ours, and our combat-plus-workers fit in thirty
    * - the game is already lost; leave it as a defeat now. */
  /** GG global-log lines (pure numbers for the suite, owner
    * order 2027-01-01): the crush read recorded by surrender()
    * into the CherryVis global logs. */
  def ggCrushedMessage(armyStrengthReliable: Double, workers: Int,
                       enemyCombatUnits: Int, ourCombatUnits: Int): String =
    java.lang.String.format(java.util.Locale.US,
      "GG crushed (reliable AS %.1f, workers %d, enemy combat %d, ours %d)",
      Array[AnyRef](
        java.lang.Double.valueOf(armyStrengthReliable),
        Integer.valueOf(workers),
        Integer.valueOf(enemyCombatUnits),
        Integer.valueOf(ourCombatUnits)): _*)

  val ggAnnihilatedMessage: String = "GG annihilated (supply 0)"

  def ggApplies(frame: Int, armyStrengthReliable: Double, workers: Int,
                enemyCombatUnits: Int, ourCombatUnits: Int, ownPhotonCannons: Int = 0): Boolean =
    ownPhotonCannons == 0 &&
      frame >= Seconds(ggMinFrameSeconds)() &&
      (armyStrengthReliable <= ggMaxArmyStrength || workers <= ggMaxWorkers) &&
      enemyCombatUnits >= ggMinEnemyCombatUnits &&
      ourCombatUnits * ggEnemyRatio <= enemyCombatUnits &&
      ourCombatUnits + workers <= ggMaxOwnUnits
}
