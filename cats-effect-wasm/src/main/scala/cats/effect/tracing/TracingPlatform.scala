package cats.effect.tracing

import cats.effect.kernel.Cont

/** Replaces the class of cats-effect 3.7.1, which fails on WebAssembly because functions of Scala are not objects of
  * JavaScript there: https://github.com/typelevel/cats-effect/issues/4644. Remove it when that is fixed.
  *
  * There is no tracing, which is also the default of cats-effect in browsers. */
private[tracing] abstract class TracingPlatform { self: Tracing.type =>
  def calculateTracingEvent[A](f: Function0[A]): TracingEvent = null
  def calculateTracingEvent[A, B](f: Function1[A, B]): TracingEvent = null
  def calculateTracingEvent[F[_], A, B](cont: Cont[F, A, B]): TracingEvent = null

  private[tracing] def applyStackTraceFilter(
      callSiteClassName: String,
      callSiteMethodName: String,
      callSiteFileName: String): Boolean = isInternalClass(callSiteClassName)

  private[tracing] def decodeMethodName(name: String): String = name
}
