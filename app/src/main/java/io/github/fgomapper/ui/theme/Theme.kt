package io.github.fgomapper.ui.theme

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** ui-design §2. Dynamic color on 12+; the expressive (springy) motion unless animations are off. */
@Composable
fun FgoMapperTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // shortcut: M3 baseline colours below API 31, not the #2E3F8F seed scheme; generate
        // ui/theme/Color.kt with Material Theme Builder in S8 (app UI polish).
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = motionScheme(context),
        typography = Typography(),
        shapes = Shapes(),
        content = content,
    )
}

/** Reduced motion (ui-design §5): system animations off → the standard, non-springy scheme. */
fun motionScheme(context: Context): MotionScheme =
    if (Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) {
        MotionScheme.standard()
    } else {
        MotionScheme.expressive()
    }
