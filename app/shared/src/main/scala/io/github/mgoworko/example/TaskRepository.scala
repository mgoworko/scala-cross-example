package io.github.mgoworko.example

import java.time.Instant

import scala.concurrent.ExecutionContext

import org.slf4j.LoggerFactory

import slick.jdbc.PostgresProfile.api.*

final class Tasks(tag: Tag) extends Table[Task](tag, "tasks") {
  def id        = column[Long]("id", O.PrimaryKey, O.AutoInc)
  def title     = column[String]("title")
  def done      = column[Boolean]("done")
  def createdAt = column[Instant]("created_at")
  def *         = (id, title, done, createdAt).mapTo[Task]
}

final class TaskRepository(using ExecutionContext) {
  private val logger = LoggerFactory.getLogger(classOf[TaskRepository])
  private val tasks  = TableQuery[Tasks]

  private def log(message: String): DBIO[Unit] = DBIO.successful(()).map(_ => logger.info(message))

  def create(title: String): DBIO[Task] =
    (for {
      id   <- tasks.map(_.title) returning tasks.map(_.id) += title
      task <- tasks.filter(_.id === id).result.head
      _    <- log(s"Created task $id")
    } yield task).transactionally

  def list(done: Option[Boolean]): DBIO[Seq[Task]] =
    tasks.filterOpt(done)((t, d) => t.done === d).sortBy(_.id).result

  def get(id: Long): DBIO[Option[Task]] = tasks.filter(_.id === id).result.headOption

  def finish(id: Long): DBIO[Option[Task]] =
    (for {
      count <- tasks.filter(_.id === id).map(_.done).update(true)
      _     <- log(s"Finished $count task(s) with id $id")
      task  <- get(id)
    } yield task).transactionally

  def delete(id: Long): DBIO[Boolean] =
    for {
      count <- tasks.filter(_.id === id).delete
      _     <- log(s"Deleted $count task(s) with id $id")
    } yield count > 0

  def summary: DBIO[Summary] =
    tasks.groupBy(_.done).map { case (done, group) => (done, group.length) }.result.map { counts =>
      val byState = counts.toMap
      Summary(open = byState.getOrElse(false, 0), done = byState.getOrElse(true, 0))
    }

  def databaseVersion: DBIO[String] = sql"select current_setting('server_version')".as[String].head
}
