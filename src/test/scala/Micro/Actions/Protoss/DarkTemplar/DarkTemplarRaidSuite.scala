package Micro.Actions.Protoss.DarkTemplar

import org.scalatest.funsuite.AnyFunSuite

class DarkTemplarRaidSuite extends AnyFunSuite {

  test("workers inside a tile and a twentieth always die first") {
    assert(DarkTemplarRaid.workerDefaultTiles == 1.05)
    assert(DarkTemplarRaid.shouldTakeWorker(0.0))
    assert(DarkTemplarRaid.shouldTakeWorker(1.05))
    assert( ! DarkTemplarRaid.shouldTakeWorker(1.06))
  }

  // The raid's old gun-avoid flee is gone (owner order): it fought
  // the brain's standoff hold for the same band every other frame.
  // The brain alone owns the cannon edge now - hold, nudge, retreat
  // on attacked/detected only; pinned in DarkTemplarStaticStandoffSuite.
}
