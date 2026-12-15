package Micro.Actions.Combat.Decisioning.Kiting

/**
 * KiteAway as a dragoon (owner order): the dragoon-vs-swarm rules live
 * under one roof, so the trace, the suite and the caller name the same
 * path: KiteAway -> KiteAwayAsDragoon -> PvZ -> asDragoon ->
 * dragoonVsZergling. Matchup branches (PvT, PvP) join as siblings when
 * an owner orders them - no branch reads another matchup's inputs.
 */
object KiteAwayAsDragoon {

  /** PvZ branch: dragoon-vs-swarm rules. */
  object PvZ {

    /** Cooldown that still owes distance (frames): a gun this far from
     * firing spends the wait on ground, never standing it. */
    val fleeCooldownFrames: Int = 7

    /** Ling-close band (tiles, edge to edge): the 2.7 line the seam
     * already reads as meleeClose27 - the band lives here, the seam
     * stays verbatim. */
    val lingCloseTiles: Double = 2.7

    /**
     * Dragoon scope (pure flags for the suite): only dragoons answer
     * the PvZ-vs-swarm rule, and only in the matchup.
     */
    def asDragoon(isDragoon: Boolean, zergRules: Boolean, cooldownLeft: Int, lingClose27: Boolean): Boolean =
      isDragoon && zergRules && dragoonVsZergling(cooldownLeft, lingClose27)

    /**
     * Dragoon-vs-zergling (owner order): a cooling gun with a ling
     * inside 2.7 tiles yields - standing the cooldown against closing
     * blades donates the surround. Loaded guns spend their volleys
     * first (the plant below owns them); whole shields are no excuse
     * once the blades are inside the band.
     */
    def dragoonVsZergling(cooldownLeft: Int, lingClose27: Boolean): Boolean =
      cooldownLeft >= fleeCooldownFrames && lingClose27

    /** Early-home bar, in warriors: below this the line has no pack
      * to kite around - the duel owns feet it cannot hold. */
    val earlyHomeUnits: Int = 10

    /** Early-home band, in ground tiles to the main: inside six the
      * hull already stands home, past fifty it duels where it stands -
      * between them the choke sprint mills the duel into the surround. */
    val earlyHomeNearTiles: Double = 6.0
    val earlyHomeFarTiles: Double = 50.0

    /**
     * Early-home (pure numbers for the suite, owner order, Crona
     * choke): a thin PvZ line kiting between six and fifty ground
     * tiles out of the main walks the main instead of searching the
     * fan - the receive owns those feet, not the escape net.
     */
    def retreatsHome(combatUnits: Int, groundDistMainTiles: Double): Boolean =
      combatUnits < earlyHomeUnits &&
        groundDistMainTiles > earlyHomeNearTiles &&
        groundDistMainTiles <= earlyHomeFarTiles
  }
}
