# scala-cross-example

[![CI](https://github.com/mgoworko/scala-cross-example/actions/workflows/ci.yml/badge.svg)](https://github.com/mgoworko/scala-cross-example/actions/workflows/ci.yml)

One application which runs the same on the **JVM**, as a **Scala Native** binary and on **Node.js**, compiled with
Scala.js to WebAssembly. In every case it is an HTTP server with a PostgreSQL database. For fun, the same server also
runs **inside Chrome**, as an Isolated Web App.

| | JVM | Scala Native | Node.js | Chrome |
|---|---|---|---|---|
| API | Tapir on http4s Ember | the same | the same | the same, on the Direct Sockets API |
| Database | Slick, HikariCP, pgjdbc | [`slick-cross`](https://github.com/mgoworko/slick-cross), [libpq](https://github.com/mgoworko/scala-postgres-jdbc) | [`slick-cross`](https://github.com/mgoworko/slick-cross), [the protocol in Scala](https://github.com/mgoworko/scala-postgres-jdbc) | the same as on Node.js |
| Migrations | [`scala-sql-migrations`](https://github.com/mgoworko/scala-sql-migrations) | the same | the same | the same |
| Configuration | Typesafe Config | [`scala-config-facade`](https://github.com/mgoworko/scala-config-logging) | the same | the same |
| Logging | SLF4J, Logback | [`scala-logging-facade`](https://github.com/mgoworko/scala-config-logging) | the same | the same, to the console |

The application is in `app/shared`. Platforms have only an entry point and a few lines in `Platform.scala`.
`scripts/check.py` walks through the API, and its output is the same for all of them: CI compares it with
`scripts/check-expected.txt` on every platform.

## Running

The libraries come from [mgoworko/artifacts](https://github.com/mgoworko/artifacts). A database and more memory for sbt:

```bash
docker run -d --rm --name example-db -e POSTGRES_PASSWORD=postgres -p 127.0.0.1:55432:5432 postgres:17-alpine
export SBT_OPTS="-Xmx6g -Xss4m"
```

**JVM**

```bash
sbt appJVM/run
```

**Scala Native** needs clang, libpq, OpenSSL, libidn2 and [s2n-tls](https://github.com/aws/s2n-tls), which fs2 links. `LLVM_BIN`,
`LIBPQ_HOME` and `S2N_HOME` tell where they are. Ubuntu has no package of s2n-tls, `.github/workflows/ci.yml` shows how
to build it.

```bash
sbt appNative/nativeLink
app/native/target/scala-3.3.7/scala-cross-example
```

**Node.js**, version 25 or later, for JavaScript Promise Integration:

```bash
sbt node/fastLinkJS
node node/dist/js/main.js
```

**Chrome**, version 137 or later:

```bash
sbt browser/fastLinkJS
scripts/run-chrome.py                        # headless, with a temporary profile
scripts/serve.py browser/iwa 4322            # or for a normal Chrome, see below
```

In a normal Chrome enable *Isolated Web App Developer Mode* in `chrome://flags`, install `http://localhost:4322` in
`chrome://iwa-dev` and open the app. It serves requests while its window is open. Chrome asks whether the app may use
the local network, which it needs to reach the database.

Then, in another terminal:

```bash
curl http://127.0.0.1:38080/health
scripts/check.py http://127.0.0.1:38080
```

`scripts/test.sh jvm|native|node|chrome` builds a variant, starts it and compares the answers with the expected ones.
It also prints the log of the server: the migrations, every request and response, and the SQL.

All variants use port 38080 and the same tables. `PORT` and `DB_URL` change that everywhere but in
Chrome.

## Startup and memory

Time from starting the process to the first answer, and memory after `scripts/check.py`. Medians of 5 runs on a
desktop which was also doing other things, so only an indication:

| | JVM 21 | Scala Native (debug build) | Node.js 26 (`fastLinkJS`) |
|---|---|---|---|
| First answer | 1.9 s | 0.08 s | 0.5 s |
| Memory (RSS) | 281 MB | 88 MB | 239 MB |

## Workarounds

- `cats-effect-wasm` replaces a class of cats-effect which fails on WebAssembly,
  [issue 4644](https://github.com/typelevel/cats-effect/issues/4644).
- `tapir-http4s-server` is not published for Scala.js: `project/TapirOnJs.scala` compiles its sources, without files and
  `InputStream` bodies.
- log4s, which http4s uses, has a small `org.slf4j` of its own on Scala.js. `build.sbt` puts the complete one first.
- The `node` and `browser` modules need Scala 3.9, the others are on 3.3 LTS.

Connections to the database are not encrypted on Node.js and in Chrome.

## License

[Apache License 2.0](LICENSE)
