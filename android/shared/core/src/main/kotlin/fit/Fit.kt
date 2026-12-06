package oyoon.core.fit

import oyoon.core.model.CatalogueFrame
import oyoon.core.model.ToleranceBand

/** Fit rating of one check, best first. */
enum class Rating { GOOD, OK, POOR }

/** The checks the try-on app rates, with their `check` name in `tolerance_bands`. */
enum class FitCheck(val bandName: String) {
    /** Frame PD (lens width + bridge) minus the user's PD. */
    PD("pd"),

    /** Frame total width minus the user's face width. */
    WIDTH("width"),
}

/** Which way a value missed the good range. */
enum class Miss { TOO_SMALL, TOO_LARGE }

/**
 * Result of one check. [rating] is null when it cannot be rated: no band, a placeholder band, or
 * (for width) no face width yet. [valueMm] is null only when there was nothing to measure.
 * [band] is the band it was rated with (null when not rated), so the app can show the ranges.
 */
data class CheckResult(
    val check: FitCheck,
    val valueMm: Double?,
    val rating: Rating?,
    val miss: Miss?,
    val band: ToleranceBand? = null,
)

/** Fit of one frame: each check, and the worst rated one as [overall] (null if none rated). */
data class FrameFit(val frameId: String, val pd: CheckResult, val width: CheckResult, val overall: Rating?)

/** Rates [valueMm] against [band]. */
fun rate(valueMm: Double, band: ToleranceBand): Rating = when {
    valueMm in band.goodMinMm..band.goodMaxMm -> Rating.GOOD
    valueMm in band.okMinMm..band.okMaxMm -> Rating.OK
    else -> Rating.POOR
}

private fun check(check: FitCheck, valueMm: Double?, bands: Map<String, ToleranceBand>): CheckResult {
    val band = bands[check.bandName]?.takeUnless { it.isPlaceholder }
    if (valueMm == null || band == null) return CheckResult(check, valueMm, null, null)
    val rating = rate(valueMm, band)
    val miss = when {
        rating == Rating.GOOD -> null
        valueMm < band.goodMinMm -> Miss.TOO_SMALL
        else -> Miss.TOO_LARGE
    }
    return CheckResult(check, valueMm, rating, miss, band)
}

/**
 * Rates [frame] for a user with [userPdMm] (typed in, or from the PD app) and [faceWidthMm]
 * (measured live by the camera; null until the face is seen).
 */
fun fitFrame(frame: CatalogueFrame, userPdMm: Double, faceWidthMm: Double?, bands: List<ToleranceBand>): FrameFit {
    require(userPdMm > 0) { "userPdMm must be positive, was $userPdMm" }
    val byName = bands.associateBy { it.check }
    val pd = check(FitCheck.PD, frame.framePdMm - userPdMm, byName)
    val width = check(FitCheck.WIDTH, faceWidthMm?.let { frame.totalWidthMm - it }, byName)
    val overall = listOfNotNull(pd.rating, width.rating).maxByOrNull { it.ordinal }
    return FrameFit(frame.id, pd, width, overall)
}

/**
 * Frames best fit first: by overall rating (unrated last), then by how far the frame PD is from
 * the middle of its good range. Frames that tie keep the catalogue order.
 */
fun rankFrames(fits: List<FrameFit>, bands: List<ToleranceBand>): List<FrameFit> {
    val pdBand = bands.firstOrNull { it.check == FitCheck.PD.bandName && !it.isPlaceholder }
    fun pdDistance(f: FrameFit): Double {
        val v = f.pd.valueMm ?: return Double.MAX_VALUE
        return if (pdBand == null) 0.0 else kotlin.math.abs(v - (pdBand.goodMinMm + pdBand.goodMaxMm) / 2)
    }
    return fits.sortedWith(compareBy<FrameFit>({ it.overall?.ordinal ?: Int.MAX_VALUE }, { pdDistance(it) }))
}
