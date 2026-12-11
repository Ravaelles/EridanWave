package Micro.Actions.Combat.Decisioning.Kiting

import ProxyBwapi.Races.Protoss

/**
 * Cooldown bars (owner order): the unconditional yields - a contact
 * press inside 2.8 first of all, then a long-empty PvZ gun, a ling
 * inside 3.3, a mirror blade inside 3.4. Each answers only its own
 * press; the ladder order lives in KiteDecision. Thin seam, no direct
 * suite: every bar delegates to pinned KitePress kernels, covered via
 * KiteDecisionSuite like KiteSituation.read.
 */
object KiteCooldownBars {

  def bar(dragoon: DragoonDuel, zergRules: Boolean, pvpRules: Boolean, f: KiteSituation): Option[KiteVerdict] = {
    // Contact kite lock (owner order, 1Drag_v_1Zeal): a dragoon with
    // five-plus frames on the gun and enemy melee inside 2.8 tiles
    // never stops kiting - fresh shields, plants and rims below all
    // stand a cooling hull down while blades close in, donating the
    // contact the kite was already buying distance from. First on
    // purpose: the whole bar agrees below it, so order among Kites
    // never matters, only beating the stands and plants does.
    if (KitePress.pressesContact(f.isDragoon, f.cooldownLeft, f.meleeClose28, f.hasVictim))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Slowlot safety margin (owner order, PurpleWave BeDragoonVsSlowlot
    // port): a dragoon whose nearest slow blade walks inside the
    // HP-scaled required margin always yields - healthy hulls trade at
    // one tile, bleeding hulls walk before the blades arrive. Sits with
    // the presses above: plants and holds never stand a pressed hull.
    if (f.isDragoon && f.marginHold && f.hasVictim)
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Slowlot crowd (owner order, Drag_v_Zeal): more than three slow
    // blades inside three tiles keep the dragoon yielding until at
    // most two stay inside three-two - standing the surround donates
    // the hull one swing at a time. Sits with the presses above: a
    // surrounded hull never plants into the pack.
    if (f.isDragoon && f.crowdedHold && f.hasVictim)
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // PvZ long-empty gun (owner order, 2DragUpg_v_3HydraUpg): a PvZ
    // dragoon with a long-empty gun always yields while cooling -
    // standing the trade against closing hydras donates the hull.
    // Sits above the lobby and steady holds on purpose: those pin
    // fresh shields for the mirror, and the bar overrules them in PvZ.
    // Templar proximity keeps the pack shape, like the absolute below.
    // Exceptions only: an AlwaysAttack prey on the pick, a victim
    // that outranges us, and masonry (unless dying) - plus the
    // overwhelming stand below, which trades a won fight instead.
    if (f.isDragoon && ! KitePress.standsOverwhelmingLings(f.shieldWound, f.localSkimRatio) &&
      KiteVolley.yieldsCooldownGun(
      dragoon, f.isDragoon, zergRules, f.hasVictim, f.cooldownLeft,
      f.preyVictim, f.outrangedVictim, f.fullyHealthy, f.meleeContactHold, f.anchorIsBuilding,
      f.meleeChase, f.hydraClosing, f.gunsNear, f.totalHealth))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Ling press (owner order, Drag_v_LingsUpg): a PvZ dragoon with
    // seven-plus frames on the gun and a Zergling inside 3.3 tiles
    // always yields - standing the trade against closing speedlings
    // donates the hull one volley at a time. Sits with the cooldown
    // bar above: lobby, steady ground, plants and the rim never stand
    // a pressed hull down. No health, facing or chase gates - only
    // the overwhelming stand below trades instead of yielding.
    if (f.isDragoon && ! KitePress.standsOverwhelmingLings(f.shieldWound, f.localSkimRatio) &&
      KitePress.pressesLings(dragoon, zergRules, f.cooldownLeft, f.lingClose33))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Wounded duel (owner order, Drag_v_LingsUpg): a PvZ dragoon at or
    // under the class floor kites a melee press inside 3.7 tiles until
    // the gun is loaded - standing nearly dead donates the hull, and a
    // loaded gun spends its volley instead of yielding. Sits with the
    // presses above. Hydra pressure bills the hydra floor (owner order,
    // Drag_v_HydraUpg A/B) - ling-only presses and mirrors keep the
    // base floor until their own games name a number.
    if (f.isDragoon && KiteWounds.kitesWounded(zergRules, pvpRules, f.totalHealth, f.cooldownLeft, f.meleeClose37, if (f.hydraClosing) KiteWounds.dragoonWoundedFleeHydraHp else KiteWounds.woundedFleeHp(Protoss.Dragoon)))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Wounded outranging (owner order, Drag_v_HydraUpg): a dragoon
    // strictly under the class floor with a cooling gun kites until
    // the gun is loaded or the press falls past its own reach minus
    // three tenths - standing the trade against closing hydras donates
    // the hull, kiting at the rim wastes the walk-back. Hydra pressure
    // bills the hydra floor (A/B above) - the melee bar beside it
    // reads the same gate, so both legs never disagree about the
    // press. Loaded guns and clear presses belong to the plant and
    // the approach instead.
    if (f.isDragoon && f.hasVictim && KiteWounds.kitesWoundedOutranged(zergRules, pvpRules, f.totalHealth, f.cooldownLeft, f.nearestEnemyTiles, f.ownRangeTiles, if (f.hydraClosing) KiteWounds.dragoonWoundedFleeHydraHp else KiteWounds.woundedFleeHp(Protoss.Dragoon), f.outrangedVictim))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // One-touch no-attack (owner order, watched game): below 18 total
    // HP a zealot volley kills - never plant the loaded gun with blades
    // inside 2.6 tiles, kite through it on the 12-tile stride instead.
    // Sits with the wounded bar above.
    if (f.isDragoon && KiteWounds.kitesOneTouch(
      zergRules || pvpRules, f.totalHealth, f.cooldownLeft, f.nearestMeleeTiles))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Mirror press (owner order, Dragoons_v_Zealots): a PvP dragoon
    // with seven-plus frames on the gun and enemy melee inside 3.4
    // tiles always yields - standing lets blades close for free.
    // Same seat as the ling press above: above lobby, steady holds,
    // plants and the rim, no gates.
    if (f.isDragoon && KitePress.pressesPvp(dragoon, pvpRules, f.cooldownLeft, f.meleeClose34))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Lone-gun caution (owner order, 15Drag_v_16Drag): a PvP dragoon
    // with no friendly blades around kites a cooling gun with scratched
    // shields - without the melee line the duel is donated. Zealot-framed
    // hulls keep the mirror hold instead. Same seat as the presses above.
    if (f.isDragoon && KiteRetreat.kitesLoneGun(pvpRules, f.cooldownLeft, f.shieldWound, f.noFriendlyZealots))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    None
  }

  /**
   * Shield kite, below the early hold (owner order, 16Drag_v_16Drag):
   * a dragoon down to forty shields with eight-plus frames on the gun
   * always yields - half shields trading against fresh guns donate the
   * hull while its own gun is still out. Sits below the early hold on
   * purpose: a committed chaser met with a plantable gun keeps its
   * pinned hold, everything else cooling and half-shield yields. Same
   * PvZ/mirror scope and loaded-gun release as the wounded bars, and
   * longer guns keep their plant like beside them.
   */
  def shieldBar(dragoon: DragoonDuel, zergRules: Boolean, pvpRules: Boolean, f: KiteSituation): Option[KiteVerdict] = {
    if (f.isDragoon && f.hasVictim && KiteWounds.kitesShields(zergRules, pvpRules, f.shieldPoints, f.totalHealth, f.cooldownLeft, f.outrangedVictim)) {
      // Firing log (owner order): the next batch reads shield yields
      // off the log instead of re-deriving them - a silent kite is
      // invisible survival.
      Debugging.Probe.note("ShieldKite", f.unitId, f.shieldPoints + "sh cd" + f.cooldownLeft)
      Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))
    }
    else None
  }
}
