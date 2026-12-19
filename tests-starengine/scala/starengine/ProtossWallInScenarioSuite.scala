package starengine

import Micro.Targeting.ProtossWallIn
import ProxyBwapi.Races.Protoss
import bwapi.UpgradeType
import org.scalatest.funsuite.AnyFunSuite

/**
 * Acceptance: Protoss wall-in (owner order). Two Photon Cannons
 * stand behind two Gateways screened by three Zealots and two
 * Dragoons; our three Dragoons must grind the screen and both
 * Gateways down from outside cannon range - cannons alive at
 * the end, our hulls never inside their reach. The pilot
 * replicates the shipped check() flow (dragoon-count pricing,
 * 7.3-tile cannon floor, foe-close step-off) over engine
 * reads; the engine owns firing.
 */
class ProtossWallInScenarioSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Targeting.name + StarEngineTags.PvP.name) }

  private class WallInPilot extends Pilot {
    var minCannonDist = Double.PositiveInfinity

    // Stall tally (owner order): consecutive Hold directives while
    // chewable work (anything but the cannons) still stands - the
    // frozen-for-lack-of-a-decision failure the acceptance run
    // must never pass silently.
    var maxHoldStall: Int = 0
    private var holdStall: Int = 0

    override def direct(me: Body, world: World): Directive = {
      val directive = decideDirective(me, world)
      val workRemains = world.foes.exists(f => f.alive && f.kind != Protoss.PhotonCannon)
      if (directive == Hold && workRemains) {
        holdStall += 1
        if (holdStall > maxHoldStall) maxHoldStall = holdStall
      } else holdStall = 0

      directive
    }

    private def decideDirective(me: Body, world: World): Directive = {
      val foes = world.foes.filter(_.alive)
      val cannons = foes.filter(f => f.kind == Protoss.PhotonCannon)
      val nearestCannon = cannons.sortBy(me.dist).headOption
      nearestCannon.foreach(c => minCannonDist = math.min(minCannonDist, me.dist(c)))
      // Edge tiles, like production: the stand floor and the
      // trigger read edge-to-edge, never center distance - a
      // center-based ring let hulls graze inside cannon ground
      // the shipped step-out would never allow.
      def edgeTilesTo(b: Body): Double =
        (me.dist(b) - Constraints.PushApart.radiusOf(b) -
          Constraints.PushApart.radiusOf(me)) / 32.0

      val cannonTiles = nearestCannon.map(edgeTilesTo).getOrElse(Double.PositiveInfinity)

      // Cannon floor: step back out to the ring edge (production
      // StepOutOfCannon: center distance plus stepOutDelta), never
      // inside it.
      if (nearestCannon.isDefined && cannonTiles < ProtossWallIn.cannonStandTiles) {
        val cannon = nearestCannon.get
        val dx = me.x - cannon.x
        val dy = me.y - cannon.y
        val d = math.max(1.0, math.hypot(dx, dy))
        val out = me.dist(cannon) + ProtossWallIn.stepOutDelta(cannonTiles, ProtossWallIn.cannonStandTiles) * 32.0

        return MoveTo(cannon.x + dx / d * out, cannon.y + dy / d * out)
      }

      // Trigger and pricing: inside fifteen of a cannon, and only
      // with strictly more dragoons than the enemy fields. Outside
      // the band the march owns the approach - the pilot closes
      // on the nearest non-cannon foe until the band is reached.
      // Local pricing (owner order): dragoons inside the trigger ring
      // of the wall (choke approximated by the cannon midpoint, one
      // shared center for the whole line) - the global count priced
      // map-wide strength and stood the mission down for two
      // thousand frames while the local fight was already ours.
      val ringCannons = foes.filter(_.kind == Protoss.PhotonCannon)
      val ringX = ringCannons.map(_.x).sum / ringCannons.size
      val ringY = ringCannons.map(_.y).sum / ringCannons.size
      def inRing(b: Body): Boolean =
        math.hypot(b.x - ringX, b.y - ringY) <= ProtossWallIn.cannonTriggerTiles * 32.0
      val ours = world.ours.count(o => o.alive && o.kind == Protoss.Dragoon && inRing(o))
      val theirs = foes.count(f => f.kind == Protoss.Dragoon && inRing(f))
      if (cannonTiles >= ProtossWallIn.cannonTriggerTiles ||
        ! ProtossWallIn.dragoonAdvantage(ours, theirs))
        return foes.filter(f => f.kind != Protoss.PhotonCannon).sortBy(me.dist).headOption.map(Chase).getOrElse(Hold)

      // Workers first (owner order): a hittable worker in reach dies
      // before warriors and masonry. Weakest first. Hittable reads
      // edge distance, like production targetsInRange - a
      // center-based check strands chewers a pixel outside gun
      // reach of a wide building they outrange in the game.
      def hittable(f: Body): Boolean =
        me.canHit(f) && (me.dist(f) - Constraints.PushApart.radiusOf(f) -
          Constraints.PushApart.radiusOf(me)) <= me.rangeAgainst(f)

      val softestWorker = foes.filter(f =>
        f.kind == Protoss.Probe && hittable(f)).sortBy(_.hp).headOption
      if (softestWorker.isDefined) return Chase(softestWorker.get)

      // Foe on top: step off before trading the volley. The pilot
      // stands in for wall-in plus the duel kite behind it, so
      // the step fires at mutual range - spacing is what keeps
      // zealots off the chewers while they chew. Enemy dragoons
      // are traded with at range instead (the +1 count decides,
      // as the kernel gate promises).
      val units = foes.filter(f => f.kind != Protoss.PhotonCannon && f.kind != Protoss.Gateway)
      val nearestFoe = units.sortBy(me.dist).headOption
      // Wounded / below-mean kite (decide KiteAway, owner order):
      // pooled SE hp never regens shields, so the pure
      // wounded-vs-masonry row - production releases it on shield
      // regen - mirrors as its pressure rows: wounded (past the
      // withdraw wound) or below the squad dragoon mean under
      // fire, with a live attacker and something hittable, steps
      // off the volley to range plus one tile instead of trading.
      val woundedNow = (me.maxHp - me.hp).toInt >= ProtossWallIn.withdrawWound
      val squadHp = world.ours.filter(o => o.alive && o.kind == Protoss.Dragoon).map(_.hp.toInt)
      val attacker = foes.filter(f =>
        f.kind == Protoss.Dragoon && (me.dist(f) - Constraints.PushApart.radiusOf(f) -
          Constraints.PushApart.radiusOf(me)) <= f.rangeAgainst(me)).sortBy(me.dist).headOption
      val belowMean = world.underAttack(me) &&
        ProtossWallIn.belowSquadAverage(me.hp.toInt, squadHp) && attacker.isDefined
      val hittableAny = foes.exists(hittable)
      if (hittableAny && ((woundedNow && attacker.isDefined) || belowMean)) {
        val foe = attacker.get
        val dx = me.x - foe.x
        val dy = me.y - foe.y
        val d = math.max(1.0, math.hypot(dx, dy))
        val stand = me.rangeAgainst(foe) + 32.0

        return MoveTo(foe.x + dx / d * stand, foe.y + dy / d * stand)
      }

      if (nearestFoe.exists(f => me.dist(f) <= me.rangeAgainst(f))) {
        val foe = nearestFoe.get
        val dx = me.x - foe.x
        val dy = me.y - foe.y
        val d = math.max(1.0, math.sqrt(dx * dx + dy * dy))
        val stand = me.rangeAgainst(foe) + 64.0

        return MoveTo(foe.x + dx / d * stand, foe.y + dy / d * stand)
      }

      // Designate the most wounded hittable foe (owner order):
      // Chase commits the engine's pick to it, so the line's fire
      // converges instead of splitting by nearest hull. The
      // zealot-step above still owns close frames; out of range
      // the pilot closes on masonry first (the wall itself),
      // screen units only when no building stands.
      // Cannons never take the volley here (production chewable
      // reads near-side strict <, so a cannon is never its own
      // near piece) - the grind is for the screen and the masonry
      // in front of the guns.
      val weakest = foes.filter(f =>
        f.kind != Protoss.PhotonCannon && hittable(f)).sortBy(_.hp).headOption
      weakest match {
        case Some(target) => Chase(target)
        case None         =>
          // Advance preference (owner order): walk at the nearest
          // worker/warrior standing outside the ring before masonry.
          val standTiles = ProtossWallIn.cannonStandTiles
          val approachFoe = foes.filter(f =>
            ! f.kind.isBuilding && me.canHit(f) && me.dist(f) <= me.kind.sightPixels.toDouble &&
            cannons.forall(c =>
              (f.dist(c) - Constraints.PushApart.radiusOf(c) -
                Constraints.PushApart.radiusOf(f)) / 32.0 >= standTiles)).sortBy(me.dist).headOption
          approachFoe match {
            case Some(foe) => Chase(foe)
            case None      =>
              val gatewaysAlive = foes.filter(f => f.kind == Protoss.Gateway)
              val approach = if (gatewaysAlive.nonEmpty) gatewaysAlive else foes.filter(f => f.kind != Protoss.PhotonCannon)
              approach.sortBy(me.dist).headOption.map(Chase).getOrElse(Hold)
          }
      }
    }
  }

  private def runWall(extraFoes: Seq[Body]): (Boolean, Boolean, Int, Int, Double, Boolean, Int, Int) = {
    val ours = Seq(330.0, 380.0, 430.0).map(y =>
      new Body(Protoss.Dragoon, 150.0, y, Protoss.Dragoon.maxTotalHealth))
    // Singularity Charge researched (the wall-in case): our
    // dragoons shoot at the upgraded 192px while the wall's
    // defenders fight at base range - the BW timing this
    // scenario exists to prove.
    ours.foreach(_.upgrades = Map(UpgradeType.Singularity_Charge -> 1))
    val cannons = Seq(
      new Body(Protoss.PhotonCannon, 700.0, 300.0, Protoss.PhotonCannon.maxTotalHealth),
      new Body(Protoss.PhotonCannon, 700.0, 460.0, Protoss.PhotonCannon.maxTotalHealth))
    val gateways = Seq(
      new Body(Protoss.Gateway, 560.0, 320.0, Protoss.Gateway.maxTotalHealth),
      new Body(Protoss.Gateway, 560.0, 440.0, Protoss.Gateway.maxTotalHealth))
    gateways.foreach(_.passive = true)
    val zealots = Seq(340.0, 390.0, 440.0).map(y =>
      new Body(Protoss.Zealot, 620.0, y, Protoss.Zealot.maxTotalHealth))
    val foeDragoons = Seq(360.0, 410.0).map(y =>
      new Body(Protoss.Dragoon, 650.0, y, Protoss.Dragoon.maxTotalHealth))
    val foes = cannons ++ gateways ++ zealots ++ foeDragoons ++ extraFoes

    // Wall defense holds its ground: zealots only walk out inside
    // a six-tile leash (the chew itself provokes them), dragoons
    // hold their firing line behind the screen - the wall fight,
    // not a suicide charge across the map.
    def zealotDefense: Pilot = new Pilot {
      override def direct(me: Body, world: World): Directive = {
        val nearest = world.ours.filter(_.alive).sortBy(me.dist).headOption
        nearest match {
          case Some(n) if me.dist(n) <= 6.0 * 32.0 => Chase(n)
          case _                                  => Hold
        }
      }
    }
    def dragoonDefense: Pilot = new Pilot {
      override def direct(me: Body, world: World): Directive = {
        val nearest = world.ours.filter(_.alive).sortBy(me.dist).headOption
        val wallStanding = world.foes.exists(f => f.alive && f.kind == Protoss.Gateway)
        nearest match {
          case Some(n) if me.dist(n) <= me.rangeAgainst(n) => Hold
          // The screen holds behind the wall while it stands;
          // once the wall falls it sallies into the open field.
          case Some(n) if ! wallStanding                   => Chase(n)
          case _                                           => Hold
        }
      }
    }
    // (dragoonDefense above is the sally-on-breach model; the
    // spawn line below keeps them behind the wall until then.)
    val pilots = ours.map(o => o -> new WallInPilot) ++
      zealots.map(f => f -> zealotDefense) ++
      foeDragoons.map(f => f -> dragoonDefense)
    val world = new World(ours, foes, pilots.toMap, Seq.empty)
    val deathFrame = scala.collection.mutable.Map.empty[Body, Int]
    val oursDeathFrame = scala.collection.mutable.Map.empty[Body, Int]
    var f = 0
    // The run ends with the wall fight: gateways and the local
    // screen down (production releases the mission there - what
    // marches after that is the duel's mop-up, not this pilot's
    // scope, and far reserves must not drag it across the map).
    while (f < 40000 && (gateways.exists(_.alive) || (zealots ++ foeDragoons).exists(_.alive))) {
      world.step()
      f += 1
      foes.foreach(b => if ( ! b.alive && ! deathFrame.contains(b)) deathFrame(b) = f)
      ours.foreach(b => if ( ! b.alive && ! oursDeathFrame.contains(b)) oursDeathFrame(b) = f)
    }

    val wallPilots = pilots.map(_._2).collect { case p: WallInPilot => p }
    val minCannon = wallPilots.map(_.minCannonDist).min
    val maxStall = wallPilots.map(_.maxHoldStall).reduceOption(_ max _).getOrElse(0)
    println(s"DIAG wall-in gatewaysAlive=${gateways.count(_.alive)} screenAlive=${(zealots ++ foeDragoons).count(_.alive)} cannonsAlive=${cannons.count(_.alive)} oursAlive=${ours.count(_.alive)} minCannonDist=$minCannon oursHp=${ours.map(_.hp).sum.toInt} foeHp=${foes.map(_.hp).sum.toInt} zealotHp=${zealots.map(_.hp).sum.toInt} foeDragHp=${foeDragoons.map(_.hp).sum.toInt} gatewayHp=${gateways.map(_.hp).sum.toInt} cannonHp=${cannons.map(_.hp).sum.toInt} probeDeaths=${foes.filter(_.kind == Protoss.Probe).map(b => deathFrame.get(b)).mkString("[", ",", "]")} gatewayDeaths=${gateways.map(b => deathFrame.get(b)).mkString("[", ",", "]")} screenDeaths=${(zealots ++ foeDragoons).map(b => deathFrame.get(b)).mkString("[", ",", "]")} oursDeaths=${ours.map(b => oursDeathFrame.get(b)).mkString("[", ",", "]")} maxStall=$maxStall oursPos=${ours.map(b => s"${b.x.toInt},${b.y.toInt}@${b.hp.toInt}${if (b.alive) "" else "DEAD"}").mkString("[", ";", "]")} foePos=${(zealots ++ foeDragoons).map(b => s"${b.x.toInt},${b.y.toInt}@${b.hp.toInt}${if (b.alive) "" else "DEAD"}").mkString("[", ";", "]")} frames=$f")
    val probes = foes.filter(_.kind == Protoss.Probe)
    val firstGatewayDeath = gateways.flatMap(g => deathFrame.get(g)).reduceOption(_ min _).getOrElse(Int.MaxValue)
    val lastGatewayDeath = gateways.flatMap(g => deathFrame.get(g)).reduceOption(_ max _).getOrElse(Int.MaxValue)
    val probesFirst = probes.forall(pr => deathFrame.get(pr).exists(_ < firstGatewayDeath))
    (gateways.forall(g => ! g.alive),
      (zealots ++ foeDragoons).forall(f => ! f.alive),
      cannons.count(_.alive),
      ours.count(_.alive),
      minCannon,
      probesFirst,
      lastGatewayDeath,
      maxStall)
  }

  test("three dragoons grind the screen and both gateways outside cannon range") {
    val (gatewaysDead, screenDead, cannonsAlive, oursAlive, minCannon, _, lastGatewayDeath, maxStall) = runWall(Seq.empty)
    assert(gatewaysDead, "both gateways are destroyed")
    assert(screenDead, "the whole screen is destroyed")
    assert(cannonsAlive == 2, "both cannons survive untouched")
    assert(minCannon >= 7.0 * 32.0 - 16.0, "our dragoons never enter cannon range")
    // Owner order: every chewer comes home alive, the wall falls
    // promptly, and no hull ever stands undecided while work
    // remains - a forty-thousand-frame end-state alone would pass
    // a hull frozen for half of it.
    assert(oursAlive == 3, "every chewer survives the grind")
    assert(lastGatewayDeath <= 4000, "the gateways fell late - the line stalled at the wall")
    assert(maxStall == 0, "a chewer held position undecided while chewable work remained")
  }

  test("local advantage chews the wall even when the global count is behind") {
    // Owner order (BetaStar wall-in delay): three extra enemy
    // dragoons a map away make the GLOBAL count ours 3v5 - the old
    // pricing stood the mission down for two thousand frames. The
    // fight at the wall is 3v2 locally, and local pricing takes it.
    val reserves = Seq(3800.0, 3850.0, 3900.0).map(y =>
      new Body(Protoss.Dragoon, 3900.0, y, Protoss.Dragoon.maxTotalHealth))
    val (gatewaysDead, screenDead, cannonsAlive, oursAlive, minCannon, _, lastGatewayDeath, maxStall) = runWall(reserves)
    assert(gatewaysDead, "both gateways are destroyed on local pricing")
    assert(screenDead, "the whole screen is destroyed on local pricing")
    assert(cannonsAlive == 2, "both cannons survive untouched on local pricing")
    // Owner order: local pricing must not cost a hull either -
    // the wounded/below-mean kite rows keep every chewer alive.
    assert(oursAlive == 3, "every chewer survives the local-priced chew")
    assert(lastGatewayDeath <= 4000, "the gateways fell late on local pricing - the line stalled")
    assert(maxStall == 0, "a chewer held position undecided on local pricing")
    assert(minCannon >= 7.0 * 32.0 - 16.0, "our dragoons never enter cannon range")
  }

  test("distance bands: advance past 7.3, workers before warriors before masonry, floor holds") {
    // Owner order (complex wall-in): beyond the ring the line
    // advances and harvests in preference order - probes standing
    // in the lane die before either gateway falls - and no hull
    // ever closes inside the cannon floor while doing it.
    val probes = Seq(380.0, 420.0).map(y =>
      new Body(Protoss.Probe, 480.0, y, Protoss.Probe.maxTotalHealth))
    val (gatewaysDead, screenDead, cannonsAlive, oursAlive, minCannon, probesFirst, lastGatewayDeath, maxStall) = runWall(probes)
    assert(probesFirst, "workers in reach die before any gateway falls")
    assert(gatewaysDead, "both gateways are destroyed after the workers")
    assert(screenDead, "the whole screen is destroyed")
    assert(cannonsAlive == 2, "both cannons survive untouched")
    assert(minCannon >= 7.0 * 32.0 - 16.0, "our dragoons never enter cannon range")
    assert(oursAlive == 3, "every chewer survives the band harvest")
    assert(lastGatewayDeath <= 4000, "the gateways fell late after the workers - the line stalled")
    assert(maxStall == 0, "a chewer held position undecided during the band harvest")
  }

  test("an attacked below-average chewer kites off while healthy hulls keep chewing") {
    // Owner order: shot and below the squad mean for its type, the
    // chewer steps off instead of trading; at or above the mean it
    // stands with the line. The damaged hull starts in the enemy
    // dragoon's range but outside every step-off trigger (cannon
    // floor and foe-too-close both clear), so only the average
    // rule moves it. Control: plain wall-in pilot trades and dies.
    class DamagedPilot(withKite: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val squadHp = world.ours.filter(o => o.alive && o.kind == Protoss.Dragoon).map(_.hp.toInt)
        val attacker = world.foes.filter(f =>
          f.alive && f.kind == Protoss.Dragoon && me.dist(f) <= f.rangeAgainst(me)).sortBy(me.dist).headOption
        def kiteAway(foe: Body): Directive = {
          val dx = me.x - foe.x
          val dy = me.y - foe.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val stand = me.rangeAgainst(foe) + 32.0
          MoveTo(foe.x + dx / d * stand, foe.y + dy / d * stand)
        }
        if (withKite && world.underAttack(me) && ProtossWallIn.belowSquadAverage(me.hp.toInt, squadHp) && attacker.isDefined)
          kiteAway(attacker.get)
        else attacker match {
          case Some(foe) if me.dist(foe) / 32.0 <= ProtossWallIn.closeFoeTiles + 1.5 => kiteAway(foe)
          case Some(foe) => Chase(foe)
          case None      => Hold
        }
      }
    }

    def runDamaged(withKite: Boolean): (Body, Body, Int) = {
      val damaged = new Body(Protoss.Dragoon, 560.0, 380.0, 90.0)
      damaged.upgrades = Map(UpgradeType.Singularity_Charge -> 1)
      val healthy = Seq(330.0, 430.0).map(y =>
        new Body(Protoss.Dragoon, 350.0, y, Protoss.Dragoon.maxTotalHealth))
      healthy.foreach(_.upgrades = Map(UpgradeType.Singularity_Charge -> 1))
      val cannon = new Body(Protoss.PhotonCannon, 700.0, 180.0, Protoss.PhotonCannon.maxTotalHealth)
      val gateway = new Body(Protoss.Gateway, 560.0, 320.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val foeDrag = new Body(Protoss.Dragoon, 730.0, 380.0, Protoss.Dragoon.maxTotalHealth)
      foeDrag.upgrades = Map(UpgradeType.Singularity_Charge -> 1)
      val damagedPilot: Pilot = new DamagedPilot(withKite)
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        damaged -> damagedPilot,
        cannon -> new Pilots.Hold,
        foeDrag -> new Pilots.Hold) ++ healthy.map(h => h -> new WallInPilot).toMap
      val world = new World(healthy :+ damaged, Seq(cannon, gateway, foeDrag), pilots, Seq.empty)
      var f = 0
      while (f < 3000 && foeDrag.alive) { world.step(); f += 1 }
      (damaged, foeDrag, f)
    }

    val (treated, treatedFoe, treatedFrames) = runDamaged(withKite = true)
    val (control, controlFoe, controlFrames) = runDamaged(withKite = false)
    println(s"DIAG kite-treated alive=${treated.alive} hp=${treated.hp.toInt} x=${treated.x.toInt} foeAlive=${treatedFoe.alive} frames=$treatedFrames")
    println(s"DIAG kite-control alive=${control.alive} hp=${control.hp.toInt} x=${control.x.toInt} foeAlive=${controlFoe.alive} frames=$controlFrames")
    assert(treated.alive, "the below-average chewer stayed in the trade and died")
    assert(treated.hp < 90.0, "the treated chewer was never actually attacked - the scenario does not discriminate")
    assert( ! control.alive, "the control chewer traded at the mean and lived - the scenario does not discriminate")
  }

  test("near the choke and far from main, the kite step heads home instead of sideways") {
    // Owner order: inside five tiles of the choke and past fifteen
    // ground tiles from our main, every step-off walks the main
    // road home - sideways mills at the wall ran chewers back
    // into the fire they stepped off. The pilot mirrors the
    // shipped step-off branches on engine reads (attacked, below
    // the squad mean, attacker in range); the home walk is a
    // committed BW move order - once issued it stands until the
    // hull is inside the main exemption. Control: the radial
    // step-off point alone. The cannon body is a passive choke
    // marker (the step-off, not cannon fire, is on trial); the
    // healthy hulls only set the squad mean.
    class HomeKitePilot(choke: Body, mainHeart: (Double, Double), withHome: Boolean) extends Pilot {
      private var headingHome = false

      override def direct(me: Body, world: World): Directive = {
        val distMain = math.hypot(me.x - mainHeart._1, me.y - mainHeart._2) / 32.0
        if (headingHome && distMain <= ProtossWallIn.kiteHomeMainTiles) headingHome = false
        if (headingHome) return MoveTo(mainHeart._1, mainHeart._2)

        val squadHp = world.ours.filter(o => o.alive && o.kind == Protoss.Dragoon).map(_.hp.toInt)
        val attacker = world.foes.filter(f =>
          f.alive && f.kind == Protoss.Dragoon && me.dist(f) <= f.rangeAgainst(me)).sortBy(me.dist).headOption
        if (world.underAttack(me) && ProtossWallIn.belowSquadAverage(me.hp.toInt, squadHp) && attacker.isDefined) {
          val foe = attacker.get
          val distToChoke = me.dist(choke) / 32.0
          if (withHome && ProtossWallIn.kitesHome(distToChoke, distMain)) {
            headingHome = true

            return MoveTo(mainHeart._1, mainHeart._2)
          }

          val dx = me.x - foe.x
          val dy = me.y - foe.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val stand = me.rangeAgainst(foe) + 32.0

          MoveTo(foe.x + dx / d * stand, foe.y + dy / d * stand)
        } else Hold
      }
    }

    def runHome(withHome: Boolean): Body = {
      val damaged = new Body(Protoss.Dragoon, 580.0, 360.0, 90.0)
      damaged.upgrades = Map(UpgradeType.Singularity_Charge -> 1)
      val healthy = Seq(100.0, 140.0).map(y =>
        new Body(Protoss.Dragoon, 350.0, y, Protoss.Dragoon.maxTotalHealth))
      val choke = new Body(Protoss.PhotonCannon, 700.0, 300.0, Protoss.PhotonCannon.maxTotalHealth)
      choke.passive = true
      val foeDrag = new Body(Protoss.Dragoon, 730.0, 380.0, Protoss.Dragoon.maxTotalHealth)
      foeDrag.upgrades = Map(UpgradeType.Singularity_Charge -> 1)
      val mainHeart = (-2000.0, 0.0)
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        damaged -> new HomeKitePilot(choke, mainHeart, withHome),
        foeDrag -> new Pilots.Hold) ++ healthy.map(h => h -> new Pilots.Hold).toMap
      val world = new World(healthy :+ damaged, Seq(choke, foeDrag), pilots, Seq.empty)
      var f = 0
      while (f < 3000 && damaged.alive) { world.step(); f += 1 }
      damaged
    }

    val treated = runHome(withHome = true)
    val control = runHome(withHome = false)
    println(s"DIAG kitehome treated alive=${treated.alive} hp=${treated.hp.toInt} x=${treated.x.toInt}")
    println(s"DIAG kitehome control alive=${control.alive} hp=${control.hp.toInt} x=${control.x.toInt}")
    assert(treated.alive, "the homeward chewer died on the road home")
    assert(control.alive, "the radial control died too - the scenario does not discriminate")
    assert(treated.x < control.x - 200.0, "the near-choke step-off never headed for the main base")
  }

  test("an attacked chewer inside cannon range steps back out instead of planting at the ring") {
    // Owner order: taking cannon fire inside the stand floor, the
    // chewer steps straight back at least a quarter tile per
    // frame until out (production kernel stepBackWhenAttacked,
    // mirrored here on engine reads - StarEngine ranges are
    // center-based, so center tiles play the edge-tiles role).
    // Control stands and chews, donating volleys at the ring.
    class StepBackPilot(cannon: Body, gateway: Body, withStepBack: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val cannonTiles = me.dist(cannon) / 32.0
        if (withStepBack && world.underAttack(me) && ProtossWallIn.stepBackWhenAttacked(underAttack = true, edgeTilesToCannon = cannonTiles)) {
          val dx = me.x - cannon.x
          val dy = me.y - cannon.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val out = d + ProtossWallIn.attackedStepBackTiles * 32.0
          MoveTo(cannon.x + dx / d * out, cannon.y + dy / d * out)
        } else Chase(gateway)
      }
    }

    def runStepBack(withStepBack: Boolean): (Body, Double) = {
      val dragoon = new Body(Protoss.Dragoon, 500.0, 300.0, 90.0)
      dragoon.upgrades = Map(UpgradeType.Singularity_Charge -> 1)
      val cannon = new Body(Protoss.PhotonCannon, 700.0, 300.0, Protoss.PhotonCannon.maxTotalHealth)
      val gateway = new Body(Protoss.Gateway, 560.0, 320.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        dragoon -> new StepBackPilot(cannon, gateway, withStepBack),
        cannon -> new Pilots.Hold)
      val world = new World(Seq(dragoon), Seq(cannon, gateway), pilots, Seq.empty)
      var f = 0
      while (f < 2000 && dragoon.alive) { world.step(); f += 1 }
      (dragoon, me1Dist(dragoon, cannon))
    }

    def me1Dist(a: Body, b: Body): Double = math.hypot(a.x - b.x, a.y - b.y)

    val (treated, treatedDist) = runStepBack(withStepBack = true)
    val (control, controlDist) = runStepBack(withStepBack = false)
    println(s"DIAG stepback treated alive=${treated.alive} hp=${treated.hp.toInt} dist=${treatedDist.toInt}")
    println(s"DIAG stepback control alive=${control.alive} hp=${control.hp.toInt} dist=${controlDist.toInt}")
    assert(treated.alive, "the stepping chewer died inside cannon range anyway")
    assert(treated.hp < 90.0, "the treated chewer was never actually shot at - the scenario does not discriminate")
    assert(treatedDist >= ProtossWallIn.cannonStandTiles * 32.0, "the treated chewer never stepped out of the floor band")
    assert(! control.alive || controlDist < ProtossWallIn.cannonStandTiles * 32.0, "the control chewer left the band without the step-back - the scenario does not discriminate")
  }

  test("a quiet shielded chewer creeps a tenth tile at a time until the wall is in reach") {
    // Owner order: shields at the hold floor or better, no attack
    // started in 35 frames, not attacking now, position unchanged
    // for 5 frames - one 0.1-tile step toward the piece per quiet
    // window; a loaded gun at the shield floor steps the same way
    // without waiting for the quiet window (BetaStar creep flap).
    // The pilot mirrors creepReady + gunLoaded on engine reads
    // (pooled hp stands in for shields; attack frames stamp when
    // the target enters reach; position history is the pilot's
    // own 5-frame lookback). Control holds forever; the low-
    // shield arm must not creep at all.
    class CreepPilot(target: Body, withCreep: Boolean) extends Pilot {
      private val history = scala.collection.mutable.ArrayBuffer.empty[(Double, Double)]
      private var lastAttackFrame: Int = -100000

      override def direct(me: Body, world: World): Directive = {
        history += ((me.x, me.y))
        val frame = world.frame
        if (me.dist(target) <= me.rangeAgainst(target)) {
          lastAttackFrame = frame

          return Chase(target)
        }

        val movedTiles =
          if (frame >= ProtossWallIn.creepStillFrames) {
            val (px, py) = history(frame - ProtossWallIn.creepStillFrames)
            math.hypot(me.x - px, me.y - py) / 32.0
          } else 0.0
        // Mirror of the shipped verdict inputs: the quiet creep
        // window, or a loaded gun at the shield floor (owner
        // order vs the BetaStar creep flap) - the stripped arm
        // below the floor still never creeps.
        if (withCreep && (ProtossWallIn.creepReady(
          shieldPoints = me.hp.toInt,
          framesSinceAttack = frame - lastAttackFrame,
          attackingNow = false,
          movedTiles = movedTiles) ||
          (ProtossWallIn.gunLoaded(me.cooldownLeft) && ProtossWallIn.shieldsHold(me.hp.toInt)))) {
          val dx = target.x - me.x
          val dy = target.y - me.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val step = ProtossWallIn.creepStepTiles * 32.0
          MoveTo(me.x + dx / d * step, me.y + dy / d * step)
        } else Hold
      }
    }

    def runCreep(withCreep: Boolean, hp: Double): (Body, Double) = {
      val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, hp)
      val gateway = new Body(Protoss.Gateway, 600.0, 0.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val pilot = new CreepPilot(gateway, withCreep)
      val world = new World(Seq(dragoon), Seq(gateway), Map(dragoon -> pilot), Seq.empty)
      var f = 0
      var minDist = dragoon.dist(gateway)
      while (f < 4000) {
        world.step(); f += 1
        minDist = math.min(minDist, dragoon.dist(gateway))
        if (dragoon.dist(gateway) <= dragoon.rangeAgainst(gateway)) f = 4000
      }
      (dragoon, minDist)
    }

    val (treated, treatedMin) = runCreep(withCreep = true, hp = Protoss.Dragoon.maxTotalHealth)
    val (control, controlMin) = runCreep(withCreep = false, hp = Protoss.Dragoon.maxTotalHealth)
    val (stripped, strippedMin) = runCreep(withCreep = true, hp = 15.0)
    println(s"DIAG creep treated minDist=${treatedMin.toInt} control minDist=${controlMin.toInt} stripped minDist=${strippedMin.toInt}")
    assert(treatedMin < 200.0, "the creeping chewer never closed to firing reach")
    assert(controlMin >= 590.0, "the control hull moved without the creep - the scenario does not discriminate")
    assert(strippedMin >= 590.0, "the stripped hull crept below the shield floor")
  }

  test("zealots hold fifteen tiles, flee the floor latch, and close only for melee on dragoons") {
    // Owner order: blades hold at fifteen tiles off the cannon,
    // hard floor eight with an 8 -> 15 flee latch, and close
    // inside fifteen only with shields at thirty plus an enemy
    // melee warrior within three tiles of a friendly dragoon.
    // The pilot mirrors check()'s zealot branch on engine reads
    // (edge tiles from the real radii, pooled hp for shields);
    // the cannon and bystanders are passive so geometry speaks.
    // Control mirrors no ring at all: the same goal walks in.
    class ZealotRingPilot(cannon: Body, goal: (Double, Double), dragoon: Body, foeMelee: Body, withRing: Boolean) extends Pilot {
      private val flee = new Utilities.Latch

      override def direct(me: Body, world: World): Directive = {
        if ( ! withRing) return MoveTo(goal._1, goal._2)

        val edgeTiles = (me.dist(cannon) -
          Constraints.PushApart.radiusOf(cannon) - Constraints.PushApart.radiusOf(me)) / 32.0
        val fleeing = flee(1,
          fires    = ProtossWallIn.zealotInsideFloor(edgeTiles),
          releases = ! ProtossWallIn.zealotInsideHold(edgeTiles),
          initial  = false)
        val meleeNear = foeMelee.alive && foeMelee.seenByOpponent &&
          (foeMelee.dist(dragoon) - Constraints.PushApart.radiusOf(foeMelee) -
            Constraints.PushApart.radiusOf(dragoon)) / 32.0 < ProtossWallIn.zealotMeleeGuardTiles
        if ( ! fleeing && ProtossWallIn.zealotInsideHold(edgeTiles) &&
          ProtossWallIn.zealotMayApproach(me.hp.toInt, meleeNear)) {
          MoveTo(goal._1, goal._2)
        } else if (fleeing || ProtossWallIn.zealotInsideHold(edgeTiles)) {
          val dx = me.x - cannon.x
          val dy = me.y - cannon.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val ringCenter = Constraints.PushApart.radiusOf(cannon) +
            Constraints.PushApart.radiusOf(me) + ProtossWallIn.zealotHoldTiles * 32.0
          MoveTo(cannon.x + dx / d * ringCenter, cannon.y + dy / d * ringCenter)
        } else MoveTo(goal._1, goal._2)
      }
    }

    def runRing(withRing: Boolean, hp: Double, startEdgeTiles: Double, meleeOnDragoon: Boolean): (Double, Double) = {
      val cannon = new Body(Protoss.PhotonCannon, 0.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
      cannon.passive = true
      val zealot = new Body(Protoss.Zealot, 0.0, 0.0, hp)
      val radii = Constraints.PushApart.radiusOf(cannon) + Constraints.PushApart.radiusOf(zealot)
      zealot.x = radii + startEdgeTiles * 32.0
      val dragoon = new Body(Protoss.Dragoon, 900.0, 400.0, Protoss.Dragoon.maxTotalHealth)
      dragoon.passive = true
      val foeMelee = new Body(Protoss.Zealot, if (meleeOnDragoon) 964.0 else 900.0,
        if (meleeOnDragoon) 400.0 else -2000.0, Protoss.Zealot.maxTotalHealth)
      foeMelee.passive = true
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        zealot -> new ZealotRingPilot(cannon, (0.0, 0.0), dragoon, foeMelee, withRing),
        dragoon -> new Pilots.Hold,
        foeMelee -> new Pilots.Hold)
      val world = new World(Seq(zealot, dragoon), Seq(cannon, foeMelee), pilots, Seq.empty)
      var minEdge = Double.PositiveInfinity
      var f = 0
      while (f < 800) {
        world.step(); f += 1
        val edge = (zealot.dist(cannon) - Constraints.PushApart.radiusOf(cannon) -
          Constraints.PushApart.radiusOf(zealot)) / 32.0
        minEdge = math.min(minEdge, edge)
      }
      val finalEdge = (zealot.dist(cannon) - Constraints.PushApart.radiusOf(cannon) -
        Constraints.PushApart.radiusOf(zealot)) / 32.0
      (minEdge, finalEdge)
    }

    val (holdMin, holdFinal) = runRing(withRing = true, hp = Protoss.Zealot.maxTotalHealth, startEdgeTiles = 20.0, meleeOnDragoon = false)
    val (chargeMin, _) = runRing(withRing = false, hp = Protoss.Zealot.maxTotalHealth, startEdgeTiles = 20.0, meleeOnDragoon = false)
    val (_, fleeFinal) = runRing(withRing = true, hp = Protoss.Zealot.maxTotalHealth, startEdgeTiles = 7.0, meleeOnDragoon = false)
    val (closeMin, _) = runRing(withRing = true, hp = Protoss.Zealot.maxTotalHealth, startEdgeTiles = 20.0, meleeOnDragoon = true)
    val (richMin, _) = runRing(withRing = true, hp = 25.0, startEdgeTiles = 20.0, meleeOnDragoon = true)
    println(s"DIAG zealotring holdMin=${holdMin} holdFinal=${holdFinal} chargeMin=${chargeMin} fleeFinal=${fleeFinal} closeMin=${closeMin} poorMin=${richMin}")
    assert(holdMin >= 14.0, "the ringed zealot closed inside the hold ring without the exception")
    assert(holdFinal >= 14.5, "the ringed zealot did not settle at the hold ring")
    assert(chargeMin < 1.0, "the control never walked in - the scenario does not discriminate")
    assert(fleeFinal >= 14.5, "the floor-crossing zealot did not flee back out to fifteen")
    assert(closeMin < 10.0, "the exception zealot never closed inside the hold ring for the melee")
    assert(richMin >= 14.0, "the under-shielded zealot closed inside fifteen on melee alone")
  }

  test("at dragoon parity the chewer shoots the passing zealot instead of flapping retreat") {
    // Owner order (BetaStar f6906 flap): while the wall mission
    // stands, engagement claims the frame above the parity gate -
    // a zealot walking past point-blank gets shot, not a duel
    // retreat alternating with formation dress standing still.
    // Control mirrors the old decline: duel retreat owns the
    // hull, the zealot crosses untouched.
    class ParityPilot(zealot: Body, gateway: Body, hoisted: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val zealotInRange = zealot.alive && me.dist(zealot) <= me.rangeAgainst(zealot)
        if (hoisted && zealotInRange) return Chase(zealot)

        if ( ! hoisted) {
          // Old flow declined at parity; the duel retreat mirror
          // owns the hull from outside its own range.
          if (zealot.alive && me.dist(zealot) <= 160.0) {
            val dx = me.x - zealot.x
            val dy = me.y - zealot.y
            val d = math.max(1.0, math.hypot(dx, dy))

            return MoveTo(me.x + dx / d * 256.0, me.y + dy / d * 256.0)
          }

          return Hold
        }
        // Parity creep (new flow): tenth-tile steps at the wall.
        val dx = gateway.x - me.x
        val dy = gateway.y - me.y
        val d = math.max(1.0, math.hypot(dx, dy))
        MoveTo(me.x + dx / d * (ProtossWallIn.creepStepTiles * 32.0), me.y + dy / d * (ProtossWallIn.creepStepTiles * 32.0))
      }
    }

    def runParity(hoisted: Boolean): (Body, Body) = {
      val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, Protoss.Dragoon.maxTotalHealth)
      val second = new Body(Protoss.Dragoon, -1000.0, 0.0, Protoss.Dragoon.maxTotalHealth)
      val zealot = new Body(Protoss.Zealot, -600.0, 100.0, Protoss.Zealot.maxTotalHealth)
      val gateway = new Body(Protoss.Gateway, 900.0, 0.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val foeD1 = new Body(Protoss.Dragoon, 2000.0, 300.0, Protoss.Dragoon.maxTotalHealth)
      val foeD2 = new Body(Protoss.Dragoon, 2000.0, -300.0, Protoss.Dragoon.maxTotalHealth)
      val zealotPilot = new Pilot {
        override def direct(me: Body, world: World): Directive = MoveTo(900.0, 100.0)
      }
      val pilots: Map[Body, Pilot] = Map[Body, Pilot](
        dragoon -> new ParityPilot(zealot, gateway, hoisted),
        second -> new Pilots.Hold,
        zealot -> zealotPilot,
        foeD1 -> new Pilots.Hold,
        foeD2 -> new Pilots.Hold)
      val world = new World(Seq(dragoon, second), Seq(zealot, gateway, foeD1, foeD2), pilots, Seq.empty)
      var f = 0
      while (f < 600) { world.step(); f += 1 }
      (dragoon, zealot)
    }

    val (treated, treatedZealot) = runParity(hoisted = true)
    val (control, controlZealot) = runParity(hoisted = false)
    println(s"DIAG parity treated dragoonX=${treated.x.toInt} zealotHp=${treatedZealot.hp.toInt} control dragoonX=${control.x.toInt} zealotHp=${controlZealot.hp.toInt}")
    assert(treatedZealot.hp <= 140.0, "the passing zealot crossed untouched under the hoisted engagement")
    assert(controlZealot.hp == controlZealot.maxHp, "the control zealot was shot without the hoist - the scenario does not discriminate")
  }

  test("a wounded holder creeps at the wall instead of planting under ProtossWallHold") {
    // Owner order (BetaStar f10440 flap): while the mission
    // stands, the wounded branch creeps a tenth tile at the
    // nearest building instead of holding in place alternating
    // with formation dress. Control is the old hold.
    class WoundPilot(target: Body, creeps: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val wounded = me.maxHp - me.hp >= ProtossWallIn.withdrawWound
        if (wounded && creeps) {
          val dx = target.x - me.x
          val dy = target.y - me.y
          val d = math.max(1.0, math.hypot(dx, dy))
          MoveTo(me.x + dx / d * (ProtossWallIn.creepStepTiles * 32.0), me.y + dy / d * (ProtossWallIn.creepStepTiles * 32.0))
        } else if (wounded) Hold
        else Chase(target)
      }
    }

    def runWound(creeps: Boolean): Body = {
      val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, 100.0)
      val gateway = new Body(Protoss.Gateway, 600.0, 0.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val pilot = new WoundPilot(gateway, creeps)
      val world = new World(Seq(dragoon), Seq(gateway), Map(dragoon -> pilot), Seq.empty)
      var f = 0
      while (f < 600) { world.step(); f += 1 }
      dragoon
    }

    val treated = runWound(creeps = true)
    val control = runWound(creeps = false)
    println(s"DIAG woundcreep treatedX=${treated.x.toInt} controlX=${control.x.toInt}")
    assert(treated.x >= 32.0, "the wounded hull never crept off its hold point")
    assert(control.x == 0.0, "the control hull moved under the old hold - the scenario does not discriminate")
  }

  test("a weak dragoon never trades with the cannon and keeps past seven and a half tiles") {
    // Owner order: at or below 60 total HP the chewer does not
    // attack defensive buildings and stays farther than 7.5
    // tiles from them. The pilot mirrors the verdict order
    // (step-out above shooting) on engine reads; the control
    // is the old pick: nearest piece, cannon included.
    class WeakStaticPilot(cannon: Body, gateway: Body, weakRule: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        val cannonTiles = me.dist(cannon) / 32.0
        val weak = ProtossWallIn.weakStaticStands(me.hp.toInt)
        if (weakRule && weak && ProtossWallIn.weakStaticTooClose(cannonTiles)) {
          val dx = me.x - cannon.x
          val dy = me.y - cannon.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val out = ProtossWallIn.weakStaticStandTiles * 32.0

          return MoveTo(cannon.x + dx / d * out, cannon.y + dy / d * out)
        }

        if (me.dist(gateway) <= me.rangeAgainst(gateway)) return Chase(gateway)

        if (weakRule && weak) {
          val dx = gateway.x - me.x
          val dy = gateway.y - me.y
          val d = math.max(1.0, math.hypot(dx, dy))

          return MoveTo(me.x + dx / d * (ProtossWallIn.creepStepTiles * 32.0), me.y + dy / d * (ProtossWallIn.creepStepTiles * 32.0))
        }

        Chase(cannon)
      }
    }

    def runWeak(weakRule: Boolean): (Body, Body) = {
      val dragoon = new Body(Protoss.Dragoon, 500.0, 0.0, 60.0)
      val cannon = new Body(Protoss.PhotonCannon, 700.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
      val gateway = new Body(Protoss.Gateway, 1100.0, 0.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val pilot = new WeakStaticPilot(cannon, gateway, weakRule)
      val world = new World(Seq(dragoon), Seq(cannon, gateway),
        Map(dragoon -> pilot, cannon -> new Pilots.Hold), Seq.empty)
      var f = 0
      while (f < 600 && dragoon.alive) { world.step(); f += 1 }
      (dragoon, cannon)
    }

    val (treated, treatedCannon) = runWeak(weakRule = true)
    val (control, controlCannon) = runWeak(weakRule = false)
    val treatedDist = treated.dist(treatedCannon)
    println(s"DIAG weakstatic treated alive=${treated.alive} dist=${treatedDist.toInt} cannonHp=${treatedCannon.hp.toInt} control alive=${control.alive} cannonHp=${controlCannon.hp.toInt}")
    assert(treated.alive, "the weak chewer died pressing the cannon ground")
    assert(treatedCannon.hp == treatedCannon.maxHp, "the weak chewer traded with the defensive building")
    assert(treatedDist >= ProtossWallIn.weakStaticStandTiles * 32.0 - 8.0, "the weak chewer ended inside the standoff")
    assert(controlCannon.hp < controlCannon.maxHp, "the control never engaged the cannon - the scenario does not discriminate")
  }

  test("the idle fallback pushes at the nearest building but the cannon floor stops it") {
    // Owner order (BetaStar f10830): a hull the verdict declines
    // inside the mission zone claims ProtossWallInIdle - a forced
    // walk at the nearest enemy building instead of formation
    // dress. The owner gate: the push must never enter cannon
    // ground - decide()'s floor legs run before the fallback
    // every frame, so the step-out owns the crossing. The pilot
    // mirrors that order on shipped kernels (weak static floor,
    // cannon stand floor, idleClaims); the cannon is passive so
    // geometry speaks. Control mirrors the old decline: Hold.
    class IdlePilot(cannon: Body, gateway: Body, withIdle: Boolean) extends Pilot {
      override def direct(me: Body, world: World): Directive = {
        def edgeTo(b: Body): Double =
          (me.dist(b) - Constraints.PushApart.radiusOf(b) -
            Constraints.PushApart.radiusOf(me)) / 32.0

        def stepOut(b: Body, edge: Double, targetEdge: Double): Directive = {
          val dx = me.x - b.x
          val dy = me.y - b.y
          val d = math.max(1.0, math.hypot(dx, dy))
          val out = me.dist(b) + ProtossWallIn.stepOutDelta(edge, targetEdge) * 32.0
          MoveTo(b.x + dx / d * out, b.y + dy / d * out)
        }

        val edgeCannon = edgeTo(cannon)
        // Floor legs first, exactly as decide() orders them.
        if (edgeCannon < ProtossWallIn.cannonStandTiles) {
          stepOut(cannon, edgeCannon, ProtossWallIn.cannonStandTiles)
        } else if (ProtossWallIn.weakStaticStands(me.hp.toInt) &&
          ProtossWallIn.weakStaticTooClose(edgeCannon)) {
          stepOut(cannon, edgeCannon, ProtossWallIn.weakStaticStandTiles)
        } else {
          // Stripped hull: the verdict declines (shields under the
          // floor) - the idle fallback is the only claim left.
          val nearMission = math.min(edgeCannon, edgeTo(gateway))
          if (withIdle && ProtossWallIn.idleClaims(hasPieces = true, nearMission)) {
            val building = Seq(cannon, gateway).minBy(edgeTo)
            MoveTo(building.x, building.y)
          } else Hold
        }
      }
    }

    def runIdle(withIdle: Boolean): (Double, Double, Double) = {
      val cannon = new Body(Protoss.PhotonCannon, 0.0, 0.0, Protoss.PhotonCannon.maxTotalHealth)
      val dragoon = new Body(Protoss.Dragoon, 0.0, 0.0, 15.0)
      val radii = Constraints.PushApart.radiusOf(cannon) +
        Constraints.PushApart.radiusOf(dragoon)
      cannon.x = radii + 14.0 * 32.0
      cannon.passive = true
      val gateway = new Body(Protoss.Gateway, radii + 14.0 * 32.0 + 400.0, 300.0, Protoss.Gateway.maxTotalHealth)
      gateway.passive = true
      val pilot = new IdlePilot(cannon, gateway, withIdle)
      val world = new World(Seq(dragoon), Seq(cannon, gateway),
        Map(dragoon -> pilot, cannon -> new Pilots.Hold), Seq.empty)
      def edgeNow: Double =
        (dragoon.dist(cannon) - Constraints.PushApart.radiusOf(cannon) -
          Constraints.PushApart.radiusOf(dragoon)) / 32.0
      var minEdge = edgeNow
      var f = 0
      while (f < 1200) {
        world.step(); f += 1
        minEdge = math.min(minEdge, edgeNow)
      }
      (minEdge, edgeNow, dragoon.x)
    }

    val (treatedMin, treatedFinal, treatedX) = runIdle(withIdle = true)
    val (controlMin, controlFinal, controlX) = runIdle(withIdle = false)
    println(s"DIAG idlepush treatedMin=${treatedMin} treatedFinal=${treatedFinal} treatedX=${treatedX.toInt} controlMin=${controlMin} controlFinal=${controlFinal} controlX=${controlX.toInt}")
    assert(treatedFinal <= 8.5, "the idle push never closed on the building")
    assert(treatedMin >= ProtossWallIn.cannonStandTiles - 0.5, "the idle push entered cannon ground - the floor legs did not stop it")
    assert(controlFinal >= 13.5, "the control moved without the idle fallback - the scenario does not discriminate")
    assert(controlX <= 1.0, "the control hull walked without the idle fallback")
  }
}
