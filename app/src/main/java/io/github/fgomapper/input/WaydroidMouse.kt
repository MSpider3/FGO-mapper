package io.github.fgomapper.input

import android.annotation.SuppressLint
import android.os.Build
import io.github.fgomapper.mapper.FakeTouchMatcher

/**
 * Checks Waydroid's `persist.waydroid.fake_touch` property (SELinux `default_prop`, readable by
 * apps) so Setup can verify mouse-to-touch is active and API 34+ fallback avoids double-tapping.
 */
object WaydroidMouse {
    fun isWaydroid(): Boolean = Build.BRAND.equals("waydroid", ignoreCase = true)

    @SuppressLint("PrivateApi")
    fun fakeTouchProp(): String? = runCatching {
        val sp = Class.forName("android.os.SystemProperties")
        sp.getMethod("get", String::class.java, String::class.java)
            .invoke(null, "persist.waydroid.fake_touch", "") as? String
    }.getOrNull()

    fun coversFgo(): Boolean = FakeTouchMatcher.coversFgo(fakeTouchProp())

    fun coversPackage(packageName: String?): Boolean =
        packageName != null && FakeTouchMatcher.matches(fakeTouchProp(), packageName)
}
