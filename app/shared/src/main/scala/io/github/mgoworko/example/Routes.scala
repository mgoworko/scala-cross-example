package io.github.mgoworko.example

import cats.effect.IO
import org.http4s.HttpRoutes
import org.slf4j.LoggerFactory
import sttp.model.StatusCode
import sttp.tapir.server.ServerEndpoint
import sttp.tapir.server.http4s.{Http4sServerInterpreter, Http4sServerOptions}
import sttp.tapir.server.interceptor.decodefailure.DefaultDecodeFailureHandler
import sttp.tapir.server.interceptor.log.DefaultServerLog

import slick.jdbc.PostgresProfile.api.*

final class Routes(db: Database, repository: TaskRepository) {
  private val logger = LoggerFactory.getLogger(classOf[Routes])

  private type Result[A] = Either[(StatusCode, ApiError), A]

  private def run[A](action: DBIO[A]): IO[Result[A]] =
    IO.fromFuture(IO(db.run(action))).attempt.map {
      case Right(value) => Right(value)
      case Left(error) =>
        logger.error("A database action failed", error)
        Left(StatusCode.InternalServerError -> ApiError("Internal error"))
    }

  private def found[A](id: Long)(result: Result[Option[A]]): Result[A] =
    result.flatMap(_.toRight(StatusCode.NotFound -> ApiError(s"There is no task $id")))

  private val endpoints: List[ServerEndpoint[Any, IO]] = List(
    Endpoints.health.serverLogic(_ => run(repository.databaseVersion).map(_.map(v => Health(Platform.name, s"PostgreSQL $v")))),
    Endpoints.create.serverLogic { task =>
      if (task.title.isBlank) IO.pure(Left(StatusCode.BadRequest -> ApiError("The title is empty")))
      else run(repository.create(task.title))
    },
    Endpoints.list.serverLogic(done => run(repository.list(done))),
    Endpoints.get.serverLogic(id => run(repository.get(id)).map(found(id))),
    Endpoints.finish.serverLogic(id => run(repository.finish(id)).map(found(id))),
    Endpoints.delete.serverLogic(id => run(repository.delete(id)).map(_.map(Option.when(_)(()))).map(found(id))),
    Endpoints.summary.serverLogic(_ => run(repository.summary))
  )

  private val serverLog = DefaultServerLog[IO](
    doLogWhenReceived = _ => IO.unit,
    doLogWhenHandled = (message, error) => IO(error.fold(logger.info(message))(logger.warn(message, _))),
    doLogAllDecodeFailures = (_, _) => IO.unit,
    doLogExceptions = (message, error) => IO(logger.error(message, error)),
    noLog = IO.unit,
    logWhenHandled = true
  )

  /** Without the details, which differ between the JSON parsers of the platforms. */
  private val decodeFailureHandler: DefaultDecodeFailureHandler[IO] = DefaultDecodeFailureHandler[IO].copy[IO](
    failureMessage = context => DefaultDecodeFailureHandler.FailureMessages.failureSourceMessage(context.failingInput)
  )

  val routes: HttpRoutes[IO] = Http4sServerInterpreter[IO](
    Http4sServerOptions.customiseInterceptors[IO].serverLog(serverLog).decodeFailureHandler(decodeFailureHandler).options
  ).toRoutes(endpoints)
}
