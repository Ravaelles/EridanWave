package Micro.Actions.Combat.Decisioning.Kiting

/**
 * Absolutes (owner order): a cooling dragoon with templars pressing
 * always yields, and a cooling dragoon with blades on top always
 * yields - no wound ladder, no hold, no plant negotiates contact
 * or the hide-away. Both run after the victim check: a victimless
 * hull stands down instead of fleeing nothing.
 */
object KiteAbsolutes {

  // Absolute templar hide-away: a cooling dragoon with templars pressing always yields.
  def flee(dragoon: DragoonDuel, f: KiteSituation): Option[KiteVerdict] = {
    if (f.isDragoon && dragoon.mustHideFromTemplar(
      f.cooldownLeft,
      f.templarNear)) return Some(Kite(packMeleeNearby = true))

    // Absolute contact rule: a cooling dragoon with blades on top always yields.
    if (f.isDragoon && dragoon.mustFleeContact(
      f.cooldownLeft,
      f.meleeInContactRadius,
      f.totalHealth)) return Some(Kite(packMeleeNearby = true))

    None
  }
}
