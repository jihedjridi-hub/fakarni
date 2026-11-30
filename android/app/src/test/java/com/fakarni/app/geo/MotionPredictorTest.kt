package com.fakarni.app.geo

import com.fakarni.app.data.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPredictorTest {
    // A 300 m-across circle in central Tunis.
    private val circle = Reminder(id = "c", title = "Bread", lat = 36.8065, lng = 10.1815, radius = 150.0)
    private val metersPerDegLat = 111_195.0

    private fun southOfCircle(metersFromCenter: Double) = circle.lat - metersFromCenter / metersPerDegLat

    @Test fun walkingOutsideDoesNotFire() {
        val fix = MotionPredictor.Fix(southOfCircle(200.0), circle.lng, speed = 1.4, bearing = 0.0, accuracy = 5.0)
        assertTrue(MotionPredictor.circlesAhead(fix, listOf(circle)).isEmpty())
    }

    @Test fun walkingInsideFires() {
        val fix = MotionPredictor.Fix(southOfCircle(100.0), circle.lng, speed = 1.4, bearing = 0.0, accuracy = 5.0)
        assertEquals(listOf("c"), MotionPredictor.circlesAhead(fix, listOf(circle)))
    }

    @Test fun carHeadingTowardsCircleFiresEarly() {
        // 50 km/h (13.9 m/s), 250 m from center = 100 m before the edge, driving north into it.
        val fix = MotionPredictor.Fix(southOfCircle(250.0), circle.lng, speed = 13.9, bearing = 0.0, accuracy = 5.0)
        assertEquals(listOf("c"), MotionPredictor.circlesAhead(fix, listOf(circle)))
    }

    @Test fun carHeadingAwayDoesNotFire() {
        val fix = MotionPredictor.Fix(southOfCircle(250.0), circle.lng, speed = 13.9, bearing = 180.0, accuracy = 5.0)
        assertTrue(MotionPredictor.circlesAhead(fix, listOf(circle)).isEmpty())
    }

    @Test fun carPassingWellBesideDoesNotFire() {
        // Driving north on a road 400 m east of the center: never gets within 150 m.
        val eastLng = circle.lng + 400 / (metersPerDegLat * Math.cos(Math.toRadians(circle.lat)))
        val fix = MotionPredictor.Fix(southOfCircle(50.0), eastLng, speed = 13.9, bearing = 0.0, accuracy = 5.0)
        assertTrue(MotionPredictor.circlesAhead(fix, listOf(circle)).isEmpty())
    }

    @Test fun carTooFarAheadWaits() {
        // 1 km away at 50 km/h: the 10-second look-ahead (139 m) doesn't reach yet.
        val fix = MotionPredictor.Fix(southOfCircle(1000.0), circle.lng, speed = 13.9, bearing = 0.0, accuracy = 5.0)
        assertTrue(MotionPredictor.circlesAhead(fix, listOf(circle)).isEmpty())
    }
}
