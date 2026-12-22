package Lifecycle

/**
 * End-of-game scoreboard, Atlantis GameSummary parity.
 * Printed to stdout (the client log tees it to the terminal) right where
 * the run used to end with only "[launcher] wine-run.sh finished".
 * Pure text builders so the exact box stays pinned by tests.
 */
object GameSummary {

  def box(isWinner: Boolean, killed: Int, lost: Int, umsMapName: Option[String] = None): String = {
    val result = if (isWinner) "VICTORY!" else "Defeat..."
    "#####################################\n" +
    umsMapName.map(name => "#### " + name + " ####\n").getOrElse("") +
    "############ " + result + " ###############\n" +
    "############ Lost: " + lost + " ###############\n" +
    "########## Killed: " + killed + " ################\n" +
    "#####################################"
  }

  /** UMS map file stem for the box banner (pure): directory and
    * extension stripped, e.g. "maps/ums/rav/16Drag_v_16Drag.scm"
    * -> "16Drag_v_16Drag". */
  def umsMapBannerName(mapFileName: String): String = {
    val file = mapFileName.replace('\\', '/').split("/").lastOption.getOrElse(mapFileName)
    val lower = file.toLowerCase
    Seq(".scm", ".scx", ".chk").find(lower.endsWith).map(ext => file.dropRight(ext.length)).getOrElse(file)
  }

  /** In-game clock (pure): frames at 24fps rendered m:ss-ish as
    * "6m 14s" (owner order 2026-12-22). */
  def gameTime(frames: Int): String = {
    val totalSeconds = frames / 24
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    minutes + "m " + f"$seconds%02d" + "s"
  }

  def details(frames: Int, killed: Int, lost: Int, killedResources: Int, lostResources: Int, timesHit: Int,
              produced: String, killedByClass: String, lostByClass: String, realSeconds: Long = 0L): String = {
    val balance = killedResources - lostResources
    "### Game time: " + gameTime(frames) + " ########\n" +
    "### Real seconds: " + realSeconds + " ###\n" +
    "### Units killed/lost: " + killed + "/" + lost + " ########\n" +
    "### Resource killed/lost: " + (if (balance > 0) "+" + balance else balance.toString) + " #####\n" +
    "### Times hit: " + timesHit + " ########\n" +
    "### Produced : " + produced + "\n" +
    "###   Killed : " + killedByClass + "\n" +
    "###     Lost : " + lostByClass + "\n" +
    "##########################################"
  }

  /**
   * One-line run terminator with the wall-clock time: the last thing in
   * the log, so a tailed client log shows who it was and when it ended.
   * Hour and minute travel as numbers so the zero padding stays pinned.
   */
  def matchOver(isWinner: Boolean, enemyName: String, hour: Int, minute: Int): String = {
    val result = if (isWinner) "VICTORY" else "DEFEAT"
    f"### Match over: $result vs $enemyName ($hour%02d:$minute%02d)"
  }
}
