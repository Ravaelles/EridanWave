package Micro.Actions

import org.scalatest.funsuite.AnyFunSuite

import scala.sys.process._

/**
 * Behavior-contract registry (owner order): no raw class or object in the
 * unit-control packages may take control of combat units without
 * inheriting BehaviorContract. Taking control means taking a unit (or a
 * squad of them) and writing: BWAPI orders, destinations, targets,
 * intents, verdicts, latches, commits or frame claims.
 *
 * Buckets (unlisted touching declarations fail the build until they are
 * contracted or exempted with a reason; stale entries fail too):
 * - contracted: extends BehaviorContract (directly or via Action,
 *   BehaviorStage, TargetedSpell). Verified by the extends clause; no
 *   list needed, any subtype passes.
 * - mustContract: id-keyed verdict buses, invisible to the signature
 *   scan, asserted as subtypes anyway.
 * - exemptPure: curated proof that the famous pure kernels take no units
 *   and write no orders (AdjustLine and friends). Machine-verified.
 * - exemptRead: takes units but returns only data (audit-verified, no
 *   order paths); reason recorded. Readers never seize frames.
 * Seq-erased unit collections are invisible to the scan; the audits
 * (git log) classified the current ones, reviewers check new ones.
 */
class BehaviorContractRegistrySuite extends AnyFunSuite {

  private val roots = Seq(
    "src/Micro/Actions",
    "src/Micro/Agency",
    "src/Tactic/Squads",
    "src/Tactic/Missions",
    "src/Micro/Formation",
    "src/Micro/Targeting",
    "src/Micro/Coordination")

  /** Id-keyed verdict buses: must inherit anyway. */
  private val mustContract: Set[String] = Set(
    "Tactic.Squads.Decisions.MotionVerdict",
    "Tactic.Squads.Decisions.RetreatVerdict",
    "Tactic.Squads.Decisions.TankVerdict",
    "Tactic.Squads.Decisions.PackCohesion")

