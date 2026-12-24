import org.scalajs.linker.interface.ESVersion

ThisBuild / scalaVersion  := "3.3.7"
ThisBuild / organization  := "io.github.mgoworko"
ThisBuild / version       := "0.1.0-SNAPSHOT"
ThisBuild / scalacOptions ++= Seq("-deprecation", "-feature", "-unchecked")
ThisBuild / resolvers += "mgoworko" at "https://mgoworko.github.io/artifacts/"

val postgresV    = "0.1.0-M1"
val migrationsV  = "0.1.0-M1"
val slickV       = "3.5.2"
val tapirV       = "1.13.19"
val http4sV      = "0.23.37"
val javaTimeV    = "2.6.0"

lazy val root = project
  .in(file("."))
  .aggregate(app.jvm, app.native, app.js, node, browser)
  .settings(publish / skip := true)

// http4s needs log4s, which on Scala.js has a small org.slf4j of its own. The complete one has to be found first.
// The same for the class which cats-effect-wasm replaces.
val replacementsFirst = Seq(
  Compile / dependencyClasspath := moveReplacementsFirst((Compile / dependencyClasspath).value),
  Compile / fullClasspath       := moveReplacementsFirst((Compile / fullClasspath).value)
)
def moveReplacementsFirst(classpath: Classpath): Classpath = {
  val (replacements, others) = classpath.partition(_.data.getName.matches("(scala-logging-facade_|slf4j-api|cats-effect-wasm).*"))
  replacements.sortBy(_.data.getName) ++ others
}

// Everything but the entry points: the API, the database, configuration and logging
lazy val app = crossProject(JVMPlatform, NativePlatform, JSPlatform)
  .crossType(CrossType.Full)
  .in(file("app"))
  .settings(
    name := "scala-cross-example",
    libraryDependencies ++= Seq(
      "com.softwaremill.sttp.tapir" %%% "tapir-json-circe"              % tapirV,
      "org.http4s"                  %%% "http4s-ember-server"           % http4sV,
      "io.github.mgoworko"          %%% "scala-sql-migrations-slick"    % migrationsV
    )
  )
  .jvmSettings(
    run / fork := true,
    libraryDependencies ++= Seq(
      "com.softwaremill.sttp.tapir" %% "tapir-http4s-server" % tapirV,
      "com.typesafe.slick"          %% "slick-hikaricp"      % slickV,
      "org.postgresql"               % "postgresql"          % "42.7.15",
      "ch.qos.logback"               % "logback-classic"     % "1.5.18"
    )
  )
  .platformsSettings(NativePlatform, JSPlatform)(
    Compile / unmanagedSourceDirectories += (ThisBuild / baseDirectory).value / "app" / "native-js" / "src" / "main" / "scala",
    libraryDependencies += "io.github.cquiroz" %%% "scala-java-time-tzdb" % javaTimeV
  )
  .nativeSettings(
    libraryDependencies ++= Seq(
      "com.softwaremill.sttp.tapir" %%% "tapir-http4s-server" % tapirV,
      "io.github.mgoworko"          %%% "scala-postgres-jdbc" % postgresV,
      "com.github.lolgab"           %%% "scala-native-crypto" % "0.4.0"
    ),
    nativeConfig ~= { config =>
      // Libraries outside of the default directories of the linker
      def directory(variable: String, default: String) =
        sys.env.get(variable).map(file).orElse(Some(Path.userHome / ".local" / default)).filter(_.exists)
      val s2n   = directory("S2N_HOME", "s2n").toSeq.map(d => s"-L${d / "lib"}")
      val libpq = directory("LIBPQ_HOME", "libpq").toSeq.flatMap(d => Seq(s"-L${d / "lib"}", s"-Wl,-rpath,${d / "lib"}"))
      config
        .withEmbedResources(true)
        .withLinkingOptions(config.linkingOptions ++ s2n ++ libpq ++ Seq("-Wl,--no-as-needed", "-lcrypto"))
    }
  )
  .jsConfigure(_.dependsOn(tapirHttp4sServerJs))
  .jsSettings(
    replacementsFirst,
    Compile / sourceGenerators += Def.task {
      EmbeddedResources.generate(
        (ThisBuild / baseDirectory).value / "app" / "shared" / "src" / "main" / "resources",
        (Compile / sourceManaged).value
      )
    }.taskValue
  )

