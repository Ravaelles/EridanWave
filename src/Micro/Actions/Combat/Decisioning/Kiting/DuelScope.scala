package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Duel scope, one verdict per matchup question (owner order, rule 11):
 * the behavior, the close/kite gate and the decline tripwire used to
 * recompute the same race-plus-field read three times per frame. Lobby
 * races lie on UMS cross-race maps (Zerg warriors under Terran
 * players, a Protoss race with no Protoss warriors), while the field
 * never does - so Zerg reads true if either says Zerg, and Protoss
 * reads true only if protoss dragoons or blades stand on the field,
 * exactly like the profile picker. Pure numbers in, one scope out;
 * the call sites only feed it game reads.
 */
final case class DuelScope(zergRules: Boolean, pvpRules: Boolean, terranPure: Boolean)

object DuelScope {

  def read(
    raceZerg: Boolean,
    raceTerran: Boolean,
    foeZergUnits: Boolean,
    foeProtossDuelists: Boolean): DuelScope = {
    val zerg = (raceZerg || foeZergUnits) && ! foeProtossDuelists
    val pvp = foeProtossDuelists
    DuelScope(
      zergRules = zerg,
      pvpRules = pvp,
      terranPure = raceTerran && ! foeProtossDuelists && ! raceZerg && ! foeZergUnits)
  }
}
