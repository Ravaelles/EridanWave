package starengine

import Micro.Actions.Combat.Decisioning.Kiting.{Kite, KiteDecision, KiteEscape, KitePress, KiteProfiles, KiteRetreat, KiteSituation, KiteWounds}
import ProxyBwapi.Races.{Protoss, Terran, Zerg}
import org.scalatest.funsuite.AnyFunSuite

/**
 * Kite verdict doctrine, in the engine: the shipped KiteDecision answers
 * whether THIS hull kites THIS frame, and a thin pilot executes the
 * verdict - HoldVolley/HoldGround/HoldShot hold the firing position,
 * Kite yields away, StandDown chases the duel like the old
 * first-claims chain would. The control always yields while cooling and
 * plants nothing, so the verdict pilot must out-damage it while holding
 * its ground. Engine approximations, all documented: pooled HP reads
 * shields as the first 80 damage, engine lings count as closing melee,
 * cargo/boarded states do not exist, latency is a fixed 2 frames,
 * braking glide is zero (instant stops), per-body ids do not exist so
 * the chaser closing trend reads zero and facing reads false.
 */
class KiteDecisionDoctrineSuite extends AnyFunSuite with StarEngineSuite {

  override def tags: Map[String, Set[String]] =
    super.tags.map { case (n, s) => n -> (s + StarEngineTags.Dragoon.name + StarEngineTags.Ling.name + StarEngineTags.Hydra.name + StarEngineTags.PvZ.name) }

  private val profile = KiteProfiles.DragoonVsZerg
  private val ShieldBar = 80
  private val FixedLatency = 2

  /** Stable per-hull ids for the verdict latch (mirrors unit ids). */
  private val unitIds = new scala.collection.mutable.HashMap[Body, Int]()
  private var nextUnitId = 0

  private def uid(me: Body): Int = unitIds.getOrElseUpdate(me, { nextUnitId += 1; nextUnitId })

  private def foesOf(me: Body, world: World): Seq[Body] =
    if (world.ours.contains(me)) world.foes else world.ours

  /** Shipped verdict, thin engine seam: live bodies in, plain snapshot out. */
  private class VerdictPilot extends Pilot {
    val verdicts = new scala.collection.mutable.ArrayBuffer[String]()

