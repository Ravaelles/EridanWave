package starengine

import Micro.Actions.Combat.Decisioning.Kiting.KiteEngine
import ProxyBwapi.Races.{Protoss, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Kite wall-slide: a dragoon kiting south into a walled pocket with a
 * zealot pressing from the north. The shipped seam turns square along
 * the wall when the cruise ray hits it (KiteEngine.pickWallSlide) instead
 * of clamping to the wall and posing for free swings - the UMS death
 * that held a 89px cruise into contact. The control pilot holds the old
 * course into the wall; bodies cannot enter blocked rects (mirrors the
 * walkable clamp), so pressing pins and the presser closes in.
 */
class KiteWallSlideSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Hunt.name + StarEngineTags.PvP.name) }

  private val stridePx = 6.0 * 32.0

  /** Pocket open to the north: west, east and south walls, room to slide. */
  private val rects = Seq(
    (-1400.0, -1400.0, -300.0, 1400.0),
    (300.0, -1400.0, 1400.0, 1400.0),
    (-1400.0, 800.0, 1400.0, 1400.0))

  /** Wall-block physics (mirrors the walkable clamp): bodies never rest inside blocked ground. */
  private class WallBlock extends Constraint {
    private def containing(b: Body): Option[(Double, Double, Double, Double)] =
      rects.find { case (x1, y1, x2, y2) =>
        val (lox, hix) = if (x1 < x2) (x1, x2) else (x2, x1)
        val (loy, hiy) = if (y1 < y2) (y1, y2) else (y2, y1)
        b.x > lox && b.x < hix && b.y > loy && b.y < hiy
      }

    private def pushOut(b: Body): Unit =
      containing(b).foreach { case (x1, y1, x2, y2) =>
        val (lox, hix) = if (x1 < x2) (x1, x2) else (x2, x1)
        val (loy, hiy) = if (y1 < y2) (y1, y2) else (y2, y1)
        val pens = Seq((b.x - lox, 0), (hix - b.x, 1), (b.y - loy, 2), (hiy - b.y, 3))
        pens.minBy(_._1)._2 match {
          case 0 => b.x = lox
          case 1 => b.x = hix
          case 2 => b.y = loy
          case _ => b.y = hiy
        }
      }

    override def apply(world: World): Unit = {
      (world.ours ++ world.foes).filter(_.alive).foreach(pushOut)
    }
  }

  /** Shipped seam, mirrored: hold course on a walkable ray, slide square on a walled one. */
  private class SlidePilot extends Pilot {
    var turns = 0
    var pressedDests = 0

    private def pointBlocked(world: World, fx: Double, fy: Double, tx: Double, ty: Double): Boolean =
      ! world.groundPathExists(fx, fy, tx, ty)

    override def direct(me: Body, world: World): Directive = {
      val foe = world.nearestFoeOf(me, world.foes, (_, _) => true).getOrElse(return Hold)
      val dx = me.x - foe.x
      val dy = me.y - foe.y
      val n = Math.hypot(dx, dy)
      if (n <= 0) return Hold

      val ax = dx / n
      val ay = dy / n
      val sx = me.x + ax * stridePx
      val sy = me.y + ay * stridePx
      if (world.groundPathExists(me.x, me.y, sx, sy)) {
        MoveTo(sx, sy)
      } else {
        val lx = me.x - ay * stridePx
        val ly = me.y + ax * stridePx
        val rx = me.x + ay * stridePx
        val ry = me.y - ax * stridePx
        val leftBlocked = pointBlocked(world, me.x, me.y, lx, ly)
        val rightBlocked = pointBlocked(world, me.x, me.y, rx, ry)
        val leftFarther = Math.hypot(lx - foe.x, ly - foe.y) >= Math.hypot(rx - foe.x, ry - foe.y)
        KiteEngine.pickWallSlide(leftBlocked, rightBlocked, leftFarther) match {
          case Some(turn) =>
            turns += 1
            val ca = Math.cos(turn)
            val sa = Math.sin(turn)
            MoveTo(me.x + (ax * ca - ay * sa) * stridePx, me.y + (ax * sa + ay * ca) * stridePx)
          case None =>
            pressedDests += 1
            MoveTo(sx, sy)
        }
      }
    }
  }

  /** Old seam: hold the cruise course into the wall and press it there. */
  private class PressPilot extends Pilot {
    var pressedDests = 0

    override def direct(me: Body, world: World): Directive = {
      val foe = world.nearestFoeOf(me, world.foes, (_, _) => true).getOrElse(return Hold)
      val dx = me.x - foe.x
      val dy = me.y - foe.y
      val n = Math.hypot(dx, dy)
      if (n <= 0) return Hold

      val sx = me.x + dx / n * stridePx
      val sy = me.y + dy / n * stridePx
      if ( ! world.groundPathExists(me.x, me.y, sx, sy)) pressedDests += 1

      MoveTo(sx, sy)
    }
  }

  private def duel(slide: Boolean): (Boolean, Int, Int, Double, Double) = {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 600.0, Protoss.Dragoon.maxTotalHealth)
    val zealot = new Body(Protoss.Zealot, 0.0, 200.0, Protoss.Zealot.maxTotalHealth)
    val pilot = if (slide) new SlidePilot else new PressPilot
    val world = new World(Seq(dragoon), Seq(zealot),
      Map(dragoon -> pilot, zealot -> new Pilots.ZombieAttack(_.ours, (0.0, 600.0))), Seq(new WallBlock))
    world.blockedRects = rects
    while (world.frame < 1500 && dragoon.alive) world.step()
    val turns = pilot match { case s: SlidePilot => s.turns; case _ => 0 }
    val pressed = pilot match {
      case s: SlidePilot  => s.pressedDests
      case p: PressPilot  => p.pressedDests
    }
    println(s"DIAG slide=$slide alive=${dragoon.alive} frame=${world.frame} turns=$turns pressed=$pressed end=(${dragoon.x.toInt},${dragoon.y.toInt}) foe=(${zealot.x.toInt},${zealot.y.toInt})")
    (dragoon.alive, turns, pressed, dragoon.x, dragoon.y)
  }

  test("a walled cruise slides square along the wall instead of pressing it") {
    val (alive, turns, pressed, x, y) = duel(slide = true)
    assert(turns > 0, "the cruise never met the wall - geometry wrong, not the seam")
    assert(pressed == 0, "the slide pressed a walled ray it should have turned on")
    assert(alive, "the slider died - the turn aims wrong")
    assert(math.abs(x) > 300.0, f"the slider never left the pocket mouth: ends at x=$x%.0f")
  }

  test("the old course holds into the wall and mills there") {
    val (_, _, pressed, x, y) = duel(slide = false)
    assert(pressed > 0, "the control never pressed - geometry wrong, not the seam")
    assert(math.abs(y - 800.0) <= 64.0, f"the presser left the wall it should hug: ends at y=$y%.0f")
  }
}

