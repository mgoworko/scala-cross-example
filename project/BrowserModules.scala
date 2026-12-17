import sbt._

object BrowserModules {
  /** Chrome has no modules of Node.js: imports are directed to the files of `node-shims`. */
  def withoutNode[A](linked: A, browser: File): A = {
    val output = browser / "iwa" / "js"
    val shims  = IO.listFiles(browser / "node-shims", "*.js").map(f => f.getName.stripSuffix(".js") -> f)
    shims.foreach { case (name, file) => IO.copyFile(file, output / s"node-$name.js") }
    IO.listFiles(output, "*.js").filterNot(_.getName.startsWith("node-")).foreach { module =>
      val source  = IO.read(module)
      val rewired = shims.foldLeft(source) { case (text, (name, _)) =>
        text.replaceAll(s"""from "(node:)?$name"""", s"""from "./node-$name.js"""")
      }
      val missing = """from "([^."][^"]*)"""".r.findAllMatchIn(rewired).map(_.group(1)).toSet
      if (missing.nonEmpty) sys.error(s"${module.getName} imports modules without a shim: ${missing.mkString(", ")}")
      if (rewired != source) IO.write(module, rewired)
    }
    linked
  }

  /** Scala.js has no resources: this generates code which registers them. */
  def embedResources(resources: File, target: File): Seq[File] = {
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
