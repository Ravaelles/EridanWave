package Micro.Targeting

/**
 * Squad consensus (owner order): a ranged hull fires at whoever its
 * squad already shoots. Votes are last frame's picks - a pair already
 * firing together outranks any fresh wound ranking, so the line piles
 * onto one victim instead of re-voting every volley. Single method by
 * construction: every caller asks the same question and must get the
 * same answer.
 */
object SquadConsensus {

  /**
   * Follow the squad (pure ids for the suite): the most-voted victim
   * wins, id order breaks ties so the line agrees, and a lone vote
   * never drags the pack - a pair already firing together is the
   * smallest squad worth following.
   */
  def follow(votes: Seq[Int], minVotes: Int = 2): Option[Int] = {
    val counted = votes.groupBy(identity).map { case (id, vs) => (id, vs.size) }
    counted.filter(_._2 >= minVotes).toSeq.sortBy { case (id, n) => (-n, id) }.headOption.map(_._1)
  }
}
