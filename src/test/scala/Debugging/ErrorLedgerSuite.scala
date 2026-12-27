package Debugging

import org.scalatest.funsuite.AnyFunSuite

class ErrorLedgerSuite extends AnyFunSuite {

  test("repeats of one key collapse into a count with first and last frames") {
    ErrorLedger.reset()
    Lifecycle.With.frame = 10
    ErrorLedger.note("k1", ErrorLedger.Priority.High, "boom")
    Lifecycle.With.frame = 20
    ErrorLedger.note("k1", ErrorLedger.Priority.High, "boom again")
    Lifecycle.With.frame = 30
    ErrorLedger.note("k1", ErrorLedger.Priority.High, "boom a third time")
    val notes = ErrorLedger.notes
    assert(notes.size == 1)
    assert(notes.head.count == 3)
    assert(notes.head.firstFrame == 10)
    assert(notes.head.lastFrame == 30)
    ErrorLedger.reset()
  }

  test("only a few samples are kept per key") {
    ErrorLedger.reset()
    (1 to 10).foreach(i => ErrorLedger.note("k", ErrorLedger.Priority.Low, "m" + i))
    val note = ErrorLedger.notes.head
    assert(note.samples == Vector("m1", "m2", "m3"))
    ErrorLedger.reset()
  }

  test("a later hit upgrades the entry priority (review fix)") {
    ErrorLedger.reset()
    ErrorLedger.note("k", ErrorLedger.Priority.Low, "first")
    assert(ErrorLedger.notes.head.priority == ErrorLedger.Priority.Low)
    ErrorLedger.note("k", ErrorLedger.Priority.High, "later")
    assert(ErrorLedger.notes.head.priority == ErrorLedger.Priority.High)
    // and never downgrades
    ErrorLedger.note("k", ErrorLedger.Priority.Low, "again")
    assert(ErrorLedger.notes.head.priority == ErrorLedger.Priority.High)
    ErrorLedger.reset()
  }

  test("priority filter orders worst first") {
    ErrorLedger.reset()
    (1 to 5).foreach(_ => ErrorLedger.note("low-many", ErrorLedger.Priority.Low, "x"))
    ErrorLedger.note("high-once", ErrorLedger.Priority.High, "x")
    ErrorLedger.note("medium-once", ErrorLedger.Priority.Medium, "x")
    val filtered = ErrorLedger.atLeast(ErrorLedger.Priority.Medium).map(_.key)
    assert(filtered == Seq("high-once", "medium-once"))
    ErrorLedger.reset()
  }

  test("empty ledger renders an empty array") {
    ErrorLedger.reset()
    assert(ErrorLedger.toJson == "[]")
  }

  test("json escapes quotes, backslashes and newlines") {
    ErrorLedger.reset()
    ErrorLedger.note("k\"ey", ErrorLedger.Priority.High, "a\\b\nc\"d")
    val json = ErrorLedger.toJson
    assert(json.contains("\"key\":\"k\\\"ey\""))
    assert(json.contains("\"samples\":[\"a\\\\b\\nc\\\"d\"]"))
    ErrorLedger.reset()
  }

  test("note returns the running count for trace throttling") {
    ErrorLedger.reset()
    assert(ErrorLedger.note("k", ErrorLedger.Priority.High, "a") == 1)
    assert(ErrorLedger.note("k", ErrorLedger.Priority.High, "b") == 2)
    assert(ErrorLedger.note("k", ErrorLedger.Priority.High, "c") == 3)
    ErrorLedger.reset()
  }

  test("full traces are for the first hits only") {
    assert(ErrorLedger.deservesFullTrace(1))
    assert(ErrorLedger.deservesFullTrace(2))
    assert( ! ErrorLedger.deservesFullTrace(3))
  }

