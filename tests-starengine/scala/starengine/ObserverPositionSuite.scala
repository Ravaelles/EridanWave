package starengine

import Mathematics.Points.Pixel
import Micro.Actions.Combat.Maneuvering.AirFlee
import ProxyBwapi.Races.{Protoss, Terran}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Observer position vs PvT guns (owner trace 2026-12-28,
 * f18879 ObserverFlee -> f18973 ObserverFleeHunters -> f19003
 * ObserverSpot: eyes fled completely behind their own army
 * despite no direct threat, donating their extra sight). Root
 * cause: the flee destination was a full margin of TRAVEL from
 * the eye's own position (reach-aware margin up to 14 tiles vs
 * sieged tanks), so a scout post 10 tiles ahead of the army
 * fled 14 tiles back - behind the centroid - then Spot yo-yoed
 * it forward again. Production seam (BeDetector.fleeAttackers):
 * trigger and travel both read AirFlee.clearancePx to the
 * reach-aware standoff, so the eye ends AT the standoff from
 * the foe, between army centroid and enemy. The treated pilot
 * mirrors that seam; the control pilot mirrors the pre-fix
 * travel-margin semantics (12-tile trigger, margin-as-travel).
 * Foes are Goliaths (air-capable guns - sieged tanks cannot hit
 * a flying eye and never enter the production pool), passive:
 * the scenario judges positioning, not fire. Mirror limits
 * (review note 2026-12-29): the pilot omits the natural-anchor
 * read, corner guard, canAttack/freshness filters and the Spot
 * leg, and asserts a >=6.5-tile standoff against the claimed
 * 7-tile clearance target.
 */
class ObserverPositionSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Observer.name + StarEngineTags.PvT.name) }

  private class EyePilot(treated: Boolean, armyCentroid: Pixel) extends Pilot {
    override def direct(me: Body, world: World): Directive = {
      val foes = world.foes.view.filter(_.alive).toSeq
      if (foes.isEmpty) return Hold
      val nearest = foes.minBy(f => me.dist(f))
      val distTiles = me.dist(nearest) * (1.0 / 32.0)
      val worstReachTiles = foes.map(f => f.rangeAgainst(me) * (1.0 / 32.0)).max
      val wound01 = 1.0 - me.hp / me.kind.maxTotalHealth
      if (treated) {
        val targetTiles = AirFlee.reachMarginTiles(wound01, 6.0, 12.0, worstReachTiles)
        val travelPx = math.max(0.0, AirFlee.clearancePx(targetTiles, distTiles))
        if (travelPx > 0.0) {
          val dest = AirFlee.blendDest(Pixel(me.x.toInt, me.y.toInt), Pixel(nearest.x.toInt, nearest.y.toInt), travelPx, 3.0, Seq((armyCentroid, 3.0)))
          MoveTo(dest.x.toDouble, dest.y.toDouble)
        } else Hold
      } else {
        val marginTiles = AirFlee.reachMarginTiles(wound01, 6.0, 12.0, worstReachTiles)
        if (distTiles < AirFlee.triggerTiles) {
          val dest = AirFlee.blendDest(Pixel(me.x.toInt, me.y.toInt), Pixel(nearest.x.toInt, nearest.y.toInt), marginTiles * 32.0, 3.0, Seq((armyCentroid, 3.0)))
          MoveTo(dest.x.toDouble, dest.y.toDouble)
        } else Hold
      }
    }
  }

  private class HoldPilot extends Pilot {
    override def direct(me: Body, world: World): Directive = Hold
  }

  private def run(treated: Boolean): (Body, Seq[Body], Seq[Body]) = {
    val army = (0 until 4).map(i => new Body(Protoss.Dragoon, 0.0, -144.0 + i * 96.0, Protoss.Dragoon.maxTotalHealth))
    val eye = new Body(Protoss.Observer, 150.0, 0.0, Protoss.Observer.maxTotalHealth)
    val guns = (0 until 3).map(i => {
      val t = new Body(Terran.Goliath, 310.0, -96.0 + i * 96.0, Terran.Goliath.maxTotalHealth)
      t.passive = true
      t
    })
    val pilots = scala.collection.mutable.Map[Body, Pilot](eye -> new EyePilot(treated, Pixel(0, 0)))
    army.foreach(b => pilots(b) = new HoldPilot)
    guns.foreach(b => pilots(b) = new HoldPilot)
    val world = new World(army ++ Seq(eye), guns, pilots.toMap, Seq.empty)
    var i = 0
    while (i < 300) { world.step(); i += 1 }
    (eye, army, guns)
  }

  test("treated eye holds the standoff between army and guns; travel-margin control ends behind the army") {
    val (treatedEye, _, treatedGuns) = run(treated = true)
    val (controlEye, _, controlGuns) = run(treated = false)
    val treatedDist = treatedGuns.map(t => treatedEye.dist(t)).min * (1.0 / 32.0)
    val controlDist = controlGuns.map(t => controlEye.dist(t)).min * (1.0 / 32.0)
    println(s"DIAG observer treated x=${treatedEye.x.toInt} distToGun=${treatedDist.toInt}t; control x=${controlEye.x.toInt} distToGun=${controlDist.toInt}t")
    assert(treatedEye.x > 0.0,
      s"treated eye fled behind its own army centroid (x=${treatedEye.x.toInt}) - position donated")
    assert(treatedDist >= 6.5,
      s"treated eye ended inside the gun standoff band (${treatedDist}t from nearest goliath, target 7t)")
    assert(controlEye.x < 0.0,
      s"control eye did not end behind the army (x=${controlEye.x.toInt}) - scenario broken")
  }
}
