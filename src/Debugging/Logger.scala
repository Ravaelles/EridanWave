package Debugging

import java.io.{File, PrintWriter}
import Lifecycle.With
import Utilities.?
import Utilities.Time.{Forever, Frames, Seconds}

import scala.collection.mutable
import scala.collection.mutable.ListBuffer

class Logger {
  
  private val logMessages = new ListBuffer[String]
  private val performanceMessages = new ListBuffer[String]
  private var errorOcurred = false
  
  private val lock = new Object

  def flush(): Unit = {
    // Diagnostics never throw into gameplay: content built under lock,
    // written to a temp file and renamed over the log; failures on stderr.
    try {
      var opponents: String = ""
      try {
        opponents = With.enemies.map(_.name).mkString("-")
      } catch { case exception: Exception => }

      val safeOpponents = opponents.replaceAll("[^A-Za-z0-9._-]", "_")
      val (messages, performance, failed) = lock.synchronized {
        (logMessages.mkString("\r\n"), performanceMessages.mkString("\r\n"), errorOcurred)
      }
      val filename = f"${With.bwapiData.write}$safeOpponents${?(failed, ".error", ".normal")}.log.txt"
      val file = new File(filename)
      file.getParentFile.mkdirs()
      val tmp = new File(filename + ".tmp")
      // UTF-8 explicit (review fix M20): the default charset under
      // Wine mangled non-ASCII content; PrintWriter failures are
      // checked BEFORE the rename so a truncated temp can never
      // replace a good log (disk-full class).
      val printWriter = new PrintWriter(
        new java.io.OutputStreamWriter(
          new java.io.FileOutputStream(tmp), java.nio.charset.StandardCharsets.UTF_8))
      try {
        printWriter.write(messages)
        printWriter.write(performance)
      } finally {
        printWriter.close()
      }
      if (printWriter.checkError()) {
        tmp.delete()
        throw new java.io.IOException("Logger temp write failed (checkError): " + tmp)
      }
      try {
        java.nio.file.Files.move(tmp.toPath, file.toPath,
          java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
      } catch {
        case _: Exception => java.nio.file.Files.move(tmp.toPath, file.toPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
      }
    } catch {
      case exception: Exception =>
        ErrorLedger.note(ErrorLedger.exceptionKey(exception), ErrorLedger.Priority.High, exception.toString)
        System.err.println(f"Logger flush failed: $exception")
    }
  }

  private val lastInstance = new mutable.HashMap[String, Int]

  /**
    * Looks the same as the next method, except I set a debugging breakpoint in that one but not this one
    */
  def quietlyOnException(exception: Exception): Unit = {
    ErrorLedger.note(ErrorLedger.exceptionKey(exception), ErrorLedger.Priority.High, formatException(exception))
    error("An exception was thrown on frame " + With.frame)
    error(formatException(exception))
  }
  
  def onException(exception: Exception): Unit = {
    quietlyOnException(exception)
  }

  def debug(message: String): Unit = {
    log(f"DEBUG | $message", chat = false)
  }
  
  def warn(message: String): Unit = {
    log(f"WARN  | $message", chat = false)
  }
  
  def error(message: String): Unit = {
    lock.synchronized { errorOcurred = true }
    log(f"ERROR | $message")
  }

  def performance(message: String): Unit = {
    log(f"SPEED | $message", chat = false, logstd = false, target = performanceMessages)
  }

  private def canRelog(message: String, sleepFrames: Int): Boolean = lock.synchronized {
    val output = lastInstance.getOrElse(message, -Forever()) < With.frame - sleepFrames
    lastInstance(message) = With.frame
    output
  }

  private val defaultSleepFrames = Seconds(15)()

  def debugCircuitBreaker(message: String, sleepFrames: Int = defaultSleepFrames): Unit = {
    if (canRelog(message, sleepFrames)) { debug(message) }
    lastInstance(message) = With.frame
  }

  def warnCircuitBreaker(message: String, sleepFrames: Int = defaultSleepFrames): Unit = {
    if (canRelog(message, sleepFrames)) { warn(message) }
  }

  def errorCircuitBreaker(message: String, sleepFrames: Int = defaultSleepFrames): Unit = {
    if (canRelog(message, sleepFrames)) { error(message) }
  }
  
  private def log(message: String, chat: Boolean = true, logstd: Boolean = true, target: mutable.Buffer[String] = logMessages): Unit = {
    val logMessage = f"${With.frame} | ${Frames(With.frame)} | $message"
    lock.synchronized { target.append(logMessage) }
    if (With.configuration.logstd && logstd) {
      System.err.println(logMessage)
    }
    if (chat && With.configuration.debugging && With.gg != null) {
      // Only send ASCII characters. No idea if this is necessary but seems like a good idea.
      With.gg.chat(Asciify(message))
    }
  }
  
  private def formatException(exception: Exception): String = (
    f"${ToString(exception)}\n${exception.getMessage}\n${exception
      .getStackTrace
      .map(stackElement => f"${stackElement.getClassName}.${stackElement.getMethodName}(): ${stackElement.getLineNumber}")
      .mkString("\n")}")
}
