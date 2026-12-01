package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Cooldown bars (owner order): the unconditional yields - a long-empty
 * PvZ gun, a ling inside 3.3, a mirror blade inside 3.4. Each answers
 * only its own press; the ladder order lives in KiteDecision.
 */
object KiteCooldownBars {

  // PvZ long-empty gun (owner order, 2DragUpg_v_3HydraUpg): a PvZ
  // dragoon with a long-empty gun always yields while cooling -
  // standing the trade against closing hydras donates the hull.
  // Sits above the lobby and steady holds on purpose: those pin
  // fresh shields for the mirror, and the bar overrules them in PvZ.
  // Templar proximity keeps the pack shape, like the absolute below.
  // Exceptions only: an AlwaysAttack prey on the pick, a victim
  // that outranges us, and masonry (unless dying).
  def bar(dragoon: DragoonDuel, zergRules: Boolean, pvpRules: Boolean, f: KiteSituation): Option[KiteVerdict] = {
    if (KiteEngine.yieldsCooldownGun(
      dragoon, f.isDragoon, zergRules, f.hasVictim, f.cooldownLeft,
      f.preyVictim, f.outrangedVictim, f.fullyHealthy, f.meleeContactHold, f.anchorIsBuilding,
      f.meleeChase, f.hydraClosing, f.gunsNear, f.totalHealth))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Ling press (owner order, Drag_v_LingsUpg): a PvZ dragoon with
    // seven-plus frames on the gun and a Zergling inside 3.3 tiles
    // always yields - standing the trade against closing speedlings
    // donates the hull one volley at a time. Sits with the cooldown
    // bar above: lobby, steady ground, plants and the rim never stand
    // a pressed hull down. No health, facing or chase gates.
    if (f.isDragoon && KiteEngine.pressesLings(dragoon, zergRules, f.cooldownLeft, f.lingClose33))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Wounded duel (owner order, Drag_v_LingsUpg): a PvZ dragoon down to
    // sixty hit points kites a melee press inside 3.7 tiles until the gun
    // is loaded - standing nearly dead donates the hull, and a loaded gun
    // spends its volley instead of yielding. Sits with the presses above.
    if (f.isDragoon && KiteEngine.kitesWounded(zergRules, pvpRules, f.totalHealth, f.cooldownLeft, f.meleeClose37))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // One-touch load (1DragWounded probe): Shoot@0.53 planted a volley
    // into swing range and 18hp became 4hp - spending first loses the
    // duel survival wins. A hull one swing from death kites through the
    // loaded gun until blades leave the 2-tile band; above one-touch the
    // spend-first doctrine stands. The finisher spends anyway: a foe one
    // shot from death dies to the volley it would otherwise veto.
    // Sits with the wounded bar above.
    if (f.isDragoon && KiteEngine.kitesLoadedOneTouch(
      zergRules || pvpRules, f.totalHealth, f.cooldownLeft, f.meleeWithin2Tiles, f.victimHp))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    // Mirror press (owner order, Dragoons_v_Zealots): a PvP dragoon
    // with seven-plus frames on the gun and enemy melee inside 3.4
    // tiles always yields - standing lets blades close for free.
    // Same seat as the ling press above: above lobby, steady holds,
    // plants and the rim, no gates.
    if (f.isDragoon && KiteEngine.pressesPvp(dragoon, pvpRules, f.cooldownLeft, f.meleeClose34))
      return Some(Kite(packMeleeNearby = f.hasMeleeNearby || f.templarNear))

    None
  }
}
