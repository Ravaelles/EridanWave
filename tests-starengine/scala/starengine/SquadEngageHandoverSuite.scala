package starengine

import Micro.Actions.Combat.Decisioning.Combat.{EngageAdvance, FightPhase, FightPhaseKernel, FightSnapshot, UnitState}
import ProxyBwapi.Races.Protoss
import Tactic.Squads.Decisions.{MarchDress, MotionVerdict, SquadState}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Squad engage handover, in the engine: a scattered pack drills while
 * the heart is clean, and the first hull that trades dissolves the
 * drill for everyone - no hull dresses while the squad fights. The
 * pilot mirrors the shipped chain row for row: the squad tick feeds
 * the pure handover table (SquadState.next) with pilot-read gaps,
 * contacts and the fight flag; each hull ticks the shipped motion bus
 * (MotionVerdict.desired/update/held) and reads its state off the
 * shipped snapshot (FightSnapshot into UnitState.stateFor). Engine
 * approximations, all documented: no fog (fresh trails off, every foe
 * visible), no retreat/dodge/crucial victims, the forced-duel window
 * off, kite-want reads the chase band instead of the full kite
 * verdict, loaded-shot skips the one-touch/margin/crowd gates, and
 * the fight flag is positional exactly like engagedUpon/engagingOn.
 * Movement is JoinTheFight: chase the nearest live foe, hold with
 * nobody to fight.
 */
class SquadEngageHandoverSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Formation.name + StarEngineTags.Dragoon.name + StarEngineTags.PvP.name) }

  /**
   * Duel-stickiness window, in frames: fired or damaged this recently
   * the hull still owns its duel for the motion tick (the engine
   * stand-in for the duel latch - the squad handover below reads the
   * positional fight flag instead, exactly like the shipped
   * engagedUpon/engagingOn).
   */
  private val fightWindowFrames: Int = 30

  /** Kite press band, in tiles: a cooling gun with a warrior inside it wants the kite. */
  private val kitePressTiles: Double = 7.0

  /** Per-hull record the suite asserts on: bus mode plus unit state. */
  private case class HullRead(motion: MotionVerdict.Mode, state: UnitState)

  /**
   * Shared squad brain: one handover tick per frame for the whole
   * pack (mirrors the per-squad tick), plus the per-hull motion and
   * state reads every pilot asks for. Histories pin the handover.
   */
  private class SquadBrain(idBase: Int) {
    var squad: SquadState.FormState = SquadState.Chaotic
    val squadHistory = new scala.collection.mutable.ArrayBuffer[SquadState.FormState]()
    val hullHistory = new scala.collection.mutable.HashMap[Body, scala.collection.mutable.ArrayBuffer[HullRead]]()
    val foeAliveHistory = new scala.collection.mutable.ArrayBuffer[Boolean]()
    val fightFrames = new scala.collection.mutable.ArrayBuffer[Int]()

    private val ids = new scala.collection.mutable.HashMap[Body, Int]()
    private var nextId = idBase

    def idOf(body: Body): Int = ids.getOrElseUpdate(body, { nextId += 1; nextId })

    private def liveWarriors(bodies: Seq[Body]): Seq[Body] =
      bodies.filter(b => b.alive && b.kind.isWarrior)

    private def foeGap(o: Body, foes: Seq[Body]): Double =
      foes.view.map(f => o.dist(f) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity)

    /**
     * March-owns-feet (mirrors the production read
     * `marchOwnsFeet = ! WalkStage.mopUpOwnsUnclaimed(...) && ... &&
     * ! retreatHeldArmy` row for row - the stage object is private to
     * Decisioning, so the pilot carries the line instead of the call:
     * the Advancing family (march or dress) owns the feet when the
     * dress is held over something visible or fresh, never on a held
     * retreat).
     */
    def marchOwnsFeet(dressHeld: Boolean, retreatHeld: Boolean, hasVisibleEnemies: Boolean, freshExists: Boolean): Boolean =
      ! retreatHeld && dressHeld && (hasVisibleEnemies || freshExists)

    /**
     * Squad tick (thin seam over the pure handover table): per-frame
     * pack geometry (foe-axis gaps, heart spread over the
     * outlier-verdict, median contact) feeds SquadState.next; the
     * fight flag is positional like engagedUpon/engagingOn, never an
     * event window.
     */
    def tick(world: World): Unit = {
      if (squadHistory.size > world.frame) return

      val ours = liveWarriors(world.ours)
      val foes = liveWarriors(world.foes)
      val centroid = if (ours.isEmpty) (0.0, 0.0)
      else (ours.map(_.x).sum / ours.size, ours.map(_.y).sum / ours.size)
      val gaps = ours.map(o => (o, foeGap(o, foes))).toMap
      val minGap = gaps.values.reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
      val finiteGaps = gaps.values.filter(_ < Double.PositiveInfinity)
      val rearGap = finiteGaps.reduceOption(_ max _).getOrElse(Double.PositiveInfinity)
      val median = ours.sortBy(o => {
        val dx = o.x - centroid._1
        val dy = o.y - centroid._2
        dx * dx + dy * dy
      }).headOption
      val medianGap = median.flatMap(gaps.get).getOrElse(Double.PositiveInfinity)
      def inRange(o: Body, f: Body): Boolean = o.canHit(f) && o.dist(f) <= o.rangeAgainst(f)
      def threatens(o: Body, f: Body): Boolean = f.canHit(o) && o.dist(f) <= f.rangeAgainst(o)
      val medianContact = median.exists(m => foes.exists(f => inRange(m, f) || threatens(m, f)))
      // Positional fight flag (mirrors engagedUpon/engagingOn: a hull
      // with a warrior in its own reach, or a warrior in reach of it -
      // no event windows, so synchronized reloads never blink it off
      // mid-duel the way a cooldown read would).
      val anyFighting = ours.exists(o => foes.exists(f => inRange(o, f) || threatens(o, f)))
      if (anyFighting) fightFrames += world.frame
      foeAliveHistory += foes.nonEmpty
      val spread = SquadState.heartSpread(ours.map(o => {
        val dx = o.x - centroid._1
        val dy = o.y - centroid._2
        val own = gaps.getOrElse(o, Double.PositiveInfinity)
        val outlier = own < Double.PositiveInfinity && rearGap < Double.PositiveInfinity && rearGap != own &&
          MarchDress.outlierHold(idOf(o), rearGap - own)
        (Math.sqrt(dx * dx + dy * dy) / 32.0, outlier)
      }))
      squad = SquadState.next(squad, medianGap, spread, medianContact, retreating = false, anyFighting)
      squadHistory += squad

      ours.foreach(o => {
        val inContact = foes.exists(f => f.kind.isWarrior && o.dist(f) <= o.rangeAgainst(f) + EngageAdvance.contactDuelTiles * 32.0)
        val hasDuel = foes.exists(f => inRange(o, f)) ||
          o.cooldownLeft > 0 || (o.lastDamageFrame >= 0 && world.frame - o.lastDamageFrame <= fightWindowFrames)
        val wanted = MotionVerdict.desired(
          verdictRetreat = false,
          hasDuel = hasDuel,
          dressing = squad == SquadState.FormationPending,
          inContact = inContact)
        MotionVerdict.update(idOf(o), wanted, world.frame)
        val held = MotionVerdict.held(idOf(o), world.frame)
        val nearestFoe = foes.sortBy(o.dist).headOption
        val snap = FightSnapshot(
          canAct = o.alive,
          dodgeNeeded = false,
          marchOwnsFeet = marchOwnsFeet(
            dressHeld = held == MotionVerdict.Dress,
            retreatHeld = false,
            hasVisibleEnemies = foes.nonEmpty,
            freshExists = false),
          crucialVictimArmed = false,
          retreatOrdered = false,
          loadedShot = o.cooldownLeft <= 0 && foes.exists(f => inRange(o, f)),
          kiteWanted = o.cooldownLeft > 0 && foes.exists(f => o.dist(f) <= kitePressTiles * 32.0),
          dressHolds = held == MotionVerdict.Dress,
          closeCalled = nearestFoe.exists(f => o.dist(f) > o.rangeAgainst(f)),
          searchWanted = false,
          forcedDuel = false,
          drillStandsDown = squad == SquadState.FormationPending &&
            o.hp.toInt >= Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles.DragoonVsDragoons.contactHp)
        val state = UnitState.stateFor(snap)
        hullHistory.getOrElseUpdate(o, new scala.collection.mutable.ArrayBuffer[HullRead]()) += HullRead(held, state)
      })
    }
  }

  /** Join the fight: chase the nearest live foe, hold with nobody to fight. */
  private class JoinPilot(brain: SquadBrain) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      brain.tick(world)
      world.foes.filter(_.alive).sortBy(me.dist).headOption match {
        case Some(foe) => Chase(foe)
        case None      => Hold
      }
    }
  }

  /** Forming hold: tick the brain, never engage - the drill owns the feet. */
  private class HoldPilot(brain: SquadBrain) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      brain.tick(world)

      Hold
    }
  }

  private def dragoon(x: Double, y: Double): Body =
    new Body(Protoss.Dragoon, x, y, Protoss.Dragoon.maxTotalHealth)

  /**
   * Scattered forming pack (seeded scatter, deterministic): three hulls
   * in a loose left box, the vanguard four tiles ahead, the foe ten
   * tiles past the median pressing in - Pending at frame zero (wide
   * heart, clean median), contact on the vanguard a few frames later.
   */
  private def scatteredPack(seed: Int, foeX: Double, idBase: Int): (Seq[Body], Body, SquadBrain) = {
    val rng = new scala.util.Random(seed)
    val left = (0 until 3).map(_ => (60.0 + rng.nextDouble() * 160.0, 330.0 + rng.nextDouble() * 340.0))
    val ours = left.map { case (x, y) => dragoon(x, y) } :+ dragoon(400.0, 500.0)
    val foe = dragoon(foeX, 500.0)
    val brain = new SquadBrain(idBase)
    (ours, foe, brain)
  }

  test("the first trade dissolves the drill for every hull") {
    // Owner order: a member that attacks or is attacked ends a Pending
    // drill for the whole pack - the squad joins the bite instead of
    // posing FormationPending while one hull trades alone. Vanguard in
    // range, heart clean: the median handover stays quiet, the
    // any-fight handover owns the frame.
    MotionVerdict.reset()
    val (ours, foe, brain) = scatteredPack(seed = 7, foeX = 540.0, idBase = 1000)
    val pilots: Map[Body, Pilot] = ours.map(_ -> new JoinPilot(brain)).toMap ++
      Map(foe -> new Pilots.ZombieAttack(w => w.ours, (400.0, 500.0)))
    val world = new World(ours, Seq(foe), pilots, Seq.empty)

    while (world.frame < 300 && foe.alive) {
      world.step()
    }

    println(s"DIAG handover squad0=${brain.squadHistory.headOption.map(_.toString)} fightFrames=${brain.fightFrames.take(3).mkString(",")}")
    assert(brain.squadHistory.headOption.contains(SquadState.FormationPending), "the scattered pack must drill before contact - forming dresses pre-contact")
    assert(brain.fightFrames.nonEmpty, "the vanguard never traded - no handover to pin")
    val firstFight = brain.fightFrames.head
    assert(brain.squadHistory(firstFight) == SquadState.Fighting, "the first trade must dissolve the drill for the whole pack")

    // Past the bus release the whole squad marches or duels, never
    // dresses: contact hulls own fight families, far hulls Advance to
    // join (the march, not the dress). The release lapses three frames
    // past the handover (shipped releaseFrames), so the pin starts
    // after it. The window ends on the last frame that still saw a
    // live foe at decide time - past the kill the squad rightly stands
    // down, which is a different pin.
    val lastLive = brain.foeAliveHistory.lastIndexWhere(identity)
    assert(lastLive > firstFight, "the fight never developed past the handover")
    val settled = firstFight + MotionVerdict.releaseFrames
    val contactReads = ours.map(o => o -> brain.hullHistory(o).toVector).toMap
    (settled to lastLive).foreach(frame => {
      assert(brain.squadHistory(frame) == SquadState.Fighting, s"squad left Fighting mid-fight at frame $frame")
      ours.foreach(o => {
        val read = contactReads(o)(frame)
        assert(read.motion != MotionVerdict.Dress, s"hull dressed at frame $frame while the squad fought")
      })
    })

    val states = ours.map(o => o -> contactReads(o)(lastLive).state).toMap
    println(s"DIAG end states=${states.values.map(_.key).mkString(",")} foe=${foe.hp.toInt}")
    ours.foreach(o => {
      val nearFoe = o.dist(foe) <= o.rangeAgainst(foe) + EngageAdvance.contactDuelTiles * 32.0
      if (nearFoe) {
        assert(
          states(o) == UnitState.Fighting || states(o) == UnitState.Kiting || states(o) == UnitState.Closing,
          "a hull in contact must own a fight family while the squad engages - never the dress")
      } else {
        assert(
          contactReads(o)(lastLive).motion == MotionVerdict.Advance || states(o) == UnitState.Closing,
          "a far hull marches to join (Advance) or closes - never dresses while the squad fights")
      }
    })
  }

  test("a clean pack keeps drilling - forming is legal pre-contact") {
    // Contrast: the same scatter with a foe that never trades holds
    // Pending the whole window - the drill is the doctrine before
    // contact, the handover above only fires on a real bite.
    MotionVerdict.reset()
    val (ours, foe, brain) = scatteredPack(seed = 7, foeX = 540.0, idBase = 2000)
    val pilots: Map[Body, Pilot] = ours.map(_ -> new HoldPilot(brain)).toMap ++ Map(foe -> new Pilots.Hold)
    val world = new World(ours, Seq(foe), pilots, Seq.empty)

    while (world.frame < 200 && ours.forall(_.alive)) {
      world.step()
    }
    brain.tick(world)

    println(s"DIAG clean squads=${brain.squadHistory.distinct.mkString(",")} frames=${world.frame}")
    assert(brain.fightFrames.isEmpty, "nothing traded - the handover must stay quiet")
    assert(brain.squadHistory.forall(_ == SquadState.FormationPending), "a clean forming pack holds Pending - no fight, no handover")
    assert(brain.squadHistory.size >= 200, "history must cover the whole clean window")
  }
}
