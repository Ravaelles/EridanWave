package starengine

import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Abuse volleys first (owner order): a loaded gun with something
 * hittable shoots instead of retreating to spacing - the poke's
 * retreat-check runs every frame, so spacing footwork walks a won
 * trade out of its own range and the volleys never land. Old-order
 * pilot mirrors the shipped retreat-first sequence with a fixed 48px
 * space (live spacing runs 16-80px by threat, same shape); new-order
 * pilot volleys loaded hittable guns first like production. The live
 * half of the disease (order churn restarting the fire animation) is
 * invisible to the engine by construction - move and shoot are
 * separate phases here - so this pins the ground yielded: the old
 * hull walks a planted kill out of range, the new one stands and
 * finishes it.
 */
class AbuseVolleySuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Hydra.name) }

  private val tiles = 32.0

  /** Retreat-first (yesterday's order): spacing before volleys. */
  private class OldAbusePilot(spacePx: Double = 48.0) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foe = world.foes.filter(_.alive).sortBy(me.dist).headOption
      if (foe.isEmpty) return Hold

      val f = foe.get
      val gapPx = me.dist(f) - me.rangeAgainst(f)
      if (gapPx < spacePx) {
        val dx = me.x - f.x
        val dy = me.y - f.y
        val d = Math.sqrt(dx * dx + dy * dy)
        if (d > 0) MoveTo(me.x + dx / d * 128.0, me.y + dy / d * 128.0) else Hold
      } else if (me.cooldownLeft <= 0 && gapPx <= 0) Hold
      else Chase(f)
    }
  }

  /** Volley-first (today's order): loaded guns walk to their volley and plant. */
  private class NewAbusePilot(spacePx: Double = 48.0) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foe = world.foes.filter(_.alive).sortBy(me.dist).headOption
      if (foe.isEmpty) return Hold

      val f = foe.get
      val gapPx = me.dist(f) - me.rangeAgainst(f)
      if (me.cooldownLeft <= 0) {
        if (gapPx <= 0) {
          return Hold
        }

        return Chase(f)
      }

      if (gapPx < spacePx) {
        val dx = me.x - f.x
        val dy = me.y - f.y
        val d = Math.sqrt(dx * dx + dy * dy)
        if (d > 0) MoveTo(me.x + dx / d * 128.0, me.y + dy / d * 128.0) else Hold
      } else Hold
    }
  }

  private def standingDuel(pilot: Pilot, frames: Int = 1200): (Body, Body, Int) = {
    val goon = new Body(Protoss.Dragoon, 0.0, 500.0, Protoss.Dragoon.maxTotalHealth)
    val hydra = new Body(Zerg.Hydralisk, 3.5 * tiles, 500.0, Zerg.Hydralisk.maxTotalHealth)
    hydra.passive = true
    val world = new World(Seq(goon), Seq(hydra), Map(goon -> pilot, hydra -> new Pilots.Hold), Seq.empty)
    var f = 0
    while (f < frames && goon.alive && hydra.alive) {
      world.step()
      f = world.frame
    }

    (goon, hydra, f)
  }

  test("retreat-first walks a planted kill out of range (the reported disease)") {
    val (goon, hydra, frames) = standingDuel(new OldAbusePilot)
    println(f"DIAG old foeHp=${hydra.hp}%.0f/${hydra.maxHp}%.0f oursX=${goon.x}%.0f frames=$frames")
    assert(hydra.alive, "retreat-first must strand the planted hydra instead of finishing it")
    assert(goon.x < -tiles, "the old hull must yield ground it owned - the walk is the donation")
  }

  test("volley-first plants and kills instead of yielding") {
    val (goon, hydra, frames) = standingDuel(new NewAbusePilot)
    println(f"DIAG new foeHp=${hydra.hp}%.0f/${hydra.maxHp}%.0f oursX=${goon.x}%.0f frames=$frames")
    assert( ! hydra.alive, "volley-first must delete the planted hydra instead of dancing with it")
    assert(goon.x > -tiles, "planting the won trade must not donate the hull's ground")
  }
}
