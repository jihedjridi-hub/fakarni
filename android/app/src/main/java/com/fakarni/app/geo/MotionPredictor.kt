package com.fakarni.app.geo

import com.fakarni.app.data.Reminder
import kotlin.math.*

/**
 * Decides, from where you are and how you're moving, whether you're about to enter a circle.
 *
 * Walking: you must actually be inside the circle.
 * Faster (car, bike, bus): the circle "grows" in front of you. We project your path
 * [LEAD_SECONDS] ahead from your speed and heading, and fire as soon as that short path
 * reaches the circle. At 50 km/h that is about 140 m early, enough to cover GPS delay
 * and the time it takes to read the notification.
 *
 * This is physics (speed × time along your heading), not guesswork: it never fires for a
 * circle you're driving away from or past at a distance.
 */
object MotionPredictor {
    const val WALKING_SPEED = 2.5          // m/s (9 km/h). Below this, no projection.
    const val LEAD_SECONDS = 10.0
    const val MAX_LEAD_METERS = 400.0
    private const val EARTH_R = 6_371_000.0

    data class Fix(
        val lat: Double, val lng: Double,
        val speed: Double,      // m/s
        val bearing: Double?,   // degrees, null if unknown
        val accuracy: Double,   // meters
    )

    /** How far ahead (meters) we look at this speed. 0 when walking. */
    fun leadMeters(speed: Double): Double =
        if (speed < WALKING_SPEED) 0.0 else min(speed * LEAD_SECONDS, MAX_LEAD_METERS)

    /** Ids of reminders whose circle you are in, or are about to enter. */
    fun circlesAhead(fix: Fix, reminders: List<Reminder>): List<String> {
        val lead = leadMeters(fix.speed)
        // Allow a little GPS error, but don't let a very poor fix fire from far away.
        val slack = min(fix.accuracy, 30.0)
        return reminders.filter { r ->
            val (x, y) = toLocal(fix.lat, fix.lng, r.lat, r.lng)   // circle center relative to us
            val dist = hypot(x, y)
            if (dist <= r.radius + slack) return@filter true
            if (lead <= 0.0 || fix.bearing == null) return@filter false
            // Our path for the next few seconds: segment from (0,0) to (ex, ey).
            val b = Math.toRadians(fix.bearing)
            val ex = lead * sin(b); val ey = lead * cos(b)
            distancePointToSegment(x, y, ex, ey) <= r.radius + slack
        }.map { it.id }
    }

    /** Ids of circles you are clearly outside of (with a margin so GPS jitter at the edge doesn't count). */
    fun circlesClearlyOutside(fix: Fix, reminders: List<Reminder>): List<String> =
        reminders.filter {
            distanceMeters(fix.lat, fix.lng, it.lat, it.lng) > it.radius + 50 + min(fix.accuracy, 50.0)
        }.map { it.id }

    /** Meters east/north of (lat0,lng0) for (lat,lng). Accurate for short distances. */
    private fun toLocal(lat0: Double, lng0: Double, lat: Double, lng: Double): Pair<Double, Double> {
        val x = Math.toRadians(lng - lng0) * EARTH_R * cos(Math.toRadians(lat0))
        val y = Math.toRadians(lat - lat0) * EARTH_R
        return x to y
    }

    private fun distancePointToSegment(px: Double, py: Double, ex: Double, ey: Double): Double {
        val len2 = ex * ex + ey * ey
        val t = if (len2 == 0.0) 0.0 else ((px * ex + py * ey) / len2).coerceIn(0.0, 1.0)
        return hypot(px - t * ex, py - t * ey)
    }

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val (x, y) = toLocal(lat1, lng1, lat2, lng2)
        return hypot(x, y)
    }

    /** Heading in degrees from point 1 to point 2. */
    fun bearing(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val (x, y) = toLocal(lat1, lng1, lat2, lng2)
        return (Math.toDegrees(atan2(x, y)) + 360) % 360
    }
}
