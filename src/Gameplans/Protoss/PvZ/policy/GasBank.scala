package Gameplans.Protoss.PvZ.policy

/**
 * Pure gas-bank gate (no game access): late production must not drink the
 * Storm fund dry. From ten Dragoons the bank holds two-fifty before the
 * next one queues; past sixteen it holds three-sixty. Below ten, build.
 * Once the army counts over twenty warriors every Dragoon needs two-ten,
 * so a big Zealot core cannot silently starve Archons and Storm.
 */
object GasBank {

  /** Banked gas required per Dragoon past these counts. */
  val bankAtTen: Int = 250
  val bankAtSixteen: Int = 360

  /** Past this many warriors every Dragoon needs the army bank. */
  val armySize: Int = 20
  val bankForArmy: Int = 210

  /** Spend-the-bank bar, in gas: past this a bank buys guns, not blades. */
  val spendBankGas: Int = 250

  /** Spend-the-bank line, in Dragoons: below this a banked fund fields guns first. */
  val spendDragoonLine: Int = 10

  /**
   * Spend the bank on guns (pure numbers for the suite, owner order):
   * past two-fifty gas with fewer than ten Dragoons the Gates train
   * Dragoons instead of Zealots - speedlots never bank gas they could
   * shoot with. Mirrors the hold bars above: below ten the bank builds,
   * never holds - the hold only starts once the line stands.
   */
  def spendBankOnDragoons(gas: Int, dragoons: Int): Boolean =
    gas > spendBankGas && dragoons < spendDragoonLine

  def allowsDragoon(dragoons: Int, gas: Int, armyWarriors: Int): Boolean =
    (armyWarriors <= armySize || gas >= bankForArmy) && allowsDragoon(dragoons, gas)

  def allowsDragoon(dragoons: Int, gas: Int): Boolean =
    if (dragoons > 16) gas >= bankAtSixteen
    else if (dragoons >= 10) gas >= bankAtTen
    else true
}
