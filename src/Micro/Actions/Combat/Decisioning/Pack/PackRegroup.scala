package Micro.Actions.Combat.Decisioning.Pack

import Lifecycle.With
import Mathematics.Maff
import Micro.Actions.BehaviorContract
import Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles
import Micro.Agency.Commander
import ProxyBwapi.Races.Protoss
import ProxyBwapi.UnitInfo.FriendlyUnitInfo

/**
 * Zealot pack regroup (owner order): a lone hull of a small
 * zealots-only force returns to the centroid instead of approaching
 * alone - unless the local skim runs two-to-one or better. Feeding
 * piecemeal loses the ball fight before it starts. Already fighting
 * hulls never regroup out, and a mutual approach never regroups home:
 * the duel owns those frames. CombatManeuvers walks the answer;
 * this seam owns the read (DIP).
 */
object PackRegroup extends BehaviorContract {

  def appliesToUnit(unit: FriendlyUnitInfo): Boolean = Protoss.Zealot(unit)

  def appliesToRaces: Set[bwapi.Race] = Set(bwapi.Race.Protoss)

  def enterCondition(unit: FriendlyUnitInfo): Boolean = appliesToUnit(unit)

  def exitCondition(unit: FriendlyUnitInfo): Boolean = ! enterCondition(unit)

  /** Thin seam: regroups the lone blade, returns whether it moved. */
  def run(unit: FriendlyUnitInfo): Boolean = {
    /**
     * Zealot pack regroup (unit-owned claim): a lone hull of a small
     * zealots-only force returns to the centroid instead of approaching
     * alone - unless the local skim runs two-to-one or better. Feeding
     * piecemeal loses the ball fight before it starts.
     */
    // (was CombatManeuvers.regroupWithPack; the seam owns the read now)
      if ( ! Protoss.Zealot(unit)) return false

      // Already fighting hulls never regroup out: the rule stops lone
      // charges into the fight, and dragging fighters back out reverses
      // it - the duel owns the frame while the gun or the enemy is hot.
      val inContact = unit.matchups.targetsInRange.nonEmpty || unit.matchups.engagedUpon
      // Closing enemies are contact too: a mutual approach is a joined
      // fight, and regrouping home through it feeds the pack piecemeal.
      // A camping enemy still lets the lone hull walk home.
      val enemyClosing = unit.matchups.threats.exists(t =>
        t.unitClass.isWarrior && (t.presumptiveTarget.contains(unit) || t.speedApproaching(unit) > 0))
      if (inContact) return false

      val warriors = With.units.ours.view.filter(u => u.alive && u.unitClass.isWarrior).take(ZealotPack.packSize + 1).toSeq
      if (warriors.size >= ZealotPack.packSize || ! warriors.forall(Protoss.Zealot(_))) return false

      // Anchor on the fighting pack, not the squad: a whole-squad centroid
      // sits wherever the uncommitted mass is and drags the duel home
      // instead of rejoining it. Warriors only - workers do not anchor blades.
      // No fighting mates means no fight to join yet: fall back to the whole
      // pack so lone hulls still group up before contact.
      val mates = unit.squad.map(_.units.filter(u =>
        u.id != unit.id && u.alive && u.unitClass.isWarrior)).getOrElse(Seq.empty)
      val fighting = mates.filter(m =>
        m.matchups.targetsInRange.nonEmpty || m.matchups.engagedUpon)
      val anchor = if (fighting.nonEmpty) fighting else mates
      val centroid = if (anchor.isEmpty) unit.pixel else Maff.centroid(anchor.map(_.pixel))
      val mateTiles = Maff.minBy(With.units.ours.view.filter(o =>
        o.id != unit.id && o.alive && Protoss.Zealot(o)))(_.pixelDistanceEdge(unit.pixel))
        .map(_.pixelDistanceEdge(unit.pixel) * Maff.inv32)
        .getOrElse(Double.PositiveInfinity)
      val (usSkim, foeSkim) = unit.combatForecast
        .map(battle => (battle.us.skimStrengthTotal, battle.enemy.skimStrengthTotal))
        .getOrElse((0.0, 0.0))
      val nearestFoeTiles = Maff.minBy(unit.matchups.threats.view)(_.pixelDistanceEdge(unit.pixel))
        .map(_.pixelDistanceEdge(unit.pixel) * Maff.inv32)
        .getOrElse(Double.PositiveInfinity)
      // Vanguard hold (owner order, 4+3Zeal): a detached blade holds for
      // the pack instead of dueling alone a screen away - the mutual
      // approach is exactly when the vanguard feeds, so the closing veto
      // above is lifted here. Contact still owns the frame (checked
      // above), and a two-to-one skim still walks through.
      val overwhelm = foeSkim > 0 && usSkim / foeSkim >= ZealotPack.overwhelmRatio
      val vanguardProfile = KiteProfiles.forUnit(unit)
      val vanguardHold = ! overwhelm && vanguardProfile.holdsForPack(
        isMelee = true,
        hasPack = mates.nonEmpty,
        nearestMateTiles = mateTiles,
        nearestFoeTiles = nearestFoeTiles)
      if ( ! ZealotPack.shouldRegroup(onlyZealots = true, warriors.size, mateTiles, usSkim, foeSkim, inContact, enemyClosing) && ! vanguardHold) return false

      unit.agent.act("PackRegroup")
      unit.agent.forceTo(centroid)
      Commander.move(unit)

      true
    }
}
