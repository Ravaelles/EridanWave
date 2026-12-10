package Macro.Actions

import Gameplans.Protoss.PvP.DragoonsBeforeReavers
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitClasses.UnitClass
import Strategery.StrategyToggles

/**
 * Production policy sink (one home for "may this be requested at all"):
 * every production request flows through `once`/`pump`/`get`, and each
 * consults the fold below before reaching the scheduler - so a gate
 * cannot be bypassed by a sibling production path the way the first-
 * Reaver gate was. Veto by *what*, not by *who*: rules key on the
 * produced class, never on the requesting gameplan. How many, in what
 * order, and when to cancel stay with the owners; the sink only gates
 * new requests, never kills in-flight ones.
 *
 * Registered rules (one per commit, each with its suite):
 * - backbone before the first Reaver hull or Bay (PvP only).
 * - at most two Reavers at once vs Zerg (PvZ only).
 * - young Templar waits for the dragoon line (all matchups).
 * - the battery never outnumbers its dragoon escort (all matchups).
 * - absolute Templar cap (all matchups).
 * The Shuttle veto keeps its own lines until it migrates in as the
 * second rule; committed play (hulls already out) always flows.
 */
object ProductionPolicy {

  /** A veto carries its reason: the enum is the probe taxonomy. */
  sealed trait Veto {
    def label: String
  }

  /** First Reaver waits for the backbone - count and bar travel along. */
  final case class BackboneFirst(dragoons: Int, need: Int) extends Veto {
    override def label: String = s"dragoons $dragoons < $need"
  }

  /** Reaver track switched off for testing - toggle, not economy. */
  final case class ProductionDisabled(what: String) extends Veto {
    override def label: String = s"disabled: $what"
  }

  /** First Templar waits for the dragoon escort - count and bar travel along. */
  final case class TemplarNeedsDragoons(dragoons: Int, need: Int) extends Veto {
    override def label: String = s"dragoons $dragoons < $need"
  }

  /** The battery never outnumbers its escort: Templars cast over dragoons, never alone. */
  final case class TemplarOutnumbersDragoons(templars: Int, dragoons: Int) extends Veto {
    override def label: String = s"templars $templars > $dragoons dragoons"
  }

  /** Absolute battery cap, however deep the escort. */
  final case class TemplarCapped(count: Int, max: Int) extends Veto {
    override def label: String = s"templars $count >= $max"
  }

  /** Game-read facts the fold decides on; the seam gathers them. */
  final case class Facts(
    dragoons: Int,
    enemyIsProtoss: Boolean,
    enemyCannonKnown: Boolean,
    haveReaver: Boolean,
    haveBay: Boolean,
    templars: Int = 0,
    enemyIsZerg: Boolean = false,
    reavers: Int = 0)

  /**
   * Veto for a requested class (pure fold for the suite): unregistered
   * classes always flow; the first Reaver hull or Bay in a mirror waits
   * for the dragoon backbone or a scouted Cannon, committed play
   * (hulls or a Bay already out) excepted.
   */
  /** A rule answers one veto question; the fold owns the order. */
  private type Rule = (UnitClass, Facts) => Option[Veto]

  /**
   * Testing switches shadow-ban the whole Reaver track in a mirror;
   * committed play still flows. Absolute: runs before every gate.
   */
  private val toggleRule: Rule = { (unit, facts) =>
    if ((unit == Protoss.Reaver || unit == Protoss.RoboticsSupportBay)
      && ! facts.haveReaver && ! facts.haveBay
      && ! StrategyToggles.reaverProductionEnabled)
      Some(ProductionDisabled("reaver production"))
    else None
  }

  /** First hull waits for the backbone, committed play excepted. */
  private val backboneRule: Rule = { (unit, facts) =>
    if (unit != Protoss.Reaver && unit != Protoss.RoboticsSupportBay) None
    else if (facts.haveReaver || facts.haveBay) None
    else if ( ! DragoonsBeforeReavers.allowReavers(facts.dragoons, facts.enemyCannonKnown))
      Some(BackboneFirst(facts.dragoons, DragoonsBeforeReavers.minDragoons))
    else None
  }

  /**
   * Registered rules, first claim wins: adding a track appends a rule,
   * never edits the fold (Shuttle veto migrates in as rule #2).
   */
  private val rules: Seq[Rule] = Seq(toggleRule, backboneRule)

  /** Young Templar waits for the dragoon line (owner order): no
    * Templar leaves the Gate before ten Dragoons stand - the battery
    * casts over an escort, never alone. All matchups, no committed
    * exception: the line comes first, however early the Archives. */
  val minDragoonsForTemplar: Int = 10

  /** Absolute battery cap (owner order): however deep the escort,
    * thirteen Templars is the whole storm battery, never more. */
  val maxTemplars: Int = 13

  /** Deathball cap vs Zerg (owner order): at most two Reavers at once -
    * the ferry multiplies shells, not hulls. Losses re-open the gate,
    * like every count gate. PvZ only: other matchups keep their tracks. */
  val maxReaversVsZerg: Int = 2

  /** Too many Reavers against Zerg: the ferry, not a third hull. */
  final case class ReaverCappedVsZerg(reavers: Int, max: Int) extends Veto {
    override def label: String = s"reavers $reavers >= $max vs Zerg"
  }

  private val templarFloorRule: Rule = { (unit, facts) =>
    if (unit != Protoss.HighTemplar) None
    else if (facts.dragoons >= minDragoonsForTemplar) None
    else Some(TemplarNeedsDragoons(facts.dragoons, minDragoonsForTemplar))
  }

  private val templarRatioRule: Rule = { (unit, facts) =>
    if (unit != Protoss.HighTemplar) None
    else if (facts.templars <= facts.dragoons) None
    else Some(TemplarOutnumbersDragoons(facts.templars, facts.dragoons))
  }

  private val templarCapRule: Rule = { (unit, facts) =>
    if (unit != Protoss.HighTemplar) None
    else if (facts.templars < maxTemplars) None
    else Some(TemplarCapped(facts.templars, maxTemplars))
  }

  /** Templar battery rules, all matchups: the escort question is the
    * same against every race, so these run before the mirror-only
    * fold below. */
  private val templarRules: Seq[Rule] = Seq(templarCapRule, templarFloorRule, templarRatioRule)

  private val reaverPvZCapRule: Rule = { (unit, facts) =>
    if (unit != Protoss.Reaver) None
    else if ( ! facts.enemyIsZerg) None
    else if (facts.reavers < maxReaversVsZerg) None
    else Some(ReaverCappedVsZerg(facts.reavers, maxReaversVsZerg))
  }

  def veto(unit: UnitClass, facts: Facts): Option[Veto] =
    templarRules.view.flatMap(_(unit, facts)).headOption.orElse(
      reaverPvZCapRule(unit, facts)).orElse(
      if ( ! facts.enemyIsProtoss) None
      else rules.view.flatMap(_(unit, facts)).headOption)
}
