package Tactic.Squads.Decisions

import Lifecycle.PerGame
import Lifecycle.With
import Mathematics.Maff
import ProxyBwapi.UnitInfo.FriendlyUnitInfo
import Tactic.Squads.Squad
import Utilities.?

import scala.collection.mutable

/**
 * Squad state (one source of truth for the pack): Chaotic (no line -
 * stragglers, post-retreat) becomes FormationPending once a seen enemy
 * stands inside formation reach, FormationPending becomes FormationReady
 * once the front-back depth closes to shoulder-to-shoulder, and any
 * contact (or its imminence) hands the squad to Fighting - the pack
 * joins the bite instead of posing through the grind. A lull re-reads
 * the line (back to FormationPending or FormationReady); retreat moves
 * to Withdrawing, whose end dissolves back to Chaotic. Pure transition
 * table below, pinned in SquadStateSuite; the thin per-squad memory
 * beside it ticks once per frame. March and technique read the state
 * instead of re-deriving forming from their own gates, and the dispatch
 * runs only the behaviors each state allows - so the line drills as
 * one and never fights before contact.
 */
object SquadState extends PerGame {

  sealed trait FormState {

    /** Behaviors this state may run, by group name: the squad owns the
      * list, children never override it. Adding a state without a list
      * does not compile. */
    def allowed: Set[String]
  }

  case object Chaotic extends FormState {
    def allowed: Set[String] = MarchPack ++ SurvivalPack ++ HuntPack
  }

  case object FormationPending extends FormState {
    def allowed: Set[String] = FormationPack ++ MarchPack ++ SurvivalPack ++ KitePack
  }

  case object FormationReady extends FormState {
    def allowed: Set[String] = FormationPack ++ MarchPack ++ ArcFirePack ++ SurvivalPack
  }

  case object Fighting extends FormState {
    def allowed: Set[String] = DuelPack ++ MarchPack ++ SurvivalPack ++ HuntPack ++ RetreatPack
  }

  case object Withdrawing extends FormState {
    def allowed: Set[String] = RetreatPack ++ SurvivalPack ++ MarchPack
  }

  /**
   * Behavior groups (one line per state above): shared wrappers so the
   * per-state lists never repeat themselves. A stage belongs to as many
   * groups as its doctrine needs; the cross-check suite pins every
   * pipeline stage to at least one state and every listed name to a
   * real stage, so neither side drifts silently.
   */
  val SurvivalPack: Set[String] = Set(
    "TopPriority", "Aim", "ForceRally")
  // CooldownToSlot unlisted while disabled (owner order): no dispatched
  // stage needs an allow-list entry, and the permission suite requires
  // every allowed name to map to a real dispatched stage.
  val FormationPack: Set[String] = Set(
    "Formation", "ForceAttack")
  val MarchPack: Set[String] = Set(
    "ClusterRejoin", "Walk", "CoolingSlide")
  // HuntPack parked with its stages in src-unused/ (core-cut): no
  // dispatched hunt leg exists, so no state may allow one. Revert is
  // git mv back plus re-adding the name here.
  val HuntPack: Set[String] = Set()
  val ArcFirePack: Set[String] = Set(
    "ContainFire")
  val DuelPack: Set[String] = Set(
    "Volley", "Kite", "Close", "ForceAttack", "ContainFire",
    "CoolingSlide", "DragoonStand")
  /** Wounded-duel kite (owner order, 1DragWounded): a hull below the
   * contact-survival floor kites even while its squad still drills -
   * the line forms for the living, the dying hull runs through the
   * Kite phase instead of standing through it. Kite stage only (the
   * duel close below would donate it the same); healthy hulls keep
   * today's drill discipline. */
  val KitePack: Set[String] = Set(
    "Kite")
  val RetreatPack: Set[String] = Set(
    "Retreat")

  /** All states, for suites that pin the whole mapping at once. */
  val allStates: Seq[FormState] = Seq(Chaotic, FormationPending, FormationReady, Fighting, Withdrawing)

  /** Squadless hulls decide for themselves, like today. */
  def allows(unit: FriendlyUnitInfo, stageName: String): Boolean =
    unit.squad.forall(squad => update(squad, With.frame).allowed.contains(stageName))