// WebAssembly with JavaScript Promise Integration, on which the driver waits for the database. Only the modules with
// these settings need Scala 3.9, for js.await in the driver.
val webAssembly = Def.settings(
  scalaVersion := "3.9.0",
  replacementsFirst,
  libraryDependencies += "io.github.mgoworko" %%% "scala-postgres-jdbc-js" % postgresV,
  scalaJSUseMainModuleInitializer := true,
  scalaJSLinkerConfig ~= {
    _.withModuleKind(ModuleKind.ESModule)
      .withESFeatures(_.withESVersion(ESVersion.ES2022))
      .withExperimentalUseWebAssembly(true)
      .withWasmFeatures(_.withUseJSPI(true))
  }
)

// The application on Node.js, with the sockets of fs2
lazy val node = project
  .in(file("node"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(app.js, catsEffectWasm)
  .settings(
    webAssembly,
    Compile / mainClass := Some("io.github.mgoworko.example.NodeMain"),
    // Files *.js are modules for Node.js only with a package.json which says so
    Compile / fastLinkJS / scalaJSLinkerOutputDirectory := baseDirectory.value / "dist" / "js",
    Compile / fullLinkJS / scalaJSLinkerOutputDirectory := baseDirectory.value / "dist" / "js"
  )

// The application in an Isolated Web App of Chrome
lazy val browser = project
  .in(file("browser"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(app.js, directSockets, catsEffectWasm)
  .settings(
    webAssembly,
    Compile / mainClass := Some("io.github.mgoworko.example.BrowserMain"),
    Compile / fastLinkJS / scalaJSLinkerOutputDirectory := baseDirectory.value / "iwa" / "js",
    Compile / fullLinkJS / scalaJSLinkerOutputDirectory := baseDirectory.value / "iwa" / "js",
    Compile / fastLinkJS := BrowserModules.withoutNode((Compile / fastLinkJS).value, baseDirectory.value),
    Compile / fullLinkJS := BrowserModules.withoutNode((Compile / fullLinkJS).value, baseDirectory.value)
  )

// A workaround for https://github.com/typelevel/cats-effect/issues/4644
lazy val catsEffectWasm = project
  .in(file("cats-effect-wasm"))
  .enablePlugins(ScalaJSPlugin)
  .settings(
    name       := "cats-effect-wasm",
    exportJars := true,
    libraryDependencies += "org.typelevel" %%% "cats-effect" % "3.7.1"
  )

// fs2 sockets on the Direct Sockets API of Chrome, for Ember
lazy val directSockets = project
  .in(file("direct-sockets"))
  .enablePlugins(ScalaJSPlugin)
  .settings(libraryDependencies += "org.http4s" %%% "http4s-ember-server" % http4sV)

// tapir-http4s-server is not published for Scala.js, so its sources are compiled here
lazy val TapirSources = config("tapir-sources").hide
lazy val tapirHttp4sServerJs = project
  .in(file("tapir-http4s-server-js"))
  .enablePlugins(ScalaJSPlugin)
  .settings(
    ivyConfigurations += TapirSources,
    libraryDependencies ++= Seq(
      ("com.softwaremill.sttp.tapir" % "tapir-http4s-server_3" % tapirV % TapirSources).classifier("sources").intransitive(),
      "com.softwaremill.sttp.tapir"  %%% "tapir-server"      % tapirV,
      "com.softwaremill.sttp.tapir"  %%% "tapir-cats"        % tapirV,
      "com.softwaremill.sttp.tapir"  %%% "tapir-cats-effect" % tapirV,
      "com.softwaremill.sttp.shared" %%% "fs2"               % "1.5.1",
      "org.http4s"                   %%% "http4s-server"     % http4sV,
      "org.typelevel"                %%% "log4cats-noop"     % "2.7.0"
    ),
    Compile / sourceGenerators += Def.task {
      TapirOnJs.sources(update.value.select(configurationFilter(TapirSources.name)), (Compile / sourceManaged).value)
    }.taskValue
  )
