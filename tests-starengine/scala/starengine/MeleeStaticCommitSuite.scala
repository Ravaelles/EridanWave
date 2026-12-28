package starengine

import Micro.Actions.Combat.Decisionmaking.FightOrFlee
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Melee static-commit (owner order 2026-12-24): melee warriors
 * inside 2.5 edge tiles of an enemy defensive building fight to
 * the death instead of approach/retreat oscillation at the
 * static's range edge (trace f13898-13956: Engage/Approach <->
 * Retreat every few frames).
 *
 * The pilot mirrors the shipped verdict shape stripped to the
 * duel: committed hulls (shipped staticCommitApplies kernel on
 * edge distance) chase the sunken and stay on it; the pre-fix
 * control is the judgment shape (a static that can already hit
 * the hull wins the verdict - step back out of its range), which
 * oscillates at the range edge and never lands a swing.
 */
class MeleeStaticCommitSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Static.name) }

  private val sunkenAt = (320.0, 0.0)

  private class CommitPilot(committed: Boolean) extends Pilot {
    var retreats: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val sunken = world.foes.head
      val edgeTiles = (me.dist(sunken) - sunken.kind.dimensionMax - me.kind.dimensionMax) / 32.0
      if (committed && FightOrFlee.staticCommitApplies(isMeleeWarrior = true, nearestStaticTiles = edgeTiles, totalHp = me.hp.toInt)) {

        return Chase(sunken)
      }

      if (me.dist(sunken) <= sunken.rangeAgainst(me)) {
        retreats += 1

        return MoveTo(sunkenAt._1 + 400.0, 0.0)
      }

      Chase(sunken)
    }
  }

  private def run(committed: Boolean): (Seq[Body], Body, Int) = {
    // Crippled hulls at the suicide ceiling: the shipped kernel
    // only binds hulls at or below suicideMaxTotalHp (the HP gate
    // landed after this suite was written and left it uncompilable
    // - pilot now mirrors the current seam faithfully).
    val zealots = Seq(-79.0, 0.0, 79.0).map(dx => new Body(Protoss.Zealot, sunkenAt._1 + dx, 0.0, FightOrFlee.suicideMaxTotalHp.toDouble))
    val sunken = new Body(Zerg.SunkenColony, sunkenAt._1, sunkenAt._2, Zerg.SunkenColony.maxTotalHealth)
    sunken.passive = true
    val pilots: Map[Body, Pilot] = zealots.map(z => z -> new CommitPilot(committed)).toMap + (sunken -> new Pilots.Hold)
    val world = new World(zealots, Seq(sunken), pilots, Seq.empty)
    while (world.frame < 3000 && sunken.alive) world.step()
    val retreats = pilots.values.collect { case p: CommitPilot => p.retreats }.sum
    (zealots, sunken, retreats)
  }

  test("committed melee hulls kill the static instead of oscillating at its range edge") {
    val (treated, sunken, _) = run(committed = true)
    val (control, controlSunken, controlRetreats) = run(committed = false)
    println(s"DIAG treatment sunkenHp=${sunken.hp.toInt} zealotsAlive=${treated.count(_.alive)} control sunkenHp=${controlSunken.hp.toInt} retreats=$controlRetreats")
    assert( ! sunken.alive, "committed zealots never killed the sunken colony")
    assert(controlSunken.alive, "the judgment control killed the sunken anyway - the scenario does not discriminate")
    assert(controlRetreats > 0, "the judgment control never retreated - the scenario does not discriminate")
  }
}