  test("exception keys name the class and the top in-repo frame") {
    val exception = new RuntimeException("bang")
    exception.setStackTrace(Array(
      new StackTraceElement("java.lang.Thread", "getStackTrace", "Thread.java", 100),
      new StackTraceElement("Tactic.Squads.SquadAttack", "run", "SquadAttack.scala", 42),
      new StackTraceElement("Lifecycle.EridanWave", "onFrame", "EridanWave.scala", 7)))
    // Full class name (review fix): simple names collide across packages.
    assert(ErrorLedger.exceptionKey(exception) == "exception.java.lang.RuntimeException.at.Tactic.Squads.SquadAttack:42")
  }

  test("concurrent notes from the sim worker and the main thread all land") {
    ErrorLedger.reset()
    val threads = 8
    val perThread = 250
    val barrier = new java.util.concurrent.CyclicBarrier(threads)
    val workers = (0 until threads).map { t =>
      new Thread(() => {
        barrier.await()
        (0 until perThread).foreach { _ =>
          ErrorLedger.note("shared", ErrorLedger.Priority.High, "boom")
          ErrorLedger.note(s"thread-$t", ErrorLedger.Priority.Low, "own")
        }
      })
    }
    workers.foreach(_.start())
    workers.foreach(_.join())
    val notes = ErrorLedger.notes
    val shared = notes.find(_.key == "shared").getOrElse(fail("shared key missing"))
    assert(shared.count == threads * perThread)
    assert(shared.samples.size <= ErrorLedger.maxSamples)
    assert(notes.size == threads + 1)
    assert(notes.filter(_.key.startsWith("thread-")).forall(_.count == perThread))
    ErrorLedger.reset()
  }

  test("a failing flush leaves a counted ledger record instead of vanishing") {
    ErrorLedger.reset()
    new Logger().flush()
    val notes = ErrorLedger.notes
    assert(notes.size == 1)
    assert(notes.head.key.startsWith("exception."))
    assert(notes.head.priority == ErrorLedger.Priority.High)
    ErrorLedger.reset()
  }

  test("a failed snapshot write stays retryable, a landed one is not rewritten") {
    // Review fix: lastRenderedJson was marked before the write, so a
    // failed write was announced-and-forgotten by the fixpoint.
    ErrorLedger.reset()
    ErrorLedger.note("k", ErrorLedger.Priority.High, "boom")
    var attempts = 0
    var failWrites = true
    val writer: (String, String) => Boolean = (_, _) => { attempts += 1; !failWrites }
    ErrorLedger.writeSnapshot(writer)
    assert(attempts == 1)
    ErrorLedger.writeSnapshot(writer)
    assert(attempts == 2, "failed write must be retried by the next finish()")
    failWrites = false
    ErrorLedger.writeSnapshot(writer)
    assert(attempts == 3)
    ErrorLedger.writeSnapshot(writer)
    assert(attempts == 3, "landed snapshot must not rewrite on the fixpoint pass")
    ErrorLedger.reset()
  }

  test("reset deletes a stale errors.json from the previous game") {
    val dir = java.nio.file.Files.createTempDirectory("error-ledger-test")
    try {
      val file = dir.resolve("errors.json")
      java.nio.file.Files.write(file, "stale".getBytes(java.nio.charset.StandardCharsets.UTF_8))
      val previous = Lifecycle.With.bwapiData
      Lifecycle.With.bwapiData = new Lifecycle.Configure.BwapiData {
        override lazy val write: String = dir.toString + "/"
      }
      try ErrorLedger.reset()
      finally Lifecycle.With.bwapiData = previous
      assert( ! java.nio.file.Files.exists(file), "reset() must delete the stale errors.json")
    } finally {
      java.nio.file.Files.deleteIfExists(dir)
    }
  }

  test("exceptions outside our packages key on unknown") {
    val exception = new RuntimeException("bang")
    exception.setStackTrace(Array(
      new StackTraceElement("java.lang.Thread", "getStackTrace", "Thread.java", 100)))
    assert(ErrorLedger.exceptionKey(exception) == "exception.java.lang.RuntimeException.at.unknown")
  }
}
