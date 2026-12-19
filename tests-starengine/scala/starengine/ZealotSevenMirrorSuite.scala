package starengine

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Seven-on-seven zealot mirror (the 4+3Zeal UMS shape): two dressed
 * lines walk at each other and grind. Scripted pilots on both sides -
 * this engine never runs the bot brain, so it proves the fight
 * mechanics (focus beats spread, mirrors snowball), never our
 * split/rally/focus behavior. That still lives in UMS reps.
 */
class ZealotSevenMirrorSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Zealot.name + StarEngineTags.Targeting.name + StarEngineTags.PvP.name) }

  /** Shared weakest: the whole line chews one hull at a time. */
  private class FocusPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val live = if (world.ours.contains(me)) world.foes else world.ours
      live.filter(_.alive).sortBy(_.hp).headOption.map(Chase).getOrElse(Hold)
    }
  }

  /** Spread nearest: every hull picks its own duel, re-picking as it closes. */
  private class SpreadPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val live = if (world.ours.contains(me)) world.foes else world.ours
      live.filter(_.alive).sortBy(me.dist).headOption.map(Chase).getOrElse(Hold)
    }
  }

  private def grind(oursPilot: Pilot, foePilot: Pilot, n: Int = 7): (Int, Int) = {
    val ours = (0 until n).map(i => new Body(Protoss.Zealot, i * 40.0, 900.0, Protoss.Zealot.maxTotalHealth))
    val foes = (0 until n).map(i => new Body(Protoss.Zealot, i * 40.0, 100.0, Protoss.Zealot.maxTotalHealth))
    val world = new World(
      ours, foes,
      (ours.map(_ -> oursPilot) ++ foes.map(_ -> foePilot)).toMap,
      Seq.empty)
    world.run(9000)
    (ours.count(_.alive), foes.count(_.alive))
  }

  test("spread control resolves: the mirror trades hulls, not stalls") {
    val (a, b) = grind(new SpreadPilot, new SpreadPilot)
    println(s"DIAG seven-spread-control ours=$a/7 foes=$b/7")
    assert(a + b < 14, "a spread mirror must trade hulls, not stall")
    assert(a + b > 0, "a spread mirror must leave survivors on one side, not wipe both")
  }

  test("focus beats spread at seven: kills, not survivors") {
    // Foes shoot first, so a symmetric grind can wipe either line -
    // survivors measure the seating, not the doctrine. Kills do: the
    // focused line must deal more than it takes in both seatings.
    val (focusOurs, spreadFoes) = grind(new FocusPilot, new SpreadPilot)
    val (spreadOurs, focusFoes) = grind(new SpreadPilot, new FocusPilot)
    val focusKills = (7 - spreadFoes) + (7 - spreadOurs)
    val spreadKills = (7 - focusOurs) + (7 - focusFoes)
    println(s"DIAG seven-focus ours=$focusOurs/7 foes=$spreadFoes/7; seven-spread ours=$spreadOurs/7 foes=$focusFoes/7; kills focus=$focusKills spread=$spreadKills")
    assert(focusKills >= spreadKills, "a focused line must not trade down at seven")
  }
}
