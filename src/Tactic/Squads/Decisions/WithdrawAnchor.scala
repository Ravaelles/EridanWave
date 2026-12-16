package Tactic.Squads.Decisions

/**
 * Withdrawal anchors (no game access): a withdrawing cluster
 * reforms down a fallback chain - middle choke, then our natural
 * choke, then home - instead of bleeding through the open map.
 * Each anchor holds until the next threshold takes over, and an
 * anchor the ground path cannot reach (or the map never showed)
 * is skipped, never walked into: sealed in means reforming
 * inside, not walking into the seal. The caller orders the
 * chain (weak PvZ handfuls lead with the natural) and feeds
 * per-anchor reachability from live paths.
 */
object WithdrawAnchor {

  /** First reachable anchor in chain order, home when none reach. */
  def anchor(
    home: (Double, Double),
    chain: Seq[(Option[(Double, Double)], Boolean)]): (Double, Double) =
    chain.collectFirst { case (Some(point), true) => point }.getOrElse(home)
}
