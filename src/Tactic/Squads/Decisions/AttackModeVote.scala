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

  case object DefendHome extends Call { val mode = AttackModes.DefendBase }

  /** Weak PvZ turtle (owner order): a tiny force turtles the main
    * instead of staging or trickling out - same mode as the intruder
    * answer, different trigger. */
  case object DefendMain extends Call { val mode = AttackModes.DefendBase }

  case object PushExpoUnguarded extends Call { val mode = AttackModes.PushExpo }

  case object Backstab extends Call { val mode = AttackModes.Backstab }

  case object ChaseVisible extends Call { val mode = AttackModes.HuntContact }

  case object ClearMap extends Call { val mode = AttackModes.ClearMap }

  /** Main-turtle army ceiling (owner order, PvZ): at or below this
    * backbone the line cannot staff the mid-map, so it sits the main. */
  val defendMainArmyUnits: Double = 180.0

  /** Main turtle: at most this many warriors is a handful, not a line. */
  val defendMainWarriors: Int = 10

  /** Main turtle: at most this many Dragoons covers the ramp. */
  val defendMainDragoons: Int = 1

  /** Lean-backbone army ceiling (owner order, PvZ): a thinner backbone
    * with a slightly bigger handful still turtles - fewer guns per
    * hull is not a line either. */
  val defendMainLeanArmyUnits: Double = 150.0

  /** Lean backbone: at most this many warriors still turtles. */
  val defendMainLeanWarriors: Int = 15

  /** Lean backbone: at most this many Dragoons still turtles. */
  val defendMainLeanDragoons: Int = 2

  /**
   * Main-base turtle (owner order, PvZ): a tiny force - thin backbone,
   * a handful of warriors, at most one Dragoon - defends the main base
   * instead of trickling out. A leaner backbone
   * with a slightly bigger handful turtles too. Macro maps only:
   * baseless maps have no main to sit.
   */
  def shouldDefendMain(
    vsZerg: Boolean,
    baselessMap: Boolean,
    armyUnits: Double,
    warriors: Int,
    dragoons: Int): Boolean =
    vsZerg && ! baselessMap && (
      (armyUnits <= defendMainArmyUnits &&
        warriors <= defendMainWarriors &&
        dragoons <= defendMainDragoons) ||
      (armyUnits <= defendMainLeanArmyUnits &&
        warriors <= defendMainLeanWarriors &&
        dragoons <= defendMainLeanDragoons))

  def decide(
    containNow: Boolean,
    punishExpo: Boolean,
    yolo: Boolean,
    basesOccupied: Boolean,
    proxiesFound: Boolean,
    huntContact: => Boolean,
    defendHome: Boolean,
    defendMain: Boolean,
    killPotential: Boolean,
    safePushing: Boolean,
    enemyProximityHigh: Boolean,
    unguardedExpos: Boolean,
    faster: Boolean,
    visibleChase: Boolean,
    allEnemiesVisible: Boolean): Call =
    // Never abandon contain (owner order): no middle staging, no
    // weak-hold suppression - contains and expo punishes stand at
    // any strength; pushes aim at the enemy base all the way in.
    if (containNow) Contain
    // Zerg expo punish: a discovered expansion dies to the main force
    // once the mobile score says so.
    else if (punishExpo) PunishExpo
    else if (yolo) Yolo
    else if (basesOccupied) RazeBase
    else if (proxiesFound) RazeProxy
    // A remembered contact outranks all speculation - read lazily:
    // the read ticks the hunt latch, so an eagerly evaluated flag
    // would advance hunts on frames another leaf owns.
    else if (huntContact) HuntMemory
    // Endgame hunt (owner order, 2Drag_v_3Zeal): every remaining enemy
    // is live and visible - finish it instead of marching at guesses.
    // A dressed pack staring at a tracked foe eleven tiles out while
    // the forward leaves aim at stale muscle origins is how endgames
    // time out. Answers above keep their say; midgame pushes with
    // hidden enemies keep today's order below.
    else if (visibleChase && allEnemiesVisible) ChaseVisible
    // Small deathball recall (owner order): a threatened main
    // pulls a small pack home outright. Answers and all-ins above
    // keep their say; pushes below wait behind the line.
    else if (defendHome) DefendHome
    // Weak PvZ turtle (owner order): a tiny force sits the main base
    // instead of trickling out - the intruder leaf above keeps the
    // closer trigger.
    else if (defendMain) DefendMain
    else if (killPotential) PushMain
    else if (safePushing && enemyProximityHigh) CrushArmy
    else if (safePushing && unguardedExpos) PushExpoUnguarded
    // Leaving a contain still confirms through setMode, so no flap.
    else if (safePushing) Contain
    else if (faster && enemyProximityHigh) Backstab
    // Mop-up chase: a live visible contact outranks the
    // geography speculation in ClearMap below. The endgame hunt above
    // owns the all-visible endgame; this stays for midgame contacts
    // with hidden enemies elsewhere.
    else if (visibleChase) ChaseVisible
    else ClearMap
}
