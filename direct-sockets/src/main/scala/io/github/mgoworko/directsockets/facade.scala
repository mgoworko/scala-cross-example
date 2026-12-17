package io.github.mgoworko.directsockets

import scala.scalajs.js
import scala.scalajs.js.annotation.JSGlobal
import scala.scalajs.js.typedarray.Uint8Array

@js.native
@JSGlobal
class TCPSocket(remoteAddress: String, remotePort: Int) extends js.Object {
  val opened: js.Promise[TCPSocketOpenInfo] = js.native
  val closed: js.Promise[Unit]              = js.native
  def close(): js.Promise[Unit]             = js.native
}

@js.native
trait TCPSocketOpenInfo extends js.Object {
  val readable: ReadableStream[Uint8Array] = js.native
  val writable: WritableStream[Uint8Array] = js.native
  val remoteAddress: js.UndefOr[String]    = js.native
  val remotePort: js.UndefOr[Int]          = js.native
  val localAddress: js.UndefOr[String]     = js.native
  val localPort: js.UndefOr[Int]           = js.native
}

@js.native
@JSGlobal
class TCPServerSocket(localAddress: String, options: TCPServerSocketOptions) extends js.Object {
  val opened: js.Promise[TCPServerSocketOpenInfo] = js.native
  def close(): js.Promise[Unit]                   = js.native
}

trait TCPServerSocketOptions extends js.Object {
  val localPort: js.UndefOr[Int] = js.undefined
}

@js.native
trait TCPServerSocketOpenInfo extends js.Object {
  val readable: ReadableStream[TCPSocket] = js.native
  val localAddress: String                = js.native
  val localPort: Int                      = js.native
}

@js.native
trait ReadableStream[A] extends js.Object {
  def getReader(): ReadableStreamDefaultReader[A] = js.native
}

@js.native
trait ReadableStreamDefaultReader[A] extends js.Object {
  def read(): js.Promise[ReadResult[A]] = js.native
  def cancel(): js.Promise[Unit]        = js.native
  def releaseLock(): Unit               = js.native
}

@js.native
trait ReadResult[A] extends js.Object {
  val done: Boolean        = js.native
  val value: js.UndefOr[A] = js.native
}

@js.native
trait WritableStream[A] extends js.Object {
  def getWriter(): WritableStreamDefaultWriter[A] = js.native
}

@js.native
trait WritableStreamDefaultWriter[A] extends js.Object {
  def write(chunk: A): js.Promise[Unit] = js.native
  def close(): js.Promise[Unit]         = js.native
  def releaseLock(): Unit               = js.native
}
