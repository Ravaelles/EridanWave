package starengine

import ProxyBwapi.Races.Protoss
import org.scalatest.funsuite.AnyFunSuite

/**
 * Native warp-in (engine addition, per-body opt-in): buildings
 * carry remainingBuildFrames + warpStarted; a BuildAt builder
 * starts the warp beside the site, the warp ticks only while a
 * completed pylon or Nexus powers the tile, and a warping
 * building cannot shoot. This replaces the pilot-timer models
 * the cannon scenarios used to fake (CannonWarpStall) with
 * engine-owned state: Forge and pylon warp on the same clock
 * as the cannon, so "warp started but unpowered" is a geometry
 * fact, not a script.
 */
class CannonWarpNativeScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.DT.name + StarEngineTags.Static.name) }

  private class BuildPilot(target: Body) extends Pilot {
    override def direct(me: Body, world: World): Directive = BuildAt(target)
  }

  private def warping(kind: ProxyBwapi.UnitClasses.UnitClass, x: Double, y: Double): Body = {
    val body = new Body(kind, x, y, kind.maxTotalHealth)
    body.remainingBuildFrames = kind.buildFramesFull
    body
  }

  private def runNative(withPylonBuilder: Boolean): (Int, Int, Int, Int, Body, Body, Boolean) = {
    val nexus = new Body(Protoss.Nexus, 0.0, 0.0, Protoss.Nexus.maxTotalHealth)
    val forge = warping(Protoss.Forge, 150.0, 0.0)
    val pylon = warping(Protoss.Pylon, 600.0, 0.0)
    val cannon = warping(Protoss.PhotonCannon, 700.0, 0.0)
    val probeForge = new Body(Protoss.Probe, 0.0, 300.0, Protoss.Probe.maxTotalHealth)
    val probePylon = new Body(Protoss.Probe, 0.0, 400.0, Protoss.Probe.maxTotalHealth)
    val probeCannon = new Body(Protoss.Probe, 0.0, 500.0, Protoss.Probe.maxTotalHealth)
    val foe = new Body(Protoss.Dragoon, 900.0, 0.0, Protoss.Dragoon.maxTotalHealth)
    val pilots = scala.collection.mutable.Map[Body, Pilot](
      nexus -> new Pilots.Hold,
      probeForge -> new BuildPilot(forge),
      probeCannon -> new BuildPilot(cannon),
      foe -> new Pilots.Hold)
    if (withPylonBuilder) pilots(probePylon) = new BuildPilot(pylon)
    val ours = Seq(nexus, forge, pylon, cannon, probeForge, probeCannon) ++
      (if (withPylonBuilder) Seq(probePylon) else Seq.empty)
    val world = new World(ours, Seq(foe), pilots.toMap, Seq.empty)
    var forgeDone = -1
    var pylonDone = -1
    var cannonDone = -1
    var damagedEarly = false
    var f = 0
    while (f < 5000 && (cannonDone < 0 || f < cannonDone + 120)) {
      world.step(); f += 1
      if (forgeDone < 0 && forge.complete) forgeDone = world.frame
      if (pylonDone < 0 && pylon.complete) pylonDone = world.frame
      if (cannon.complete && cannonDone < 0) cannonDone = world.frame
      if (! cannon.complete && foe.hp < foe.maxHp) damagedEarly = true
    }
    (forgeDone, pylonDone, cannonDone, cannon.remainingBuildFrames, cannon, foe, damagedEarly)
  }

  test("the cannon warps only once powered, and stays silent until complete") {
    val (forgeDone, pylonDone, cannonDone, _, _, foe, damagedEarly) = runNative(withPylonBuilder = true)
    val cannonFrames = Protoss.PhotonCannon.buildFramesFull
    println(s"DIAG native forgeDone=$forgeDone pylonDone=$pylonDone cannonDone=$cannonDone damagedEarly=$damagedEarly foeHp=${foe.hp.toInt}")
    assert(forgeDone > 0 && forgeDone <= Protoss.Forge.buildFramesFull + 400, "the Forge never warped in")
    assert(pylonDone > 0, "the pylon never warped in")
    assert(cannonDone >= pylonDone + cannonFrames - 2, "the cannon ticked before its tile was powered")
    assert(cannonDone <= pylonDone + cannonFrames + 400, "the powered cannon trailed its warp too long")
    assert( ! damagedEarly, "the warping cannon fired before completing")
    assert(foe.hp < foe.maxHp, "the completed cannon never opened fire")
  }

  test("without its pylon builder the cannon warp never ticks") {
    val (_, pylonDone, cannonDone, remaining, cannon, foe, _) = runNative(withPylonBuilder = false)
    println(s"DIAG native-nopylon pylonDone=$pylonDone cannonDone=$cannonDone remaining=$remaining foeHp=${foe.hp.toInt}")
    assert(pylonDone < 0, "the pylon completed itself with nobody starting it")
    assert(cannonDone < 0, "the cannon completed unpowered")
    assert(remaining == Protoss.PhotonCannon.buildFramesFull, "the cannon warp ticked without power")
    assert(foe.hp == foe.maxHp, "the unpowered cannon fired")
    assert(cannon.alive, "the warping cannon died at its site - geometry does not discriminate")
  }
}
