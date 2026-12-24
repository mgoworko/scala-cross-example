package io.github.mgoworko.example

import scala.scalajs.js

import cats.effect.{IO, IOApp}

import io.github.mgoworko.config.Resources
import io.github.mgoworko.postgres.javascript.Suspendable

import slick.util.PlatformRegistry

object NodeMain extends IOApp.Simple {
  def run: IO[Unit] =
    IO {
      EmbeddedResources.register()
      registerEnvironment()
      org.postgresql.Driver.register()
      PlatformRegistry.blockingExecutionContext = Suspendable.executionContext
    } >> Application.server.useForever

  /** The configuration library can't read environment variables on Scala.js, so `${?PORT}` finds them as settings before
    * those of the file. JSON strings are valid in HOCON. */
  private def registerEnvironment(): Unit = {
    val variables = js.Object.entries(js.Dynamic.global.process.env.asInstanceOf[js.Dictionary[String]]).map { entry =>
      s"${js.JSON.stringify(entry._1)} = ${js.JSON.stringify(entry._2)}"
    }
    val file = "application.conf"
    Resources.register(file, (variables.toSeq ++ Resources.read(file)).mkString("\n"))
  }
}