  /** Front-back depth that (re)opens the drill, in tiles: past three the line walks in detail. */
  val spreadEnterTiles: Double = 3.0

  /** Engage edge, in skim ratio: at or past +50% the pack skips the
    * drill and fights - no formation poses while the window is open. */
  val engageAdvantage: Double = 1.5
  /** Front-back depth that closes the drill, in tiles: shoulder-to-shoulder. */
  val spreadExitTiles: Double = 1.5

  /**
   * Drill spread (pure tiles for the suite): the line dresses on its
   * heart, never on a latched outlier - a lone chase sprinting ahead
   * fans max-min past the enter edge and re-arms everyone's drill
   * (Zeal_v_Lings: 63 AdjustLine fallbacks, engagement f527 vs f396
   * without the trip). Outliers are the existing outlierHold latch's
   * verdict (rule 11: one verdict, every reader obeys); the outlier
   * leg already rallies these hulls home. Needs two heart hulls for a
   * line; fewer keeps the old all-warrior read bit-for-bit.
   */
  def heartSpread(gaps: Seq[(Double, Boolean)]): Double = {
    val heart = gaps.filterNot(_._2).map(_._1)
    val use = if (heart.size >= 2) heart else gaps.map(_._1)
    if (use.size < 2) 0.0 else use.max - use.min
  }

  /** Seen enemy inside this, in tiles, means time to form (twelve, like the dress range). */
  val foeNearTiles: Double = 12.0

  /** Sight flicker past the edge never flaps the line: release a tile and a half out. */
  val foeFarTiles: Double = 13.5

  /** Gap at or inside this, in tiles, belongs to the duel: contact hands the squad to Fighting. */
  val contactGapTiles: Double = 2.0

  /** Rear rank band, in tiles: hulls this close to the rearmost hold the anchor. */
  val rearBandTiles: Double = 1.5

  /** Forced drill, in frames (owner order): once the line starts forming
    * it drills at least this long before it may stand formed - the pack
    * meets the enemy shoulder-to-shoulder, never on the first stepped
    * frame. Contact freezes, retreat dissolves; the force binds the
    * FormationPending-to-FormationReady handover only. */
  val formForceFrames: Int = 60

  /** Opening drill, in frames (owner order, 4+3Zeal): three seconds
   * of the game opening the pack forms instead of fighting - no duels
   * out of the gate, the line owns every frame until it stands
   * shoulder-to-shoulder. Absolute game frames, not form-relative:
   * late reinforcements join a formed line instead of re-drilling it.
   * UMS duels only; ladder keeps its scouting opening. */
  val forcedFormOpeningFrames: Int = 72

  /** Pressure bonus, in tiles (owner order, 4+3Zeal): a foe that can
   * already hit anyone in the pack ends the drill - the line fights
   * instead of posing through the first volley. */
  val pressureBonusTiles: Double = 1.0

  /** Forced forming (pure flags for the suite): inside the opening
   * window the squad drills whatever the field says - sightings do
   * not rush a line that has not formed yet. Pressure releases it
   * early: a foe in hitting range owns the frame, never the drill. */
  def forcedForming(umsMode: Boolean, frame: Int, pressured: Boolean): Boolean =
    umsMode && frame < forcedFormOpeningFrames && ! pressured

  /** Safe drill, in frames (owner order): while no enemy can attack us
    * inside the safety margin the drill holds longer - there is no
    * reason to rush a safe line. */
  val formForceFramesSafe: Int = 100

  /** Safety margin, in tiles: past contact reach plus this no enemy can
    * attack us, so the drill takes the long window. */
  val safeMarginTiles: Double = 2.0

  /** Required drill length for this gap (pure numbers for the suite):
    * the long window while safe, the short one when the enemy closes. */
  def requiredFormFrames(minGapTiles: Double): Int =
    ?(minGapTiles > contactGapTiles + safeMarginTiles, formForceFramesSafe, formForceFrames)

