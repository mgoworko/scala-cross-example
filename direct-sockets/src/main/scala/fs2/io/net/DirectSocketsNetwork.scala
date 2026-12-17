// In fs2's package because Network and ServerSocket can only be implemented from inside it.
package fs2.io.net

import cats.effect.kernel.{Async, Ref, Resource}
import cats.syntax.all.*
import com.comcast.ip4s.*
import fs2.io.net.tls.TLSContext
import fs2.{Chunk, Pipe, Stream}
import io.github.mgoworko.directsockets.*

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** fs2 sockets on Chrome's Direct Sockets API (TCPSocket, TCPServerSocket), available to Isolated Web Apps. TCP only:
  * no datagrams, no TLS, no DNS lookups or interface listing.
  */
final class DirectSocketsNetwork[F[_]](implicit F: Async[F]) extends Network.UnsealedNetwork[F] {

  override def connect(address: GenSocketAddress, options: List[SocketOption]): Resource[F, Socket[F]] = {
    val target = address.asInstanceOf[SocketAddress[Host]]
    DirectSocketsNetwork.open(F.delay(new TCPSocket(target.host.toString, target.port.value)),
                              SocketAddress.Wildcard,
                              target,
                             )
  }

  override def bind(address: GenSocketAddress, options: List[SocketOption]): Resource[F, ServerSocket[F]] = {
    val requested = address.asInstanceOf[SocketAddress[Host]]
    val host = requested.host match {
      case ip: IpAddress if ip.isWildcard => "0.0.0.0"
      case other                          => other.toString
    }
    val portOptions = new TCPServerSocketOptions {
      override val localPort: js.UndefOr[Int] = if (requested.port.value == 0) js.undefined else requested.port.value
    }
    Resource
      .make(F.delay(new TCPServerSocket(host, portOptions)))(server => F.fromPromise(F.delay(server.close())).voidError)
      .evalMap(server => F.fromPromise(F.delay(server.opened)))
      .map { opened =>
        val bound   = DirectSocketsNetwork.socketAddress(opened.localAddress, opened.localPort)
        val clients = opened.readable.getReader()
        val accept = Stream
          .repeatEval(F.fromPromise(F.delay(clients.read())))
          .takeWhile(!_.done)
          .flatMap(result => Stream.resource(DirectSocketsNetwork.open(F.pure(result.value.get), bound, bound)))
        ServerSocket(DirectSocketsNetwork.NoOptions[F](bound), accept)
      }
  }

  override def bindAndAccept(address: GenSocketAddress, options: List[SocketOption]): Stream[F, Socket[F]] =
    Stream.resource(bind(address, options)).flatMap(_.accept)

  override def bindDatagramSocket(
      address: GenSocketAddress,
      options: List[SocketOption],
  ): Resource[F, DatagramSocket[F]] = DirectSocketsNetwork.unsupported("UDP sockets")

  override def tlsContext: TLSContext.Builder[F] = DirectSocketsNetwork.unsupported("TLS")

  override def dns: Dns[F] = DirectSocketsNetwork.unsupported("DNS lookups")

  override def interfaces: NetworkInterfaces[F] = DirectSocketsNetwork.unsupported("network interfaces")

  @deprecated("Use connect", "3.13.0")
  override def client(to: SocketAddress[Host], options: List[SocketOption]): Resource[F, Socket[F]] =
    connect(to, options)

  @deprecated("Use bindAndAccept", "3.13.0")
  override def server(address: Option[Host], port: Option[Port], options: List[SocketOption]): Stream[F, Socket[F]] =
    bindAndAccept(SocketAddress(address.getOrElse(Ipv4Address.Wildcard), port.getOrElse(Port.Wildcard)), options)

  @deprecated("Use bind", "3.13.0")
  override def serverResource(
      address: Option[Host],
      port: Option[Port],
      options: List[SocketOption],
  ): Resource[F, (SocketAddress[IpAddress], Stream[F, Socket[F]])] =
    bind(SocketAddress(address.getOrElse(Ipv4Address.Wildcard), port.getOrElse(Port.Wildcard)), options)
      .map(server => (server.address.asIpUnsafe, server.accept))

  @deprecated("Use bindDatagramSocket", "3.13.0")
  override def openDatagramSocket(
      address: Option[Host],
      port: Option[Port],
      options: List[DatagramSocketOption],
      protocolFamily: Option[DatagramSocketGroup.ProtocolFamily],
  ): Resource[F, DatagramSocket[F]] = DirectSocketsNetwork.unsupported("UDP sockets")

}

object DirectSocketsNetwork {

  def apply[F[_]: Async]: Network[F] = new DirectSocketsNetwork[F]

  private def unsupported(what: String): Nothing =
    throw new UnsupportedOperationException(s"$what not available on Direct Sockets")

