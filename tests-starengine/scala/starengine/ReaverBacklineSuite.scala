package starengine

import Micro.Actions.Combat.Decisionmaking.FightOrFlee
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Reaver backline (owner order 2026-12-24): a Reaver trailing the
 * squad centroid - healthy shields, scarab essentially ready -
 * keeps shelling instead of taking the retreat order that drags
 * the whole pack backward. The pilot mirrors the FightOrFlee
 * verdict on the shipped reaverBacklineApplies kernel (distances
 * center-based tiles on this open field, enemy main far east);
 * the control is the retreat mirror (potshot, then step home).
 */
class ReaverBacklineSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Reaver.name + StarEngineTags.Retreat.name) }

  private val enemyBase = (4000.0, 0.0)

  private class BacklinePilot(holdEnabled: Boolean) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val target = world.foes.view.filter(_.alive).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
      target match {
        case None => Hold
        case Some(foe) =>
          val centroidX = world.ours.view.filter(_.alive).map(_.x).sum / world.ours.count(_.alive)
          val hold = holdEnabled && me.kind == Protoss.Reaver && FightOrFlee.reaverBacklineApplies(
            isReaver = true,
            shieldWound = (me.kind.maxShields - me.shields).toInt,
            cooldownLeft = me.cooldownLeft,
            reaverDistToEnemyBase = math.abs(me.x - enemyBase._1) / 32.0,
            centroidDistToEnemyBase = math.abs(centroidX - enemyBase._1) / 32.0)
          if (hold) {
            if (me.dist(foe) <= me.rangeAgainst(foe)) Hold else Chase(foe)
          } else if (me.cooldownLeft == 0 && me.dist(foe) <= me.rangeAgainst(foe)) {
            Hold // potshot mirror: fire, then step home next frames
          } else {
            MoveTo(-300.0, me.y)
          }
      }
    }
  }

  private class DragoonPilot extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.foes.view.filter(_.alive).reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b) match {
        case Some(foe) => Chase(foe)
        case None      => Hold
      }
  }

  private def run(holdEnabled: Boolean): (Body, Seq[Body], Double) = {
    val reaver = new Body(Protoss.Reaver, 0.0, 0.0, Protoss.Reaver.maxTotalHealth)
    val dragoons = Seq(450.0, 500.0).map(x => new Body(Protoss.Dragoon, x, 0.0, Protoss.Dragoon.maxTotalHealth))
    val vultures = Seq(550.0, 620.0).map(x => new Body(Terran.Vulture, x, 0.0, Terran.Vulture.maxTotalHealth))
    vultures.foreach(_.passive = true)
    val ours = Seq(reaver) ++ dragoons
    val world = new World(ours, vultures,
      Map(reaver -> new BacklinePilot(holdEnabled)) ++ dragoons.map(d => d -> new DragoonPilot()).toMap ++ vultures.map(v => v -> new Pilots.Hold).toMap,
      Seq.empty)
    world.splitShields = true
    var maxWest = 0.0
    while (world.frame < 2000 && vultures.exists(_.alive)) {
      world.step()
      maxWest = math.max(maxWest, 0.0 - reaver.x)
    }
    (reaver, vultures, maxWest)
  }

  test("a backline reaver keeps shelling instead of retreating out of the fight") {
    val (reaver, vultures, west) = run(holdEnabled = true)
    val (_, _, controlWest) = run(holdEnabled = false)
    println(s"DIAG hold: vulturesAlive=${vultures.count(_.alive)} maxWest=${west.toInt}px reaverAlive=${reaver.alive} controlWest=${controlWest.toInt}px")
    assert(vultures.forall(! _.alive), "the backline reaver never helped kill the vultures")
    assert(west < 64.0, "the backline reaver retreated anyway")
    assert(controlWest > 96.0, "the retreat control never withdrew - the scenario does not discriminate")
  }
}
