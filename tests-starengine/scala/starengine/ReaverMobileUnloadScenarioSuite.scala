package starengine

import Micro.Actions.Protoss.ReaverShuttle.PairArbiter
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * The never-unload bug, reproduced (owner order): a Shuttle
 * carrying a Reaver over open ground against three Hydralisks.
 * The loaded hull's landing spot used to know statics only, so
 * against mobiles the pair rode forever - the Reave verdict
 * needs a closing faster foe and a confident forecast, neither
 * of which standing defenders grant. The reaver pilot calls the
 * shipped resolveReaver on SE-derived views exactly like
 * PairLifecycleSuite; the mobile landing band now puts the hull
 * out inside gun reach, the scarab flies (World.scarabFlight)
 * and detonates on contact, and both hulls must survive. The
 * control arm pins the old behavior: a pilot that never unloads
 * loses the shuttle under the hydras' anti-air and clears
 * nothing - the scenario discriminates the fix.
 */
class ReaverMobileUnloadScenarioSuite extends AnyFunSuite with StarEngineSuite {

  private def tilePos(b: Body): (Double, Double) = (b.x / 32.0, b.y / 32.0)

  private def foeViews(me: Body, foes: Seq[Body]): Seq[PairArbiter.FoeView] =
    foes.filter(_.alive).map(f => PairArbiter.FoeView(
      me.dist(f) / 32.0,
      f.rangeAgainst(me) / 32.0,
      me.rangeAgainst(f) / 32.0,
      f.kind.isStaticDefense))

  private def threatTiles(me: Body, foes: Seq[Body]): Double =
    foes.filter(f => f.alive && f.canHit(me) && f.transport.isEmpty)
      .sortBy(me.dist).headOption.map(me.dist(_) / 32.0)
      .getOrElse(Double.PositiveInfinity)

  private class PairPilot(allowUnload: Boolean) extends Pilot {
    var unloads = 0
    var unloadFrame = -1

    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val reaverOpt = world.ours.find(o => o.alive && o.kind == Protoss.Reaver)
      val shuttleOpt = world.ours.find(o => o.alive && o.kind == Protoss.Shuttle)
      val nearestFoe = foes.sortBy(me.dist).headOption
      if (reaverOpt.isEmpty || shuttleOpt.isEmpty) {
        return nearestFoe.map(Chase).getOrElse(Hold)
      }

      val reaver = reaverOpt.get
      val shuttle = shuttleOpt.get

