package Tactic.Tactics.Scouting.Monitor

import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Tactics.TacticMonitor

/** Army escort duty (ported from the old branch): one eye overhead
  * once burrowed threats are known. The monitor's pick - nearest
  * eye to the attack anchor - glues to the medoid instead of
  * spreading or scouting; without known lurkers the forward scout
  * owns calm frames and no eye babysits the pack. */
object MonitorEscort {

  def applies(armyOut: Boolean, lurkersKnown: Boolean): Boolean =
    armyOut && lurkersKnown

  def pick(eyes: Seq[FriendlyUnitInfo]): Option[FriendlyUnitInfo] =
    Maff.minBy(eyes)(_.pixelDistanceSquared(anchor()))

  def act(monitor: TacticMonitor, eye: FriendlyUnitInfo): Unit = {
    Debugging.CherryVis.CherryVis.decision(eye.id, "Escorting attack squad")
    eye.intend(monitor)
      .setTerminus(anchor())
      .setRedoubt(With.geography.home.center)
  }

  /** Army anchor: the attack squad medoid (owner order
    * 2027-01-01: the eye follows the medoid hull, not the
    * centroid - the centroid sits where no hull stands and
    * the escort parked on empty ground inside the pack),
    * home when it sits. */
  def anchor(): Pixel = {
    val army = With.tactics.attackSquad

    if (army.units.nonEmpty)
      Micro.Actions.Combat.Decisionmaking.Combat.squadMedoid(army).map(_.pixel).getOrElse(army.centroidKey)
    else With.geography.home.center
  }
}
