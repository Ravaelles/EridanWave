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

  case object WaitingForPack extends MarchLabel("Waiting for pack")

  case object RallyingToPack extends MarchLabel("Rallying to pack centroid")

  case object TemplarEscort extends MarchLabel("Templar escort")

  case object MarchingToSlot extends MarchLabel("Marching to formation slot")

  /** Overwhelming attack (owner order, Drag_v_LingsUpg): at crushing
    * odds the pack walks straight at the enemy and attacks - no
    * rallying home, no advance-gate dance around a won fight. */
  case object OverwhelmingAttack extends MarchLabel("Attacking")

  case object UmsHold extends MarchLabel("UmsHold")

  case object ReturningToSlot extends MarchLabel("Returning to slot")
}
