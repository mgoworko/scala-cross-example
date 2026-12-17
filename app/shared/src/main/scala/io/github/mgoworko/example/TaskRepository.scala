package io.github.mgoworko.example

import java.time.Instant

import scala.concurrent.ExecutionContext

import slick.jdbc.PostgresProfile.api.*

final class Tasks(tag: Tag) extends Table[Task](tag, "tasks") {
  def id        = column[Long]("id", O.PrimaryKey, O.AutoInc)
  def title     = column[String]("title")
  def done      = column[Boolean]("done")
  def createdAt = column[Instant]("created_at")
  def *         = (id, title, done, createdAt).mapTo[Task]
}

final class TaskRepository(using ExecutionContext) {
  private val tasks = TableQuery[Tasks]

  def create(title: String): DBIO[Task] =
    (tasks.map(_.title) returning tasks.map(_.id) += title).flatMap(id => tasks.filter(_.id === id).result.head).transactionally

  def list(done: Option[Boolean]): DBIO[Seq[Task]] =
    tasks.filterOpt(done)((t, d) => t.done === d).sortBy(_.id).result

  def get(id: Long): DBIO[Option[Task]] = tasks.filter(_.id === id).result.headOption

  def finish(id: Long): DBIO[Option[Task]] =
    (tasks.filter(_.id === id).map(_.done).update(true) >> get(id)).transactionally

  def delete(id: Long): DBIO[Boolean] = tasks.filter(_.id === id).delete.map(_ > 0)

  def summary: DBIO[Summary] =
    tasks.groupBy(_.done).map { case (done, group) => (done, group.length) }.result.map { counts =>
      val byState = counts.toMap
      Summary(open = byState.getOrElse(false, 0), done = byState.getOrElse(true, 0))
    }

  def databaseVersion: DBIO[String] = sql"select current_setting('server_version')".as[String].head
}
