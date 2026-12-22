package Lifecycle

import org.scalatest.funsuite.AnyFunSuite

class GameSummarySuite extends AnyFunSuite {

  test("victory box matches the Atlantis layout") {
    assert(GameSummary.box(isWinner = true, killed = 3, lost = 21) ==
      "#####################################\n" +
      "############ VICTORY! ###############\n" +
      "############ Lost: 21 ###############\n" +
      "########## Killed: 3 ################\n" +
      "#####################################")
  }

  test("defeat box matches the Atlantis layout") {
    assert(GameSummary.box(isWinner = false, killed = 3, lost = 21).contains("############ Defeat... ###############"))
  }

  test("UMS map banner sits above the result, stem only") {
    val box = GameSummary.box(isWinner = false, killed = 0, lost = 1, umsMapName = Some("16Drag_v_16Drag"))
    assert(box.contains("#### 16Drag_v_16Drag ####\n############ Defeat..."))
    assert(GameSummary.umsMapBannerName("maps/ums/rav/protoss/16Drag_v_16Drag.scm") == "16Drag_v_16Drag")
    assert(GameSummary.umsMapBannerName("maps\\ums\\rav\\ZealDrag_v_ZealDrag.scm") == "ZealDrag_v_ZealDrag")
    assert(GameSummary.umsMapBannerName("1Drag_v_1Drag") == "1Drag_v_1Drag")
    // dots inside the stem survive; only a map extension is stripped
    assert(GameSummary.umsMapBannerName("maps/BroodWar/ICCup Andromeda1.0.scx") == "ICCup Andromeda1.0")
    // melee boxes carry no banner by default
    assert( ! GameSummary.box(isWinner = true, killed = 1, lost = 0).contains("#### 1"))
  }

  test("game time renders frames as minutes and seconds") {
    assert(GameSummary.gameTime(frames = 8976) == "6m 14s")
    assert(GameSummary.gameTime(frames = 2400) == "1m 40s")
    assert(GameSummary.gameTime(frames = 24) == "0m 01s")
    assert(GameSummary.gameTime(frames = 0) == "0m 00s")
  }

  test("match over names the enemy and stamps the wall-clock time") {
    assert(GameSummary.matchOver(isWinner = false, enemyName = "BetaStar", hour = 10, minute = 53) ==
      "### Match over: DEFEAT vs BetaStar (10:53)")
    assert(GameSummary.matchOver(isWinner = true, enemyName = "Sairan", hour = 9, minute = 5) ==
      "### Match over: VICTORY vs Sairan (09:05)")
  }
  test("details report time, units and signed resource balance") {
    assert(GameSummary.details(frames = 2400, killed = 8, lost = 2, killedResources = 1200, lostResources = 400, timesHit = 17,
        produced = "Dragoon:4 Dark Templar:2", killedByClass = "Zealot:5", lostByClass = "Dragoon:2", realSeconds = 13L) ==
      "### Game time: 1m 40s ########\n" +
      "### Real seconds: 13 ###\n" +
      "### Units killed/lost: 8/2 ########\n" +
      "### Resource killed/lost: +800 #####\n" +
      "### Times hit: 17 ########\n" +
      "### Produced : Dragoon:4 Dark Templar:2\n" +
      "###   Killed : Zealot:5\n" +
      "###     Lost : Dragoon:2\n" +
      "##########################################")
    assert(GameSummary.details(frames = 24, killed = 0, lost = 1, killedResources = 0, lostResources = 50, timesHit = 0,
        produced = "none", killedByClass = "none", lostByClass = "Probe:1").contains(
      "### Resource killed/lost: -50 ###"))
  }
}
