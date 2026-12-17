package io.github.mgoworko.example

import java.time.Instant

import io.circe.Codec
import sttp.tapir.Schema

final case class Task(id: Long, title: String, done: Boolean, createdAt: Instant) derives Codec.AsObject, Schema
final case class NewTask(title: String) derives Codec.AsObject, Schema
final case class Summary(open: Int, done: Int) derives Codec.AsObject, Schema
final case class Health(platform: String, database: String) derives Codec.AsObject, Schema
final case class ApiError(message: String) derives Codec.AsObject, Schema