  /** Curated proof: famous pure kernels take no units and write no orders. */
  private val exemptPure: Set[String] = Set(
    "Micro.Actions.Combat.Decisioning.Formation.AdjustLineBack",
    "Micro.Actions.Combat.Decisioning.Formation.AdjustLineVerdict",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteWounds",
    "Micro.Actions.Combat.Decisioning.Kiting.KitePress",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteVolley",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteSlowlot",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteCrowd",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteRetreat",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteEscape",
    "Micro.Actions.Combat.Decisioning.Kiting.DuelScope",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteDecision",
    "Micro.Actions.Combat.Decisioning.Skirmish.FightRules",
    "Micro.Actions.Combat.Decisioning.Combat.DuelOrder",
    "Micro.Actions.Combat.Decisioning.Kiting.FacingAway",
    "Micro.Actions.Combat.Decisioning.Kiting.HoldToShoot",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteYield",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteTo",
    "Micro.Actions.Combat.Decisioning.Kiting.SteadyGround",
    "Micro.Actions.Combat.Decisioning.Kiting.MaintainRangeFromYourTarget",
    "Micro.Actions.Combat.Decisioning.Kiting.ClusterSafety",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteAwayAsDragoon",
    "Micro.Actions.Combat.Decisioning.Pack.ZealotPack",
    "Micro.Actions.Combat.Decisioning.Pack.PreyDrive",
    "Micro.Actions.Combat.Maneuvering.Withdraw",
    "Micro.Actions.Combat.Maneuvering.RangedReach",
    "Micro.Actions.Combat.Maneuvering.DOdge",
    "Micro.Actions.Combat.Maneuvering.DownhillPathfinder",
    "Micro.Actions.Combat.Maneuvering.FleeRelocation",
    "Micro.Actions.Combat.Maneuvering.MineralLineHeat",
    "Micro.Actions.Combat.Maneuvering.AirFlee",
    "Micro.Actions.Combat.Maneuvering.CornerAntiStuckGuard",
    "Micro.Actions.Combat.Maneuvering.WorkerThreatFlee",
    "Micro.Actions.Transportation.DropSafety",
    "Micro.Formation.FormationFlanking",
    "Micro.Formation.MarchFormation",
    "Micro.Targeting.DarkTemplarHunt",
    "Micro.Targeting.DarkTemplarTargets",
    "Micro.Targeting.DemiseGate",
    "Micro.Targeting.KeepCurrent",
    "Micro.Targeting.OverlordSnipe",
    "Micro.Targeting.ReaverContainTarget",
    "Micro.Targeting.RepairerSnipe",
    "Micro.Targeting.SearchSpots",
    "Micro.Targeting.SharedFocus",
    "Micro.Targeting.SquadConsensus",
    "Micro.Targeting.StickyAnchor",
    "Micro.Targeting.TargetChaff",
    "Micro.Targeting.TargetPick",
    "Micro.Targeting.TargetRecall",
    "Micro.Targeting.TradeSense",
    "Micro.Targeting.WallBreach",
    "Tactic.Missions.drops.FerryTargetScoring",
    "Tactic.Missions.drops.StormDropEnergy",
    "Tactic.Squads.Decisions.RetreatForbidden",
    "Tactic.Squads.Decisions.SlotDiscipline",
    "Tactic.Squads.Decisions.SquadRally",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteVerdict",
    "Micro.Formation.FormationStyleMarch",
    "Micro.Targeting.TargetOverrideFilter",
    "Micro.Targeting.TargetingStrategy",
    "Tactic.Missions.evaluation.MissionHarass",
    "Tactic.Missions.evaluation.MissionHistory",
    "Tactic.Missions.evaluation.MissionRepeatGate",
    "Tactic.Missions.evaluation.MissionVerdict",
    "Tactic.Squads.Decisions.LoneMarch",
    "Tactic.Squads.Decisions.MainMarch",
    "Tactic.Squads.Decisions.MarchFacts",
    "Tactic.Squads.Decisions.MarchLabel",
    "Tactic.Squads.Decisions.SquadMarch",
    "Tactic.Squads.Decisions.StrongMarch",
    "Tactic.Squads.Decisions.ToothlessMarch",
    "Micro.Actions.Combat.Decisioning.Combat.Kernels.ContainFire",
    "Micro.Actions.Combat.Decisioning.Combat.Kernels.CrucialAirSnipe",
    "Micro.Actions.Combat.Decisioning.Combat.Kernels.IdleAttack",
    "Micro.Actions.Combat.Decisioning.Combat.Kernels.SuicideEngage",
    "Micro.Actions.Combat.Decisioning.Combat.Kernels.TankHug",
    "Micro.Actions.Protoss.Zealot.Leash.LeashDecision",
    "Micro.Actions.Protoss.Zealot.Leash.LeashVerdict",
    "Micro.Actions.Combat.Decisioning.Combat.Kernels.Techniques",
    "Micro.Actions.Combat.Decisioning.Formation.StaticStandoff",
    "Micro.Actions.Combat.Decisioning.Combat.EngageAdvance",
    "Micro.Actions.Combat.Decisioning.Combat.Shared.VolleyHold")

