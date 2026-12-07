package com.f1tracker.ui.design


import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.f1tracker.R

/**
 * Font families of the design system.
 *
 * Archivo ships as one variable font (wght 100-900, wdth 62-125). Each family registers one
 * [Font] entry per weight it uses, so Compose never synthesises bold and every entry carries its
 * own variation instance.
 */
object BoxFonts {

    /** Archivo expanded (wdth 125), weight 800. Used uppercase for race names, codes and big numbers. */
    val Display: FontFamily = FontFamily(
        archivoInstance(weight = 700, width = 125f),
        archivoInstance(weight = 800, width = 125f),
    )

    /**
     * Saira (wdth 100) for reading text: headlines in cards, body copy, labels, buttons. Its
     * squared, technical shapes pair with the wide Archivo display face.
     */
    val Text: FontFamily = FontFamily((400..800 step 100).map { variableInstance(R.font.saira_variable, "saira", it, 100f) })

    /** Archivo semi-condensed (wdth 87.5) for timing figures; pair with tabular numerals. */
    val Numeric: FontFamily = FontFamily(
        archivoInstance(weight = 600, width = 87.5f),
        archivoInstance(weight = 700, width = 87.5f),
        archivoInstance(weight = 800, width = 87.5f),
    )

    /** Brigends Expanded, reserved for the BOX BOX BOX wordmark. */
    val Wordmark: FontFamily = FontFamily(Font(R.font.brigends_expanded, FontWeight.Normal))

    /**
     * Michroma, for clock figures: the race countdown and session start times. Its squared, wide
     * numerals echo the wordmark. One weight only; use it at [FontWeight.Normal] so Compose never
     * synthesises bold.
     */
    val Clock: FontFamily = FontFamily(Font(R.font.michroma, FontWeight.Normal))
}

@OptIn(ExperimentalTextApi::class)
private fun archivoInstance(weight: Int, width: Float): Font =
    VariableInstanceFont(R.font.archivo, "archivo", weightValue = weight, widthValue = width)

/** One weight (and optionally width) of a bundled variable font. */
@OptIn(ExperimentalTextApi::class)
private fun variableInstance(resId: Int, name: String, weight: Int, width: Float? = null): Font =
    VariableInstanceFont(resId, name, weightValue = weight, widthValue = width)


/**
 * One named instance of the Archivo variable font.
 *
 * Compose 1.5 applies resource-font variations through a shared thread-local [Paint], and
 * [Paint.setFontVariationSettings] returns early when the settings string equals the one it
 * applied last. A font reloaded after cache eviction could then render at the file's default
 * instance (wght 600, wdth 100). This loader builds each instance from the font file with
 * [Typeface.Builder] and caches it, so every load yields the requested instance.
 */
@OptIn(ExperimentalTextApi::class)
private class VariableInstanceFont(
    val resId: Int,
    val name: String,
    val weightValue: Int,
    val widthValue: Float?,
) : AndroidFont(
    FontLoadingStrategy.Blocking,
    ArchivoInstanceLoader,
    if (widthValue != null) {
        FontVariation.Settings(FontVariation.weight(weightValue), FontVariation.width(widthValue))
    } else {
        FontVariation.Settings(FontVariation.weight(weightValue))
    },
) {
    override val weight: FontWeight = FontWeight(weightValue)
    override val style: FontStyle = FontStyle.Normal

    /** Variation string in the CSS font-variation-settings syntax accepted by [Paint]. */
    val settingsString: String = if (widthValue != null) "'wght' $weightValue, 'wdth' $widthValue" else "'wght' $weightValue"

    override fun equals(other: Any?): Boolean =
        other is VariableInstanceFont && other.resId == resId && other.weightValue == weightValue && other.widthValue == widthValue

    override fun hashCode(): Int = (31 * resId + weightValue) * 31 + widthValue.hashCode()

    override fun toString(): String = "VariableInstanceFont($name, $settingsString)"
}

@OptIn(ExperimentalTextApi::class)
private object ArchivoInstanceLoader : AndroidFont.TypefaceLoader {

    private val cache = HashMap<String, Typeface>()
    private val fontFiles = HashMap<String, java.io.File>()

