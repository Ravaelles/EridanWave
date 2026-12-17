package Tactic.Squads.Decisions

/**
 * March labels, one per decision (gates, legs, trip home): a sealed
 * family instead of string literals, so a typo cannot silently fork
 * the trace. The rendered strings stay byte-for-byte identical.
 */
sealed abstract class MarchLabel(val label: String) {
  override def toString: String = label
}

object MarchLabel {

  /** Routed-home check that survives the token: the label carries no
    * votable value, only the verdict mints it. */
  def isRetreating(marchLabel: MarchLabel): Boolean =
    marchLabel.isInstanceOf[Retreating]

  case object DarkTemplarHunt extends MarchLabel("DarkTemplarHunt")

  case object CorsairHunt extends MarchLabel("CorsairHunt")

  case object CatchUp extends MarchLabel("CatchUp")

  case object MainMarch extends MarchLabel("MainMarch")

  case object SuicideMission extends MarchLabel("SuicideMission")

  case object PairRide extends MarchLabel("PairRide")

  /** Routed home only with the verdict's token: no token, no retreat. */
  final case class Retreating private[Decisions](token: RetreatVerdict.RetreatToken) extends MarchLabel("Retreating")

  case object MarchingHome extends MarchLabel("Marching home")

  /** Fliers marching with the army (owner order): the slot fallthrough
    * below never names a formation slot for a flying hull - fliers do
    * not form, so they follow instead. Ground fallthrough keeps the
    * old wording byte-for-byte. */
  case object FollowingArmy extends MarchLabel("Following army")

  case object LoneMarch extends MarchLabel("LoneMarch")

  // (WaitingForPack retired (owner order): no leg waits for the
  // pack any more - CoherePack owns gathering.)

  /**
   * Holding for the duel (owner order, BetaStar f18729): a hull whose
   * victim is hittable or whose shooter is already answered holds its
   * pixel INSTEAD of walking a slot or the squad goal through contact.
   * This is not a pose and never vetoes an attack: the duel shoots
   * through its own orders on the same frames (Volley/Close stages own
   * the gun, the march only owns the feet). If the gun stays silent
   * under this label, the reason lives in the duel - no designated
   * victim in range, cooling down, or a vetoed volley (margin/crowd/
   * one-touch) - never in the hold itself. Removing it would march
   * hulls across live contact whenever no other leg claims the frame
   * (see the Steamhammer grind the contact hold was built for), so it
   * stays; only the misleading Waiting for pack name goes.
   */
  case object HoldingForDuel extends MarchLabel("Holding for duel")

  case object RallyingToPack extends MarchLabel("Rallying to pack centroid")

  case object TemplarEscort extends MarchLabel("Templar escort")

  /** DT pressure follow (owner order vs BetaStar): the army
    * trails our Dark Templar nearest the enemy main while the
    * enemy fields no Observer. */
  case object DTFollow extends MarchLabel("Following Dark Templar")

  case object MarchingToSlot extends MarchLabel("Marching to formation slot")

  /** Overwhelming attack (owner order, Drag_v_LingsUpg): at crushing
    * odds the pack walks straight at the enemy and attacks - no
    * rallying home, no advance-gate dance around a won fight. */
  case object OverwhelmingAttack extends MarchLabel("Attacking")

  case object UmsHold extends MarchLabel("UmsHold")

  case object ReturningToSlot extends MarchLabel("Returning to slot")
}