  /** Readers: take units, return data, write nothing (audit-verified). */
  private val exemptRead: Map[String, String] = Map(
    "Micro.Actions.Combat.Decisioning.Combat.Engage.DuelGate" -> "duel permission, safety, worth and veto reads; caller executes",
    "Micro.Actions.Combat.Decisioning.Combat.Technique.TankVote" -> "tank verdict tick from frame-fresh inputs; caller sequences",
    "Micro.Actions.Combat.Decisioning.Combat.Technique.RetreatVote" -> "retreat bus tick from frame-fresh inputs; caller sequences",
    "Tactic.Squads.MarchTerminus" -> "terminus selection plus verdict ticks; MarchOrders walks",
    "Tactic.Squads.MarchHome" -> "retreat destination (slot, override, choke anchor); no orders",
    "Micro.Actions.Combat.Decisioning.Combat.Dress.DressSnapshot" -> "dress reads, verdicts and gates; legs walk the vintage",
    "Micro.Actions.Combat.Decisioning.Combat.DodgeGate" -> "dodge gate seam over the DOdge kernel; callers execute",
    "Micro.Actions.Combat.Decisioning.Combat.Engage.AdvanceGate" -> "advance vote plus game reads; CombatEngagement sequences",
    "Micro.Actions.Combat.Decisioning.Combat.Engage.PursuitLatch" -> "pursuit latch plus pure vote; caller holds",
    "Micro.Actions.Combat.Decisioning.Combat.Engage.EngagementAudit" -> "frame ledgers and shadows; decides nothing",
    "Micro.Actions.Combat.Decisioning.Combat.Engage.BreakFormation" -> "break-formation resolution; caller sequences",
    "Micro.Actions.Combat.Maneuvering.IsReasonablePositionToRun" -> "run-spot verdict kernels plus per-game cluster cache; callers issue",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteSituation" -> "fact snapshot for KiteDecision; decides nothing",
    "Micro.Actions.Combat.Decisioning.Combat.Kite.KiteAway.Place" -> "destination pixels for the kite leg; caller issues",
    "Micro.Actions.Protoss.Zealot.Leash.LeashSituation" -> "fact snapshot for LeashDecision; decides nothing",
    "Micro.Actions.Combat.Decisioning.Combat.FightSnapshot" -> "snapshot builder; decides nothing",
    "Micro.Actions.Combat.Decisioning.Kiting.KiteProfiles" -> "forUnit routes to a profile; kernels stay pure",
    "Micro.Actions.Combat.Decisioning.Kiting.CorsairSafety" -> "returns a margin in pixels",
    "Micro.Actions.Protoss.Dragoon.DragoonPackStand" -> "class predicate plus pure shouldStand",
    "Micro.Actions.Protoss.Zealot.ZealotRushScoring" -> "numeric field score, no orders",
    "Micro.Actions.Protoss.Zealot.ZealotShieldBattery" -> "battery pick, caller shoots",
    "Micro.Actions.Protoss.ReaverShuttle.ReaverShuttlePair" -> "passenger/ride/status lookups and goal pixels",
    "Tactic.Squads.Decisions.MarchDress" -> "pure kernels; thin seams return numbers/pixels",
    "Tactic.Squads.Decisions.MarchUnit" -> "read snapshot DTO",
    "Micro.Targeting.TerranWallIn" -> "wall legality rows",
    "Micro.Targeting.WallInBan" -> "ban predicate plus game-coupled banned read; caller holds",
    "Micro.Formation.Formation" -> "placement geometry; walkers read slots",
    "Micro.Formation.GuardGeometry" -> "guard ring geometry",
    "Micro.Formation.WallGaps" -> "gap geometry",
    "Micro.Formation.FormationZone" -> "zone geometry",
    "Micro.Formation.UnassignedFormation" -> "fallback placements",
    "Micro.Formation.FormationEmpty" -> "empty placements",
    "Micro.Formation.FormationStandard" -> "standard placements",
    "Micro.Formation.FormationSimple" -> "simple placements",
    "Micro.Actions.Basic.WorkerCombatSupport" -> "worker fight anchor check; caller moves",
    "Micro.Actions.Combat.Decisioning.Combat.Shared.CombatDistances" -> "approach/hold/chase spacing numbers",
    "Micro.Actions.Combat.Decisioning.Combat.Shared.CombatSituation" -> "read-only combat facts; decides nothing",
    "Micro.Actions.Combat.Decisioning.Formation.OverwhelminglyStronger" -> "strength gate; caller skips dressing",
    "Micro.Actions.Combat.Decisioning.Skirmish.HandleEnemyCombatBuildings" -> "ordered static-defense gate; narrows behavior",
    "Micro.Actions.Combat.Decisioning.Skirmish.NoRetreat" -> "never-retreat registry; caller holds",
    "Micro.Actions.Combat.Decisioning.Skirmish.TankHold" -> "standoff predicate vs siege tanks",
    "Micro.Actions.Combat.Spells.Spell" -> "caster gate; caller casts",
    "Micro.Actions.Combat.Spells.Terran.CloakPolicy" -> "cloak table and gates; caller toggles",
    "Micro.Actions.Protoss.ReaverShuttle.PairArbiter" -> "shuttle order decider; sealed order value",
    "Micro.Actions.Protoss.ReaverShuttle.ReaverBoardGate" -> "boarding veto predicate",
    "Micro.Actions.Protoss.ReaverShuttle.ReaverShuttleFlight" -> "loaded-shuttle flee geometry",
    "Micro.Actions.Protoss.Zealot.ZealotRushAssessment" -> "rush trade assessment; caller stands",
    "Micro.Actions.Protoss.Zealot.ZealotRushTargets" -> "rush victim pick; caller walks",
    "Micro.Actions.Scouting.CitadelSweep" -> "latched scout sweep; legs execute",
    "Micro.Actions.Scouting.Defense.PylonTrapSearch" -> "trap placement search; caller builds",
    "Micro.Agency.Agency" -> "per-frame scheduler; rebuilds agents",
    "Micro.Agency.AgencySortOrder" -> "issue order sort; caller issues",
    "Micro.Agency.Agent" -> "per-unit intents and history; delegates",
    "Micro.Agency.AttackDelay" -> "safe order timing; caller issues",
    "Micro.Agency.CommanderCore" -> "shared push and fuse helpers",
    "Micro.Agency.CommanderOrder" -> "waypoint clearance; caller moves",
    "Micro.Agency.Destination" -> "raw/waypoint pixel slot",
    "Micro.Agency.DestinationStack" -> "layered destination stack",
    "Micro.Agency.Ridesharing" -> "passenger reservations; caller boards",
    "Micro.Agency.SquadIntention" -> "squad order sheet; caller reads",
    "Micro.Agency.Traffic" -> "push priorities; caller separates",
    "Micro.Coordination.Coordinator" -> "shared battle-read caches",
    "Micro.Coordination.DamageTracker" -> "incoming damage prediction",
    "Micro.Coordination.Healing" -> "heal assignment map",
    "Micro.Coordination.Pathing.GridPathOccupancy" -> "blocker counts per tile",
    "Micro.Coordination.Pushing.CircularPush" -> "radial separation force",
    "Micro.Coordination.Pushing.Explosions.ExplosionEMP" -> "circular dodge force",
    "Micro.Coordination.Pushing.Explosions.ExplosionInfestedTerran" -> "ground-only dodge force",
    "Micro.Coordination.Pushing.Explosions.ExplosionIrradiateSplash" -> "dodge force around irradiated unit",
    "Micro.Coordination.Pushing.Explosions.ExplosionPsionicStorm" -> "dodge force around live storm",
    "Micro.Coordination.Pushing.Explosions.ExplosionScarab" -> "dodge force at scarab impact",
    "Micro.Coordination.Pushing.Explosions.ExplosionSpiderMineBlast" -> "dodge force at mine blast",
    "Micro.Coordination.Pushing.Explosions.ExplosionSpiderMineTrigger" -> "keep-out force at trigger radius",
    "Micro.Coordination.Pushing.Explosions.SpiderMineMath" -> "mine blast prediction",
    "Micro.Coordination.Pushing.LinearPush" -> "corridor push force",
    "Micro.Coordination.Pushing.Push" -> "push interface; force vectors",
    "Micro.Coordination.Pushing.Pushes" -> "tile-indexed push registry",
    "Micro.Coordination.Pushing.UnitLinearGroundPush" -> "ground lane push",
    "Micro.Formation.Formations" -> "formation factory; emits layouts",
    "Micro.Targeting.CarrierTankHuntSeam" -> "wing interceptors read; decides nothing",
    "Micro.Targeting.CarrierTargets" -> "hittable ranking; caller picks",
    "Micro.Targeting.FiltersRequired.TargetFilterAntiAir" -> "flying-actor predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterCanAttack" -> "capability check; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterCannonDiscipline" -> "cannon discipline vote; caller decides",
    "Micro.Targeting.FiltersRequired.TargetFilterDragoonStaticFirst" -> "static-first vote; caller decides",
    "Micro.Targeting.FiltersRequired.TargetFilterEnemy" -> "ownership check; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterFocus" -> "override vote for assigned targets",
    "Micro.Targeting.FiltersRequired.TargetFilterForceStatic" -> "forced-attack discipline vote",
    "Micro.Targeting.FiltersRequired.TargetFilterHallCleanup" -> "lone hall vote; caller decides",
    "Micro.Targeting.FiltersRequired.TargetFilterMissing" -> "existence check; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterOverlord" -> "overlord deprioritizer; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterPointBlank" -> "point-blank override vote",
    "Micro.Targeting.FiltersRequired.TargetFilterReaver" -> "reaver actor predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterRush" -> "early-game predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterScourge" -> "scourge actor predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterScout" -> "scout discipline predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterStayCloaked" -> "cloak discipline predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterType" -> "type check; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterVsTank" -> "tank-danger predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterVulture" -> "vulture predicate; votes only",
    "Micro.Targeting.FiltersRequired.TargetFilterWallBust" -> "wall-bust override vote",
    "Micro.Targeting.FiltersRequired.TargetFilterWorkerDiscipline" -> "worker discipline vote; chases only Terrans",
    "Micro.Targeting.FiltersSituational.TargetFilterCombatants" -> "combatant predicate; votes only",
    "Micro.Targeting.FiltersSituational.TargetFilterPotshot" -> "potshot predicate; votes only",
    "Micro.Targeting.FiltersSituational.TargetFilterVisibleInRange" -> "visibility range check; votes only",
    "Micro.Targeting.FiltersSituational.TargetFilterWhitelist" -> "membership test; votes only",
    "Micro.Targeting.FocusFire" -> "shared target vote; caller applies",
    "Micro.Targeting.FocusMemory" -> "per-game queue ledger; stores only",
    "Micro.Targeting.MeleeFocus" -> "shared chew calculator; caller duels",
    "Micro.Targeting.TargetFilter" -> "legality predicate; Target decides",
    "Micro.Targeting.TargetScoring" -> "damage scoring helpers; numbers only",
    "Tactic.Missions.evaluation.KillCredits" -> "cost-vs-kills ledger",
    "Tactic.Missions.routing.DropManifest" -> "seat matching; caller boards",
    "Tactic.Missions.routing.DropRoute" -> "vision-avoiding pathing; caller flies",
    "Tactic.Squads.ContainStatus" -> "cached contain answer",
    "Tactic.Squads.Decisions.CanBeatTanksDefence" -> "supply gate vs sieged tanks",
    "Tactic.Squads.Decisions.CanBreakThroughTanks" -> "trade math vs tank line",
    "Tactic.Squads.Decisions.CatchUpMarch" -> "reinforcement latch; legs execute",
    "Tactic.Squads.Decisions.MarchGates" -> "first-claim routing table",
    "Tactic.Squads.Decisions.RetreatExtraPenalties" -> "strength discounts; caller holds",
    "Tactic.Squads.Decisions.RetreatHome" -> "local combat eval and retreat-continuation reads (local skim, road home); callers vote and walk",
    "Tactic.Squads.Decisions.SquadState" -> "state machine gating behaviors",
    "Tactic.Squads.Group.FriendlyUnitGroup" -> "friendly list bridge",
    "Tactic.Squads.Group.GenericFriendlyUnitGroup" -> "ad-hoc friendly wrapper",
    "Tactic.Squads.Group.GenericUnitGroup" -> "ad-hoc enemy wrapper",
    "Tactic.Squads.Group.TFriendlyUnitGroup" -> "consensus helpers",
    "Tactic.Squads.Group.UnitGroup" -> "unit-set interface with queries",
    "Tactic.Squads.Qualities.Qualities" -> "unit trait catalog",
    "Tactic.Squads.Qualities.QualityCounter" -> "weighted quality counts",
    "Tactic.Squads.SquadForming" -> "march vs guard chooser",
    "Tactic.Squads.Squads" -> "squad registry; commissions squads",
    "Tactic.Squads.defense.BaseGuardPost" -> "home guard placement rule")