  /**
   * Forced handover (pure numbers for the suite): a drill younger than
   * the required window stays FormationPending even when the depth already reads
   * formed - the line proves itself over frames, not on one step.
   * Past the window the drill expires and the pack advances as it
   * stands: holding forever for a perfect line means posing until the
   * sim routes the army home, so an imperfect line that marches beats
   * a perfect one that never moves. Contact still hands over
   * immediately through next().
   */
  def enforceMinForm(current: FormState, grown: FormState, framesInForming: Int, requiredFrames: Int): FormState =
    if (current != FormationPending) grown
    else if (framesInForming < requiredFrames) FormationPending
    else FormationReady

  /**
   * Commander's permission (pure flags for the suite): while the squad
   * drills pre-contact nobody votes to fight, and nobody votes while
   * withdrawing either - the squad says when the duel may start, never
   * the soldier. Contact (or its imminence) hands the frame back: a
   * bitten hull fights, drill or not. Covering fire needs no votes, so
   * the rearguard keeps working through the withdrawal.
   */
  def mayFightState(current: FormState, contactAny: Boolean, minGapTiles: Double): Boolean =
    current != Withdrawing && (current != FormationPending || contactAny || minGapTiles <= contactGapTiles)

  /** Fallback chase cap, in tiles: farther ahead than this the hull holds
    * and waits instead of moonwalking across the map to a lost rear. */
  val chaseTiles: Double = 6.0

  /**
   * Outlier rally (owner order): a hull far ahead of the pack that is
   * already fighting while the pack's heart is still clean rejoins the
   * centroid instead of dueling alone - a lone blade trading into five
   * guns donates the ball no matter what the global score says. Rally,
   * never retreat: the line may be strong while the hull stands wrong.
   * Pure flags for the suite; callers feed the shared holdDress latch
   * and the two contact reads, so the march leg and the duel gate agree.
   */
  def outlierYields(holdDress: Boolean, ownContact: Boolean, medianContact: Boolean): Boolean =
    holdDress && ownContact && ! medianContact

  /**
   * Pack-fight read (pure flags for the suite, owner order): a mate
   * that is dueling now, fired, or bled inside the fighting window
   * means the pack fights - the line joins instead of posing. The
   * instantaneous range flags go blind between volleys (a kiting front
   * reads clean while it cools), so recent fire and damage own those
   * frames. One vintage: the same window the dress wait reads.
   */
  def packFighting(engagedUpon: Boolean, engagingOn: Boolean, framesSinceDamage: Int, framesSinceFired: Int): Boolean =
    engagingOn || engagedUpon || MarchDress.foughtRecently(framesSinceDamage, framesSinceFired)

  /** Help radius, in tiles: a worker bleeding inside this of the pack
    * (handover) or the hull (march legs) drafts warriors instead of
    * posing - workers potshot all game, so only wounds count, never
    * outgoing fire. Same thirty frames as the dress wait, one vintage. */
  val workerHelpTiles: Double = 12.0

  /**
   * Bleeding-worker draft (pure flags for the suite, owner order,
   * Steamhammer worker defense): zealots support fighting workers
   * instead of dressing while they die - a nearby worker taking
   * damage is a fight the line joins.
   */
  def workersNeedHelp(workerDamagedRecently: Boolean, workerDistTiles: Double): Boolean =
    workerDamagedRecently && workerDistTiles <= workerHelpTiles

  /**
   * Dragoon screen (pure flags for the suite, mirror of the Zealot
   * leash): guns never enter contact before the blades - a dragoon
   * line arriving ahead of its zealots meets the enemy alone, convex
   * instead of concave. Holds only the approach: own contact and a
   * joined pack stay free, and with no blades mustered there is nothing
   * to screen behind. Blind-safe by construction: the callers feed
   * contact, never positions, so dark approaches obey it the same.
   */
  def screenHolds(bladesExist: Boolean, ownContact: Boolean, bladeContact: Boolean): Boolean =
    bladesExist && ! ownContact && ! bladeContact

