package starengine

import Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Volley timing vs slow closers (owner order, 1Drag_v_1Zeal 1v1):
 * every other volley lands perfect while the rushed ones fire the
 * instant the gun loads, then the chaser closes during our cooldown
 * and swings for free. A slow chaser cannot punish a wait, so the
 * firing solution is synchronized with its arrival instead of spent
 * the moment it is ready: the duel keeps a floor under the gap that
 * the cooldown fills - loading coincides with the foe at the hold
 * radius instead of wherever the last kite ended. ASAP fires the
 * moment it can (floor zero); DELAY holds a 1.5-tile floor. Cooling
 * frames back off identically in both pilots and loaded frames hold
 * in both - only the floor differs, so only it can move the numbers.
 * Fast chasers stay out of scope on purpose: the engine has no map
 * edges for them to pin us on, so waiting flatters itself there -
 * the production gate stays slow-only per owner order, and ladder
 * plus UMS judge the fast side.
 */
class VolleyTimingDoctrineSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name + StarEngineTags.Pressure.name + StarEngineTags.PvP.name) }

  private val StartTiles = 3.0
  private val Ticks = 400
  private val HoldTiles = 1.5

  private class DuelPilot(floorTiles: Double) extends Pilot {
    var holds = 0
    var backs = 0
    var chases = 0

    override def direct(me: Body, world: World): Directive = {
      val foe = world.foes.filter(_.alive).sortBy(me.dist).headOption.getOrElse(return Hold)
      val hittable = me.canHit(foe) && me.dist(foe) <= me.rangeAgainst(foe)
      if (VolleyHold.shouldVolley(retreating = false, me.cooldownLeft, hittable)) {
        holds += 1
        Hold
      } else {
        val floorPx = floorTiles * 32.0 + math.max(0, me.cooldownLeft) * foe.speed
        if (me.dist(foe) < floorPx) {
          backs += 1
          val dx = me.x - foe.x
          val dy = me.y - foe.y
          val d = math.hypot(dx, dy)
          if (d > 0) MoveTo(me.x + dx / d * me.speed, me.y + dy / d * me.speed) else Hold
        } else {
          chases += 1
          Hold
        }
      }
    }
  }

  /** Full-speed close: upgraded closers run the shipped kind speed. */
  private class FullChase(enemiesOf: World => Seq[Body]) extends Pilot {
    override def direct(me: Body, world: World): Directive =
      world.nearestFoeOf(me, enemiesOf(world), (_, _) => true).map(Chase).getOrElse(Hold)
  }

  private case class Outcome(
    hitsTaken: Double,
    dealt: Double,
    ticks: Int,
    kills: Int,
    minGapPx: Double,
    holds: Int,
    backs: Int,
    foeAlive: Boolean)

  private def duel(oursP: Body => Pilot, foeBodies: () => Seq[Body], foePilot: Body => Pilot): Outcome = {
    val dragoon = new Body(Protoss.Dragoon, 600.0, 900.0, Protoss.Dragoon.maxTotalHealth)
    dragoon.cooldownLeft = 0
    val foes = foeBodies()
    val pilot = oursP(dragoon)
    val pilots: Map[Body, Pilot] = Map(dragoon -> pilot) ++ foes.map(f => f -> foePilot(f))
    val world = new World(Seq(dragoon), foes, pilots, Seq.empty)
    val foeMax = foes.map(_.hp).sum
    val ownMax = dragoon.hp
    var f = 0
    var minGap = Double.PositiveInfinity
    while (f < Ticks && foes.exists(_.alive) && dragoon.alive) {
      world.step()
      f += 1
      foes.filter(_.alive).foreach(e => minGap = math.min(minGap, dragoon.dist(e)))
    }
    val (holds, backs) = pilot match {
      case p: DuelPilot => (p.holds, p.backs)
      case _            => (0, 0)
    }
    Outcome(ownMax - dragoon.hp, foeMax - foes.map(_.hp).sum, f, foes.count(! _.alive), minGap, holds, backs, foes.exists(_.alive))
  }

  private def slowlot(): Seq[Body] =
    Seq(new Body(Protoss.Zealot, 600.0, 900.0 - StartTiles * 32.0, Protoss.Zealot.maxTotalHealth))

  private def slowLings(): Seq[Body] =
    (0 until 2).map(i =>
      new Body(Zerg.Zergling, 600.0 + (i - 0.5) * 40.0, 900.0 - StartTiles * 32.0, Zerg.Zergling.maxTotalHealth))

  private def report(tag: String, asap: Outcome, delay: Outcome): Unit = {
    println(s"DIAG $tag asap hits=${asap.hitsTaken.toInt} dealt=${asap.dealt.toInt} ticks=${asap.ticks} minGap=${asap.minGapPx.toInt} holds=${asap.holds} backs=${asap.backs} foeAlive=${asap.foeAlive}")
    println(s"DIAG $tag delay hits=${delay.hitsTaken.toInt} dealt=${delay.dealt.toInt} ticks=${delay.ticks} minGap=${delay.minGapPx.toInt} holds=${delay.holds} backs=${delay.backs} foeAlive=${delay.foeAlive}")
  }

  test("delaying the volley until close beats rushing it against a slow lot") {
    println(s"DIAG speeds dragoon=${Protoss.Dragoon.topSpeed} zealot=${Protoss.Zealot.topSpeed} ling=${Zerg.Zergling.topSpeed}")
    val asap = duel(_ => new DuelPilot(floorTiles = 0.0), slowlot, _ => new FullChase(w => w.ours))
    val delay = duel(_ => new DuelPilot(floorTiles = HoldTiles), slowlot, _ => new FullChase(w => w.ours))
    report("slowlot", asap, delay)
    assert(delay.hitsTaken < asap.hitsTaken, "holding for the close volley donated more hits than rushing it")
  }

  test("delaying the volley until close beats rushing it against slow lings") {
    val asap = duel(_ => new DuelPilot(floorTiles = 0.0), slowLings, _ => new FullChase(w => w.ours))
    val delay = duel(_ => new DuelPilot(floorTiles = HoldTiles), slowLings, _ => new FullChase(w => w.ours))
    report("slowling", asap, delay)
    assert(delay.hitsTaken < asap.hitsTaken, "holding for the close volley donated more hits than rushing it")
  }

  test("the hold radius sweeps hits against a slow lot") {
    // Owner order (tune the arm): the floor is the whole doctrine, so
    // pin its curve before production grows a matching knob - bigger
    // floors must not buy hits, and the knee sets the shipped value.
    for (floor <- Seq(0.0, 1.0, 1.5, 2.0, 2.5)) {
      val outcome = duel(_ => new DuelPilot(floorTiles = floor), slowlot, _ => new FullChase(w => w.ours))
      println(s"DIAG sweep floor=$floor hits=${outcome.hitsTaken.toInt} dealt=${outcome.dealt.toInt} ticks=${outcome.ticks} minGap=${outcome.minGapPx.toInt}")
      assert(outcome.dealt == 160, s"floor $floor sacrificed the kill")
    }
  }
}
