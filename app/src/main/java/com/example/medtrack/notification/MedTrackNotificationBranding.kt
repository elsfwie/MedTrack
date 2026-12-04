package com.example.medtrack.notification

import android.content.Context
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.example.medtrack.R

// Ikon besar untuk notifikasi: logo MedTrack berwarna di atas latar primary
// MedTrack, supaya user langsung tahu notifikasi ini berasal dari aplikasi ini.
object MedTrackNotificationBranding {

    private const val LARGE_ICON_SIZE_PX = 192

    // Latar primary MedTrack (#D5F3F3).
    private const val BACKGROUND_COLOR = 0xFFD5F3F3.toInt()

    fun largeIcon(context: Context): Bitmap? {
        val drawable = ContextCompat.getDrawable(context, R.drawable.logo) ?: return null

        // Logo punya padding transparan; potong ke batas tinta agar ikon
        // tidak tampak kecil di dalam kotak notifikasi.
        val full = drawable.toBitmap()
        val bounds = inkBounds(full)
        val squareSide = maxOf(bounds.width(), bounds.height())
        if (squareSide <= 0) return full

        val pad = (squareSide * 0.04f).toInt()
        val side = squareSide + pad * 2
        val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)

        // Latar warna primary MedTrack dengan sudut membulat, mengikuti
        // bentuk ikon aplikasi.
        val backgroundPaint = android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG
        ).apply { color = BACKGROUND_COLOR }
        val radius = side / 4f
        canvas.drawRoundRect(
            0f,
            0f,
            side.toFloat(),
            side.toFloat(),
            radius,
            radius,
            backgroundPaint
        )

        canvas.drawBitmap(
            full,
            android.graphics.Rect(
                bounds.left,
                bounds.top,
                bounds.right,
                bounds.bottom
            ),
            android.graphics.Rect(
                pad + (squareSide - bounds.width()) / 2,
                pad + (squareSide - bounds.height()) / 2,
                pad + (squareSide - bounds.width()) / 2 + bounds.width(),
                pad + (squareSide - bounds.height()) / 2 + bounds.height()
            ),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        )

        return Bitmap.createScaledBitmap(
            output,
            LARGE_ICON_SIZE_PX,
            LARGE_ICON_SIZE_PX,
            true
        )
    }

    private fun inkBounds(bitmap: Bitmap): android.graphics.Rect {
        var left = bitmap.width
        var top = bitmap.height
        var right = 0
        var bottom = 0

        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                if (android.graphics.Color.alpha(bitmap.getPixel(x, y)) > 40) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
            }
        }

        if (right < left || bottom < top) {
            return android.graphics.Rect(0, 0, bitmap.width, bitmap.height)
        }

        return android.graphics.Rect(left, top, right + 1, bottom + 1)
    }
}
