package Performance

import Lifecycle.With
import org.scalatest.funsuite.AnyFunSuite

import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

/**
 * Lock-free Cache contract (review fix 2026-12-29): stamp-first
 * publish with a reader-side null guard - no interleaving of
 * publishers, readers and invalidate may ever serve the slipped
 * null (CacheForever once made that permanent). These tests pin
 * the sequential memo semantics plus a concurrent hammer where
 * the only acceptable outcomes are a computed value or a
 * duplicate compute - never null, never a hang.
 */
class CacheSuite extends AnyFunSuite {

  private def withFrameGuard(body: => Unit): Unit = {
    val orig = With.frame
    try body
    finally With.frame = orig
  }

  test("memoizes within the refresh period and recomputes after it") {
    withFrameGuard {
      var computes = 0
      val cache = new Cache(() => { computes += 1; computes }, refreshPeriod = 3)
      With.frame = 1000
      assert(cache() == 1)
      assert(cache() == 1)
      assert(computes == 1)
      With.frame = 1002
      assert(cache() == 1)
      With.frame = 1003
      assert(cache() == 2)
      assert(computes == 2)
    }
  }

  test("invalidate forces recompute without poisoning the value") {
    withFrameGuard {
      var computes = 0
      val cache = new Cache(() => { computes += 1; computes.toString }, refreshPeriod = 345678)
      With.frame = 2000
      assert(cache() == "1")
      cache.invalidate()
      assert(cache() == "2")
      assert(cache() == "2")
      assert(computes == 2)
    }
  }

  test("concurrent publishers, readers and invalidators never serve null") {
    withFrameGuard {
      val computations = new AtomicInteger(0)
      val sawNull = new AtomicBoolean(false)
      val cache = new Cache[Object](() => {
        computations.incrementAndGet()
        new Object
      }, refreshPeriod = 1)
      With.frame = 500000
      val threads = (1 to 4).map { _ =>
        new Thread(() => {
          var i = 0
          while (i < 30000) {
            if (cache() == null) sawNull.set(true)
            if (i % 997 == 0) {
              With.frame += 1
              cache.invalidate()
            }
            i += 1
          }
        })
      }
      threads.foreach(_.start())
      threads.foreach(_.join(60000))
      assert(threads.forall(! _.isAlive), "a cache reader hung")
      assert(! sawNull.get())
      assert(computations.get() >= 1)
    }
  }

  test("CacheForever under a cold concurrent race never serves null") {
    withFrameGuard {
      val computations = new AtomicInteger(0)
      val sawNull = new AtomicBoolean(false)
      val cache = new CacheForever[Object](() => {
        computations.incrementAndGet()
        new Object
      })
      With.frame = 600000
      val threads = (1 to 8).map { _ =>
        new Thread(() => {
          var i = 0
          while (i < 20000) {
            if (cache() == null) sawNull.set(true)
            i += 1
          }
        })
      }
      threads.foreach(_.start())
      threads.foreach(_.join(60000))
      assert(threads.forall(! _.isAlive), "a CacheForever reader hung")
      assert(! sawNull.get())
      assert(computations.get() >= 1)
      assert(cache() != null)
    }
  }

  test("KeyedCache recomputes on key change and after invalidate") {
    withFrameGuard {
      var computes = 0
      var key = 1
      val cache = new KeyedCache(() => { computes += 1; computes }, () => key, refreshPeriod = 100000)
      With.frame = 3000
      assert(cache() == 1)
      assert(cache() == 1)
      key = 2
      assert(cache() == 2)
      cache.invalidate()
      assert(cache() == 3)
      assert(computes == 3)
    }
  }
}
