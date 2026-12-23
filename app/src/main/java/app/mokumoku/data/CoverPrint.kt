package app.mokumoku.data

import android.content.Context
import androidx.core.graphics.scale
import coil3.BitmapImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.asMangaCover

/**
 * The signature of a drawing: which of its parts are lighter than the one beside them. The same cover gives nearly the
 * same number whatever its size or its compression, which a hash of the file does not.
 */
object CoverPrint {
    private const val SIDE = 8
    private const val ALLOWED = 5

    fun isSame(one: Long, other: Long) = (one xor other).countOneBits() <= ALLOWED

    /** [grey] holds rows of 9 values. Null when the image is almost flat and says nothing. */
    fun of(grey: IntArray): Long? {
        if (grey.max() - grey.min() < 40) return null
        var print = 0L
        for (y in 0 until SIDE) {
            for (x in 0 until SIDE) {
                val at = y * (SIDE + 1) + x
                print = print shl 1 or if (grey[at] < grey[at + 1]) 1L else 0L
            }
        }
        return print.takeIf { it.countOneBits() in 10..54 }
    }

    suspend fun of(context: Context, manga: Manga): Long? = withTimeoutOrNull(6_000) {
        if (manga.thumbnailUrl.isNullOrBlank()) return@withTimeoutOrNull null
        val request = ImageRequest.Builder(context).data(manga.asMangaCover()).size(96, 144)
            .scale(Scale.FILL).precision(Precision.INEXACT).allowHardware(false).build()
        val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.image as? BitmapImage)?.bitmap
            ?: return@withTimeoutOrNull null
        // Halving it first makes every pixel count.
        val small = bitmap.scale(SIDE * 4 + 4, SIDE * 4).scale(SIDE + 1, SIDE)
        val pixels = IntArray((SIDE + 1) * SIDE)
        small.getPixels(pixels, 0, SIDE + 1, 0, 0, SIDE + 1, SIDE)
        of(IntArray(pixels.size) { ((pixels[it] shr 16 and 255) * 3 + (pixels[it] shr 8 and 255) * 6 + (pixels[it] and 255)) / 10 })
    }
}
