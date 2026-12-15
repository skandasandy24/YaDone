package com.yadone.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Which day a repeating task's finish, skip, arrival or missed ring counts for. */
class RoundsTest {
    private val zone = ZoneId.systemDefault()
    private val tue = LocalDate.of(2030, 1, 8) // a Tuesday
    private fun at(d: LocalDate, h: Int, m: Int = 0): ZonedDateTime = LocalDateTime.of(d.year, d.month, d.dayOfMonth, h, m).atZone(zone)
    private val ZonedDateTime.ms get() = toInstant().toEpochMilli()
    private fun daily(h: Int, m: Int = 0) = Reminder(id = 5, hour = h, minute = m, repeat = Repeat.DAILY, since = 5)
    private fun home(h: Int, t: Trigger = Trigger.ARRIVE) = daily(h).copy(kind = TaskKind.PLACE, trigger = t, lat = 1.0, lng = 1.0, placeName = "Home")

    @Test fun doneEarlyDoesNotRingThatDay() {
        val r = daily(18).roundDone(at(tue, 9).ms)
        assertTrue(r.doneOn(tue))
        assertEquals(at(tue.plusDays(1), 18).ms, r.nextAt(at(tue, 9)))
    }
    @Test fun skippedRoundDoesNotRingAgain() {
        val r = daily(9).roundSkipped(at(tue, 9, 5).ms)
        assertTrue(r.skippedOn(tue)); assertFalse(r.doneOn(tue))
        assertFalse(r.skippedOn(tue.plusDays(1)))
        assertFalse(r.isOverdue(at(tue, 12).ms))
        assertTrue(r.isOverdue(at(tue.plusDays(1), 12).ms))
    }
    @Test fun doneAfterSkipCounts() {
        val r = daily(9).roundSkipped(at(tue, 9, 5).ms).roundDone(at(tue, 10).ms)
        assertTrue(r.doneOn(tue)); assertFalse(r.skippedOn(tue))
    }
    @Test fun afterMidnightBelongsToLastNight() {
        val wed = tue.plusDays(1)
        val r = daily(23, 30).roundDone(at(wed, 0, 10).ms)
        assertTrue(r.doneOn(tue)); assertFalse(r.doneOn(wed))
        assertEquals(at(wed, 23, 30).ms, r.nextAt(at(wed, 0, 10))) // tonight still rings
    }
    @Test fun morningDoneIsNotLastNights() {
        val wed = tue.plusDays(1)
        assertTrue(daily(23, 30).roundDone(at(wed, 9).ms).doneOn(wed))
    }
    @Test fun oldQuestionAnsweredNextMorning() {
        val r = daily(22).roundDone(at(tue, 22, 30).ms) // the moment it was asked
        assertTrue(r.doneOn(tue)); assertFalse(r.doneOn(tue.plusDays(1)))
        assertTrue(r.settledAt(at(tue, 22, 30).ms)); assertFalse(r.settledAt(at(tue.plusDays(1), 22, 30).ms))
    }
    @Test fun arrivingOnlyCountsFromItsTime() {
        assertFalse(home(16).arrivalCounts(at(tue, 10)))
        assertTrue(home(16).arrivalCounts(at(tue, 16)))
        assertTrue(home(23).arrivalCounts(at(tue.plusDays(1), 0, 20))) // last night's "go home"
    }
    @Test fun arrivalBeforeItsTimeIsNotDone() {
        val r = home(16).copy(doneAt = at(tue, 9).ms) // written by an older version
        assertFalse(r.doneOn(tue)); assertTrue(r.arrivalCounts(at(tue, 16, 5)))
    }
    @Test fun arrivalCountsOnce() = assertFalse(home(16).roundDone(at(tue, 16, 5).ms).arrivalCounts(at(tue, 18)))
    @Test fun timeOrArrivalNeedsARoundThatDay() {
        val r = home(9, Trigger.BOTH).copy(repeat = Repeat.WEEKDAYS)
        assertTrue(r.arrivalCounts(at(tue, 8))); assertFalse(r.arrivalCounts(at(tue.plusDays(4), 8))) // Saturday
    }
    @Test fun madeAfterTodaysTimeIsNotLate() {
        val r = daily(9).copy(since = at(tue, 15).ms)
        assertFalse(r.isOverdue(at(tue, 16).ms)); assertTrue(r.isOverdue(at(tue.plusDays(1), 16).ms))
        assertFalse(home(9).copy(since = at(tue, 15).ms).arrivalCounts(at(tue, 16)))
    }
    @Test fun weekly() {
        val r = daily(9).copy(repeat = Repeat.WEEKLY, date = tue)
        assertEquals(at(tue.plusDays(7), 9).ms, r.roundDone(at(tue, 8).ms).nextAt(at(tue, 8)))
        assertFalse(r.isOverdue(at(tue.plusDays(1), 12).ms))
    }
    @Test fun missedWhilePhoneWasOff() {
        val one = Reminder(id = 5, hour = 9, date = tue)
        assertNotNull(one.missedRing(at(tue, 10).ms))
        assertNull(one.missedRing(at(tue, 8).ms))
        assertNull(one.copy(enabled = false).missedRing(at(tue, 10).ms)) // it did ring
        assertNull(one.missedRing(at(tue.plusDays(2), 10).ms))
        assertNull(daily(9).missedRing(at(tue, 10).ms)) // unknown: don't ring everything after an update
        val r = daily(9).copy(rangAt = at(tue.minusDays(1), 9).ms)
        assertNotNull(r.missedRing(at(tue, 10).ms))
        assertNull(r.copy(rangAt = at(tue, 9).ms).missedRing(at(tue, 10).ms))
        assertNull(r.roundDone(at(tue, 7).ms).missedRing(at(tue, 10).ms))
    }
    @Test fun tripAcrossMidnight() {
        val wed = tue.plusDays(1)
        val arrive = at(wed, 0, 10).ms
        val r = daily(0, 10).copy(kind = TaskKind.LEAVE, trigger = Trigger.ARRIVE, travelMin = 20, readyMin = 5, leftFor = arrive, lat = 1.0, lng = 1.0)
        assertTrue(r.arrivalCounts(at(tue, 23, 50)))
        val d = r.roundDone(at(tue, 23, 55).ms)
        assertTrue(d.doneOn(wed)); assertFalse(d.doneOn(tue))
        assertFalse(d.arrivalCounts(at(tue, 23, 58)))
        assertEquals(at(wed.plusDays(1), 0, 10).ms, d.nextAt(at(tue, 23, 58)))
    }
    @Test fun changedTimeStartsAfresh() {
        val r = daily(9).roundDone(at(tue, 9, 5).ms)
        assertTrue(r.copy(message = "x").retimed(r).doneOn(tue))
        assertFalse(r.copy(hour = 17).retimed(r).doneOn(tue))
    }
}
