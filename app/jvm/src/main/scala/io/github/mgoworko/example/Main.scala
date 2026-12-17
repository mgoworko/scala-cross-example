package io.github.mgoworko.example

import cats.effect.{IO, IOApp}

object Main extends IOApp.Simple {
  def run: IO[Unit] = {
    Application.server.useForever
  }
}
