package io.github.mgoworko.example

private[example] trait EmbeddedResource {
  def resource(path: String): Option[String] = io.github.mgoworko.config.Resources.read(path)
}