      if (me.kind == Protoss.Shuttle) {
        // Loaded: fly at the hydras (the pair carry leg) until the
        // hull's own side opens the landing. On foot mate: escort
        // hover two tiles behind it, off the hydras' anti-air.
        if (reaver.loaded) {
          nearestFoe.map(f => MoveTo(f.x, f.y)).getOrElse(Hold)
        } else {
          nearestFoe match {
            case Some(f) if me.dist(f) < 9.0 * 32.0 || me.dist(reaver) > 4.0 * 32.0 =>
              val dx = me.x - f.x
              val dy = me.y - f.y
              val d = math.max(1.0, math.hypot(dx, dy))
              val anchorX = reaver.x + dx / d * 64.0
              val anchorY = reaver.y + dy / d * 64.0
              if (me.dist(f) < 8.0 * 32.0) MoveTo(me.x + dx / d * 256.0, me.y + dy / d * 256.0)
              else MoveTo(anchorX, anchorY)
            case _ => MoveTo(reaver.x, reaver.y)
          }
        }
      } else if (me.loaded) {
        // The shipped decider, verbatim facts: the landing band
        // (static twin + mobile twin) opens UnloadHere or not.
        if (! allowUnload) return Hold

        val out = PairArbiter.resolveReaver(
          PairArbiter.ReaverView(
            tilePos(me),
            Some(1),
            loaded = true,
            Some(PairArbiter.ShuttleView(
              tilePos(shuttle),
              Some(1),
              hasReaverAboard = true,
              foes.filter(f => f.canHit(shuttle)).map(f =>
                PairArbiter.ThreatView(shuttle.dist(f) / 32.0, f.rangeAgainst(shuttle) / 32.0, f.kind.isFlyer)))),
            scarabs = 1,
            activeScarab = false,
            cooldownLeft = me.cooldownLeft,
            wound01 = me.lossFraction,
            unloadOrdered = false,
            nearestStaticTiles = None,
            attackedRecently = false,
            boardLocked = false,
            threatTiles = threatTiles(me, foes),
            longTrip = false,
            stalledShot = false,
            foes = foeViews(me, foes)),
          Seq.empty,
          raid = false).reaver
        out match {
          case PairArbiter.UnloadHere =>
            unloads += 1
            if (unloadFrame < 0) unloadFrame = world.frame

            Unload
          case _ => Hold
        }
      } else {
        // On foot, production order: a loaded gun holds and fires,
        // a cooling gun cool-walks off the closing hydras instead
        // of standing under them for the next scarab.
        nearestFoe match {
          case None => Hold
          case Some(f) =>
            val gun = me.rangeAgainst(f)
            val shotReady = me.cooldownLeft <= 0 && ! world.scarabInFlightFrom(me)
            if (me.dist(f) > gun) Chase(f)
            else if (shotReady) Hold
            else if (me.dist(f) < 7.0 * 32.0) {
              val dx = me.x - f.x
              val dy = me.y - f.y
              val d = math.max(1.0, math.hypot(dx, dy))
              MoveTo(f.x + dx / d * 7.5 * 32.0, f.y + dy / d * 7.5 * 32.0)
            } else Hold
        }
      }
    }
  }

  private object HydraPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val prey = world.ours.filter(o => o.alive && o.transport.isEmpty)
        .sortBy(me.dist).headOption
        .orElse(world.ours.filter(_.alive).sortBy(me.dist).headOption)
      prey match {
        case Some(p) if me.dist(p) > me.rangeAgainst(p) => Chase(p)
        case _ => Hold
      }
    }
  }

  private def runScenario(allowUnload: Boolean): (Boolean, Boolean, Int, Int, Int, Double, Double) = {
    val shuttle = new Body(Protoss.Shuttle, 150.0, 400.0, Protoss.Shuttle.maxTotalHealth)
    val reaver = new Body(Protoss.Reaver, 150.0, 400.0, Protoss.Reaver.maxTotalHealth)
    reaver.transport = Some(shuttle)
    val hydras = Seq(340.0, 400.0, 460.0).map(y =>
      new Body(Zerg.Hydralisk, 700.0, y, Zerg.Hydralisk.maxTotalHealth))
    val pair = new PairPilot(allowUnload)
    val pilots = Map[Body, Pilot](shuttle -> pair, reaver -> pair) ++
      hydras.map(h => h -> HydraPilot).toMap
    val world = new World(Seq(shuttle, reaver), hydras, pilots, Seq.empty)
    world.scarabFlight = true
    var f = 0
    while (f < 20000 && hydras.exists(_.alive) && (shuttle.alive || reaver.alive)) {
      world.step()
      f += 1
    }
    (hydras.forall(! _.alive), shuttle.alive && reaver.alive, pair.unloads,
      world.scarabsLaunched, f, reaver.hp, shuttle.hp)
  }

  test("the loaded hull gets out against mobiles and both hulls survive", StarEngineTags.Reaver, StarEngineTags.Shuttle, StarEngineTags.Hydra, StarEngineTags.PvZ) {
    val (hydrasDead, pairAlive, unloads, launched, frames, reaverHp, shuttleHp) =
      runScenario(allowUnload = true)
    println(s"DIAG mobile-unload hydrasDead=$hydrasDead pairAlive=$pairAlive unloads=$unloads launched=$launched frames=$frames reaverHp=${reaverHp.toInt} shuttleHp=${shuttleHp.toInt}")
    assert(unloads >= 1, "the landing band never opened against mobiles - the hull rode forever again")
    assert(launched >= 2, "the reaver never fired from the ground - scarabs must fly after the unload")
    assert(hydrasDead, "three hydralisks outlived the pair - the scarab volleys never landed")
    assert(pairAlive, "a hull died - shuttle and reaver must both walk away from three hydralisks")
  }

  test("control: a pair that never unloads loses everything", StarEngineTags.Reaver, StarEngineTags.Shuttle, StarEngineTags.Hydra, StarEngineTags.PvZ) {
    val (hydrasDead, pairAlive, unloads, launched, _, _, _) = runScenario(allowUnload = false)
    println(s"DIAG mobile-unload-control hydrasDead=$hydrasDead pairAlive=$pairAlive unloads=$unloads launched=$launched")
    assert(unloads == 0 && launched == 0, "the control fired without unloading - it does not isolate the landing")
    assert(! hydrasDead || ! pairAlive, "the never-unload pair cleared the hydras - the scenario does not discriminate")
  }
}
