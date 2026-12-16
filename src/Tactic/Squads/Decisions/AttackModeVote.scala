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

  case object DefendHome extends Call { val mode = AttackModes.DefendBase }

  /** Weak PvZ turtle (owner order): a tiny force turtles the main
    * instead of staging or trickling out - same mode as the intruder
    * answer, different trigger. */
  case object DefendMain extends Call { val mode = AttackModes.DefendBase }

  case object PushExpoUnguarded extends Call { val mode = AttackModes.PushExpo }

  case object Backstab extends Call { val mode = AttackModes.Backstab }

  case object ChaseVisible extends Call { val mode = AttackModes.HuntContact }

  case object ClearMap extends Call { val mode = AttackModes.ClearMap }

  /** Staging ceiling (owner order): below this backbone the attack
    * squad stages instead of marching out - a small line meets the
    * enemy on its own ground instead of trickling into theirs. */
  val holdMidArmyUnits: Double = 170.0

  /** Staging supply ceiling (owner order): maxed lines push. */
  val holdMidSupply: Int = 120

  /** PvP staging advantage ceiling (owner order): a crushing pack
    * pushes instead of staging - at nearly twice the enemy's mobile
    * skim the line finishes the game instead of holding the middle. */
  val holdMidAdvantage: Double = 190.0

  /** Weak-Zerg total bar: at or below this global score the push has
    * no clear superiority over fortified Zerg. */
  val weakZergTotal: Double = 160.0

  /** Weak-Zerg mobile bar: at or below this mobile score the push has
    * no clear superiority either - static turtles fake the total. */
  val weakZergUnits: Double = 230.0

  /** Weak-Zerg supply ceiling: maxed lines push through. */
  val weakZergSupply: Int = 160

  /**
   * Weak-Zerg middle hold (owner order, PvZ): without clear superiority
   * a push into fortified Zerg donates itself - total at most 160 or
   * mobile at most 230 with supply at most 160 stages the middle choke
   * instead of attacking. Either strength bar releases; maxed lines
   * push. Baseless maps only hunt their preset duels, and an unknown middle
   * holds nothing.
   */
  def shouldHoldWeakZerg(
    vsZerg: Boolean,
    baselessMap: Boolean,
    middleChokeKnown: Boolean,
    strengthTotal: Double,
    strengthUnits: Double,
    supplyUsed: Int): Boolean =
    vsZerg && ! baselessMap && middleChokeKnown &&
      (strengthTotal <= weakZergTotal || strengthUnits <= weakZergUnits) &&
      supplyUsed <= weakZergSupply

  /**
   * Intruder past the line (owner order, PvP staging): an enemy land
   * warrior this close to one of our bases, in ground pixels, has
   * walked past the staged pack - staging mid-map while it kills home
   * poses for nothing. Pure comparison so the suite pins the rule.
   */
  def intruderPastUs(enemyBaseDistPixels: Double, ourBaseDistPixels: Double): Boolean =
    enemyBaseDistPixels < ourBaseDistPixels

  /**
   * Staging hold (owner order, PvP and PvZ): small armies that are
   * attacking, with a known middle choke, form up mid-map instead of
   * marching out - contains, punishes, all-ins and answers keep their
   * priority above; pushes, crushes and clear-maps wait behind the
   * line. Never while an intruder beats the pack home (see
   * intruderPastUs): then the pack defends its bases instead.
   * Baseless maps never stage: their hunts own their maps.
   */
  def shouldHoldMid(
    vsProtoss: Boolean,
    vsZerg: Boolean,
    baselessMap: Boolean,
    middleChokeKnown: Boolean,
    armyUnits: Double,
    supplyUsed: Int,
    advantageScore: Double,
    defendHome: Boolean,
    attacking: Boolean): Boolean =
    (vsProtoss || vsZerg) && ! baselessMap && middleChokeKnown && attacking &&
      armyUnits <= holdMidArmyUnits && supplyUsed < holdMidSupply &&
      advantageScore < holdMidAdvantage && ! defendHome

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
   * instead of staging mid-map or trickling out. A leaner backbone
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
    umsHunt: => Boolean,
    defendHome: Boolean,
    defendMain: Boolean,
    weakHold: Boolean,
    holdMid: Boolean,
    killPotential: Boolean,
    safePushing: Boolean,
    enemyProximityHigh: Boolean,
    unguardedExpos: Boolean,
    faster: Boolean,
    umsVisibleChase: Boolean,
    allEnemiesVisible: Boolean): Call =
    // Never abandon contain... unless weak (owner order, Crona flap):
    // a weak army that holds the middle does not contain a stronger
    // Zerg or punish its expos - it sits the line instead of feeding
    // the grind. All-ins, razes and base defense keep their say above.
    if (containNow && ! weakHold) Contain
    // Zerg expo punish: a discovered expansion dies to the main force
    // once the mobile score says so.
    else if (punishExpo && ! weakHold) PunishExpo
    else if (yolo) Yolo
    else if (basesOccupied) RazeBase
    else if (proxiesFound) RazeProxy
    // On UMS maps guessed locations do not exist physically, so a
    // remembered contact outranks all speculation - read lazily, like
    // the ladder did: the read ticks the hunt latch, so an eagerly
    // evaluated flag would advance hunts on frames another leaf owns.
    else if (umsHunt) HuntMemory
    // Endgame hunt (owner order, 2Drag_v_3Zeal): every remaining enemy
    // is live and visible - finish it instead of marching at guesses.
    // A dressed pack staring at a tracked foe eleven tiles out while
    // the forward leaves aim at stale muscle origins is how endgames
    // time out. Answers above keep their say; midgame pushes with
    // hidden enemies keep today's order below.
    else if (umsVisibleChase && allEnemiesVisible) ChaseVisible
    // Intruder past the staged line (owner order): a land warrior
    // already closer to home than the pack has walked past it - the
    // pack defends its bases instead of posing mid-map. Answers and
    // all-ins above keep their say; pushes below wait behind the line.
    else if (defendHome) DefendHome
    // Weak PvZ turtle (owner order): a tiny force sits the main base
    // instead of staging mid-map or trickling out - the intruder leaf
    // above keeps the closer trigger, the mid hold below keeps the
    // bigger lines.
    else if (defendMain) DefendMain
    else if (holdMid) HoldMid
    else if (killPotential) PushMain
    else if (safePushing && enemyProximityHigh) CrushArmy
    else if (safePushing && unguardedExpos) PushExpoUnguarded
    // Leaving a contain still confirms through setMode, so no flap.
    else if (safePushing) Contain
    else if (faster && enemyProximityHigh) Backstab
    // Mop-up chase (UMS): a live visible contact outranks the
    // geography speculation in ClearMap below. The endgame hunt above
    // owns the all-visible endgame; this stays for midgame contacts
    // with hidden enemies elsewhere.
    else if (umsVisibleChase) ChaseVisible
    else ClearMap
}
