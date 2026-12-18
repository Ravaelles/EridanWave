package starengine

/**
 * Constraints adjust the world after movement, before shooting (SRP: the
 * engine advances, constraints correct). New map rules arrive as new
 * constraints (OCP) - leashes, bounds, teleports - without touching the
 * loop or the pilots.
 */
trait Constraint {

  def apply(world: World): Unit
}

object Constraints {

  /**
   * Static leash, UMS-faithful: bound bodies never stray past maxTiles
   * from the nearest anchor static; crossed the line, they teleport back
   * to its neighborhood (nearTiles out, along their incoming heading).
   * Zerglings on the sunkens map live on exactly this rule.
   */
  final class StaticLeash(
    maxTiles: Double,
    nearTiles: Double,
    isBound: Body => Boolean,
    isAnchor: Body => Boolean) extends Constraint {

    override def apply(world: World): Unit = {
      val anchors = (world.ours ++ world.foes).filter(a => a.alive && isAnchor(a))
      if (anchors.isEmpty) return

      world.ours.foreach(bound => leash(bound, anchors))
      world.foes.foreach(bound => leash(bound, anchors))
    }

    private def leash(bound: Body, anchors: Seq[Body]): Unit = {
      if ( ! bound.alive || ! isBound(bound)) return

      val anchor = anchors.minBy(bound.dist)
      val distTiles = bound.dist(anchor) / 32.0
      if (distTiles <= maxTiles) return

      val dx = bound.x - anchor.x
      val dy = bound.y - anchor.y
      val dist = Math.sqrt(dx * dx + dy * dy)
      if (dist > 0) {
        bound.x = anchor.x + dx / dist * nearTiles * 32.0
        bound.y = anchor.y + dy / dist * nearTiles * 32.0
      } else {
        bound.x = anchor.x + nearTiles * 32.0
        bound.y = anchor.y
      }
    }
  }

  /**
   * Body push (opt-in per scenario, off by default so every
   * existing suite reads bit-for-bit as before): overlapping
   * hulls separate along their center axis to the sum of their
   * radii, half the overlap each - a static hull (speed zero:
   * buildings, turrets) never moves, so the mobile takes the
   * whole overlap. Air passes over ground; loaded cargo rides
   * its hull and burrowed hulls sit out the field. One pass
   * per frame after movement: clusters converge over frames,
   * exactly the cheap form the gap inventory ranked. Radii
   * come from the real UnitClass dimensions (the farthest box
   * edge from center), never from copied numbers.
   */
  final class PushApart(radiusOf: Body => Double) extends Constraint {

    override def apply(world: World): Unit = {
      val bodies = (world.ours ++ world.foes).filter(b =>
        b.alive && b.transport.isEmpty && ! b.burrowed)
      var i = 0
      while (i < bodies.size) {
        var j = i + 1
        while (j < bodies.size) {
          push(bodies(i), bodies(j), radiusOf)
          j += 1
        }
        i += 1
      }
    }

    private def push(a: Body, b: Body, radiusOf: Body => Double): Unit = {
      if (a.kind.isFlyer != b.kind.isFlyer) return
      if (a.speed == 0 && b.speed == 0) return

      val want = radiusOf(a) + radiusOf(b)
      val dx = b.x - a.x
      val dy = b.y - a.y
      val dist = math.sqrt(dx * dx + dy * dy)
      if (dist >= want) return

      val ux = if (dist > 0) dx / dist else 1.0
      val uy = if (dist > 0) dy / dist else 0.0
      val overlap = want - dist
      val shareA = shareOf(a, b)
      val shareB = shareOf(b, a)
      a.x -= ux * overlap * shareA
      a.y -= uy * overlap * shareA
      b.x += ux * overlap * shareB
      b.y += uy * overlap * shareB
    }

    private def shareOf(me: Body, other: Body): Double =
      if (me.speed == 0) 0.0
      else if (other.speed == 0) 1.0
      else 0.5
  }

  object PushApart {

    /** Collision radius from the class box: the farthest
      * dimension edge from the body center, in pixels. */
    def radiusOf(body: Body): Double =
      Seq(body.kind.dimensionLeft, body.kind.dimensionRightExclusive,
        body.kind.dimensionUp, body.kind.dimensionDownExclusive).max.toDouble

    /** The stock push: real radii for every hull. */
    def apply(): PushApart = new PushApart(radiusOf)
  }
}