  private val unitish = Seq(
    "FriendlyUnitInfo",
    "UnitInfo",
    "EnemyUnitInfo",
    "Squad",
    "FriendlyUnitGroup",
    "TFriendlyUnitGroup",
    "UnitGroup",
    "Combat",
    "MarchUnit")

  private def simpleName(full: String): String = full.split('.').last

  private def tripwired(simple: String): Boolean =
    simple.endsWith("Verdict") || simple.endsWith("Commander") ||
      simple.endsWith("Mission") || simple.endsWith("Target") ||
      simple.endsWith("Targets") || simple.endsWith("March") ||
      simple.endsWith("Arbiter") || simple.endsWith("Order") ||
      simple.startsWith("Squad") || simple.startsWith("Mission") ||
      simple.startsWith("Commander") || simple.startsWith("Target") ||
      simple.startsWith("March")

  private def repoRoot: java.io.File = {
    val root = new java.io.File("git rev-parse --show-toplevel".!!.trim)
    assert(root.isDirectory, "must run with the repo root resolvable via git")
    root
  }

  test("no raw controller in the unit-control packages") {
    val root = repoRoot
    val files = roots.flatMap(r => collect(new java.io.File(root, r)))
    assert(files.nonEmpty, "no source files scanned; check the repo root")

    val seen = scala.collection.mutable.Set[String]()
    val violations = scala.collection.mutable.Buffer[String]()
    val grouped = scala.collection.mutable.LinkedHashMap[String, scala.collection.mutable.Buffer[(String, String, String)]]()
    files.foreach(path => {
      val pkg = packageOf(path, root)
      val text = read(path)
      splitDecls(text, pkg).foreach { case (kind, key, head, body) =>
        seen += key
        grouped.getOrElseUpdate(key, scala.collection.mutable.Buffer.empty) += ((kind, head, body))
      }
    })
    grouped.foreach { case (key, decls) =>
      // The enforced ancestor exempts itself: the contract is the requirement.
      if (key.endsWith(".BehaviorContract")) ()
      else {
      val contracted = decls.exists(d => extendsContract(d._2))
      val touches = decls.exists(d => touchesUnits(d._2, d._3))
      val writes = decls.exists(d => writesOrders(d._3))
        if (mustContract.contains(key) && ! contracted) {
          violations += s"$key: id-keyed verdict bus without BehaviorContract"
        } else if (exemptPure.contains(key)) {
          if (touches) violations += s"$key: exemptPure but takes units"
          else if (writes) violations += s"$key: exemptPure but writes orders"
        } else if (exemptRead.contains(key)) {
          if (contracted) violations += s"$key: exemptRead but already contracted (move it out)"
          else if (writes) violations += s"$key: exemptRead but writes orders (contract it)"
          else if ( ! touches) violations += s"$key: exemptRead but takes no units (drop it or move to exemptPure)"
        } else if (touches && writes && ! contracted) {
          violations += s"$key: takes units AND writes orders without BehaviorContract"
        } else if (touches && ! writes && ! contracted) {
          violations += s"$key: takes units without BehaviorContract (contract it or exempt with reason)"
        } else if ( ! touches && ! contracted && tripwired(simpleName(key))) {
          violations += s"$key: tripwire name without BehaviorContract (contract it or exempt with reason)"
        }
      }
    }
    (exemptPure ++ mustContract).foreach(name => {
      if ( ! seen(name)) violations += s"$name: registry entry without a scanned declaration (stale)"
    })
    exemptRead.keys.foreach(name => {
      if ( ! seen(name)) violations += s"$name: registry entry without a scanned declaration (stale)"
    })
    assert(violations.isEmpty,
      "raw controllers without BehaviorContract:\n" + violations.distinct.sorted.mkString("\n"))
  }

