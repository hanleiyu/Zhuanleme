package com.incometracker.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.test.core.app.ApplicationProvider
import com.incometracker.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
class LauncherIconTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun icon(id: Int) = context.getDrawable(id) as AdaptiveIconDrawable

    private fun Drawable.render(size: Int): Bitmap = createBitmap(size, size).also {
        setBounds(0, 0, size, size)
        draw(Canvas(it))
    }

    @Test
    fun `launcher shows the app name`() {
        assertEquals("赚了么", context.applicationInfo.loadLabel(context.packageManager).toString())
    }

    @Test
    fun `artwork stays inside the safe circle that no mask clips`() {
        val size = 432 // 108dp at 4x
        val safeRadius = 33 * 4
        for (id in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)) {
            for (layer in listOf(icon(id).foreground, icon(id).monochrome!!)) {
                val bitmap = layer.render(size)
                var painted = 0
                for (y in 0 until size) for (x in 0 until size) {
                    if (Color.alpha(bitmap.getPixel(x, y)) == 0) continue
                    painted++
                    assertTrue("$x,$y", hypot(x + 0.5 - size / 2, y + 0.5 - size / 2) <= safeRadius)
                }
                assertTrue(painted > 0)
            }
        }
    }

    /** Writes the masked icons next to the other screenshots when built with -Pscreenshots=<dir>. */
    @Test
    fun `preview under launcher masks`() {
        val directory = System.getProperty("screenshots.dir") ?: return
        val size = 512
        val gap = 64
        val visible = size.toFloat()
        val masks = listOf(
            Path().apply { addOval(0f, 0f, visible, visible, Path.Direction.CW) },
            Path().apply { addRoundRect(0f, 0f, visible, visible, 116f, 116f, Path.Direction.CW) },
        )
        val sheet = createBitmap(size * 3 + gap * 4, size + gap * 2)
        val canvas = Canvas(sheet).apply { drawColor(Color.rgb(203, 213, 225)) }
        val icon = icon(R.mipmap.ic_launcher)
        // Launchers show the central 72dp of the 108dp layers.
        val bleed = size / 4
        fun Drawable.drawLayer() {
            setBounds(-bleed, -bleed, size + bleed, size + bleed)
            draw(canvas)
        }
        masks.forEachIndexed { index, mask ->
            canvas.withTranslation((gap + index * (size + gap)).toFloat(), gap.toFloat()) {
                withClip(mask) {
                    icon.background.drawLayer()
                    icon.foreground.drawLayer()
                }
            }
        }
        canvas.withTranslation((gap + 2 * (size + gap)).toFloat(), gap.toFloat()) {
            drawPath(masks[0], Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(209, 250, 229) })
            withClip(masks[0]) { icon.monochrome!!.apply { setTint(Color.rgb(6, 78, 59)) }.drawLayer() }
        }
        File(directory, "icon-preview.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