    private def snapshot(me: Body, foes: Seq[Body], world: World): KiteSituation = {
      val live = foes.filter(_.alive)
      val nearest = live.sortBy(me.dist).headOption
      val victim = live.filter(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f)).sortBy(me.dist).headOption.orElse(nearest)
      val damageTaken = math.max(0, (me.maxHp - me.hp).toInt)
      val shieldPoints = math.min(ShieldBar, math.max(0, ShieldBar - damageTaken))
      val shieldWound = ShieldBar - shieldPoints
      val chasePx = profile.chaseTiles * 32.0
      val marginPx = profile.enemyMarginTiles * 32.0
      KiteSituation(
        unitId = uid(me),
        isDragoon = me.kind == Protoss.Dragoon,
        isMelee = me.kind.melee,
        raceZerg = true,
        raceTerran = false,
        foeZergUnits = live.exists(_.kind.isZerg),
        foeProtossDuelists = live.exists(f => f.kind == Protoss.Dragoon || f.kind == Protoss.Zealot),
        pureProtossLobby = false,
        meleeChase = live.exists(f => f.kind.melee && me.dist(f) <= chasePx),
        // Closing lings read the chase band, not contact: the absolute
        // owns cooling frames under a press that is still walking in.
        lingChase = live.exists(f => f.kind == Zerg.Zergling && me.dist(f) <= chasePx),
        gunsNear = live.exists(f => ! f.kind.melee && me.damageAgainst(f) > 0 && me.rangeAgainst(f) > 0 && me.dist(f) <= chasePx),
        hydraClosing = live.exists(f => f.kind == Zerg.Hydralisk && me.dist(f) <= chasePx),
        meleeNearMargin = live.exists(f => f.kind.melee && me.dist(f) <= marginPx),
        hasMeleeNearby = live.exists(f => f.kind.melee && me.dist(f) <= marginPx),
        enemyInMargin = live.exists(f => me.dist(f) <= marginPx),
        // Any live threat inside 2.7 tiles, melee or not - mirrors the
        // production seam (whose name lies the same way): the hold
        // cares about contact, never about blades.
        meleeContactHold = live.exists(f => me.dist(f) <= profile.holdContactTiles * 32.0),
        meleeWithinRim = live.exists(f => f.kind.melee && me.dist(f) <= profile.rimMeleeTiles * 32.0),
        meleeWithin2Tiles = live.exists(f => f.kind.melee && me.dist(f) <= 2.0 * 32.0),
        contactCloseKite = live.exists(f => f.kind.melee && me.dist(f) <= profile.kiteContactTiles * 32.0),
        meleeClose27 = live.exists(f => f.kind.melee && me.dist(f) <= 2.7 * 32.0),
        meleeVeryClose25 = live.exists(f => f.kind.melee && me.dist(f) <= 2.5 * 32.0),
        meleeInContactRadius = live.exists(f => f.kind.melee && me.dist(f) <= profile.contactRadiusTiles * 32.0),
        lingClose33 = live.exists(f => f.kind == Zerg.Zergling && me.dist(f) <= profile.lingPressTiles * 32.0),
        meleeClose34 = live.exists(f => f.kind.melee && me.dist(f) <= profile.pvpPressTiles * 32.0),
        nearestEnemyTiles = live.map(f => me.dist(f) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity),
        enemyCanAttackWithBonus = live.exists(f => f.damageAgainst(me) > 0 && f.rangeAgainst(me) > 0 && me.dist(f) - f.rangeAgainst(me) <= KitePress.confirmedPressTiles * 32.0),
        ownRangeTiles = nearest.map(f => me.rangeAgainst(f) / 32.0).getOrElse(Double.PositiveInfinity),
        clearWithin2Tiles = ! live.exists(f => me.dist(f) <= 64.0),
        nothingReachesWithBonus = ! live.exists(f => f.damageAgainst(me) > 0 && f.rangeAgainst(me) > 0 && me.dist(f) <= f.rangeAgainst(me) + profile.rimBonusTiles * 32.0),
        victimInRange = victim.exists(v => me.dist(v) <= me.rangeAgainst(v)),
        cooldownLeft = me.cooldownLeft,
        shieldWound = shieldWound,
        shieldPoints = shieldPoints,
        maxShields = ShieldBar,
        totalHealth = me.hp.toInt,
        hitPoints = me.hp.toInt,
        hasHittable = live.exists(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f)),
        hasVictim = nearest.nonEmpty,
        nearestMeleeTiles = live.filter(_.kind.melee).map(f => me.dist(f) / 32.0).reduceOption(_ min _).getOrElse(Double.PositiveInfinity),
        edgeTiles = nearest.map(f => me.rangeAgainst(f) / 32.0).getOrElse(0.0) - profile.kiteEdgeTiles,
        atEdge = nearest.exists(f => profile.holdsTheEdge(me.dist(f) / 32.0, me.rangeAgainst(f) / 32.0 - profile.kiteEdgeTiles)),
        fastestBladeSpeed = live.filter(_.kind.melee).map(_.speed).reduceOption(_ max _).getOrElse(0.0),
        unitTopSpeed = me.speed,
        dragoonMatesHpTotal = 0,
        dragoonMatesCount = 0,
        hasDesignatedChaser = victim.isDefined,
        chaserGapPx = nearest.map(f => me.dist(f)).getOrElse(Double.PositiveInfinity),
        chaserRangePx = nearest.map(f => f.rangeAgainst(me)).getOrElse(0.0),
        chaserClosingPxPerFrame = 0.0,
        chaserFacingUs = false,
        isVultureChaser = nearest.exists(_.kind == Terran.Vulture),
        chaserTopSpeedPxPerFrame = nearest.map(_.speed).getOrElse(0.0),
        ownRangeVsChaserPx = nearest.map(f => me.rangeAgainst(f)).getOrElse(0.0),
        brakingGlidePx = 0.0,
        latencyFrames = FixedLatency,
        templarNear = false,
        anchorIsBuilding = nearest.exists(_.kind.isBuilding),
        // Pooled-bar split: shields absorb first, so hull HP is what
        // remains past the remaining shields - mirrors the production
        // fullyHealthy read (fresh bar, whole hull).
        fullyHealthy = KiteWounds.isFullyHealthy(
          shieldWound,
          (me.hp - shieldPoints).toInt,
          (me.maxHp - ShieldBar).toInt,
          profile.zergShieldWound),
        // No Scourge on this scenario, so the prey exception never fires.
        preyVictim = false,
        outrangedVictim = nearest.exists(f => me.rangeAgainst(f) < f.rangeAgainst(me)),
        foeSlowLingInMargin = live.exists(f => f.kind == Zerg.Zergling && me.dist(f) <= marginPx),
        foeSpeedLingInMargin = false,
        foeZealotsInMargin = 0,
        matesInMargin = 0,
        packIntact = false,
        attackingMelee = nearest.exists(_.kind.melee),
        victimStill = false,
        victimFacingAway = false,
        framesSinceDamage = if (me.lastDamageFrame < 0) 1000 else 0,
        zealotPackHpTotal = 0,
        zealotPackCount = 0,
        // Unknown strength never stands a press down: whole-side
        // pooled HP stands in for battle skim (scenario scale fits one
        // screen, so the local band is the whole side) - zero with no
        // measured enemy, like the production seam.
        localSkimRatio = {
          val us = world.ours.filter(_.alive).map(_.maxHp).sum
          val foe = live.map(_.maxHp).sum
          if (foe > 0) us / foe else 0.0
        },
        noFriendlyZealots = ! world.ours.exists(o =>
          o.alive && o != me && o.kind == Protoss.Zealot &&
          me.dist(o) <= KiteRetreat.loneGunZealotTiles * 32.0))
    }

    override def direct(me: Body, world: World): Directive = {
      val live = foesOf(me, world).filter(_.alive)
      val verdict = KiteDecision.decide(profile, KiteProfiles.ZealotVsZerg, snapshot(me, live, world))
      verdicts += verdict.getClass.getSimpleName.stripSuffix("$")
      verdict match {
        case Kite(_) =>
          live.sortBy(me.dist).headOption match {
            case Some(f) =>
              val woundWant = (1.0 - me.hp / me.maxHp) * profile.maxOffsetTiles * 32.0
              val walkback = math.max(0, me.cooldownLeft - FixedLatency) * me.speed
              val contact = me.dist(f) <= profile.holdContactTiles * 32.0
              val step = if (contact) KiteEscape.contactYield(woundWant, walkback)
              else KiteEscape.edgeCappedYield(math.min(woundWant, walkback), me.dist(f) / 32.0, me.rangeAgainst(f) / 32.0, profile.kiteEdgeTiles)
              if (step <= 0) Hold
              else {
                val dx = me.x - f.x
                val dy = me.y - f.y
                val d = math.sqrt(dx * dx + dy * dy)
                if (d > 0) MoveTo(me.x + dx / d * step, me.y + dy / d * step) else Hold
              }
            case None => Hold
          }
        case _ =>
          verdict.getClass.getSimpleName.stripSuffix("$") match {
            case "StandDown" => live.filter(f => me.canHit(f) && me.dist(f) <= me.rangeAgainst(f)).sortBy(me.dist).headOption.map(Chase).getOrElse(Hold)
            case _ => Hold
          }
      }
    }
  }

  /** Legacy shape: cooling guns always yield, loaded guns always hold. */
  private class AlwaysKitePilot extends Pilot {
    var yields = 0

    override def direct(me: Body, world: World): Directive = {
      val live = foesOf(me, world).filter(_.alive)
      val foe = live.sortBy(me.dist).headOption.getOrElse(return Hold)
      val hittable = me.dist(foe) <= me.rangeAgainst(foe)
      if (me.cooldownLeft <= profile.loadedCooldownFrames && hittable) return Hold

      val woundWant = (1.0 - me.hp / me.maxHp) * profile.maxOffsetTiles * 32.0
      val walkback = math.max(0, me.cooldownLeft - FixedLatency) * me.speed
      val contact = me.dist(foe) <= profile.holdContactTiles * 32.0
      val step = if (contact) KiteEscape.contactYield(woundWant, walkback) else math.min(woundWant, walkback)
      if (step <= 0) return Hold

      yields += 1
      val dx = me.x - foe.x
      val dy = me.y - foe.y
      val d = math.sqrt(dx * dx + dy * dy)
      if (d > 0) MoveTo(me.x + dx / d * step, me.y + dy / d * step) else Hold
    }
  }

  private case class Outcome(dealt: Double, maxDriftPx: Double, holds: Int, yields: Int, frames: Int, alive: Boolean, first: Option[String])

  private def grind(oursP: Body => Pilot, cooldown: Int, lings: Int = 2, wound: Int = 0, lingDistTiles: Double = 3.0, hydra: Boolean = true, packZealots: Int = 0, packDistTiles: Double = 3.0, extraDragoons: Int = 0): Outcome = {
    val dragoon = new Body(Protoss.Dragoon, 600.0, 900.0, Protoss.Dragoon.maxTotalHealth - wound)
    dragoon.cooldownLeft = cooldown
    // Overwhelming-pack mates: same gun, same clock, their own pilots -
    // the first hull's verdicts still read the pack's skim through the
    // whole-side ratio above.
    val mates = (0 until extraDragoons).map(i => {
      val m = new Body(Protoss.Dragoon, 600.0 + (i + 1) * 40.0, 900.0, Protoss.Dragoon.maxTotalHealth)
      m.cooldownLeft = cooldown

      m
    })
    val heavies = if (hydra) Seq(new Body(Zerg.Hydralisk, 600.0, 900.0 - 3.5 * 32.0, Zerg.Hydralisk.maxTotalHealth)) else Seq.empty
    val pack = (0 until lings).map(i =>
      new Body(Zerg.Zergling, 600.0 + (i - (lings - 1) / 2.0) * 40.0, 900.0 - lingDistTiles * 32.0, Zerg.Zergling.maxTotalHealth))
    val blades = (0 until packZealots).map(i =>
      new Body(Protoss.Zealot, 600.0 + (i - (packZealots - 1) / 2.0) * 40.0, 900.0 - packDistTiles * 32.0, Protoss.Zealot.maxTotalHealth))
    val foes = heavies ++ pack ++ blades
    val pilot = oursP(dragoon)
    val world = new World(Seq(dragoon) ++ mates, foes, (Seq(dragoon).map(o => o -> pilot) ++ mates.map(m => m -> oursP(m)) ++ foes.map(f => f -> new Pilots.ZombieAttack(w => w.ours, (600.0, 1400.0)))).toMap, Seq.empty)
    val total = foes.map(_.hp).sum
    var drift = 0.0
    var f = 0
    while (f < 100 && dragoon.alive) {
      world.step()
      f += 1
      drift = math.max(drift, math.hypot(dragoon.x - 600.0, dragoon.y - 900.0))
    }
    val (holds, yields, first) = pilot match {
      case v: VerdictPilot =>
        val vs = v.verdicts.toVector
        (vs.count(_ != "Kite"), vs.count(_ == "Kite"), vs.headOption)
      case a: AlwaysKitePilot => (0, a.yields, None)
      case _ => (0, 0, None)
    }
    Outcome(total - foes.map(_.hp).sum, drift, holds, yields, f, dragoon.alive, first)
  }

  test("the verdict holds the rim instead of yielding it from frame zero") {
    // Marked just enough to lift the fresh-hold below the bar: the
    // rim owns the firing position, never the wound ladder. Lings
    // wait outside the chase press band on purpose: inside it the ling
    // absolute owns the frame by owner order, and this scenario pins
    // the rim, not the press.
    val rim = grind(_ => new VerdictPilot, cooldown = 9, wound = 10, lingDistTiles = 7.5)
    println(s"DIAG verdict dealt=${rim.dealt.toInt} drift=${rim.maxDriftPx.toInt}px holds=${rim.holds} yields=${rim.yields} frames=${rim.frames} alive=${rim.alive} first=${rim.first}")
    assert(rim.holds > 0, "the verdict never owned a frame - the press walked the hull out of its own reach")
    assert(rim.first.contains("HoldGround"), "the opening frame must hold the firing position, not yield it")
  }

  test("a mirror press kites a cooling dragoon from frame zero") {
    // Dragoons_v_Zealots: blades at 3.0 with a mid-cooldown gun press
    // the verdict open - standing lets blades close for free. Pre-fix
    // this stood down on fresh shields; the 3.4 press owns it now.
    // Profile stays the shared duel (identical values by construction);
    // the duel flags make it a mirror.
    val press = grind(_ => new VerdictPilot, cooldown = 7, lings = 0, wound = 0, hydra = false, packZealots = 2, packDistTiles = 3.0)
    println(s"DIAG mirror dealt=${press.dealt.toInt} drift=${press.maxDriftPx.toInt}px holds=${press.holds} yields=${press.yields} frames=${press.frames} alive=${press.alive} first=${press.first}")
    assert(press.first.contains("Kite"), "a cooling dragoon pressed by blades at 3.0 must yield from frame zero")
    assert(press.yields > 0, "the press must own frames, not just the opening one")
  }

  test("the verdict out-damages always-kite on the same press") {
    val rim = grind(_ => new VerdictPilot, cooldown = 9, wound = 10)
    val kite = grind(_ => new AlwaysKitePilot, cooldown = 9, wound = 10)
    println(s"DIAG verdict dealt=${rim.dealt.toInt} drift=${rim.maxDriftPx.toInt}px; always-kite dealt=${kite.dealt.toInt} drift=${kite.maxDriftPx.toInt}px")
    assert(kite.yields > 0, "the control never yielded - the scenario presses nothing")
    assert(rim.dealt >= kite.dealt, "holding the rim keeps the gun in range instead of donating volleys")
    // One-tile noise band: a loaded control holds by construction while
    // the verdict works its cooling frames - the check catches donated
    // ground, not single steps.
    assert(rim.maxDriftPx <= kite.maxDriftPx + 32.0, "the verdict must not yield more ground than the legacy kite")
  }

  test("a long-empty gun yields even while sturdy and in range") {
    // 2DragUpg_v_3HydraUpg: past the cooldown bar the verdict kites
    // instead of holding the rim - the gun, not the wound, decides.
    val bar = grind(_ => new VerdictPilot, 20, wound = 10)
    println(s"DIAG bar dealt=${bar.dealt.toInt} drift=${bar.maxDriftPx.toInt}px holds=${bar.holds} yields=${bar.yields} frames=${bar.frames} alive=${bar.alive} first=${bar.first}")
    assert(bar.first.contains("Kite"), "a cooling gun past the bar must yield from frame zero, not hold the rim")
    assert(bar.yields > 0, "the bar must own frames, not just the opening one")
  }

  test("hydra-only press kites a fresh hull with no blades around") {
    // The missed condition: melee exemptions never fire without
    // blades, so only the bar moves a fresh hull against guns.
    val bar = grind(_ => new VerdictPilot, 20, lings = 0, wound = 10)
    println(s"DIAG hydra-only dealt=${bar.dealt.toInt} drift=${bar.maxDriftPx.toInt}px holds=${bar.holds} yields=${bar.yields} frames=${bar.frames} alive=${bar.alive} first=${bar.first}")
    assert(bar.first.contains("Kite"), "a fresh cooling hull pressed by hydras alone must yield from frame zero")
    assert(bar.yields > 0, "the bar must own frames against guns alone, not just the opening one")
  }

  test("a fully healthy hull with nothing close holds instead of kiting") {
    // Owner order: full health plus no foe inside 2.7 tiles means hold,
    // even with a long-empty gun and press in the chase band.
    val hold = grind(_ => new VerdictPilot, 20, lings = 0)
    println(s"DIAG healthy-hold dealt=${hold.dealt.toInt} drift=${hold.maxDriftPx.toInt}px holds=${hold.holds} yields=${hold.yields} frames=${hold.frames} alive=${hold.alive} first=${hold.first}")
    assert(hold.first.contains("StandDown"), "a fully healthy hull with the duel out of contact holds its ground")
    assert(hold.holds > 0, "the hold owns frames - standing is a verdict, not an abstain")
  }

  test("a cooling dragoon kites a closing ling at 4.5 while healthy") {
    // Owner order (Drag_v_LingsUpg): the ling absolute owns every
    // cooling frame under a ling press - health never stands the trade.
    // One dragoon against two lings is nowhere near triple skim, so a
    // fresh hull the old rim would have held now yields from frame zero.
    val press = grind(_ => new VerdictPilot, cooldown = 20, wound = 0, lings = 2, lingDistTiles = 4.5, hydra = false)
    println(s"DIAG ling-absolute dealt=${press.dealt.toInt} drift=${press.maxDriftPx.toInt}px holds=${press.holds} yields=${press.yields} frames=${press.frames} alive=${press.alive} first=${press.first}")
    assert(press.first.contains("Kite"), "the ling absolute owns cooling frames under a press - a healthy gun yields like a wounded one")
    assert(press.yields > 0, "the absolute must own frames, not just the opening one")
  }

  test("full shields with triple local eval open standing, then kite as shields scratch") {
    // Owner order (Drag_v_LingsUpg): the only stand in the absolute -
    // an overwhelming pack spends its opening volleys instead of
    // yielding ground to a cleanup. Three fresh guns over two lings
    // read past triple, so the duel opens standing. The pin is the
    // opening, not the whole fight: the first lings that land scratch
    // the shields and the absolute takes over - the kernels hand the
    // frame off live, which is exactly the wound ladder the old rim
    // never owned.
    val stand = grind(_ => new VerdictPilot, cooldown = 20, wound = 0, lings = 2, lingDistTiles = 3.0, hydra = false, extraDragoons = 2)
    println(s"DIAG overwhelm-stand dealt=${stand.dealt.toInt} drift=${stand.maxDriftPx.toInt}px holds=${stand.holds} yields=${stand.yields} frames=${stand.frames} alive=${stand.alive} first=${stand.first}")
    assert(stand.first.contains("HoldGround"), "an overwhelming pack opens standing - the volleys are spent, not donated")
    assert(stand.holds > stand.yields, "the stand owns the fight - the scratch handoff never out-yields the opening trade")
  }
}
