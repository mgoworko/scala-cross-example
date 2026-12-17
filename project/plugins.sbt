// The published artifacts need at least the Scala Native version they were built with
val scalaNativeVersion = sys.env.getOrElse("SCALA_NATIVE_VERSION", "0.5.13")

addSbtPlugin("org.scala-native"   % "sbt-scala-native"              % scalaNativeVersion)
addSbtPlugin("org.scala-js"       % "sbt-scalajs"                   % "1.23.0")
addSbtPlugin("org.portable-scala" % "sbt-scala-native-crossproject" % "1.3.2")
addSbtPlugin("org.portable-scala" % "sbt-scalajs-crossproject"      % "1.3.2")