  private def socketAddress(address: String, port: Int): SocketAddress[IpAddress] =
    SocketAddress(IpAddress.fromString(address).getOrElse(Ipv4Address.Wildcard),
                  Port.fromInt(port).getOrElse(Port.Wildcard),
                 )

  // Chrome leaves out the addresses it does not know, such as the local address of an accepted socket.
  private def open[F[_]](socket: F[TCPSocket], defaultLocal: GenSocketAddress, defaultPeer: GenSocketAddress)(
      implicit F: Async[F],
  ): Resource[F, Socket[F]] =
    Resource
      .make(socket)(s => F.fromPromise(F.delay(s.close())).voidError)
      .evalMap(s => F.fromPromise(F.delay(s.opened)))
      .evalMap { opened =>
        Ref.of[F, Chunk[Byte]](Chunk.empty).map { leftover =>
          new DirectSocket[F](
            opened.readable.getReader(),
            opened.writable.getWriter(),
            leftover,
            addressOr(opened.localAddress, opened.localPort, defaultLocal),
            addressOr(opened.remoteAddress, opened.remotePort, defaultPeer),
          )
        }
      }

  private def addressOr(
      address: js.UndefOr[String],
      port: js.UndefOr[Int],
      default: GenSocketAddress,
  ): GenSocketAddress =
    (address.toOption, port.toOption).mapN(socketAddress).getOrElse(default)

  private final case class NoOptions[F[_]](address: GenSocketAddress)(implicit F: Async[F]) extends SocketInfo[F] {
    override def supportedOptions: F[Set[SocketOption.Key[?]]]             = F.pure(Set.empty)
    override def getOption[A](key: SocketOption.Key[A]): F[Option[A]]      = F.pure(None)
    override def setOption[A](key: SocketOption.Key[A], value: A): F[Unit] = F.unit
  }

  private final class DirectSocket[F[_]](
      reader: ReadableStreamDefaultReader[Uint8Array],
      writer: WritableStreamDefaultWriter[Uint8Array],
      leftover: Ref[F, Chunk[Byte]],
      local: GenSocketAddress,
      peer: GenSocketAddress,
  )(implicit F: Async[F])
      extends Socket[F] {

    private val info = NoOptions[F](local)

    override def address: GenSocketAddress     = local
    override def peerAddress: GenSocketAddress = peer

    override def supportedOptions: F[Set[SocketOption.Key[?]]]             = info.supportedOptions
    override def getOption[A](key: SocketOption.Key[A]): F[Option[A]]      = info.getOption(key)
    override def setOption[A](key: SocketOption.Key[A], value: A): F[Unit] = info.setOption(key, value)

    private val readFromPeer: F[Option[Chunk[Byte]]] =
      F.fromPromise(F.delay(reader.read()))
        .map(result => if (result.done) None else result.value.toOption.map(Chunk.uint8Array))

    override def read(maxBytes: Int): F[Option[Chunk[Byte]]] =
      leftover.getAndSet(Chunk.empty).flatMap { buffered =>
        val next = if (buffered.nonEmpty) F.pure(Option(buffered)) else readFromPeer
        next.flatMap {
          case Some(chunk) if chunk.size > maxBytes =>
            val (now, later) = chunk.splitAt(maxBytes)
            leftover.set(later).as(Some(now))
          case other => F.pure(other)
        }
      }

    override def readN(numBytes: Int): F[Chunk[Byte]] = {
      def go(acc: Chunk[Byte]): F[Chunk[Byte]] =
        if (acc.size >= numBytes) F.pure(acc)
        else read(numBytes - acc.size).flatMap(_.fold(F.pure(acc))(chunk => go(acc ++ chunk)))
      go(Chunk.empty)
    }

    override def reads: Stream[F, Byte] = Stream.repeatEval(read(64 * 1024)).unNoneTerminate.unchunks

    override def endOfInput: F[Unit] = F.unit

    override def endOfOutput: F[Unit] = F.fromPromise(F.delay(writer.close())).voidError

    override def write(bytes: Chunk[Byte]): F[Unit] =
      if (bytes.isEmpty) F.unit else F.fromPromise(F.delay(writer.write(bytes.toUint8Array)))

    override def writes: Pipe[F, Byte, Nothing] = _.chunks.foreach(write)

    @deprecated("Sockets are open until finalized", "3.13.0")
    override def isOpen: F[Boolean] = F.pure(true)

    @deprecated("Use address", "3.13.0")
    override def localAddress: F[SocketAddress[IpAddress]] = F.delay(local.asIpUnsafe)

    @deprecated("Use peerAddress", "3.13.0")
    override def remoteAddress: F[SocketAddress[IpAddress]] = F.delay(peer.asIpUnsafe)
  }

}
