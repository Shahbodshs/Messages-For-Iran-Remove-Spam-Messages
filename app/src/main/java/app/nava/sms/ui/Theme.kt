package app.nava.sms.ui

import android.os.Build
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import app.nava.sms.data.Preferences
import java.util.Locale

class Words(val fa: Boolean) { operator fun invoke(en: String, fa: String) = if(this.fa) fa else en }
val LocalDesignTheme = staticCompositionLocalOf { "system" }
val LocalWords = staticCompositionLocalOf { Words(false) }
val DarkColors = darkColorScheme(primary=Color(0xFFADC6FF),onPrimary=Color(0xFF082F63),
    primaryContainer=Color(0xFF004A77),onPrimaryContainer=Color(0xFFD2E5FF),
    background=Color(0xFF111318),onBackground=Color(0xFFE3E3E9),surface=Color(0xFF111318),onSurface=Color(0xFFE3E3E9),
    surfaceVariant=Color(0xFF292A30),onSurfaceVariant=Color(0xFFC3C5CF),surfaceContainer=Color(0xFF1F2024),
    surfaceContainerHigh=Color(0xFF292A30),surfaceContainerHighest=Color(0xFF36373D),
    secondaryContainer=Color(0xFF3D475B),onSecondaryContainer=Color(0xFFDAE2F9),outline=Color(0xFF858993),error=Color(0xFFFFB4AB))
val ModernColors = DarkColors.copy(primary=Color(0xFFB2C7FF),onPrimary=Color(0xFF102A62),
    primaryContainer=Color(0xFF4666E8),onPrimaryContainer=Color.White,
    background=Color(0xFF10131A),surface=Color(0xFF10131A),
    secondaryContainer=Color(0xFF202E4F),onSecondaryContainer=Color(0xFFE0E8FF))
val GradientColors = DarkColors.copy(primary=Color(0xFFC8A5FF),onPrimary=Color(0xFF32105F),
    primaryContainer=Color(0xFF8D5BEA),onPrimaryContainer=Color.White,
    background=Color(0xFF151320),surface=Color(0xFF151320),
    surfaceContainerHigh=Color(0xFF292337),surfaceContainerHighest=Color(0xFF383048),
    secondaryContainer=Color(0xFF32254D),onSecondaryContainer=Color(0xFFEBDFFF))
val LightColors = lightColorScheme(primary=Color(0xFF285EA8),onPrimary=Color.White,
    primaryContainer=Color(0xFFD6E3FF),onPrimaryContainer=Color(0xFF132F55),
    background=Color(0xFFF0F2F8),surface=Color(0xFFFCFCFF),onSurface=Color(0xFF1B1B20),
    surfaceContainer=Color(0xFFF0F2F8),surfaceContainerHigh=Color(0xFFE8EBF2),surfaceContainerHighest=Color(0xFFE1E4EC),
    onSurfaceVariant=Color(0xFF5A5F69),outline=Color(0xFF747985))
@Composable fun NavaTheme(preferences: Preferences, content: @Composable () -> Unit) {
    val dark=when(preferences.appearance) { "dark","modern","gradient"->true; "light"->false; else->isSystemInDarkTheme() }
    val context=LocalContext.current
    val colors=if(preferences.appearance=="modern") ModernColors else if(preferences.appearance=="gradient") GradientColors else if(preferences.dynamic && Build.VERSION.SDK_INT>=31) {
        if(dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if(dark) DarkColors else LightColors
    SideEffect {
        context.activity()?.window?.let { window ->
            WindowInsetsControllerCompat(window,window.decorView).apply {
                isAppearanceLightStatusBars=!dark
                isAppearanceLightNavigationBars=!dark
            }
        }
    }
    val fa=preferences.language=="fa" || (preferences.language=="system" && Locale.getDefault().language=="fa")
    CompositionLocalProvider(LocalWords provides Words(fa), LocalDesignTheme provides preferences.appearance) {
        MaterialTheme(colorScheme=colors, typography=Typography(
            titleLarge=Typography().titleLarge.copy(fontSize=23.sp),
            titleMedium=Typography().titleMedium.copy(fontSize=17.sp),
            bodyLarge=Typography().bodyLarge.copy(fontSize=16.sp,lineHeight=25.sp),
            bodyMedium=Typography().bodyMedium.copy(fontSize=14.sp,lineHeight=22.sp)), content=content)
    }
}
private fun Context.activity(): Activity? = when(this) {is Activity->this;is ContextWrapper->baseContext.activity();else->null}
