package cloud.nalet.chino.mobile

expect fun currentTimeMillis(): Long

/** Milliseconds since the device started, asleep or awake, which no change
 *  of the device's clock moves: how long the app was away is measured by it
 *  (the account lock's 15 minutes, chino section 3.5.5). */
expect fun sinceBootMillis(): Long
