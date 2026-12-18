package io.github.mgoworko.example

import cats.effect.{IO, Resource}
import com.comcast.ip4s.{Host, Port}
import com.typesafe.config.ConfigFactory
import fs2.io.net.Network
import org.http4s.ember.server.EmberServerBuilder
import org.http4s.server.Server
import org.http4s.syntax.kleisli.*
import org.slf4j.LoggerFactory

import io.github.mgoworko.migrations.{Migration, SlickSchemaMigrator}

import slick.jdbc.PostgresProfile.api.*

/** The application, the same on every platform. The platform gives only the network. */
object Application {
  private val logger = LoggerFactory.getLogger("io.github.mgoworko.example.Application")

  private val migrations = Seq("V1__Create_tasks.sql", "V2__Index_open_tasks.sql")

  def server(using Network[IO]): Resource[IO, Server] =
    for {
      config  <- Resource.eval(IO(ConfigFactory.load()))
      context <- Resource.eval(IO.executionContext)
      db      <- Resource.make(IO(Database.forConfig("db", config)))(db => IO.fromFuture(IO(db.shutdown)))
      _       <- Resource.eval(migrate(db)(using context))
      server <- EmberServerBuilder
        .default[IO]
        .withHost(Host.fromString(config.getString("server.host")).getOrElse(sys.error("Invalid server.host")))
        .withPort(Port.fromInt(config.getInt("server.port")).getOrElse(sys.error("Invalid server.port")))
        .withHttpApp(new Routes(db, new TaskRepository(using context)).routes.orNotFound)
        .build
      _ <- Resource.eval(IO(logger.info("{} is listening on {}", Platform.name, server.baseUri)))
    } yield server

  private def migrate(db: Database)(using scala.concurrent.ExecutionContext): IO[Int] = {
    val resolved = migrations.map { name =>
      val content = Platform.resource(s"migrations/$name").getOrElse(sys.error(s"No migration $name"))
      Migration.sql(name, content).getOrElse(sys.error(s"Invalid name of a migration: $name"))
    }
    IO.fromFuture(IO(new SlickSchemaMigrator(db, "schema_history").migrate(resolved)))
  }
}
