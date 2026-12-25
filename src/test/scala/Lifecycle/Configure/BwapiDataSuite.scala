package Lifecycle.Configure

import org.scalatest.funsuite.AnyFunSuite

class BwapiDataSuite extends AnyFunSuite {

  private def stubbed(writeDir: String): BwapiData = new BwapiData {
    override lazy val write: String = writeDir
  }

  test("writeToFile lands UTF-8 bytes regardless of the platform default charset") {
    // errors.json consumers read UTF-8; a PrintWriter under the Wine
    // JRE default (windows-1252) corrupts non-ASCII samples.
    val dir = java.nio.file.Files.createTempDirectory("bwapi-data-test")
    val previousData = Lifecycle.With.bwapiData
    val previousLogger = Lifecycle.With.logger
    Lifecycle.With.bwapiData = stubbed(dir.toString + "/")
    if (Lifecycle.With.logger == null) Lifecycle.With.logger = new Debugging.Logger
    try {
      val text = "żółć ę"
      assert(Lifecycle.With.bwapiData.writeToFile("probe.txt", text))
      val landed = new String(
        java.nio.file.Files.readAllBytes(dir.resolve("probe.txt")),
        java.nio.charset.StandardCharsets.UTF_8)
      assert(landed == text)
    } finally {
      Lifecycle.With.bwapiData = previousData
      Lifecycle.With.logger = previousLogger
    }
  }

  test("writeToFile reports false instead of swallowing a failed write") {
    // A PrintWriter returns true over disk-full; Files.write throws,
    // and callers that announce success must see the failure.
    val dir = java.nio.file.Files.createTempDirectory("bwapi-data-test")
    val blocker = dir.resolve("blocker")
    java.nio.file.Files.write(blocker, "x".getBytes(java.nio.charset.StandardCharsets.UTF_8))
    val previousData = Lifecycle.With.bwapiData
    val previousLogger = Lifecycle.With.logger
    Lifecycle.With.bwapiData = stubbed(blocker.toString + "/")
    // The real logger needs an installed Configuration; swallow here
    // (the assertion is on the returned false, not the log line).
    Lifecycle.With.logger = new Debugging.Logger {
      override def onException(exception: Exception): Unit = ()
    }
    try {
      assert(!Lifecycle.With.bwapiData.writeToFile("probe.txt", "boom"))
    } finally {
      Lifecycle.With.bwapiData = previousData
      Lifecycle.With.logger = previousLogger
    }
  }
}
