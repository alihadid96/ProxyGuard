package com.proxyguard.core

import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.CancellationException

/** Information only. Never part of the score. */
data class Reliability(val latencyMs: Int?, val jitterMs: Int?, val lossPercent: Int, val mbps: Double?)

suspend fun measure(platform: Platform, options: AuditOptions, download: Boolean, clock: () -> Long = System::nanoTime): Reliability {
    val c = AuditContext(platform, options, null)
    try {
        val times = ArrayList<Double>(); val tries = 8
        repeat(tries) {
            try {
                val t = clock()
                c.io {
                    val a = c.proxy?.let { p -> Ip.parse(p.host) ?: platform.active.resolve(p.host).first() } ?: Ip.parse("1.1.1.1")!!
                    c.bag.add(platform.active.connect(a, c.proxy?.port ?: 443, 2000)).close()
                }
                times += (clock() - t) / 1e6
            } catch (e: CancellationException) { throw e } catch (_: IOException) {}
        }
        val mbps = if (!download) null else try {
            c.io {
                val t = clock()
                val n = c.web.download(options.endpoints.download, 10_000_000)
                n * 8 / ((clock() - t) / 1e3)
            }
        } catch (e: CancellationException) { throw e } catch (_: IOException) { null }
        return Reliability(
            times.sorted().getOrNull(times.size / 2)?.toInt(),
            if (times.size > 1) times.zipWithNext { a, b -> abs(a - b) }.average().toInt() else null,
            (tries - times.size) * 100 / tries, mbps,
        )
    } finally { c.bag.close() }
}
