package io.github.mgoworko.example

import java.nio.charset.StandardCharsets

object Platform {
  val name: String = s"JVM ${System.getProperty("java.version")}"

  def resource(path: String): Option[String] =
    Option(getClass.getResourceAsStream(s"/$path")).map { stream =>
      try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
      finally stream.close()
    }
}