  test("the cohesion recall has one door: verdict, never the raw latch") {
    // Owner order (BetaStar spread/ball): five readers used to
    // recompute the recall inputs and tick the latch behind each
    // other's backs. PackCohesion.verdict is the only door now -
    // direct holdRejoin/shouldRejoin/row calls outside the kernel
    // fail here until they move behind the typed verdict.
    val root = repoRoot
    val files = roots.flatMap(r => collect(new java.io.File(root, r)))
      .filter(_.getName != "PackCohesion.scala")
    val doors = Seq("PackCohesion.holdRejoin(", "PackCohesion.shouldRejoin(", "PackCohesion.row(",
      "isInstanceOf[PackCohesion.Verdict")
    val offenders = files.flatMap(path => {
      val text = strip(read(path))
      doors.filter(text.contains).map(d => s"${path.getPath}: $d")
    })
    assert(offenders.isEmpty,
      "cohesion latch reached behind the verdict door:\n" + offenders.sorted.mkString("\n"))
  }

  private def collect(dir: java.io.File): Seq[java.io.File] = {
    if ( ! dir.isDirectory) return Seq.empty

    dir.listFiles.toSeq.flatMap(f =>
      if (f.isDirectory) collect(f)
      else if (f.getName.endsWith(".scala")) Seq(f)
      else Seq.empty)
  }

