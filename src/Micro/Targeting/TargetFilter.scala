package Micro.Targeting

import ProxyBwapi.UnitInfo.{FriendlyUnitInfo, UnitInfo}

trait TargetFilter {
  def appliesTo(actor: FriendlyUnitInfo): Boolean = true
  def legal(actor: FriendlyUnitInfo, target: UnitInfo): Boolean
}

/**
 * Override vote (ported with the wall-in system, 2026-12-28): a
 * filter in the always-legal family. Target ORs these votes
 * before ANDing the required chain (legalWithFilters partitions
 * by this trait), so a doctrine filter can legalize a target the
 * required chain vetoes without weakening the chain for others.
 */
trait TargetOverrideFilter extends TargetFilter
