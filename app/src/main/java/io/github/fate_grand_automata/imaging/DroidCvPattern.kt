package io.github.fate_grand_automata.imaging

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import io.github.lib_automata.Match
import io.github.lib_automata.Pattern
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import timber.log.Timber
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.roundToInt
import org.opencv.core.Size as CvSize

/**
 * @param mask for templates only: the pixels that count when matching, or null for all of them. A template
 * loaded with `ignoreTransparent` gets it from its PNG's transparency, to leave out the background around its
 * shape, which changes from screen to screen.
 */
class DroidCvPattern(
    private var mat: Mat = Mat(),
    private val ownsMat: Boolean = true,
    override var tag: String = "",
    private val mask: Mat? = null,
) : Pattern {
    private companion object {
        fun decode(stream: InputStream, isColor: Boolean, ignoreTransparent: Boolean): Pair<Mat, Mat?> {
            val byteArray = stream.readBytes()

            // Neither of these modes keeps the transparency, so it only counts through the mask
            val mat = MatOfByte(*byteArray).use {
                Imgcodecs.imdecode(
                    it,
                    if (isColor) Imgcodecs.IMREAD_COLOR else Imgcodecs.IMREAD_GRAYSCALE,
                )
            }

            return mat to if (ignoreTransparent) decodeMask(byteArray) else null
        }

        /** The transparency of a PNG as a matching mask, or null when it has none or is fully opaque. */
        fun decodeMask(byteArray: ByteArray): Mat? {
            val unchanged = MatOfByte(*byteArray).use {
                Imgcodecs.imdecode(it, Imgcodecs.IMREAD_UNCHANGED)
            }

            try {
                if (unchanged.channels() != 4 || unchanged.depth() != CvType.CV_8U) return null

                val alpha = Mat()
                Core.extractChannel(unchanged, alpha, 3)
                if (Core.minMaxLoc(alpha).minVal >= 255.0) {
                    alpha.release()
                    return null
                }
                return alpha
            } finally {
                unchanged.release()
            }
        }
    }

    private constructor(decoded: Pair<Mat, Mat?>, tag: String) : this(decoded.first, tag = tag, mask = decoded.second)

    /** @param ignoreTransparent leaves the see-through parts of a PNG out of matching */
    constructor(
        stream: InputStream,
        isColor: Boolean,
        tag: String = "",
        ignoreTransparent: Boolean = false,
    ) : this(decode(stream, isColor, ignoreTransparent), tag)

    override fun toString() = tag.ifBlank { super.toString() }

    override fun close() {
        if (ownsMat) {
            mat.release()
            mask?.release()
        }
    }

    /**
     * Shrinks with INTER_AREA, which the templates' similarity thresholds are tuned for. Enlarges
     * with INTER_CUBIC, since INTER_AREA enlarges blockily and that breaks OCR of upscaled text.
     */
    private fun resize(source: Mat, target: Mat, size: Size) {
        val isEnlarging = size.width > source.width()
        val interpolation = if (isEnlarging) Imgproc.INTER_CUBIC else Imgproc.INTER_AREA

        Imgproc.resize(
            source,
            target,
            CvSize(size.width.toDouble(), size.height.toDouble()),
            0.0,
            0.0,
            interpolation,
        )
    }

    override fun resize(size: Size): Pattern {
        val resizedMat = Mat().apply { resize(mat, this, size) }
        val resizedMask = mask?.let { source ->
            Mat().also {
                val cvSize = CvSize(size.width.toDouble(), size.height.toDouble())
                Imgproc.resize(source, it, cvSize, 0.0, 0.0, Imgproc.INTER_NEAREST)
            }
        }

        return DroidCvPattern(resizedMat, tag = tag, mask = resizedMask)
    }

    override fun resize(target: Pattern, size: Size) {
        if (target is DroidCvPattern) {
            resize(mat, target.mat, size)
        }

        target.tag = tag
    }

    private fun match(template: Pattern): Mat? {
        if (template is DroidCvPattern) {
            if (template.width <= width && template.height <= height) {
                val result = Mat()
                val mask = template.mask
                if (mask == null) {
                    Imgproc.matchTemplate(
                        mat,
                        template.mat,
                        result,
                        Imgproc.TM_CCOEFF_NORMED,
                    )
                } else {
                    Imgproc.matchTemplate(
                        mat,
                        template.mat,
                        result,
                        Imgproc.TM_CCOEFF_NORMED,
                        mask,
                    )
                    // Masked scores are NaN or infinite where the masked pixels are flat; those are no match
                    Core.patchNaNs(result, 0.0)
                    Imgproc.threshold(result, result, 1.0001, 0.0, Imgproc.THRESH_TOZERO_INV)
                }
                return result
            } else {
                Timber.v("Skipped matching $template: Region out of bounds")
            }
        }
        return null
    }

    override fun findMatches(template: Pattern, similarity: Double) = sequence {
        val result = match(template)

        result?.use {
            while (true) {
                val minMaxLocResult = Core.minMaxLoc(it)
                val score = minMaxLocResult.maxVal

                if (score >= similarity) {
                    val loc = minMaxLocResult.maxLoc
                    val region = Region(
                        loc.x.roundToInt(),
                        loc.y.roundToInt(),
                        template.width,
                        template.height,
                    )

                    val match = Match(region, score)

                    Timber.d("Matched $template with a score of ${match.score}")
                    yield(match)

                    // Flood fill eliminates the problem of nearby points to a high similarity point also having high similarity
                    result.floodFill(loc, 0.3, 0.0)
                } else {
                    Timber.v("Stopped matching $template at score ($score) < similarity ($similarity)")
                    break
                }
            }
        }
    }

    // Reads only the best score, so the result Mat is released before returning
    // instead of staying open in a suspended findMatches sequence
    override fun findBestMatch(template: Pattern, similarity: Double): Match? = match(template)?.use {
        val minMaxLocResult = Core.minMaxLoc(it)
        val score = minMaxLocResult.maxVal

        if (score >= similarity) {
            val loc = minMaxLocResult.maxLoc
            Match(
                Region(
                    loc.x.roundToInt(),
                    loc.y.roundToInt(),
                    template.width,
                    template.height,
                ),
                score,
            ).also { match -> Timber.d("Matched $template with a score of ${match.score}") }
        } else {
            null
        }
    }

    override val width get() = mat.width()
    override val height get() = mat.height()

    override fun crop(region: Region): Pattern {
        val clippedRegion = Region(0, 0, width, height)
            .clip(region)

        val rect = Rect(clippedRegion.x, clippedRegion.y, clippedRegion.width, clippedRegion.height)

        return DroidCvPattern(Mat(mat, rect), tag = tag)
    }

    fun toGreyImage(): GreyImage = Mat().use { grey ->
        if (mat.channels() == 1) {
            mat.copyTo(grey)
        } else {
            Imgproc.cvtColor(mat, grey, Imgproc.COLOR_BGR2GRAY)
        }

        val pixels = ByteArray(grey.width() * grey.height())
        grey.get(0, 0, pixels)

        GreyImage(grey.width(), grey.height(), pixels)
    }

    fun asBitmap(): Bitmap {
        val bmp = createBitmap(width, height)

        Mat().use {
            val conversion = if (mat.type() == CvType.CV_8UC1) {
                Imgproc.COLOR_GRAY2RGB
            } else {
                Imgproc.COLOR_BGR2RGBA
            }

            Imgproc.cvtColor(mat, it, conversion)
            org.opencv.android.Utils.matToBitmap(it, bmp)
        }

        return bmp
    }

    override fun save(stream: OutputStream) {
        asBitmap().use { bmp ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }

    override fun copy() = DroidCvPattern(mat.clone(), tag = tag, mask = mask?.clone())

    override fun threshold(value: Double): Pattern {
        val result = Mat()

        Imgproc.threshold(mat, result, value * 255, 255.0, Imgproc.THRESH_BINARY)

        return DroidCvPattern(result, tag = "$tag[threshold=$value]")
    }

    override fun invert(): Pattern {
        val result = Mat()

        Core.bitwise_not(mat, result)

        return DroidCvPattern(result, tag = "$tag[inverted]")
    }

    override fun isWhite(): Boolean {
        val minMaxLocResult = Core.minMaxLoc(mat)
        // 0 = black, 255 = white
        return minMaxLocResult.minVal >= 200
    }

    override fun isBlack(): Boolean {
        val minMaxLocResult = Core.minMaxLoc(mat)
        // 0 = black, 255 = white
        return minMaxLocResult.maxVal <= 55
    }

    override fun floodFill(x: Double, y: Double, maxDiff: Double, newValue: Double): Pattern {
        val point = Point(x, y)
        this.mat.floodFill(point, maxDiff, newValue)
        return this
    }

    /**
     * Fills in outlined text. Only use this on binary images produced by [threshold].
     */
    override fun fillText(): Pattern {
        val mask = Mat.zeros(org.opencv.core.Size(width + 2.0, height + 2.0), mat.type())

        for (point in getPointInHoles(this.mat)) {
            mat.floodFillMask(point, 255.0, mask)
        }

        Core.bitwise_not(mask, mask)
        return DroidCvPattern(mask)
    }

    /**
     * Flood fills the mat.
     */
    private fun Mat.floodFill(startingPoint: Point, maxDiff: Double, newValue: Double) {
        Mat().use { mask ->
            Imgproc.floodFill(
                this,
                mask,
                startingPoint,
                Scalar(newValue),
                Rect(),
                Scalar(maxDiff),
                Scalar(maxDiff),
                Imgproc.FLOODFILL_FIXED_RANGE,
            )
        }
    }

    /**
     * Flood fills the mask instead of the mat.
     */
    private fun Mat.floodFillMask(startingPoint: Point, newValue: Double, mask: Mat) {
        Imgproc.floodFill(
            this,
            mask,
            startingPoint,
            Scalar(newValue),
            Rect(),
            Scalar(0.0),
            Scalar(0.0),
            4 + (newValue.toInt() shl 8) + Imgproc.FLOODFILL_MASK_ONLY,
        )
    }

    /**
     * Identifies the point in the hole with the lowest y value.
     */
    private fun findTopHolePoint(holePoints: MatOfPoint): Point {
        var topPoint = Point(0.0, Double.MAX_VALUE)
        for (point in holePoints.toList()) {
            if (point.y < topPoint.y) {
                topPoint = point
            }
        }
        return Point(topPoint.x, topPoint.y + 1.0)
    }

    /**
     * Finds holes in outlined text and returns a list of [Point]s to be used as starting point for [floodFill].
     */
    private fun getPointInHoles(img: Mat): List<Point> {
        val contours = mutableListOf<MatOfPoint>()
        val hierarchy = Mat()
        try {
            Mat().use { work ->
                Core.bitwise_not(img, work)
                Imgproc.findContours(work, contours, hierarchy, Imgproc.RETR_TREE, Imgproc.CHAIN_APPROX_SIMPLE)
            }
            val holePoints = mutableListOf<Point>()
            contours.forEachIndexed { index, matOfPoint ->
                val parent = hierarchy[0, index][3].toInt()
                // top level holes have a parent but no grandparent...
                if ((parent >= 0) && (hierarchy[0, parent][3] < 0)) {
                    holePoints.add(findTopHolePoint(matOfPoint))
                }
            }
            return holePoints
        } finally {
            hierarchy.release()
            contours.forEach { it.release() }
        }
    }
}
