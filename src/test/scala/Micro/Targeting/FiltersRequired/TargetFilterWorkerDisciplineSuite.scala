package Micro.Targeting.FiltersRequired

import org.scalatest.funsuite.AnyFunSuite

class TargetFilterWorkerDisciplineSuite extends AnyFunSuite {

  test("Terran workers are always worth chasing") {
    assert(TargetFilterWorkerDiscipline.workerLegal(vsTerran = true, targetIsWorker = true, inVolleyReach = false))
    assert(TargetFilterWorkerDiscipline.workerLegal(vsTerran = true, targetIsWorker = true, inVolleyReach = true))
    assert(TargetFilterWorkerDiscipline.workerLegal(vsTerran = true, targetIsWorker = false, inVolleyReach = false))
  }

  test("other races hold fire on workers past volley reach") {
    assert( ! TargetFilterWorkerDiscipline.workerLegal(vsTerran = false, targetIsWorker = true, inVolleyReach = false))
    assert(TargetFilterWorkerDiscipline.workerLegal(vsTerran = false, targetIsWorker = true, inVolleyReach = true))
  }

  test("non-workers are never the filter's business") {
    assert(TargetFilterWorkerDiscipline.workerLegal(vsTerran = false, targetIsWorker = false, inVolleyReach = false))
    assert(TargetFilterWorkerDiscipline.workerLegal(vsTerran = false, targetIsWorker = false, inVolleyReach = true))
  }
}
