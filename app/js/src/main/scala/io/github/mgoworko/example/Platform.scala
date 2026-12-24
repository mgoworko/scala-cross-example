package io.github.mgoworko.example

import scala.scalajs.js

object Platform extends EmbeddedResource {
  val name: String =
    if (js.typeOf(js.Dynamic.global.process) == "undefined") "Scala.js in Chrome" else "Scala.js on Node.js"
}
