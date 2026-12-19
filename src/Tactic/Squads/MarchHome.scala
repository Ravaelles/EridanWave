package Tactic.Squads

import Information.Battles.ArmyStrength
import Information.Geography.Chokes
import Lifecycle.With
import Mathematics.Maff
import Mathematics.Points.Pixel
import Micro.Formation.{FormationStyleDisengage, FormationStyleGuard}
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Decisions.{NaturalChokeRetreat, RetreatModes, RetreatVerdict, WithdrawAnchor}
import Utilities.?


/**
 * March home (owner order): where a withdrawing hull walks - its slot,
 * an override, or the ground the line can hold. One home for the
 * retreating march and the terminus that names it, so the walk never
 * disagrees with the vote that sent it home. MarchOrders owns the
 * verdict, this owns the destination (DIP).
 */
object MarchHome {

  private[Squads] def getReturn(unit: FriendlyUnitInfo, squad: Squad, defaultReturn: Option[Pixel] = None): Pixel = {
    // Formation ban under retreat (owner order, BetaStar
    // f16582): the Guard/Disengage slot serves as the return
    // destination only off-retreat - while retreating, the walk
    // goes to the choke chain or the medoid, never a slot the
    // flee already overwrote.
    val retreatingNow = RetreatVerdict.heldArmy(With.frame) ||
      RetreatVerdict.held(unit.id, With.frame) || unit.agent.combat.techniqueRetreating
    val slotReturn =
      if (RetreatVerdict.blocksFormation(retreatingNow)) None
      else squad.formations
        .find(f => f.style == FormationStyleGuard || f.style == FormationStyleDisengage)
        .filter(_.placements.contains(unit))
        .map(_.placements(unit))

    slotReturn
    // Retreat continuation home (owner order, BetaStar flap): far from
    // home and locally outgunned the hull walks the main, never a
    // forward slot or the fight it just left - the turn re-contacts and
    // re-arms the retreat every few frames. Weak PvZ handfuls keep the
    // natural receive below instead: the choke is the plan, not the flap.
    .orElse(continuationMain(unit))
    .orElse(defaultReturn)
    // No slot and no override: the middle choke anchors the withdrawal
    // instead of bleeding home through the open map - the choke narrows
    // what can chase, and the march back out is short. Home when the
    // choke is unknown or the ground path there does not exist.
    .getOrElse(withdrawAnchor(unit, squad))
  }

  private def continuationMain(unit: FriendlyUnitInfo): Option[Pixel] =
    if (Tactic.Squads.Decisions.RetreatVerdict.heldArmy(With.frame) &&
      Tactic.Squads.Decisions.RetreatHome.continuationHolds(unit) && ! weakPvZRetreat(unit))
      Information.Geography.Bases.main.map(_.heart.center.walkablePixel)
        // Never a forced march through the enemy (owner order): the road
        // home must read clear of ground range all the way - a hull cut
        // off from its main keeps the old receive instead of walking into
        // the guns it just fled.
        .filter(home => roadHomeClear(unit, home))
    else None

  private def roadHomeClear(unit: FriendlyUnitInfo, home: Pixel): Boolean =
    Mathematics.Shapes.Ray(unit.pixel, home).forall(_.tile.enemyRangeGround <= 0)

  private def weakPvZRetreat(unit: FriendlyUnitInfo): Boolean =
    ! With.umsMode && Tactic.Squads.Decisions.NaturalChokeRetreat.shouldRetreat(
      With.enemies.exists(_.isZerg),
      With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
      Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits),
      Maff.minBy(With.units.enemy.view.filter(e =>
        e.alive && e.likelyStillThere && e.unitClass.canAttack(unit)))(_.pixelDistanceCenter(unit.pixel))
        .map(e => unit.pixelDistanceCenter(e.pixel) * Maff.inv32).getOrElse(Double.PositiveInfinity))

  private def withdrawAnchor(unit: FriendlyUnitInfo, squad: Squad): Pixel = {
    val home = squad.homeConsensus
    // Fallback chain (owner order): middle choke, then the natural,
    // then home - an anchor the road there cannot reach is skipped,
    // never walked into. PvZ handfuls lead with the natural instead:
    // below ten hulls and two hundred skim the line receives the wave
    // at the wall instead of bleeding home through the open map -
    // or worse, trickling out to meet it past the middle. Same gate
    // the verdict arms read, so the vote and the feet never disagree.
    // Ladder homes only (see the verdict gates above).
    val weakPvZ = weakPvZRetreat(unit)
    val middle = Chokes.middleChoke.map(_.pixelCenter)
    val natural = Chokes.naturalChoke.map(_.pixelCenter)
    def reaches(point: Option[Pixel]): Boolean =
      point.exists(c => With.paths.groundPathExists(unit.tile, c.tile))
    def row(point: Option[Pixel]): (Option[(Double, Double)], Boolean) =
      (point.map(c => (c.x.toDouble, c.y.toDouble)), reaches(point))
    // Retreat mode (owner order): FAST runs the full chain home
    // at once; CAUTIOUS (slow precious aboard) waits at each
    // anchor - the wait is the pace cap. Weak PvZ keeps its
    // natural-first receive above both.
    val chain =
      if (weakPvZ) Seq(row(natural), row(middle))
      else if (squad.retreatMode.contains(RetreatModes.Fast)) Seq(row(Some(home)), row(middle), row(natural))
      else Seq(row(middle), row(natural))

    val (ax, ay) = WithdrawAnchor.anchor((home.x.toDouble, home.y.toDouble), chain)
    new Pixel(ax.toInt, ay.toInt).walkablePixel
  }
}
