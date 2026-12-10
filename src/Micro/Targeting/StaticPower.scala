package Micro.Targeting

/**
 * Unpowered enemy Protoss static (owner order): a building without
 * power cannot shoot - no standoff, no keep-off and no retreat honors
 * it, and nobody walks around what cannot fire. Pure flags for the
 * suite; every avoidance read filters it out, kernels untouched.
 */
object StaticPower {

  def unpowered(isEnemy: Boolean, isBuilding: Boolean, isProtoss: Boolean, powered: Boolean): Boolean =
    isEnemy && isBuilding && isProtoss && ! powered
}