  private def packageOf(path: java.io.File, root: java.io.File): String = {
    val rel = root.toURI.relativize(path.toURI).getPath
    val noExt = rel.stripSuffix(".scala")
    val noFile = noExt.substring(0, math.max(0, noExt.lastIndexOf('/')))
    val dotted = noFile.replace('/', '.')
    if (dotted.startsWith("src.")) dotted.stripPrefix("src.") else dotted
  }

  private def read(path: java.io.File): String =
    scala.io.Source.fromFile(path).mkString

  private val declStart =
    """(?m)^(\s*)(?:@\S+\s+|private\[.*?\]\s+|final\s+|sealed\s+|abstract\s+|case\s+|private\s+|implicit\s+)*(object|class|trait)\s+([A-Za-z0-9_]+)""".r

  private def splitDecls(text: String, pkg: String): Seq[(String, String, String, String)] = {
    // One entry per top-level declaration; nested content belongs to the
    // enclosing entry (triaged as one unit). Companion object+class pairs
    // merge by key. No raw controller can hide: untouched entries pass
    // silently, everything else must be contracted or exempt with a reason.
    val stripped = strip(text)
    val noChars = stripped.replaceAll("""'(?:\\.|[^'\\])*'""", "''")
    val lines = noChars.split("\n", -1)
    val collected = scala.collection.mutable.Map[String, (String, StringBuilder, StringBuilder)]()
    val order = scala.collection.mutable.Buffer[String]()
    def keyOf(kind: String, name: String): String = pkg + "." + name
    var current: String = null
    var ci = 0
    while (ci < lines.length) {
      val ln = lines(ci)
      val m = declStart.findFirstMatchIn(ln).filter(_.group(3) != "package")
      val indented = ln.startsWith(" ") || ln.startsWith("\t")
      if (m.nonEmpty && !indented) {
        val kind = m.get.group(2)
        val name = m.get.group(3)
        current = keyOf(kind, name)
        if (!collected.contains(current)) {
          collected(current) = (kind, new StringBuilder, new StringBuilder)
          order += current
        }
        collected(current)._2.append(ln).append("\n")
        var parens = ln.count(c => c == '(' || c == '[') - ln.count(c => c == ')' || c == '}')
        var j = ci + 1
        var cont = true
        while (cont && j < lines.length) {
          val nl = lines(j)
          val t = nl.trim
          if (t.isEmpty || t.startsWith("extends") || t.startsWith("with") || t.startsWith("forSome") || parens > 0) {
            collected(current)._2.append(nl).append("\n")
            parens += nl.count(c => c == '(' || c == '[') - nl.count(c => c == ')' || c == '}')
            j += 1
          } else cont = false
        }
      } else if (current != null) {
        collected(current)._3.append(ln).append("\n")
      }
      ci += 1
    }
    order.map(k => { val (kind, hd, bd) = collected(k); (kind, k, hd.toString, bd.toString) }).toList
  }

