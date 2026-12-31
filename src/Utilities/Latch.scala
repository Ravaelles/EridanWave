package Utilities

import scala.collection.mutable

/**
 * Hysteresis latch (no game access): a per-key boolean that turns on sharply
 * and only turns off past a release margin, holding its side inside the band.
 * Every flapping doctrine gate in the tree is this one state machine - march
 * dressing, lone march, static push, detector standoff, DT evade, shuttle
 * flee - so it lives here instead of being hand-rolled per gate.
 *
 * `fires` turns the latch on this frame, `releases` turns it off; when neither
 * holds, the previous side stands (or `initial` on the first frame in the band).
 * Keys are usually unit ids, which restart every game, so every latch
 * registers itself and is cleared once per game by `Latches.resetAll()`.
 * (Ported verbatim from f/step-a; conventions rule 10's home.)
 */
final class Latch {

  private val held = new mutable.HashMap[Int, Boolean]()

  def apply(key: Int, fires: Boolean, releases: Boolean, initial: Boolean = false): Boolean = {
    val next =
      if (fires) true
      else if (releases) false
      else held.getOrElse(key, initial)
    held.put(key, next)

    next
  }

  def reset(): Unit = held.clear()

  /** Read-only peek (no vote): what the latch holds for this key now,
    * without moving it - shared readers that must not own the frame. */
  def peek(key: Int, initial: Boolean = false): Boolean =
    held.getOrElse(key, initial)

  Latches.register(this)
}

/**
 * Per-key frame stamp (no game access): the cooldown twin of Latch. Keys are
 * usually unit ids, which restart every game, so every store registers itself
 * and is cleared once per game by `Latches.resetAll()`.
 */
final class FrameLatch {

  private val stamps = new mutable.HashMap[Int, Int]()

  def last(key: Int): Option[Int] = stamps.get(key)

  def stamp(key: Int, frame: Int): Unit = stamps.put(key, frame)

  def reset(): Unit = stamps.clear()

  Latches.register(this)
}

object Latches {

  private val all = mutable.ArrayBuffer[Latch]()
  private val frames = mutable.ArrayBuffer[FrameLatch]()

  private[Utilities] def register(latch: Latch): Unit = all += latch

  private[Utilities] def register(latch: FrameLatch): Unit = frames += latch

  /** Unit ids restart every game, so stale holds never cross a game boundary. */
  def resetAll(): Unit = {
    all.foreach(_.reset())
    frames.foreach(_.reset())
  }
}
