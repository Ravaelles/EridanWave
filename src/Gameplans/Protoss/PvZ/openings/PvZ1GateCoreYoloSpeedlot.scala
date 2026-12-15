package Gameplans.Protoss.PvZ.openings

import Gameplans.All.GameplanImperative
import Gameplans.Protoss.PvZ.policy.{GasBank, WeakArmyDefense}
import Gameplans.Protoss.PvZ.reactive.Pv4Pool
import Lifecycle.With
import ProxyBwapi.Races.{Protoss, Zerg}
import Strategery.Strategies.Protoss.PvZ1GateCoreYoloSpeedlot
import Utilities.?
import Utilities.UnitFilters.IsWarrior

class PvZ1GateCoreYoloSpeedlot extends GameplanImperative {

  override def activated: Boolean = PvZ1GateCoreYoloSpeedlot()

  override def executeBuild(): Unit = {
    Pv4Pool()
    once(8, Protoss.Probe)
    once(Protoss.Pylon)
    once(9, Protoss.Probe)
    once(Protoss.Gateway)
    once(11, Protoss.Probe)
    once(2, Protoss.Pylon)
    once(12, Protoss.Probe)
    once(Protoss.Zealot)
    once(13, Protoss.Probe)
    once(Protoss.Assimilator)
    once(14, Protoss.Probe)
    once(2, Protoss.Zealot)
    once(15, Protoss.Probe)
    once(1, Protoss.CyberneticsCore)
    once(16, Protoss.Probe)
    once(3, Protoss.Zealot)
    once(17, Protoss.Probe)
    once(3, Protoss.Pylon)
    once(Protoss.Dragoon)

    scoutOn(Protoss.Pylon)
  }

  override def executeMain(): Unit = {

    //////////
    // Army //
    //////////

    var shouldAttack: Boolean = false
    shouldAttack ||= enemyLurkersLikely
    shouldAttack ||= safePushing
    attack(shouldAttack && ! WeakArmyDefense.holdHome(
      With.battles.globalAttack.us.skimStrengthUnits,
      With.units.ours.count(u => u.alive && u.unitClass.isWarrior),
      With.units.ours.count(u => u.alive && Protoss.Dragoon(u))))
    With.blackboard.acePilots.set( ! enemyHasShown(Zerg.Mutalisk))
    if (enemyHasShown(Zerg.Mutalisk)) {
      allIn()
    }

    /////////////
    // Economy //
    /////////////

    maintainMiningBases(1)
    requireMiningBases(Math.min(3, unitsComplete(IsWarrior) / 40))

    ///////////////////
    // High priority //
    ///////////////////

    if (enemyLurkersLikely) {
      buildCannonsAtOpenings(1)
      get(Protoss.RoboticsFacility, Protoss.Observatory)
      pump(Protoss.Observer, 2)
    }
    makeArchons()
    pump(Protoss.Corsair, Math.max(?(enemyMutalisksLikely, 4, 1), enemies(Zerg.Mutalisk)))
    pump(Protoss.HighTemplar, 13)
    pumpGasPumps()
    // Banked gas buys the dragoon line (owner order): past two-fifty gas
    // with fewer than ten Dragoons the Gates train guns, not blades -
    // speedlots never bank gas they could shoot with. Needs a complete
    // Core, or the gun requests pile up behind tech they cannot use
    // while the mineral line stands idle.
    if (GasBank.spendBankOnDragoons(gas, units(Protoss.Dragoon)) && haveComplete(Protoss.CyberneticsCore))
      pump(Protoss.Dragoon)
    else
      pump(Protoss.Zealot)

    //////////////////
    // Low priority //
    //////////////////

    get(Protoss.Stargate)
    once(Protoss.Corsair)
    get(Protoss.Forge)
    get(Protoss.CitadelOfAdun)
    get(Protoss.GroundDamage)
    get(Protoss.ZealotSpeed)
    get(Protoss.TemplarArchives)
    get(5 * miningBases, Protoss.Gateway)
    expandOnce()
  }
}