  private def strip(text: String): String = {
    // Single-pass tokenizer: strings, block comments and line comments
    // are all skipped as units, so a // inside a string never cuts the
    // line and a quote inside a comment never eats code. Imports go last
    // (a unit import must not flag the file that merely mentions it).
    val out = new StringBuilder
    var i = 0
    val n = text.length
    while (i < n) {
      if (text.startsWith("\"\"\"", i)) {
        val end = text.indexOf("\"\"\"", i + 3)
        i = if (end < 0) n else end + 3
      } else if (text.charAt(i) == '"') {
        i += 1
        while (i < n && text.charAt(i) != '"') {
          if (text.charAt(i) == '\\') i += 1
          i += 1
        }
        i = math.min(i + 1, n)
      } else if (text.startsWith("/*", i)) {
        val end = text.indexOf("*/", i + 2)
        i = if (end < 0) n else end + 2
      } else if (text.startsWith("//", i)) {
        val end = text.indexOf('\n', i + 2)
        i = if (end < 0) n else end
      } else {
        out += text.charAt(i)
        i += 1
      }
    }
    out.toString.split("\n").filterNot(_.trim.startsWith("import ")).mkString("\n")
  }

  private def fullMatch(pat: String, s: String): Boolean =
    ("(?s)" + pat).r.pattern.matcher(s).matches()

