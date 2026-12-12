package cloud.nalet.chino.mobile

import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

actual fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

/** CLOCK_MONOTONIC on Darwin goes on while the device sleeps, and the
 *  device's clock settings don't move it. */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun sinceBootMillis(): Long = (platform.posix.clock_gettime_nsec_np(platform.posix.CLOCK_MONOTONIC.toUInt()) / 1_000_000uL).toLong()
