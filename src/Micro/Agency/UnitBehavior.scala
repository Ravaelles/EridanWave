package Micro.Agency

/**
 * Marker for order-issuing unit behaviors (owner order): a class
 * implementing this trait issues concrete orders for the unit
 * (attack/move/hold through Commander), so it may be logged by
 * name in the unit history, the probe Action channel and the
 * CherryVis tooltip. Wrapper/container actions that hold no
 * orders of their own (the Idle chain, verdict applicators like
 * FightOrFlee, mission transports) do NOT implement it and stay
 * invisible there. The marker carries no methods by design: the
 * label is the class simple name (see AgentActionLog.labelFor),
 * and `Agent.act(behavior)` is the one recording call.
 */
trait UnitBehavior