    override fun loadBlocking(context: Context, font: AndroidFont): Typeface? {
        val instance = font as? VariableInstanceFont ?: return null
        val key = "${instance.name}|${instance.settingsString}"
        synchronized(this) {
            cache[key]?.let { return it }
            val typeface = buildInstance(context, instance)
            if (typeface != null) cache[key] = typeface
            return typeface ?: Typeface.DEFAULT
        }
    }

    override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? =
        loadBlocking(context, font)

    /**
     * Builds the named instance from the font file with [Typeface.Builder]. Deriving it through
     * [Paint.setFontVariationSettings] stopped working on Android 16, where the paint applies the
     * variation as an override and keeps the base typeface.
     */
    private fun buildInstance(context: Context, instance: VariableInstanceFont): Typeface? {
        val settings = instance.settingsString
        val file = fontFile(context, instance)
        if (file != null) {
            runCatching { Typeface.Builder(file).setFontVariationSettings(settings).build() }
                .getOrNull()
                ?.let { return it }
        }
        val base = runCatching { context.resources.getFont(instance.resId) }.getOrNull() ?: return null
        return runCatching {
            val paint = Paint()
            paint.typeface = base
            paint.fontVariationSettings = settings
            paint.typeface
        }.getOrNull() ?: base
    }

    /** The font file copied once into the app's cache directory, where [Typeface.Builder] can read it. */
    private fun fontFile(context: Context, instance: VariableInstanceFont): java.io.File? {
        fontFiles[instance.name]?.takeIf { it.exists() && it.length() > 0 }?.let { return it }
        return runCatching {
            val dir = java.io.File(context.cacheDir, "fonts").apply { mkdirs() }
            val target = java.io.File(dir, "${instance.name}-variable.ttf")
            if (!target.exists() || target.length() == 0L) {
                val temp = java.io.File(dir, "${instance.name}-variable.tmp")
                context.resources.openRawResource(instance.resId).use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                temp.renameTo(target)
            }
            target
        }.getOrNull()?.also { fontFiles[instance.name] = it }
    }
}

/**
 * Text styles of the design system, named by role.
 *
 * Display styles expect uppercase input; Compose has no text-transform, so callers or components
 * uppercase the string. All numeric-bearing styles use tabular numerals.
 */
@Immutable
data class BoxTypography(
    /** Brigends wordmark in the header, 27sp. */
    val wordmark: TextStyle,
    /** Countdown numerals, Clock 44sp. */
    val countdown: TextStyle,
    /** Countdown separators, Clock 44sp, so the colon sits on the numerals. */
    val countdownSeparator: TextStyle,
    /** Session start time on a featured session card, Clock 24sp. */
    val clock: TextStyle,
    /** Session start time on a compact tile or line, Clock 15sp. */
    val clockSmall: TextStyle,
    /** Champion name, Display 40sp. */
    val displayLarge: TextStyle,
    /** Page title such as a Grand Prix name on its round page, Display 28sp. */
    val displayMedium: TextStyle,
    /** Hero card title, Display 26sp. */
    val displaySmall: TextStyle,
    /** Large figure in a hero column, Display 30sp. */
    val figureLarge: TextStyle,
    /** Figure in a driver or team column card, Display 24sp. */
    val figure: TextStyle,
    /** Figure in a stat tile, Display 20sp. */
    val figureSmall: TextStyle,
    /** Lap counter numerals, Display 19sp. */
    val lapCounter: TextStyle,
    /** Position or points at the edge of a row, Display 17sp. */
    val rowFigure: TextStyle,
    /** Position in a timing row, Display 15sp. */
    val timingPosition: TextStyle,
    /** Figure in a compact stat tile, Display 14sp. */
    val figureCompact: TextStyle,
    /** Driver code in a column strip, Display 12sp. */
    val code: TextStyle,
    /** Position or team name in a column strip, Display 11sp. */
    val codeSmall: TextStyle,
    /** Section heading, 18sp bold. */
    val sectionTitle: TextStyle,
    /** Card title, 16sp bold. */
    val cardTitle: TextStyle,
    /** Row title such as a driver name, 15sp bold. */
    val rowTitle: TextStyle,
    /** Primary button label, 15sp bold. */
    val button: TextStyle,
    /** Secondary button and inactive tab label, 15sp semibold. */
    val buttonSecondary: TextStyle,
    /** Paragraph copy, 14sp regular. */
    val body: TextStyle,
    /** Section action link and chip label, 14sp semibold. */
    val action: TextStyle,
    /** Supporting line, 13sp regular. */
    val label: TextStyle,
    /** Card header title, 13sp bold. */
    val labelStrong: TextStyle,
    /** Caption, 12sp regular. */
    val caption: TextStyle,
    /** Small label such as countdown units and stat labels, 11sp regular. */
    val micro: TextStyle,
    /** Navigation label, 11sp medium. */
    val navLabel: TextStyle,
    /** Smallest label, 10sp regular. */
    val tiny: TextStyle,
    /** Gap or interval in a timing row, Numeric 15sp bold. */
    val timing: TextStyle,
    /** Driver code in a timing row, Numeric 14sp extra bold. */
    val timingCode: TextStyle,
    /** Secondary lap time in a timing row, Numeric 10sp semibold. */
    val timingSmall: TextStyle,
)

