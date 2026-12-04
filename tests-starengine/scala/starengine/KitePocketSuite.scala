package starengine

import Mathematics.Points.{Pixel, Tile}
import Micro.Actions.Combat.Decisioning.Kiting.KiteEngine
import Micro.Actions.Combat.Maneuvering.IsReasonablePositionToRun
import ProxyBwapi.Races.{Neutral, Protoss}
import ProxyBwapi.UnitClasses.UnitClasses
import bwapi.UnitType
import org.scalatest.funsuite.AnyFunSuite

/**
 * Kite pocket (owner order, Drag_v_Zeal mill): a dragoon boxed in a
 * 15x10 room with minerals and a geyser in the corner, pressed by a
 * zealot. The shipped ladder shortens the stride (twelve, then six,
 * then three) and the crowd valve walks four tiles off the nearest
 * foes centroid when the fan finds nothing - the hull keeps moving
 * instead of posing for free swings. The mineral field is on the
 * escape lane on purpose: every pick checks the resource ring, so
 * the flight goes around the fields instead of wedging between them.
 * The disease holds the full stride or stands - it must park in the
 * pocket and get caught, or the arena proves nothing.
 */
class KitePocketSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Zealot.name + StarEngineTags.PvP.name) }

  /** Room 15x10 tiles, closed west/north/south, three-tile mouth east. */
  private val rects = Seq(
    (-1400.0, -100.0, 0.0, 420.0),
    (-100.0, -1400.0, 580.0, 0.0),
    (-100.0, 320.0, 580.0, 1400.0),
    (480.0, -100.0, 1400.0, 128.0),
    (480.0, 224.0, 1400.0, 420.0))

  /** Mineral block plus geyser in the south-west corner. */
  private val mineralField: Seq[(Double, Double)] =
    for {
      tx <- 1 to 4
      ty <- 7 to 8
    } yield (tx * 32.0 + 16.0, ty * 32.0 + 16.0)
  private val geysers: Seq[(Double, Double)] = Seq((176.0, 304.0))

  private val mineralKind = UnitClasses.get(UnitType.Resource_Mineral_Field)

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

  private class PocketPilot(ladder: Boolean) extends Pilot {
    var stands = 0
    var maxStands = 0
    var contactStreak = 0
    var maxContactStreak = 0
    var minGap = Double.PositiveInfinity
    var valveUses = 0
    val violations = scala.collection.mutable.ListBuffer[String]()

    private def walkable(t: Tile): Boolean = {
      val cx = t.x * 32 + 16
      val cy = t.y * 32 + 16
      ! rects.exists { case (x1, y1, x2, y2) =>
        val (lox, hix) = if (x1 < x2) (x1, x2) else (x2, x1)
        val (loy, hiy) = if (y1 < y2) (y1, y2) else (y2, y1)
        cx > lox && cx < hix && cy > loy && cy < hiy
      }
    }

    private def mineralClear(px: Double, py: Double): Boolean = {
      val minerals = mineralField.map { case (x, y) => Pixel(x.toInt, y.toInt) }
      val gases = geysers.map { case (x, y) => Pixel(x.toInt, y.toInt) }
      IsReasonablePositionToRun.clearOfResources(Pixel(px.toInt, py.toInt), minerals, gases)
    }

    private def fleesAway(mx: Double, my: Double, tx: Double, ty: Double, fx: Double, fy: Double): Boolean = {
      val from = math.hypot(mx - fx, my - fy)
      val to = math.hypot(tx - fx, ty - fy)

      to >= from
    }

    private def pickCruise(world: World, me: Body, foe: Body, stridePx: Double, preferLeft: Boolean): Option[(Double, Double)] = {
      val base = math.atan2(me.y - foe.y, me.x - foe.x)
      val s = KiteEngine.shallowRadians
      val ordered = if (preferLeft) Seq(0.0, s, -s, 2 * s, -2 * s) else Seq(0.0, -s, s, -2 * s, 2 * s)
      ordered.view.map(t => {
        val ax = math.cos(base + t)
        val ay = math.sin(base + t)
        val px = me.x + ax * stridePx
        val py = me.y + ay * stridePx
        (px, py, ax, ay)
      }).find { case (px, py, ax, ay) =>
        val tile = Tile((px / 32).toInt, (py / 32).toInt)
        walkable(tile) && mineralClear(px, py) &&
          KiteEngine.corridorClear(Pixel(me.x.toInt, me.y.toInt), Pixel(px.toInt, py.toInt),
            mineralField.map(p => Pixel(p._1.toInt, p._2.toInt)), geysers.map(p => Pixel(p._1.toInt, p._2.toInt))) &&
          KiteEngine.rayClear(Pixel(me.x.toInt, me.y.toInt), Pixel(px.toInt, py.toInt), walkable, 4.0) &&
          world.groundPathExists(me.x, me.y, px, py) && fleesAway(me.x, me.y, px, py, foe.x, foe.y)
      }.map { case (px, py, _, _) => (px, py) }
    }

    private def pickSlide(world: World, me: Body, foe: Body, stridePx: Double, preferLeft: Boolean): Option[(Double, Double)] = {
      val ax = (me.x - foe.x) / math.max(1.0, me.dist(foe))
      val ay = (me.y - foe.y) / math.max(1.0, me.dist(foe))
      val leftBlocked = ! walkable(Tile(((me.x - ay * stridePx) / 32).toInt, ((me.y + ax * stridePx) / 32).toInt)) ||
        ! world.groundPathExists(me.x, me.y, me.x - ay * stridePx, me.y + ax * stridePx)
      val rightBlocked = ! walkable(Tile(((me.x + ay * stridePx) / 32).toInt, ((me.y - ax * stridePx) / 32).toInt)) ||
        ! world.groundPathExists(me.x, me.y, me.x + ay * stridePx, me.y - ax * stridePx)
      val leftPt = (me.x - ay * stridePx, me.y + ax * stridePx)
      val rightPt = (me.x + ay * stridePx, me.y - ax * stridePx)
      val leftFarther = math.hypot(leftPt._1 - foe.x, leftPt._2 - foe.y) >= math.hypot(rightPt._1 - foe.x, rightPt._2 - foe.y)
      KiteEngine.pickWallSlide(leftBlocked, rightBlocked, if (preferLeft) leftFarther else ! leftFarther).flatMap(turn =>
        if (turn == 0.0) None
        else {
          val ca = math.cos(turn)
          val sa = math.sin(turn)
          val base = math.atan2(ay, ax)
          val px = me.x + math.cos(base + turn) * stridePx
          val py = me.y + math.sin(base + turn) * stridePx
          val tile = Tile((px / 32).toInt, (py / 32).toInt)
          if (walkable(tile) && mineralClear(px, py) && world.groundPathExists(me.x, me.y, px, py) &&
            fleesAway(me.x, me.y, px, py, foe.x, foe.y)) Some((px, py))
          else None
        })
    }

    private val scanDirs = 8

    private def pickScan(world: World, me: Body, foe: Body, stridePx: Double): Option[(Double, Double)] = {
      val cands = (0 until scanDirs).map(i => {
        val a = i * 2 * math.Pi / scanDirs
        (me.x + math.cos(a) * stridePx, me.y + math.sin(a) * stridePx)
      }).filter { case (px, py) =>
        val tile = Tile((px / 32).toInt, (py / 32).toInt)
        walkable(tile) && mineralClear(px, py) && world.groundPathExists(me.x, me.y, px, py) &&
          corridorClearCheck(me, px, py)
      }
      if (cands.isEmpty) None
      else Some(cands.maxBy(p => math.hypot(p._1 - foe.x, p._2 - foe.y)))
    }

    private def corridorClearCheck(me: Body, px: Double, py: Double): Boolean = {
      val minerals = mineralField.map(p => Pixel(p._1.toInt, p._2.toInt))
      val gases = geysers.map(p => Pixel(p._1.toInt, p._2.toInt))
      KiteEngine.corridorClear(Pixel(me.x.toInt, me.y.toInt), Pixel(px.toInt, py.toInt), minerals, gases)
    }

    private def pickValve(world: World, me: Body): Option[(Double, Double)] = {
      val pack = world.foes.filter(_.alive)
        .sortBy(me.dist).take(KiteEngine.crowdValveFoes)
        .filter(f => me.dist(f) <= KiteEngine.crowdValveRadiusTiles * 32.0)
      if (pack.isEmpty) return None

      val spot = KiteEngine.centroidAway(
        Pixel(me.x.toInt, me.y.toInt),
        pack.map(f => Pixel(f.x.toInt, f.y.toInt)),
        KiteEngine.crowdValveTiles * 32.0).walkablePixel
      val tile = Tile((spot.x / 32).toInt, (spot.y / 32).toInt)
      val cx = pack.map(_.x).sum / pack.size
      val cy = pack.map(_.y).sum / pack.size
      if (walkable(tile) && world.groundPathExists(me.x, me.y, spot.x, spot.y) &&
        math.hypot(spot.x - cx, spot.y - cy) > math.hypot(me.x - cx, me.y - cy)) {
        valveUses += 1
        Some((spot.x.toDouble, spot.y.toDouble))
      } else None
    }

    override def direct(me: Body, world: World): Directive = {
      val foe = world.nearestFoeOf(me, world.foes, (_, _) => true).getOrElse(return Hold)
      val base = math.atan2(me.y - foe.y, me.x - foe.x)
      val leftProbe = (me.x - math.sin(base) * 100.0, me.y + math.cos(base) * 100.0)
      val rightProbe = (me.x + math.sin(base) * 100.0, me.y - math.cos(base) * 100.0)
      val preferLeft = math.hypot(leftProbe._1 - foe.x, leftProbe._2 - foe.y) >=
        math.hypot(rightProbe._1 - foe.x, rightProbe._2 - foe.y)
      val strides = if (ladder) Seq(12.0, 6.0, 3.0).map(_ * 32.0) else Seq(12.0 * 32.0)
      val pick = strides.view.flatMap(stridePx =>
        pickCruise(world, me, foe, stridePx, preferLeft)
          .orElse(pickSlide(world, me, foe, stridePx, preferLeft))
          .orElse(pickScan(world, me, foe, stridePx))).headOption
        .orElse(if (ladder) pickValve(world, me) else None)
      pick match {
        case Some((px, py)) =>
          stands = 0
          if (mineralProximity(px, py) < 1.8 * 32.0)
            violations += s"spot ($px, $py) inside the mineral ring"
          MoveTo(px, py)
        case None =>
          stands += 1
          maxStands = math.max(maxStands, stands)
          Hold
      }
    }

    def noteContact(gapPx: Double, stood: Boolean): Unit = {
      if (gapPx <= 32.0 && stood) {
        contactStreak += 1
        maxContactStreak = math.max(maxContactStreak, contactStreak)
      } else if ( ! stood) contactStreak = 0
    }

    private def mineralProximity(px: Double, py: Double): Double =
      (mineralField.map(p => math.hypot(px - p._1, py - p._2)) ++
        geysers.map(p => math.hypot(px - p._1, py - p._2))).foldLeft(Double.PositiveInfinity)(math.min)
  }

  private def duel(ladder: Boolean, frames: Int = 900): (Boolean, Int, Int, Double) = {
    val dragoon = new Body(Protoss.Dragoon, 120.0, 120.0, Protoss.Dragoon.maxTotalHealth)
    val zealot = new Body(Protoss.Zealot, 380.0, 160.0, Protoss.Zealot.maxTotalHealth)
    val minerals = mineralField.map { case (x, y) => new Body(mineralKind, x, y, 100000.0) }
    val gases = geysers.map { case (x, y) => new Body(Neutral.Geyser, x, y, 100000.0) }
    val pilot = new PocketPilot(ladder)
    val pilots: Map[Body, Pilot] = Map(dragoon -> (pilot: Pilot), zealot -> (new Pilots.ZombieAttack(_.ours, (500.0, 160.0)): Pilot)) ++
      (minerals ++ gases).map(_ -> (new Pilots.Hold: Pilot))
    val world = new World(Seq(dragoon) ++ minerals ++ gases, Seq(zealot), pilots, Seq(new WallBlock))
    world.blockedRects = rects
    var minGap = Double.PositiveInfinity
    while (world.frame < frames && dragoon.alive && zealot.alive) {
      world.step()
      if (zealot.alive) {
        val gap = dragoon.dist(zealot)
        minGap = math.min(minGap, gap)
        pilot.noteContact(gap, pilot.stands > 0)
      }
    }
    println(s"DIAG ladder=$ladder alive=${dragoon.alive} foeAlive=${zealot.alive} frame=${world.frame} maxStands=${pilot.maxStands} maxContact=${pilot.maxContactStreak} minGap=$minGap valve=${pilot.valveUses} violations=${pilot.violations.size} end=(${dragoon.x.toInt},${dragoon.y.toInt}) foeEnd=(${zealot.x.toInt},${zealot.y.toInt})")
    (dragoon.alive, pilot.maxStands, pilot.violations.size, pilot.maxContactStreak)
  }

  test("a boxed dragoon shortens its stride and valves out instead of standing") {
    val (alive, maxStands, violations, maxContact) = duel(ladder = true)
    assert(violations == 0, s"walked into the mineral corner ${violations} times")
    assert(maxStands <= 12, s"froze in the pocket for $maxStands frames despite the ladder")
    assert(maxContact <= 12, s"posed in contact for $maxContact frames instead of brushing past")
    assert(alive, "died boxed in - the ladder should have bought room")
  }

  test("a full-stride hull parks in the pocket and gets caught") {
    val (alive, maxStands, violations, maxContact) = duel(ladder = false)
    assert(maxStands > 30 || ! alive || maxContact > 30, "the control never froze - the pocket proves nothing")
  }
}
