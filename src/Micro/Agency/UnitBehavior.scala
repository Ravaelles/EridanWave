package Micro.Agency

/**
 * Marker for order-issuing unit behaviors (owner order): a class
 * implementing this trait issues concrete orders for the unit
 * (attack/move/hold through Commander), so it can credit itself
 * by class label via `Agent.act(behavior)` - in particular on
 * paths that bypass `Action.apply`'s own credit (delegate calls,
 * plan applies like Retreat's), where the marker is the only
 * recording. Apply-invoked actions are credited by name either
 * way; the marker additionally carries the behavior into the
 * unit history, the probe Action channel and the CherryVis
 * tooltip. The marker carries no methods by design: the label
 * is the class simple name (see AgentActionLog.labelFor).
 */
trait UnitBehavior