private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)
private val CenteredLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun style(
    family: FontFamily,
    weight: Int,
    size: TextUnit,
    lineHeight: TextUnit = TextUnit.Unspecified,
    tabular: Boolean = false,
    letterSpacing: TextUnit = 0.sp,
): TextStyle = TextStyle(
    fontFamily = family,
    fontWeight = FontWeight(weight),
    fontSize = size,
    lineHeight = lineHeight,
    letterSpacing = letterSpacing,
    fontFeatureSettings = if (tabular) "tnum" else null,
    platformStyle = NoFontPadding,
    lineHeightStyle = CenteredLineHeight,
)

private fun display(size: TextUnit, lineHeight: TextUnit = TextUnit.Unspecified): TextStyle =
    style(BoxFonts.Display, 800, size, lineHeight, tabular = true)

private fun clock(size: TextUnit, lineHeight: TextUnit): TextStyle =
    style(BoxFonts.Clock, 400, size, lineHeight)

private fun text(weight: Int, size: TextUnit, lineHeight: TextUnit = TextUnit.Unspecified, family: FontFamily = BoxFonts.Text): TextStyle =
    style(family, weight, size, lineHeight)

private fun numeric(weight: Int, size: TextUnit, lineHeight: TextUnit = TextUnit.Unspecified): TextStyle =
    style(BoxFonts.Numeric, weight, size, lineHeight, tabular = true)

/** Builds the default [BoxTypography]. */
fun boxTypography(): BoxTypography {
    val family = BoxFonts.Text
    return BoxTypography(
    wordmark = style(BoxFonts.Wordmark, 400, 27.sp, 27.sp),
    countdown = clock(44.sp, 50.sp),
    countdownSeparator = clock(44.sp, 50.sp),
    clock = clock(24.sp, 30.sp),
    clockSmall = clock(15.sp, 20.sp),
    displayLarge = display(40.sp, 40.sp),
    displayMedium = display(28.sp, 30.sp),
    displaySmall = display(26.sp, 29.sp),
    figureLarge = display(30.sp, 30.sp),
    figure = display(24.sp, 24.sp),
    figureSmall = display(20.sp, 24.sp),
    lapCounter = display(19.sp, 22.sp),
    rowFigure = display(17.sp, 20.sp),
    timingPosition = display(15.sp, 18.sp),
    figureCompact = display(14.sp, 17.sp),
    code = display(12.sp, 14.sp),
    codeSmall = display(11.sp, 13.sp),
    sectionTitle = text(700, 18.sp, 23.sp, family),
    cardTitle = text(700, 16.sp, 20.sp, family),
    rowTitle = text(700, 15.sp, 18.sp, family),
    button = text(700, 15.sp, 18.sp, family),
    buttonSecondary = text(600, 15.sp, 18.sp, family),
    body = text(400, 14.sp, 21.sp, family),
    action = text(600, 14.sp, 18.sp, family),
    label = text(400, 13.sp, 17.sp, family),
    labelStrong = text(700, 13.sp, 17.sp, family),
    caption = text(400, 12.sp, 16.sp, family),
    micro = text(400, 11.sp, 14.sp, family),
    navLabel = text(500, 11.sp, 14.sp, family),
    tiny = text(400, 10.sp, 13.sp, family),
    timing = numeric(700, 15.sp, 18.sp),
    timingCode = numeric(800, 14.sp, 15.sp),
    timingSmall = numeric(600, 10.sp, 13.sp),
    )
}

/** Composition local carrying the active [BoxTypography]. */
val LocalBoxTypography = staticCompositionLocalOf { boxTypography() }
