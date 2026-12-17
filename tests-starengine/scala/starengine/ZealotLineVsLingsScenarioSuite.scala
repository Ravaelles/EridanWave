package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Line-vs-line geometry (owner order): both armies spawn as
 * vertical lines (constant X, spread along Y) facing each other
 * across the middle - ours from the west, lings from the east.
 * Each hull marches to the contact line holding its own Y slot,
 * then fights whatever reaches it. The point is readability:
 * snapshots print every zealot's coordinates every 200 frames,
 * so formation-keeping, spreading and straying read straight
 * off the numbers instead of being inferred from outcomes.
 * Speeds, reaches and damage are the real UnitType numbers.
 */
class ZealotLineVsLingsScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Formation.name) }

  private class LinePilot(contactX: Double, slotY: Double, enemiesOf: World => Seq[Body]) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      // Commit on sight (production duel shape): a foe inside
      // sight is chased and fought; past sight the slot march
      // owns the feet. Offset lanes therefore still engage.
      enemiesOf(world).filter(_.alive).sortBy(me.dist).headOption
        .filter(f => me.dist(f) <= me.kind.sightPixels.toDouble) match {
        case Some(target) => Chase(target)
        case None         => MoveTo(contactX, slotY)
      }
    }
  }

  private def snapshot(label: String, frame: Int, zealots: Seq[Body], lingsAlive: Int): Unit = {
    val sorted = zealots.filter(_.alive).sortBy(_.y)
    val cells = sorted.map(z => s"(${z.x.toInt},${z.y.toInt},${z.hp.toInt})").mkString(" ")
    val spread = if (sorted.size >= 2) (sorted.last.y - sorted.head.y).toInt else 0
    println(s"DIAG $label f=$frame zealotsLeft=${sorted.size} lingsLeft=$lingsAlive spreadY=$spread $cells")
  }

  test("seven zealots hold their Y line into twelve lings and break the flood on the line") {
    val ourYs = Seq(-300.0, -200.0, -100.0, 0.0, 100.0, 200.0, 300.0)
    val zealots = ourYs.map(y => new Body(Protoss.Zealot, -400.0, y, Protoss.Zealot.maxTotalHealth))
    val lingYs = (-330.0 to 330.0 by 60.0)
    val lings = lingYs.map(y => new Body(Zerg.Zergling, 400.0, y, Zerg.Zergling.maxTotalHealth))
    val pilots: Map[Body, Pilot] =
      zealots.zip(ourYs).map { case (z, y) => z -> new LinePilot(0.0, y, w => w.foes) }.toMap ++
      lings.zip(lingYs).map { case (l, y) => l -> new LinePilot(0.0, y, w => w.ours) }.toMap
    val world = new World(zealots, lings, pilots, Seq.empty)

    val initialSpread = ourYs.max - ourYs.min
    var contactSpread = Double.NaN
    var f = 0
    while (f < 4000 && lings.exists(_.alive) && zealots.exists(_.alive)) {
      world.step()
      f += 1
      if (contactSpread.isNaN) {
        val contact = zealots.filter(_.alive).exists(z => lings.exists(l => l.alive && z.dist(l) <= z.kind.sightPixels.toDouble))
        if (contact) {
          val ys = zealots.filter(_.alive).map(_.y)
          contactSpread = ys.max - ys.min
        }
      }
      if (f % 50 == 0) snapshot("line", f, zealots, lings.count(_.alive))
    }
    snapshot("final", f, zealots, lings.count(_.alive))
    println(s"DIAG contactSpreadY=${contactSpread.toInt} initialSpreadY=${initialSpread.toInt}")

    assert(! contactSpread.isNaN, "the lines never made contact")
    assert(contactSpread <= initialSpread + 96.0, "the line broke apart before contact instead of advancing as one")
    assert(lings.count(_.alive) < zealots.count(_.alive), "the flood was not broken by the held line")
    assert(zealots.count(_.alive) >= 3, "the line traded itself away instead of breaking the flood")
  }
}
