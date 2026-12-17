package io.github.mgoworko.example

import sttp.model.StatusCode
import sttp.tapir.*
import sttp.tapir.json.circe.*

object Endpoints {
  private val base = endpoint.errorOut(statusCode and jsonBody[ApiError])
  private val task = base.in("tasks" / path[Long]("id"))

  val health = base.get.in("health").out(jsonBody[Health])

  val create = base.post.in("tasks").in(jsonBody[NewTask]).out(statusCode(StatusCode.Created)).out(jsonBody[Task])
  val list   = base.get.in("tasks").in(query[Option[Boolean]]("done")).out(jsonBody[Seq[Task]])
  val get    = task.get.out(jsonBody[Task])
  val finish = task.post.in("finish").out(jsonBody[Task])
  val delete = task.delete.out(statusCode(StatusCode.NoContent))

  val summary = base.get.in("summary").out(jsonBody[Summary])
}
