package com.incometracker.app.widget

import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import com.incometracker.app.R
import kotlin.math.roundToInt

/**
 * Home-screen widget shape. API 31 [SizeF] keys are the minimum size that may use that
 * layout; the launcher picks the largest key that still fits.
 *
 * Height uses the official `70n−30` cell rule: 1 row is 40dp min and stays below 110dp,
 * 2 rows start at 110dp. Xiaomi HyperOS 1-row widgets are often 80–110dp tall (a 4-column
 * grid row is ~100dp inner). Treating 80dp as 2-row made 3×1 / 4×1 pick [STANDARD] and
 * clip the footer. 2-row hosts are 110dp on stock and ~180dp+ on that same HyperOS grid.
 */
enum class WidgetLayout {
    /** `2×1`: narrow and short. */
    MINI,
    /** `2×2`: narrow but tall enough for a short status pill. */
    SQUARE,
    /** `4×1`: wide but short. */
    WIDE,
    /** `4×2` and larger. */
    STANDARD,
    ;

    val layoutRes: Int
        get() = when (this) {
            MINI -> R.layout.earned_widget_mini
            SQUARE -> R.layout.earned_widget_square
            WIDE -> R.layout.earned_widget_wide
            STANDARD -> R.layout.earned_widget
        }

    companion object {
        /** Official 2-column min, also [android:minResizeWidth]. */
        const val MINI_WIDTH_DP = 110
        /** Official 1-row min, also [android:minResizeHeight]. */
        const val MINI_HEIGHT_DP = 40
        /**
         * Wide (3–4 column) floor. Textbook 4-col is 250dp; 3-col is 180dp. 200 sits above
         * a 2-col cell (~110–190dp) so 2×1 stays [MINI] while 3×1 / 4×1 use [WIDE].
         */
        const val WIDE_MIN_DP = 200
        /**
         * 2-row floor = official `70×2−30`. One-row HyperOS sizes of 80–109dp must not
         * match this, or the tall layout's footer clips inside a 1-row card.
         */
        const val TALL_MIN_DP = 110

        /** Minimum SizeF for each layout; Android picks the largest key that still fits. */
        fun sizeBreakpoints(): Map<SizeF, WidgetLayout> = linkedMapOf(
            SizeF(MINI_WIDTH_DP.toFloat(), MINI_HEIGHT_DP.toFloat()) to MINI,
            SizeF(MINI_WIDTH_DP.toFloat(), TALL_MIN_DP.toFloat()) to SQUARE,
            SizeF(WIDE_MIN_DP.toFloat(), MINI_HEIGHT_DP.toFloat()) to WIDE,
            SizeF(WIDE_MIN_DP.toFloat(), TALL_MIN_DP.toFloat()) to STANDARD,
        )

        fun from(widthDp: Int, heightDp: Int): WidgetLayout = when {
            widthDp >= WIDE_MIN_DP && heightDp >= TALL_MIN_DP -> STANDARD
            widthDp >= WIDE_MIN_DP -> WIDE
            heightDp >= TALL_MIN_DP -> SQUARE
            else -> MINI
        }

        /**
         * Same rule the launcher uses for `RemoteViews(Map<SizeF, RemoteViews>)`: the fitted
         * breakpoint with the largest area.
         */
        fun fromRemoteSize(widthDp: Float, heightDp: Float): WidgetLayout =
            sizeBreakpoints().entries
                .filter { widthDp >= it.key.width && heightDp >= it.key.height }
                .maxByOrNull { it.key.width * it.key.height }
                ?.value
                ?: MINI

        /**
         * Portrait is [OPTION_APPWIDGET_MIN_WIDTH] × [OPTION_APPWIDGET_MAX_HEIGHT];
         * landscape is MAX_WIDTH × MIN_HEIGHT. Using MIN_HEIGHT as portrait height is how a
         * 4×2 gets stuck as 4×1 after a shrink. [OPTION_APPWIDGET_SIZES] is preferred when
         * present; a stale tiny list still loses to the portrait/landscape bounds so enlarge
         * works on HyperOS.
         */
        fun fromOptions(options: Bundle): WidgetLayout {
            val candidates = ArrayList<Pair<Float, WidgetLayout>>()
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val portraitW = minW.takeIf { it > 0 } ?: maxW
            val portraitH = maxH.takeIf { it > 0 } ?: minH
            if (portraitW > 0 && portraitH > 0) {
                candidates += (portraitW * portraitH).toFloat() to from(portraitW, portraitH)
            }
            val landscapeW = maxW.takeIf { it > 0 } ?: minW
            val landscapeH = minH.takeIf { it > 0 } ?: maxH
            if (landscapeW > 0 && landscapeH > 0) {
                candidates += (landscapeW * landscapeH).toFloat() to from(landscapeW, landscapeH)
            }
            val outerW = maxOf(minW, maxW)
            val outerH = maxOf(minH, maxH)
            if (outerW > 0 && outerH > 0) {
                candidates += (outerW * outerH).toFloat() to from(outerW, outerH)
            }
            sizes(options).forEach { size ->
                candidates += (size.width * size.height) to from(size.width.roundToInt(), size.height.roundToInt())
            }
            return candidates.maxByOrNull { it.first }?.second ?: STANDARD
        }

        @Suppress("DEPRECATION")
        fun sizes(options: Bundle): List<SizeF> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            } else {
                options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            }
            return raw.orEmpty()
        }
    }
}
