import sbt._

object EmbeddedResources {
  /** Scala.js has no resources: this generates code which registers them. */
  def generate(resources: File, target: File): Seq[File] = {
    def literal(text: String) = text.flatMap {
      case '"'                     => "\\\""
      case '\\'                    => "\\\\"
      case '\n'                    => "\\n"
      case '\r'                    => "\\r"
      case c if c < ' ' || c > '~' => f"\\u${c.toInt}%04x"
      case c                       => c.toString
    }
    val calls = (resources ** "*").get.filter(_.isFile).sorted.map { file =>
      s"""    Resources.register("${literal(IO.relativize(resources, file).get)}", "${literal(IO.read(file))}")"""
    }
    val source = target / "EmbeddedResources.scala"
    IO.write(
      source,
      s"""package io.github.mgoworko.example
         |
         |import io.github.mgoworko.config.Resources
         |
         |object EmbeddedResources {
         |  def register(): Unit = {
         |${calls.mkString("\n")}
         |  }
         |}
         |""".stripMargin
    )
    Seq(source)
  }
}
