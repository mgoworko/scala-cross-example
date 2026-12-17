import sbt._

object TapirOnJs {
  private val unsupported = "new UnsupportedOperationException(\"not supported on Scala.js\")"

  /** There are no files, no `InputStream` bodies and no slf4j for log4cats on Scala.js. */
  private val patches = Seq(
    ("Http4sDefaultServerLog.scala", "import org.typelevel.log4cats.slf4j.Slf4jLogger", "import org.typelevel.log4cats.noop.NoOpLogger"),
    ("Http4sDefaultServerLog.scala", "Slf4jLogger.getLogger[F]", "NoOpLogger[F]"),
    ("Http4sInputStream.scala", "fs2.io.toInputStreamResource(body).allocated.map { case (is, _) => is }", s"Async[F].raiseError[InputStream]($unsupported)"),
    ("Http4sRequestBody.scala", "Files[F].writeAll(file.toPath)", s"(_: fs2.Stream[F, Byte]) => fs2.Stream.raiseError[F]($unsupported)"),
    ("Http4sServerOptions.scala", "sync.blocking(Defaults.deleteFile()(file))", "sync.unit"),
    ("Http4sServerRequest.scala", "req.server.map(_.toInetSocketAddress), req.remote.map(_.toInetSocketAddress)", "None, None"),
    ("Http4sToResponseBody.scala", "Files[F].readRange(tapirFile.file.toPath, r.contentLength.toInt, s._1, s._2)", s"fs2.Stream.raiseError[F]($unsupported)"),
    ("Http4sToResponseBody.scala", "Files[F].readAll(tapirFile.file.toPath, serverOptions.ioChunkSize)", s"fs2.Stream.raiseError[F]($unsupported)"),
    ("Http4sToResponseBody.scala", "Some(tapirFile.file.length)", "None")
  )

  def sources(jars: Seq[File], target: File): Seq[File] = {
    val out = target / "tapir-http4s-server"
    IO.delete(out)
    val files = jars.flatMap(jar => IO.unzip(jar, out, "*.scala"))
    patches.foreach { case (name, from, to) =>
      val file = files.find(_.getName == name).getOrElse(sys.error(s"$name is not in the sources"))
      val text = IO.read(file)
      if (!text.contains(from)) sys.error(s"$name no longer contains: $from")
      IO.write(file, text.replace(from, to))
    }
    files
  }
}
