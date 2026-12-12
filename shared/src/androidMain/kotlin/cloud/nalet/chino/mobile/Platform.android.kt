package cloud.nalet.chino.mobile

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual fun sinceBootMillis(): Long = android.os.SystemClock.elapsedRealtime()
