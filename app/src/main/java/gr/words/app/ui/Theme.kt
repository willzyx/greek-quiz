package gr.words.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Immutable
data class AnswerColors(
    val rightContainer: Color,
    val rightBorder: Color,
    val wrongContainer: Color,
    val wrongBorder: Color,
)

private val LightAnswer = AnswerColors(
    rightContainer = Color(0xFFDDF2DF),
    rightBorder = Color(0xFF2E7D32),
    wrongContainer = Color(0xFFFADEDC),
    wrongBorder = Color(0xFFC62828),
)

private val DarkAnswer = AnswerColors(
    rightContainer = Color(0xFF1D3B22),
    rightBorder = Color(0xFF81C784),
    wrongContainer = Color(0xFF4A1F1D),
    wrongBorder = Color(0xFFEF9A9A),
)

val LocalAnswerColors = staticCompositionLocalOf { LightAnswer }

private val GreekBlue = Color(0xFF0D5EAF)

@Composable
fun GreekTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = Color(0xFF9CC2FF))
        else -> lightColorScheme(primary = GreekBlue)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalAnswerColors provides if (dark) DarkAnswer else LightAnswer,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