  /**
   * Pack handover table (pure flags for the suite): the gap and the
   * contact below are the MEDIAN hull's - the warrior nearest the pack
   * centroid. A vanguard brushing the enemy never flips the squad on
   * contact alone: the outlier rallies home while the line keeps
   * drilling, and only the pack's heart meeting the enemy commits
   * everyone. But a member that actually fights (attacking or
   * attacked) ends a Pending drill outright - the squad joins the
   * bite instead of posing through it. Lone hulls read their own gap,
   * having no pack to anchor to.
   */
  def next(
    current: FormState,
    medianGapTiles: Double,
    spreadTiles: Double,
    medianContact: Boolean,
    retreating: Boolean,
    anyFighting: Boolean = false,
    advantaged: Boolean = false): FormState = {
    if (retreating) return Withdrawing

    // Any-fight handover (owner order): a member that attacks or is
    // attacked ends the drill for the whole pack - the squad joins the
    // bite instead of posing FormationPending while one hull trades
    // alone. The handover also holds: a fighting squad never re-pends
    // on scatter - re-forming is the lull's job (below), and a pack
    // that trades while spread would otherwise flap Pending/Fighting
    // every frame and dress through its own grind. The median handover
    // below stays for the heart's own call.
    if (current == FormationPending && anyFighting) return Fighting
    if (current == Fighting && anyFighting) return Fighting

    // The heart's contact is the handover: the pack joins the bite
    // instead of posing through the grind. Imminence counts the same -
    // at two tiles the duel owns the next frames.
    if (medianContact || medianGapTiles <= contactGapTiles) return Fighting

    // Advantaged line skips the drill (owner order, BetaStar grind): at
    // +50% the pack fights instead of dressing - no formation poses
    // while the window is open. Far packs still march (Chaotic below);
    // only the drill range hands over, and retreats keep today's
    // dissolve. Ladder only: UMS lines drill on purpose.
    if (advantaged && medianGapTiles <= foeNearTiles) return Fighting

    if (medianGapTiles > foeFarTiles) return Chaotic

    current match {
      case Withdrawing => Chaotic
      case Fighting => ?(spreadTiles > spreadEnterTiles, FormationPending, FormationReady)
      case FormationReady  => ?(spreadTiles > spreadEnterTiles, FormationPending, FormationReady)
      case FormationPending => ?(spreadTiles <= spreadExitTiles, FormationReady, FormationPending)
      case Chaotic =>
        if (medianGapTiles > foeNearTiles) Chaotic
        else if (spreadTiles > spreadExitTiles) FormationPending
        else FormationReady
    }
  }

  /**
   * Back-step toward the rear rank, in tiles: how far this hull walks
   * away from the foe to meet the rearmost. The rear holds the anchor,
   * the middle falls back to it, the lost (past the chase cap) hold
   * and wait instead of donating the map. Zero means hold.
   */
  def backStepTiles(myGapTiles: Double, rearGapTiles: Double): Double = {
    val ahead = rearGapTiles - myGapTiles
    if (ahead <= rearBandTiles) return 0.0

    if (ahead > chaseTiles) return 0.0

    ahead - rearBandTiles
  }

  private final case class PackRead(
    frame: Int,
    state: FormState,
    formStart: Int,
    contactAny: Boolean,
    minGap: Double,
    medianContact: Boolean,
    rearGap: Double)

  private val memory = new mutable.HashMap[Squad, PackRead]()

  def state(squad: Squad): FormState =
    memory.get(squad).map(_.state).getOrElse(Chaotic)

  /** Median contact (thin read over the tick above): whether the pack's
    * heart is fighting. Frame-cached with the state itself. */
  def medianContact(squad: Squad, frame: Int): Boolean = {
    update(squad, frame)

    memory(squad).medianContact
  }

  /** Rear gap (thin read over the tick above): how far the rearmost
    * hull stands from the nearest seen enemy. Frame-cached. */
  def rearGap(squad: Squad, frame: Int): Double = {
    update(squad, frame)

    memory(squad).rearGap
  }

  /**
   * Foe-axis pack geometry (owner order): how far this hull stands
   * ahead of the rearmost pack mate, in tiles to the nearest seen
   * enemy - never in ground pixels to a guessed map goal, which
   * explodes on baseless maps while the pack still dresses. Returns
   * (ahead, own gap, rear gap); non-finite while blind, and blind
   * hulls hold instead of marching at ghosts.
   */
  def foeGeometry(squad: Squad, frame: Int, unit: FriendlyUnitInfo): (Double, Double, Double) = {
    update(squad, frame)

    val my = gapOf(unit)
    val rear = memory(squad).rearGap
    (rear - my, my, rear)
  }

