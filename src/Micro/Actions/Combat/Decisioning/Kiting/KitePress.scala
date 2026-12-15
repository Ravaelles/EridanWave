package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Press gates (owner order): when the duel starts yielding - early presses,
 * ling presses, mirror/contact/terran presses, confirmed and hydra presses,
 * zerg duels, cooling and rich-bank gates. Pure flags in, no game reads;
 * split from KiteEngine so the press question has one home.
 */
object KitePress {
  /** Loaded-gun floor, in frames (owner order, 4+3Zeal): a zealot this
   * close to firing never kites - it stands and spends the volley
   * instead of yielding ground for free while the chaser swings. */
  val zealotLoadedCooldownFrames: Int = 12

  /** Early blade kite, in frames (owner order, 10Zeal_v_Lings): a PvZ
   * zealot this far from firing with lings on it steps off instead of
   * trading the rest of its shields standing. */
  val bladeEarlyKiteCooldownFrames: Int = 10

  /** Thin-blade kite, in frames (owner order, Steamhammer grind): a PvZ
   * zealot this far from firing with a scratched battery yields instead
   * of trading the rest of its shields standing - with few blades out
   * there is no line to hold, so every blade must survive to re-engage
   * loaded. */
  val thinBladeKiteCooldownFrames: Int = 6

  /** Thin-blade kite, in shield points (owner order, Steamhammer grind):
   * whole batteries spend their volleys first, scratched ones yield. */
  val thinBladeKiteWound: Int = 13

  /**
   * Thin-blade kite (pure flags for the suite, owner order, Steamhammer
   * grind): a cooling PvZ zealot dueling a melee victim with a scratched
   * battery yields - standing the cooldown donates the surround while
   * the next volley is still frames out. Ladder only: UMS keeps the
   * early-blade bar, mirrors keep their holds.
   */
  def kitesThinBlade(umsMode: Boolean, isZealot: Boolean, pvzDuel: Boolean, cooldownLeft: Int, shieldWound: Int, meleeVictim: Boolean): Boolean =
    isZealot && ! umsMode && pvzDuel && cooldownLeft >= thinBladeKiteCooldownFrames && shieldWound >= thinBladeKiteWound && meleeVictim

  /** Early blade kite, in shield wound (owner order, 10Zeal_v_Lings):
   * whole shields hold the grind, scratched ones yield it. */
  val bladeEarlyKiteWound: Int = 20

  /**
   * Early blade kite (pure flags for the suite, owner order,
   * 10Zeal_v_Lings): a cooling blade with lings in the margin and
   * twenty-plus shield wound yields early - #239 stood f150-174
   * through sixty shield damage and died f219; the grind math only
   * works when blades re-engage loaded. UMS PvZ only; ladder and
   * mirrors keep today's holds (cd<=12, hp>60).
   */
  def kitesEarlyBlade(umsMode: Boolean, foeLing: Boolean, cooldownLeft: Int, shieldWound: Int): Boolean =
    umsMode && foeLing && cooldownLeft >= bladeEarlyKiteCooldownFrames && shieldWound >= bladeEarlyKiteWound

  def shouldKite(profile: DragoonDuel, shieldWound: Int, meleeNearby: Boolean): Boolean =
    shieldWound > profile.freshShieldWound && meleeNearby
  /** PvZ dragoon rule (owner order): the swarm always draws the kite -
   * only a fully healthy hull with no melee inside two tiles holds the
   * line. The mirror holds were tuned for dragoon mirrors, never for
   * lings on top. */
  def kitesZergDuel(shieldWound: Int, meleeWithin2Tiles: Boolean): Boolean =
    shieldWound > 0 || meleeWithin2Tiles
  /** Escape clearance (owner order): a dying hull wedged in its own pack
   * cannot slip out - mates stacked inside half a tile make room through
   * the traffic system instead of standing on the escape. Ten shields
   * or less with three friendly warriors on top. */
  def clearsEscape(shieldPoints: Int, mateCount: Int): Boolean =
    shieldPoints <= 10 && mateCount >= 3
  /** Early press (owner order, ZealDrag_v_LingsHydra): fast blades closing
   * through the chase band press a cooling PvZ gun even under guns -
   * waiting for contact donates the surround. Loaded guns keep the plant
   * below; only cooling hulls yield early. PvP keeps the contact rule
   * untouched. */
  def pressesEarly(pvzDuel: Boolean, cooling: Boolean, meleeChase: Boolean): Boolean =
    pvzDuel && cooling && meleeChase
  /** Ling press (owner order, Drag_v_LingsUpg): a PvZ dragoon with
   * seven-plus frames on the gun and a Zergling inside 3.3 tiles
   * always yields - standing the trade against closing speedlings
   * donates the hull one volley at a time. No health, facing or chase
   * gates: the radius is the gate. Mirrors the early press beside it,
   * with its own bar instead of the chase band. */
  def pressesLings(profile: DragoonDuel, pvzDuel: Boolean, cooldownLeft: Int, lingClose33: Boolean): Boolean =
    pvzDuel && cooldownLeft >= profile.lingPressCooldownFrames && lingClose33

