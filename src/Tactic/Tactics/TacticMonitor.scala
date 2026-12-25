package Tactic.Tactics

import Lifecycle.With
import Macro.Facts.MacroFacts
import Planning.ResourceLocks.LockUnits
import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Tactics.Scouting.Monitor.{MonitorEscort, MonitorReveal, MonitorWatch, RevealExpansionBlockedWithHiddenUnit}
import Utilities.UnitCounters.CountUpTo
import Utilities.UnitFilters.IsAny
import Utilities.UnitPreferences.PreferClose

/**
 * Monitor duty roster (ported from EriWave2): one eye pool assigned
 * in priority order each frame - army escort, expo reveal, natural
 * monitoring. A single lock keeps the priority in exactly one
 * method (launch) instead of scattered across duties. Eyes locked
 * here are unavailable to combat staffing (interruptable = false),
 * so observers never dress on combat-squad stations.
 *
 * The lock count is the number of duties that actually apply to the
 * inquire() candidate pool (review fix): locking a flat three
 * sequestered extra eyes with stale intents when no duty wanted
 * them. A locked eye that ends up duty-less still gets a fresh home
 * intent this frame - never yesterday's terminus.
 */
class TacticMonitor extends Tactic {

  val eyes: LockUnits = new LockUnits(this, IsAny(Protoss.Observer, Zerg.Overlord), CountUpTo(3), interruptable = false)

  private var watchMemory = MonitorWatch.WatchMemory()

  override def launch(): Unit = {
    val candidates = eyes.inquire().getOrElse(Vector.empty).toVector
    val alive = (id: Int) => With.units.ours.exists(_.id == id)
    val (memory, grounded) = MonitorWatch.refresh(
      watchMemory, With.frame, alive, With.units.countOurs(Protoss.Observer))
    watchMemory = memory

    val escortApplies = MonitorEscort.applies(
      With.tactics.attackSquad.units.nonEmpty,
      MacroFacts.enemyHasShown(Zerg.Lurker, Zerg.LurkerEgg))
    val escortPick = if (escortApplies) MonitorEscort.pick(candidates) else None
    val revealApplies = With.geography.enemyBases.nonEmpty &&
      MonitorReveal.pick(candidates.filterNot(escortPick.contains), escortPick.isDefined).isDefined
    val watchApplies = With.geography.enemyBases.nonEmpty && !grounded && MonitorWatch.applies() &&
      candidates.size > escortPick.size + (if (revealApplies) 1 else 0)

    var needed = Seq(escortPick.isDefined, revealApplies, watchApplies).count(identity)
    needed = math.min(needed, candidates.size)
    // The reveal pick refuses a lone first eye under a lurker threat;
    // a one-eye lock would always lose that pick while the full pool
    // takes it - keep a second eye locked so the pick can happen.
    val poolAfter = math.min(candidates.size, needed)
    if (revealApplies && escortPick.isEmpty && poolAfter == 1 && candidates.size >= 2 &&
      !RevealExpansionBlockedWithHiddenUnit.mayUseFirstEye) needed = 2

    val free = eyes
      .setCounter(CountUpTo(needed))
      .setPreference(PreferClose(With.geography.home.center))
      .acquire().toVector.sortBy(_.id)

    if (With.geography.enemyBases.isEmpty) {
      // UMS: no bases to monitor or reveal; escort keeps the eye with
      // the muscle - near the attack anchor, lurker-gated like ladder.
      val escort = if (escortApplies) MonitorEscort.pick(free) else None
      escort.foreach(eye => MonitorEscort.act(this, eye))
      freshHomeIntents(free.filterNot(escort.contains))

      return
    }

    // 1. Army escort has first claim: an eye overhead once burrowed
    // threats are known while the attack squad is out (the wipe case).
    val escort = if (escortApplies) MonitorEscort.pick(free) else None
    escort.foreach(eye => MonitorEscort.act(this, eye))

    // 2. Expo reveal: a spare eye, or the first eye when safe.
    val rest = free.filterNot(escort.contains)
    val reveal = MonitorReveal.pick(rest, escort.isDefined)
    reveal.foreach { case (eye, site) => MonitorReveal.act(this, eye, site) }
    val remaining = rest.filterNot(reveal.map(_._1).contains)

    // 3. Natural monitoring takes the leftovers, unless grounded.
    // The death memory only stamps an eye that actually took the
    // duty this frame (review fix): a non-duty eye recorded here
    // grounded monitoring when it later died elsewhere, and a
    // replaced stamp lost the previous holder on rotation.
    val dutyEye = if (!grounded && MonitorWatch.applies()) remaining.headOption else None
    dutyEye.foreach(eye => MonitorWatch.act(this, eye))
    watchMemory = watchMemory.copy(lastIds =
      watchMemory.lastIds.filter(alive) ++ dutyEye.map(_.id))

    val assigned = (escort.toSeq ++ reveal.map(_._1) ++ dutyEye).map(_.id).toSet
    freshHomeIntents(free.filterNot(eye => assigned.contains(eye.id)))
  }

  /** Locked but duty-less eyes get a fresh home intent this frame:
    * yesterday's terminus must never steer an eye (review fix). */
  private def freshHomeIntents(eyesSpare: Seq[ProxyBwapi.UnitInfo.FriendlyUnitInfo]): Unit =
    eyesSpare.foreach(eye =>
      eye.intend(this).setTerminus(With.geography.home.center).setRedoubt(With.geography.home.center))
}