  private def gapOf(unit: FriendlyUnitInfo): Double =
    Maff.minBy(unit.matchups.threats.view.filter(t =>
      t.likelyStillThere && t.visible && t.unitClass.isWarrior))(
      unit.pixelDistanceEdge(_))
      .map(unit.pixelDistanceEdge(_) * Maff.inv32).getOrElse(Double.PositiveInfinity)

  /**
   * Commander's permission (thin game seam over the pure flag): while
   * this squad drills pre-contact its soldiers cast no fight votes -
   * duel brains stand down, so no EngageAsNumerous charge overrides the
   * forming line. Squadless hulls decide for themselves, like today.
   */
  def mayFight(squad: Squad, frame: Int): Boolean = {
    val grown = update(squad, frame)
    val read = memory(squad)

    mayFightState(grown, read.contactAny, read.minGap)
  }

  /**
   * Forced drill (owner order): the window below binds the handover -
   * while it runs nobody charges, no matter what. Contact does not
   * release it early: the bitten vanguard rallies home through the
   * outlier leg while the pack keeps drilling, and the whole line joins
   * only once the drill proves itself. Retreat still dissolves everything.
   */
  def formForced(squad: Squad, frame: Int): Boolean = {
    update(squad, frame)

    memory.get(squad).exists(read =>
      read.frame == frame && read.state == FormationPending && (frame - read.formStart) < requiredFormFrames(read.minGap))
  }

