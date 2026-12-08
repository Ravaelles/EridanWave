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

  case object PushExpoUnguarded extends Call { val mode = AttackModes.PushExpo }

  case object Backstab extends Call { val mode = AttackModes.Backstab }

  case object ChaseVisible extends Call { val mode = AttackModes.HuntContact }

  case object ClearMap extends Call { val mode = AttackModes.ClearMap }

  def decide(
    containNow: Boolean,
    punishExpo: Boolean,
    yolo: Boolean,
    basesOccupied: Boolean,
    proxiesFound: Boolean,
    umsHunt: => Boolean,
    killPotential: Boolean,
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
    // Mop-up chase (UMS, owner order 2026-12-09, 5Drag parade): a live
    // visible contact outranks the speculation below the same way a
    // remembered one does above - PushMain/CrushArmy/PushExpo/Contain
    // all march at guesses (home, muscle, threat origin) that a
    // parading foe never visits, so a strong pack sat dressing at a
    // guess 17 tiles out while 2 lings walked away for 2400 frames.
    // Ladder-neutral: both UMS flags read false off UMS, so the ladder
    // order below never sees this leaf.
    else if (umsVisibleChase) ChaseVisible
    else if (killPotential) PushMain
    else if (safePushing && enemyProximityHigh) CrushArmy
    else if (safePushing && unguardedExpos) PushExpoUnguarded
    // Leaving a contain still confirms through setMode, so no flap.
    else if (safePushing) Contain
    else if (faster && enemyProximityHigh) Backstab
    else ClearMap
}
