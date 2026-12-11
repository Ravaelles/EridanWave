package Debugging

import Lifecycle.PerGame

import Lifecycle.With
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
import ProxyBwapi.UnitInfo.UnitInfo

import scala.collection.mutable

/**
 * Death safety valve for the units we cannot afford to lose blindly:
 * every frame it polls the engine orders of watched units (Observer,
 * Shuttle, Dark Templar, Reaver) and records their decision chains;
 * on death it dumps the last twenty of each to the debug log, so the
 * story reads off one block instead of needing a trace hunt. Quiet by
 * construction: unwatched units cost one set lookup, watched ones log
 * on change only, and deaths are rare. To watch more classes, extend
 * the set below.
 */
object DeathWatch extends PerGame {

  val watched: Set[UnitClass] = Set(
    Protoss.Observer,
    Protoss.Shuttle,
    Protoss.DarkTemplar,
    Protoss.Reaver)

  /**
   * Watched right now (pure flags for the suite): the standing set plus,
   * on UMS micro maps, every warrior - small armies and short games make
   * each hull's death data (first-dragoon-dead judges kite and dress),
   * and a dozen rings cost nothing. Ladder games keep the quiet set.
   */
  def watches(unitClass: UnitClass, umsMode: Boolean): Boolean =
    watched(unitClass) || (umsMode && unitClass.isWarrior)

  private val depth = 20
  private val orderRings = new mutable.HashMap[Int, mutable.Queue[(Int, String)]]()
  private val behavedRings = new mutable.HashMap[Int, mutable.Queue[(Int, String)]]()
  private val posRings = new mutable.HashMap[Int, mutable.Queue[(Int, Int, Int)]]()
  private val lastHp = new mutable.HashMap[Int, Int]()

  override def reset(): Unit = {
    orderRings.clear()
    behavedRings.clear()
    posRings.clear()
    lastHp.clear()
  }

  def update(): Unit = {
    With.units.ours.view.filter(u => watches(u.unitClass, With.umsMode)).foreach(trackOrders)
  }

  def recordBehavior(unitId: Int, label: String): Unit = {
    push(behavedRings, unitId, (With.frame, label))
  }

  def reportIfWatched(unit: UnitInfo): Unit = {
    if ( ! watches(unit.unitClass, With.umsMode)) return

    val orders = orderRings.getOrElse(unit.id, mutable.Queue.empty).map(p => f"f${p._1} #${p._2}").mkString("; ")
    val behaved = behavedRings.getOrElse(unit.id, mutable.Queue.empty).map(p => f"f${p._1} ${p._2}").mkString("; ")
    // Deaths are rare and the whole point is reading them in the main log,
    // so mirror to stdout like the game summary box (debug logging alone
    // stays in the file when the tournament config mutes stdout).
    System.out.println(f"DEATHWATCH $unit died f${With.frame} at ${unit.pixel}")
    System.out.println(f"DEATHWATCH orders: $orders")
    System.out.println(f"DEATHWATCH behaved: $behaved")
    System.out.println(f"DEATHWATCH trail: ${trail(unit.id)}")
    With.logger.debug(f"DEATHWATCH $unit died f${With.frame} at ${unit.pixel}")
    With.logger.debug(f"DEATHWATCH orders: $orders")
    With.logger.debug(f"DEATHWATCH behaved: $behaved")
    With.logger.debug(f"DEATHWATCH trail: ${trail(unit.id)}")
    orderRings.remove(unit.id)
    behavedRings.remove(unit.id)
    posRings.remove(unit.id)
  }

  /**
   * Position trail (owner order, standing-death forensics): order names
   * collapse repeats, so a hull cruising on one #Move looks identical
   * to one parked on it. Pixels do not lie - sample every 24 frames so
   * the audit can tell standing under fire from dying on the run.
   */
  private val posEveryFrames: Int = 24
  private val posDepth: Int = 20

  private def trail(unitId: Int): String =
    posRings.getOrElse(unitId, mutable.Queue.empty).map(p =>
      f"f${p._1} [${p._2}, ${p._3}]").mkString("; ")

  private def trackOrders(unit: UnitInfo): Unit = {
    push(orderRings, unit.id, (With.frame, unit.order))
    // First ordered volley (owner order): the first AttackUnit issue is
    // the firing line's birthday - the LineGap ledger reads mean and
    // deviation off it, so the batch judges ranks on one number.
    if (unit.order == ProxyBwapi.Orders.AttackUnit) LineGap.noteFirstShot()
    // Hit timing (owner order, 1v1 bar): every HP drop with its frame,
    // so hits land on the timeline next to orders and chains instead
    // of hiding in an end-of-game total. Watched hulls only, deaths
    // are rare, and the audit tool reads these lines back.
    val hp = unit.totalHealth
    lastHp.get(unit.id).foreach(prev => if (hp < prev)
      With.logger.debug(s"HIT $unit -${prev - hp} at $hp f${With.frame}"))
    lastHp(unit.id) = hp
    if (With.frame % posEveryFrames == 0 || ! posRings.contains(unit.id)) {
      val ring = posRings.getOrElseUpdate(unit.id, new mutable.Queue[(Int, Int, Int)]())
      ring.enqueue((With.frame, unit.pixel.x, unit.pixel.y))
      while (ring.size > posDepth) ring.dequeue()
    }
  }

  private def push(rings: mutable.HashMap[Int, mutable.Queue[(Int, String)]], unitId: Int, entry: (Int, String)): Unit = {
    val ring = rings.getOrElseUpdate(unitId, new mutable.Queue[(Int, String)]())
    if (ring.lastOption.exists(_._2 == entry._2)) return

    ring.enqueue(entry)
    while (ring.size > depth) ring.dequeue()
  }
}