  /**
   * Per-squad tick (thin game seam over the pure table): one scan per
   * squad per frame no matter how many hulls ask - front-back depth on
   * the goal axis (cheap tile distances, never per-foe scans), contact
   * off the precomputed matchups, nearest seen foe off the precomputed
   * threats. Warriors only: eyes and casters never own the line.
   * The Fighting handover reads the MEDIAN hull (owner order) - the
   * warrior nearest the pack centroid in X/Y. A vanguard brushing the
   * enemy never dissolves the drill; the pack keeps forming while the
   * outlier rallies home, and only the pack's heart meeting the enemy
   * commits everyone. Imminence and vote freshness keep the nearest foe.
   */
  def update(squad: Squad, frame: Int): FormState = {
    memory.get(squad).filter(_.frame == frame).map(_.state).foreach(found => return found)

    val warriors = squad.units.filter(o => o.alive && o.unitClass.isWarrior)
    if (warriors.isEmpty) {
      memory(squad) = PackRead(frame, Chaotic, frame, contactAny = false, Double.PositiveInfinity, medianContact = false, Double.PositiveInfinity)

      return Chaotic
    }

    val gaps = warriors.map(o => (o, gapOf(o))).toMap
    val minGap = gaps.values.reduceOption(_ min _).getOrElse(Double.PositiveInfinity)
    val finiteGaps = gaps.values.filter(_ < Double.PositiveInfinity)
    val rearGap = finiteGaps.reduceOption(_ max _).getOrElse(Double.PositiveInfinity)
    // Drill spread reads the heart, never a latched outlier: a lone
    // chase sprinting ahead fans max-min past the enter edge and re-arms
    // everyone's drill (Zeal_v_Lings: 63 AdjustLine fallbacks, engagement
    // f527 vs f396 without the trip). F4: the spread is the FOE-AXIS depth
    // - the same gaps map the state machine already computed above -
    // never distance to the vicinity anchor, which measures a column
    // marching toward its goal as if it were a deep line. The latch is
    // the shared outlierHold verdict (rule 11), the outlier leg rallies
    // these hulls home. Blind packs (every gap infinite) keep the old
    // all-warrior read: heartSpread over infinities is 0.0, as before.
    val spread = heartSpread(warriors.map(o => {
      val own = gaps.getOrElse(o, Double.PositiveInfinity)
      val outlier =
        own < Double.PositiveInfinity && rearGap < Double.PositiveInfinity && rearGap != own &&
          MarchDress.outlierHold(o.id, rearGap - own)
      (own, outlier)
    }))
    val median = Maff.minBy(warriors)(o => o.pixelDistanceSquared(Maff.centroid(warriors.view.map(_.pixel)))).get
    val medianGap = gaps.getOrElse(median, Double.PositiveInfinity)
    val contactMedian = median.matchups.targetsInRange.nonEmpty || median.matchups.threatsInRange.nonEmpty
    val contactAny = warriors.exists(o => o.matchups.targetsInRange.nonEmpty || o.matchups.threatsInRange.nonEmpty)
    val retreating = RetreatVerdict.heldArmy(frame)
    // UMS forming ground (owner order): micro maps have no march to run,
    // so the pack drills from the first sighting instead of walking at
    // the enemy to the dress range - the drill freeze below replaces the
    // march, and the line forms where it stands instead of trickling in.
    // Sight caps the effect by construction (a seen foe is never farther
    // than sight range); ladder keeps the twelve-tile dress edge.
    val drillGap = if (With.umsMode && minGap < Double.PositiveInfinity) math.min(medianGap, foeNearTiles) else medianGap
    val anyFighting = warriors.exists(o =>
      SquadState.packFighting(o.matchups.engagedUpon, o.matchups.engagingOn, With.framesSince(o.lastFrameTakingDamage), With.framesSince(o.lastFrameStartingAttack))) ||
      Maff.minBy(With.units.ours.view.filter(o =>
        o.alive && o.unitClass.isWorker &&
        MarchDress.foughtRecently(With.framesSince(o.lastFrameTakingDamage), Int.MaxValue)))(
        o => o.pixelDistanceEdge(median)).map(o => o.pixelDistanceEdge(median) * Maff.inv32).exists(d =>
        SquadState.workersNeedHelp(workerDamagedRecently = true, workerDistTiles = d))
    // Pressure handover (owner order, 4+3Zeal): a foe that can
    // already hit the pack's heart ends the drill outright - the
    // line fights instead of posing through the first volley. Heart,
    // never any hull (rule 11): a vanguard brushing the enemy never
    // dissolves the drill, only the pack meeting it commits everyone.
    // Retreating still dissolves everything first. UMS only: ladder
    // keeps the median handover below.
    val pressured = With.umsMode && {
      val heart = median
      With.units.enemy.view.exists(e =>
        e.alive && e.visible && e.unitClass.isWarrior && e.canAttack(heart, pressureBonusTiles))
    }
    // Opening drill (owner order, 4+3Zeal): the first three seconds
    // belong to the forming line, whatever the field says - sightings
    // do not rush a pack that has not formed yet, but pressure does.
    // UMS duels only.
    val advantagedEngage = ! With.umsMode && ! retreating && drillGap <= foeNearTiles &&
      Information.Battles.ArmyStrength.score(
        With.battles.globalAttack.us.skimStrengthUnits,
        With.battles.globalAttack.enemy.skimStrengthUnits) / 100.0 >= engageAdvantage
    val grown =
      if (forcedForming(With.umsMode, frame, pressured)) FormationPending
      else if (pressured && ! retreating) Fighting
      else next(state(squad), drillGap, spread, contactMedian, retreating, anyFighting, advantagedEngage)
    val prev = memory.get(squad).map(_.state).getOrElse(Chaotic)
    val formStart = memory.get(squad).map(_.formStart).getOrElse(frame)
    // Fresh drills start the clock; re-drills after a lull or a break
    // continue the old session instead of forcing a new window mid-brawl
    // - otherwise a one-frame contact flicker would re-arm the 60-frame
    // charge ban in the middle of a fight and the pack would pose
    // instead of finishing. An advantaged pack never drills at all (owner
    // order, BetaStar grind): the Fighting handover above skips the
    // window instead of serving it.
    val fresh = prev == Chaotic || prev == Withdrawing
    val started = if (fresh && grown == FormationPending) frame else formStart
    val forced = if (advantagedEngage) Fighting else enforceMinForm(prev, grown, frame - started, requiredFormFrames(minGap))
    memory(squad) = PackRead(frame, forced, started, contactAny, minGap, contactMedian, rearGap)

    forced
  }

  override def reset(): Unit = {
    memory.clear()
  }
}