  private def extendsContract(head: String): Boolean =
    fullMatch(""".*\bextends\b.*\b(BehaviorContract|BehaviorStage|Action|TargetedSpell|Squad|Mission\w*|AbstractSearch)\b.*""", head)

  private def touchesUnits(head: String, body: String): Boolean = {
    val sig = head + "\n" + body
    if (unitish.exists(u => fullMatch(""".*\b""" + u + """\b.*""", sig))) return true

    // Global game reads touch units too: a pure kernel never reaches
    // for the live game, readers do even when no unit crosses the signature.
    fullMatch(""".*With\.(units|self|enemies|scouting)\b.*""", sig)
  }

  private def writesOrders(body: String): Boolean = {
    val pats = Seq(
      """Commander\s*\.\s*(?!adjustDestination)(\w+)\s*\(""",
      """\.bwapiUnit\s*\.""",
      """agent\s*\.\s*(?:act|forceTo|setRideGoal)\s*\(""",
      """agent\s*\.\s*decision\s*\.\s*set\s*\(""",
      """agent\s*\.\s*toAttack\s*=""",
      """\.(setTerminus|setTargets|setAction|setAttack|setBoard)\s*\(""",
      """combat\s*\.\s*maneuvers\s*\.""",
      """CommanderCore\s*\.\s*\w+\s*\(""",
      """\.commit\s*=""")
    pats.exists(p => fullMatch(".*" + p + ".*", body))
  }
}
