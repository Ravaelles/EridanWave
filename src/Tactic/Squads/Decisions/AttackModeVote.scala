package Tactic.Squads.Decisions

/**
 * Attack mode vote (owner order, pure flags for the suite): which
 * maneuver the attack squad names, first match wins. The squad feeds
 * frame-fresh flags; the kernel owns the priority, never the reads.
 * Vicinity and targets stay with the caller - each leaf aims
 * differently, the vote only names the leaf. Covers, roams and
 * hunts keep their own gates below; unifying the two HuntContact
 * leaves would strand the mop-up chase on stale slots.
 */
object AttackModeVote {

  /** One leaf per ladder branch: the two PushExpo and the two
    * HuntContact leaves aim differently, so they vote separately
    * even though they bill the same mode. */
  sealed trait Call {
    def mode: AttackModes.AttackMode
  }

  case object Contain extends Call { val mode = AttackModes.ContainArmy }

  case object PunishExpo extends Call { val mode = AttackModes.PushExpo }

  case object Yolo extends Call { val mode = AttackModes.YOLO }

  case object RazeBase extends Call { val mode = AttackModes.RazeBase }

  case object RazeProxy extends Call { val mode = AttackModes.RazeProxy }

  case object HuntMemory extends Call { val mode = AttackModes.HuntContact }

  case object PushMain extends Call { val mode = AttackModes.PushMain }

  case object CrushArmy extends Call { val mode = AttackModes.CrushArmy }

  case object HoldMid extends Call { val mode = AttackModes.HoldMid }

  case object PushExpoUnguarded extends Call { val mode = AttackModes.PushExpo }

  case object Backstab extends Call { val mode = AttackModes.Backstab }

  case object ChaseVisible extends Call { val mode = AttackModes.HuntContact }

  case object ClearMap extends Call { val mode = AttackModes.ClearMap }

  /** PvP staging ceiling (owner order): below this backbone the attack
    * squad stages instead of marching out - a small line meets the
    * enemy on its own ground instead of trickling into theirs. */
  val holdMidArmyUnits: Double = 300.0

  /** PvP staging supply ceiling (owner order): maxed lines push. */
  val holdMidSupply: Int = 190

  /**
   * PvP staging hold (pure flags for the suite): small Protoss-mirror
   * armies with a known middle choke form up mid-map instead of
   * marching out - contains, punishes, all-ins and answers keep their
   * priority above; pushes, crushes and clear-maps wait behind the
   * line. Ladder only: UMS hunts own their maps.
   */
  def holdMid(
    vsProtoss: Boolean,
    umsMode: Boolean,
    middleChokeKnown: Boolean,
    armyUnits: Double,
    supplyUsed: Int): Boolean =
    vsProtoss && ! umsMode && middleChokeKnown &&
      armyUnits <= holdMidArmyUnits && supplyUsed < holdMidSupply

  def decide(
    containNow: Boolean,
    punishExpo: Boolean,
    yolo: Boolean,
    basesOccupied: Boolean,
    proxiesFound: Boolean,
    umsHunt: => Boolean,
    killPotential: Boolean,
    holdMid: Boolean,
    safePushing: Boolean,
    enemyProximityHigh: Boolean,
    unguardedExpos: Boolean,
    faster: Boolean,
    umsVisibleChase: Boolean): Call =
    // Never abandon contain: while the definition holds the cluster
    // keeps the contain spot and roster.
    if (containNow) Contain
    // Zerg expo punish: a discovered expansion dies to the main force
    // once the mobile score says so.
    else if (punishExpo) PunishExpo
    else if (yolo) Yolo
    else if (basesOccupied) RazeBase
    else if (proxiesFound) RazeProxy
    // On UMS maps guessed locations do not exist physically, so a
    // remembered contact outranks all speculation - read lazily, like
    // the ladder did: the read ticks the hunt latch, so an eagerly
    // evaluated flag would advance hunts on frames another leaf owns.
    else if (umsHunt) HuntMemory
    else if (holdMid) HoldMid
    else if (killPotential) PushMain
    else if (safePushing && enemyProximityHigh) CrushArmy
    else if (safePushing && unguardedExpos) PushExpoUnguarded
    // Leaving a contain still confirms through setMode, so no flap.
    else if (safePushing) Contain
    else if (faster && enemyProximityHigh) Backstab
    // Mop-up chase (UMS): a live visible contact outranks the
    // geography speculation in ClearMap below.
    else if (umsVisibleChase) ChaseVisible
    else ClearMap
}
