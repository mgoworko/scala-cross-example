package io.github.mgoworko.example

import java.io.{PrintWriter, StringWriter}

import scala.scalajs.js

import cats.effect.{IO, IOApp}
import fs2.io.net.{DirectSocketsNetwork, Network}

import io.github.mgoworko.postgres.javascript.Suspendable

import slick.util.PlatformRegistry

object BrowserMain {
  def main(args: Array[String]): Unit =
    try Program.main(args)
    catch { case error: Throwable => report(error) }

  /** The browser can't show exceptions which leave WebAssembly. */
  private def report(error: Throwable): Unit = {
    val text = new StringWriter()
    error.printStackTrace(new PrintWriter(text, true))
    js.Dynamic.global.console.error(s"The application failed: $text")
  }

  private object Program extends IOApp.Simple {
    private given Network[IO] = DirectSocketsNetwork[IO]

    def run: IO[Unit] =
      (IO {
        EmbeddedResources.register()
        org.postgresql.Driver.register()
        PlatformRegistry.blockingExecutionContext = Suspendable.executionContext
      } >> Application.server.useForever).onError { case error => IO(report(error)) }
  }
}
