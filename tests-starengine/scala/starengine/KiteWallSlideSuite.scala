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

  private val stridePx = 12.0 * 32.0

  /** Pocket open to the north: west, east and south walls, room to slide. */
  private val rects = Seq(
    (-1400.0, -1400.0, -500.0, 1400.0),
    (500.0, -1400.0, 1400.0, 1400.0),
    (-1400.0, 800.0, 1400.0, 1400.0))

  /** Thin perpendicular wall: the straight stride stays walkable, but
   * two and four tiles past it the wall stands - open ground on both
   * sides, so the flight has somewhere to turn to. */
  private val rectsRunway = Seq(
    (-400.0, 700.0, 400.0, 740.0))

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

  /** Shipped seam, mirrored: hold course on a walkable ray with runway,
   * slide square on a walled one - and on a walkable ray with none.
   * A stride point can be walkable with a perpendicular wall right
   * behind it (1DragWounded trees); holding that course presses into
   * the pocket and mills there while the chaser closes in. */
  private class SlidePilot extends Pilot {
    var turns = 0
    var pressedDests = 0
    var heldTurn: Option[Double] = None

    private def pointBlocked(world: World, fx: Double, fy: Double, tx: Double, ty: Double): Boolean =
      ! world.groundPathExists(fx, fy, tx, ty)

    private def runwayClear(world: World, sx: Double, sy: Double, ax: Double, ay: Double, tiles: Double = 10.0): Boolean = {
      val beyond = tiles * 32.0
      world.groundPathExists(sx, sy, sx + ax * beyond, sy + ay * beyond)
    }

    private def fleesAway(mx: Double, my: Double, tx: Double, ty: Double, fx: Double, fy: Double): Boolean = {
      val from = Math.hypot(mx - fx, my - fy)
      val to = Math.hypot(tx - fx, ty - fy)

      to >= from
    }

    private def scanRing(world: World, me: Body, foe: Body): Option[(Double, Double)] = {
      val cands = (0 until 8).map(i => {
        val a = i * 2 * Math.PI / 8
        (me.x + Math.cos(a) * stridePx, me.y + Math.sin(a) * stridePx)
      }).filter(p => {
        val cx = p._1
        val cy = p._2
        val n = Math.hypot(cx - me.x, cy - me.y)
        if (n <= 0) false
        else {
          val ax = (cx - me.x) / n
          val ay = (cy - me.y) / n
          world.groundPathExists(me.x, me.y, cx, cy) && runwayClear(world, cx, cy, ax, ay)
        }
      })
      if (cands.isEmpty) None
      else Some(cands.maxBy(p => Math.hypot(p._1 - foe.x, p._2 - foe.y)))
    }

    /** Shallow escape (mirrors production pickEscapeTurn): straight
     * already failed, so try +-15 and +-30 to the foe-far side before
     * the square slide below - subtle turns keep the cruise instead of
     * spinning it. */
    private def shallowTurn(world: World, me: Body, foe: Body, ax: Double, ay: Double): Option[(Double, Double)] = {
      val lx = me.x - ay * stridePx
      val ly = me.y + ax * stridePx
      val rx = me.x + ay * stridePx
      val ry = me.y - ax * stridePx
      val leftFarther = Math.hypot(lx - foe.x, ly - foe.y) >= Math.hypot(rx - foe.x, ry - foe.y)
      val s = KiteEngine.shallowRadians
      val ordered = if (leftFarther) Seq(s, -s, 2 * s, -2 * s) else Seq(-s, s, -2 * s, 2 * s)
      ordered.view.map(t => {
        val ca = Math.cos(t)
        val sa = Math.sin(t)
        (me.x + (ax * ca - ay * sa) * stridePx, me.y + (ax * sa + ay * ca) * stridePx)
      }).find { case (tx, ty) =>
        world.groundPathExists(me.x, me.y, tx, ty) && fleesAway(me.x, me.y, tx, ty, foe.x, foe.y)
      }
    }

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
      // Owner order (watched game): 12 tiles straight or subtly near
      // it - the horizon IS the check, no beyond-ray demand on the
      // straight. A wall anywhere on it turns the cruise subtly
      // instead of pressing in.
      val straightOk = world.groundPathExists(me.x, me.y, sx, sy) &&
        fleesAway(me.x, me.y, sx, sy, foe.x, foe.y)
      if (straightOk) {
        heldTurn = None
        MoveTo(sx, sy)
      } else shallowTurn(world, me, foe, ax, ay) match {
        case Some((tx, ty)) =>
          turns += 1
          heldTurn = None
          MoveTo(tx, ty)
        case None => heldTurn match {
        // Steady the course (mirrors production headings): re-deriving
        // the turn every frame off a jittering chase turns forever
        // instead of cruising - hold the slide while the straight ray
        // stays blocked.
        case Some(t) =>
          turns += 1
          val ca = Math.cos(t)
          val sa = Math.sin(t)
          MoveTo(me.x + (ax * ca - ay * sa) * stridePx, me.y + (ax * sa + ay * ca) * stridePx)
        case None =>
          val lx = me.x - ay * stridePx
          val ly = me.y + ax * stridePx
          val rx = me.x + ay * stridePx
          val ry = me.y - ax * stridePx
          val leftBlocked = pointBlocked(world, me.x, me.y, lx, ly)
          val rightBlocked = pointBlocked(world, me.x, me.y, rx, ry)
          val leftFarther = Math.hypot(lx - foe.x, ly - foe.y) >= Math.hypot(rx - foe.x, ry - foe.y)
          KiteEngine.pickWallSlide(leftBlocked, rightBlocked, leftFarther) match {
            case Some(turn) =>
              val ca = Math.cos(turn)
              val sa = Math.sin(turn)
              val tx = me.x + (ax * ca - ay * sa) * stridePx
              val ty = me.y + (ax * sa + ay * ca) * stridePx
              if (fleesAway(me.x, me.y, tx, ty, foe.x, foe.y)) {
                turns += 1
                heldTurn = Some(turn)
                MoveTo(tx, ty)
              } else scanRing(world, me, foe) match {
                case Some((cx, cy)) =>
                  turns += 1
                  heldTurn = None
                  MoveTo(cx, cy)
                case None =>
                  pressedDests += 1
                  MoveTo(sx, sy)
              }
            case None =>
              scanRing(world, me, foe) match {
                case Some((cx, cy)) =>
                  turns += 1
                  heldTurn = None
                  MoveTo(cx, cy)
                case None =>
                  pressedDests += 1
                  MoveTo(sx, sy)
              }
          }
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

  private def duelRunway(slide: Boolean): (Boolean, Int, Int, Double, Double) = {
    val dragoon = new Body(Protoss.Dragoon, 0.0, 500.0, Protoss.Dragoon.maxTotalHealth)
    val zealot = new Body(Protoss.Zealot, 0.0, 100.0, Protoss.Zealot.maxTotalHealth)
    val pilot = if (slide) new SlidePilot else new PressPilot
    val world = new World(Seq(dragoon), Seq(zealot),
      Map(dragoon -> pilot, zealot -> new Pilots.ZombieAttack(_.ours, (0.0, 500.0))), Seq(new WallBlock))
    world.blockedRects = rectsRunway
    while (world.frame < 1500 && dragoon.alive) world.step()
    val turns = pilot match { case s: SlidePilot => s.turns; case _ => 0 }
    val pressed = pilot match {
      case s: SlidePilot => s.pressedDests
      case p: PressPilot  => p.pressedDests
    }
    println(s"DIAG runway slide=$slide alive=${dragoon.alive} frame=${world.frame} turns=$turns pressed=$pressed end=(${dragoon.x.toInt},${dragoon.y.toInt}) foe=(${zealot.x.toInt},${zealot.y.toInt})")
    (dragoon.alive, turns, pressed, dragoon.x, dragoon.y)
  }

  test("a walkable stride without runway slides instead of pressing the pocket") {
    // 1DragWounded trees: the straight stride stays walkable with a
    // perpendicular wall two tiles behind it - only the runway check
    // turns the cruise, the walkability check alone holds the course.
    val (alive, turns, pressed, x, y) = duelRunway(slide = true)
    assert(turns > 0, "the cruise never met the wall - geometry wrong, not the seam")
    assert(pressed == 0, "the slide pressed a runway-less ray it should have turned on")
    assert(alive, "the slider died - the turn aims wrong")
  }

  test("the old course presses a runway-less stride and mills in the pocket") {
    val (_, _, pressed, x, y) = duelRunway(slide = false)
    assert(pressed > 0, "the control never pressed - geometry wrong, not the seam")
    assert(y >= 690.0, f"the presser left the wall it mills at: ends at y=$y%.0f")
  }
}

