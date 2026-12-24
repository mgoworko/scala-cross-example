package io.github.mgoworko.example

import cats.effect.IO
import org.slf4j.LoggerFactory
import sttp.tapir.server.interceptor.DecodeSuccessContext
import sttp.tapir.server.interceptor.log.DefaultServerLog
import sttp.tapir.server.model.ServerResponse

/** Tapir's log, also with what the endpoints get and return. */
final class RequestLog
    extends DefaultServerLog[IO](
      doLogWhenReceived = RequestLog.info,
      doLogWhenHandled = RequestLog.handled,
      doLogAllDecodeFailures = RequestLog.handled,
      doLogExceptions = RequestLog.failed,
      noLog = IO.unit,
      logWhenReceived = true,
      showResponse = RequestLog.response
    ) {
  override def requestHandled(context: DecodeSuccessContext[IO, ?, ?, ?], response: ServerResponse[?], started: Long): IO[Unit] =
    IO(clock.millis() - started).flatMap { millis =>
      val input = RequestLog.short(context.input)
      RequestLog.info(s"${showEndpoint(context.endpoint)}: $input -> ${showResponse(response)}, took: ${millis}ms")
    }
}

object RequestLog {
  private val logger = LoggerFactory.getLogger(classOf[RequestLog])

  private def info(message: String): IO[Unit]                     = IO(logger.info(message))
  private def failed(message: String, error: Throwable): IO[Unit] = IO(logger.error(message, error))

  /** A request which can't be decoded is an error of the client, so without the stack trace. */
  private def handled(message: String, error: Option[Throwable]): IO[Unit] = info(message)

  private def response(response: ServerResponse[?]): String =
    s"${response.code}${response.source.fold("")(output => s" ${short(output.value)}")}"

  private def short(value: Any): String = {
    val text = value match {
      case () => "()" // on Scala.js it would be "undefined"
      case _  => value.toString
    }
    if (text.length <= 200) text else s"${text.take(200)}... (${text.length} characters)"
  }
}