  /** Ling-kite cooldown (owner order, Drag_v_LingsUpg): kite while the
    * gun needs more than this many frames - the plant owns loaded
    * guns, the kite owns everything cooling. */
  val lingKiteCooldownFrames: Int = 6

  /** Ling-stand eval bar (owner order, Drag_v_LingsUpg): full shields
    * plus this local skim multiple stands and trades - an
    * overwhelming pack spends its volleys instead of yielding ground
    * to a cleanup. Anything less, wounded or outnumbered, yields. */
  val lingStandEvalRatio: Double = 3.0

  /**
   * Ling absolute (pure flags for the suite, owner order,
   * Drag_v_LingsUpg): a PvZ dragoon pressed by lings kites while the
   * gun needs work - health never stands the trade, only full shields
   * with triple local eval do. The band is the chase: contact closes
   * below, the 3.3 radius reads inside it.
   */
  def kitesLingsAbsolute(cooldownLeft: Int, lingPressing: Boolean, shieldWound: Int, localSkimRatio: Double): Boolean =
    lingPressing && cooldownLeft > lingKiteCooldownFrames &&
      ! standsOverwhelmingLings(shieldWound, localSkimRatio)

  /**
   * Overwhelming stand (pure flags for the suite): full shields with
   * triple local skim stand and trade instead of yielding - the pack
   * outguns the press too far to donate ground to it.
   */
  def standsOverwhelmingLings(shieldWound: Int, localSkimRatio: Double): Boolean =
    shieldWound == 0 && localSkimRatio >= lingStandEvalRatio

  /** Lone-gun caution (owner order, 15Drag_v_16Drag): a PvP dragoon
    * with no friendly blades around kites a cooling gun with scratched
    * shields - without the melee line the duel is donated. Zealot-framed
    * hulls keep the mirror hold instead. */
  /** Confirmed press, in tiles: no kite without an enemy this close. */
  val confirmedPressTiles: Double = 3.5
  /** Hydra kite floor, in frames: a gun this fresh holds its volley instead of yielding. */
  val hydraKiteCooldownFrames: Int = 20
  /** Hydra kite floor, in shield points: scratched shields yield, whole ones hold. */
  val hydraKiteShieldWound: Int = 8
  /**
   * Confirmed press (pure flags for the suite, owner order): kiting
   * needs an enemy inside three and a half tiles that can attack us
   * with the bonus - yielding ground to unthreatening proximity
   * donates it for free. Closing hydras press by nature, but a fresh
   * gun with whole shields holds its volley instead of yielding it.
   */
  def confirmsPress(nearestEnemyTiles: Double, enemyCanAttackWithBonus: Boolean, hydraClosing: Boolean, cooldownLeft: Int, shieldWound: Int): Boolean =
    enemyCanAttackWithBonus && (
      nearestEnemyTiles <= confirmedPressTiles ||
      (hydraClosing && (cooldownLeft > hydraKiteCooldownFrames || shieldWound > hydraKiteShieldWound)))
  /** Mirror press (owner order, Dragoons_v_Zealots): a PvP dragoon with
   * seven-plus frames on the gun and enemy melee inside 3.4 tiles
   * always yields - standing lets blades close for free. No health,
   * facing or chase gates: the radius is the gate. */
  def pressesPvp(profile: DragoonDuel, pvpRules: Boolean, cooldownLeft: Int, meleeClose34: Boolean): Boolean =
    pvpRules && cooldownLeft >= profile.pvpPressCooldownFrames && meleeClose34
  /** Contact kite lock (owner order, 1Drag_v_1Zeal): a dragoon with
   * five-plus frames on the gun and enemy melee inside 2.8 tiles
   * always kites - walking those frames in on Walk or AttackMove
   * donates contact for nothing, and stopping the kite donates it.
   * No health, facing, chase or matchup gates: the radius plus the
   * gun is the whole rule, fresh shields included. Sits above every
   * plant and hold: cooling contact never plants, never stands - it
   * yields until the gun is loaded or the blades leave the band,
   * whichever the ladder reads first. */
  val contactKiteCooldownFrames: Int = 5
  def pressesContact(isDragoon: Boolean, cooldownLeft: Int, meleeClose28: Boolean, hasVictim: Boolean): Boolean =
    isDragoon && cooldownLeft >= contactKiteCooldownFrames && meleeClose28 && hasVictim
  /** Terran press (owner order): a cooling PvT dragoon yields to guns
   * closing inside the chase band instead of trading the whole cooldown
   * standing - same shape as the early melee press, only the chaser is
   * a gun. Loaded guns spend their volleys first; mirrors keep the
   * contact rule. */
  def pressesTerran(pvtDuel: Boolean, cooling: Boolean, gunsClosing: Boolean): Boolean =
    pvtDuel && cooling && gunsClosing
  def kitesWhileCooling(profile: DragoonDuel, pvp: Boolean, cooldownLeft: Int, enemyPressing: Boolean): Boolean =
    pvp && cooldownLeft >= profile.mildCooldown && enemyPressing
  def skipKiting(profile: KiteProfile, minerals: Int): Boolean =
    minerals >= profile.richBankMinerals
}
