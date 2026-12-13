package Gameplans.Protoss.PvZ.reactive

/**
 * Weak-hand expansion (pure numbers, owner order, Crona grind): past
 * 120 supply on fewer than four mining bases with an army at 130 skim
 * or less, the game is not won by attacking a fortified Zerg base -
 * take bases up to four and hold the middle instead of grinding.
 */
object PvZWeakExpand {

  /** Past this supply the weak-hand rule owns the expansion. */
  val weakSupplyUsed: Int = 120

  /** Up to this many mining bases the weak hand keeps expanding. */
  val weakMiningBases: Int = 4

  /** At or under this army skim the weak hand expands instead of attacking. */
  val weakArmyTotal: Double = 130.0

  /** Expand instead of grinding: weak, narrow, and still room to grow. */
  def shouldExpand(supplyUsed: Int, miningBases: Int, armyTotal: Double): Boolean =
    supplyUsed >= weakSupplyUsed && miningBases < weakMiningBases && armyTotal <= weakArmyTotal
}
