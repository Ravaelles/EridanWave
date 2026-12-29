package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Protoss.Corsair.BeCorsair
import ProxyBwapi.Races.{Protoss, Zerg}
import Tactic.Squads.SquadAcePilots
import org.scalatest.funsuite.AnyFunSuite

/**
 * New Corsair, no prey known (owner order 2026-12-23): a freshly
 * produced Corsair whose only known Overlord is hugged by a Spore
 * Colony must not mill around the map - it flies to an enemy base
 * (its stable per-hull pick, BeCorsair.relocateDest) and harasses
 * the Overlord waiting there. The control mirrors the pre-fix
 * relocation (random offset re-rolled every six-second bucket,
 * the circling the owner reported) and must not finish the job:
 * no mid-flight retargeting, no random walk.
 *
 * The pilot mirrors the production order stripped to the raid:
 * flee (none here) -> hunt pick over known foes -> relocate to
 * the picked enemy base. The known-but-covered Overlord at the
 * enemy main exercises the sporeClear refusal; the expansion
 * Overlord is unseen until the Corsair's own sight stamps it.
 */
class CorsairScoutScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Corsair.name + StarEngineTags.Scout.name) }

  private class RelocatePilot(id: Int, bases: Seq[Pixel], control: Boolean, chilled: Boolean = false) extends Pilot {
    var switches = 0
    var relocates = 0
    private var lastDest: Option[Pixel] = None
    private var lastShotFrame = -100000

    /** Pre-fix relocation: random offset around own pixel, re-rolled per 6s bucket (f/j behavior, kept as control). */
    private def oldOffsetDest(me: Body, fieldFrame: Int): (Double, Double) = {
      val delta = 12 + id % 7
      val bucket = fieldFrame / (24 * 6)
      val span = 2 * delta + 1
      val dx = -delta + ((id * 31 + bucket * 17) % span + span) % span
      val dy = -delta + ((id * 57 + bucket * 29) % span + span) % span
      (me.x + dx * 32.0, me.y + dy * 32.0)
    }

    private def huntPick(me: Body, world: World): Option[Body] = {
      val known = world.knownFoes
      val mutas = known.filter(m => m.alive && m.kind == Zerg.Mutalisk)
      if (me.hp > 42 && mutas.nonEmpty) return Some(mutas.minBy(me.dist))

      if (me.lastDamageFrame >= 0 && world.frame - me.lastDamageFrame <= 3 * 24) return None

      val overlords = known.filter(o => o.alive && o.kind == Zerg.Overlord && {
        val spores = world.foes.view.filter(e => e.alive && e.kind == Zerg.SporeColony)
        val nearest = spores.map(_.dist(o)).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
        BeCorsair.sporeClear(nearest / 32.0)
      })
      overlords.reduceOption((a, b) => if (me.dist(a) <= me.dist(b)) a else b)
    }

    override def direct(me: Body, world: World): Directive = {
      if (me.cooldownLeft > 0) lastShotFrame = world.frame
      huntPick(me, world) match {
        case Some(prey) => return Chase(prey)
        case None       =>
      }

      // Relocate leg mirror: idle (no shot for seven seconds), no air
      // threat inside fourteen tiles, no Overlord inside eighteen -
      // and never under AceChill (shipped huntAllowed kernel): a
      // sheltering wing does not abandon the army for a solo flight
      // to an enemy base.
      val idle = world.frame - lastShotFrame > 7 * 24
      val airNear = world.knownFoes.exists(e => e.alive && e.kind.isFlyer && e.dist(me) <= 14 * 32.0)
      val overlordNear = world.knownFoes.exists(e => e.alive && e.kind == Zerg.Overlord && e.dist(me) <= 18 * 32.0)
      // Activity strings are the shipped kernel's (review fix:
      // the mirror passed "Hunt", which huntAllowed has not
      // accepted since M15 narrowed it to AceHunt/AceExplore -
      // the relocate leg never fired and the suite was red at
      // baseline f87316ad0, verified in a clean worktree).
      val chillBlocked = ! SquadAcePilots.huntAllowed(if (chilled) SquadAcePilots.chillActivity else "AceHunt")
      if (idle && ! airNear && ! overlordNear && ! chillBlocked) {
        val dest = if (control) {
          val (x, y) = oldOffsetDest(me, world.frame)
          Some(Pixel(x.toInt, y.toInt))
        } else {
          BeCorsair.relocateDest(id, bases)
        }
        dest.foreach(d => {
          if (lastDest.exists(_ != d)) switches += 1
          lastDest = Some(d)
          relocates += 1

          return MoveTo(d.x.toDouble, d.y.toDouble)
        })
      }

      Hold
    }
  }

  private def run(control: Boolean, chilled: Boolean = false): (Body, Body, Int, Int) = {
    val corsair = new Body(Protoss.Corsair, 0.0, 0.0, Protoss.Corsair.maxTotalHealth)
    def seeded(b: Body): Body = { b.seenByOpponent = true; b }
    def passive(b: Body): Body = { b.passive = true; b }
    val mainHeart = Pixel(2000, 0)
    val hatch = passive(new Body(Zerg.Hatchery, 2000.0, 0.0, Zerg.Hatchery.maxTotalHealth))
    val mainSpore = passive(seeded(new Body(Zerg.SporeColony, 2050.0, 0.0, Zerg.SporeColony.maxTotalHealth)))
    val coveredOverlord = passive(seeded(new Body(Zerg.Overlord, 2040.0, 50.0, Zerg.Overlord.maxTotalHealth)))
    val exp2Spore = passive(seeded(new Body(Zerg.SporeColony, 950.0, 300.0, Zerg.SporeColony.maxTotalHealth)))
    val hiddenOverlord = passive(new Body(Zerg.Overlord, 600.0, 800.0, Zerg.Overlord.maxTotalHealth))
    // id 1 over three bases picks index 1 (the expansion) under relocateBaseIndex.
    val bases = Seq(mainHeart, Pixel(600, 800), Pixel(900, 300))
    val pilot = new RelocatePilot(id = 1, bases, control, chilled)
    val foes = Seq(hatch, mainSpore, coveredOverlord, exp2Spore, hiddenOverlord)
    val pilots: Map[Body, Pilot] = Map(corsair -> pilot) ++ foes.map(_ -> new Pilots.Hold).toMap
    val world = new World(Seq(corsair), foes, pilots, Seq.empty)
    while (world.frame < 2500 && hiddenOverlord.alive && corsair.alive) world.step()
    (corsair, hiddenOverlord, pilot.switches, pilot.relocates)
  }

  test("a new Corsair with no huntable prey flies to an enemy base and harasses the Overlord there") {
    val (corsair, hidden, switches, relocates) = run(control = false)
    val (controlCorsair, controlHidden, controlSwitches, _) = run(control = true)
    println(s"DIAG treatment alive=${corsair.alive} hiddenHp=${hidden.hp.toInt} switches=$switches relocates=$relocates dist=${corsair.dist(hidden).toInt}px")
    println(s"DIAG control alive=${controlCorsair.alive} hiddenHp=${controlHidden.hp.toInt} switches=$controlSwitches dist=${controlCorsair.dist(controlHidden).toInt}px")
    assert(hidden.hp < Zerg.Overlord.maxTotalHealth, "the Corsair never found or shot the expansion Overlord")
    assert(switches <= 1, "the Corsair retargeted its base pick mid-flight (circling)")
    assert(corsair.alive, "the Corsair died flying to an undefended expansion")
    assert(controlSwitches > 3, "the old random-offset relocation did not wander - the scenario does not discriminate")
  }

  test("a chilled Corsair never relocates solo to an enemy base") {
    // AceChill shelters the wing with the ground army while the
    // enemy fleet outmatches ours; relocation flying cross-map to
    // a picked enemy base is exactly the abandonment it exists to
    // prevent (review fix - the leg gated only on intent.canFight).
    val (corsair, hidden, _, relocates) = run(control = false, chilled = true)
    println(s"DIAG chilled relocates=$relocates corsairX=${corsair.x.toInt} hiddenHp=${hidden.hp.toInt}")
    assert(relocates == 0, "the chilled Corsair relocated solo to an enemy base")
    assert(corsair.x < 320.0, "the chilled Corsair abandoned its post")
    assert(hidden.hp == Zerg.Overlord.maxTotalHealth, "the chilled Corsair harassed the expansion Overlord anyway")
  }
}
