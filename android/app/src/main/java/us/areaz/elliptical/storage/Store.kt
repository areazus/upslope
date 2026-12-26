package us.areaz.elliptical.storage

import android.content.Context
import android.util.Log
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import us.areaz.elliptical.TAG
import us.areaz.elliptical.ride.Ride

/** Someone who uses the machine. [colour] picks their badge. */
data class Rider(val id: Int, val name: String, val colour: Int) {
    val initial get() = name.trim().take(1).uppercase()
}

/** A ride as kept on the machine: one line of text. */
class SavedRide(val start: Long, val rider: Int, val program: String, val ms: Long, val metres: Double, val rpm: Double, val segments: List<Ride.Segment>,
                val laps: Int = (metres / Ride.LAP_METRES).toInt()) {
    val miles get() = metres / Ride.METRES_PER_MILE

    fun line() = listOf(start, rider, program, ms, metres, rpm,
        segments.joinToString(",") { "${it.ms}:${it.incline}:${it.level}" }, laps).joinToString("|")

    companion object {
        /** Null for a line that can't be read, so one bad line can't lose the rest. */
        fun parse(line: String): SavedRide? = try {
            val p = line.split("|")
            val metres = p[4].toDouble()
            SavedRide(p[0].toLong(), p[1].toInt(), p[2], p[3].toLong(), metres, p[5].toDouble(),
                p[6].split(",").filter { it.isNotEmpty() }.map { s -> s.split(":").let { Ride.Segment(it[0].toLong(), it[1].toDouble(), it[2].toInt()) } },
                // Older rides don't say, and all had quarter-mile laps.
                p.getOrNull(7)?.toIntOrNull() ?: (metres / Ride.LAP_METRES).toInt())
        } catch (e: RuntimeException) { null }
    }
}

/** The last seven days, today last. */
class Week(rides: List<SavedRide>, today: LocalDate, zone: ZoneId) {
    class Day(val date: LocalDate, val minutes: Int)

    private val mine = rides.filter { !day(it, zone).isAfter(today) && day(it, zone).isAfter(today.minusDays(7)) }
    val days = (6L downTo 0L).map { back ->
        val d = today.minusDays(back)
        Day(d, (mine.filter { day(it, zone) == d }.sumOf { it.ms } / 60000.0).roundToInt())
    }
    val rides = mine.size
    val laps = mine.sumOf { it.laps }
    val miles = mine.sumOf { it.miles }
    val ms = mine.sumOf { it.ms }

    private fun day(r: SavedRide, zone: ZoneId) = Instant.ofEpochMilli(r.start).atZone(zone).toLocalDate()
}

/** Riders and their rides, kept only on this machine. Main thread only; writing happens behind it. */
object Store {
    val GUEST = Rider(0, "Guest", 0)
    /** Shorter rides than this aren't kept. */
    const val WORTH_KEEPING_MS = 60_000L

    private val disk = Executors.newSingleThreadExecutor()
    private lateinit var folder: File
    private var loaded = false
    private val added = ArrayList<Rider>()
    private val rides = ArrayList<SavedRide>()
    private var currentId = 0

    const val MEADOW = "meadow"
    const val STILL = "still"
    /** What's behind the ride screen. */
    var world = MEADOW; private set
    fun show(w: String) { world = w; writeRiders() }
    /** For trying one out: not kept. */
    fun peek(w: String) { world = w }

    val riders get() = listOf(GUEST) + added
    val current get() = riders.find { it.id == currentId } ?: GUEST

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        folder = c.filesDir
        lines("riders.txt").forEach { l ->
            val p = l.split("|", limit = 3)
            if (p[0] == "world") world = p.getOrNull(1) ?: MEADOW
            else if (p[0] == "current") currentId = p.getOrNull(1)?.toIntOrNull() ?: 0
            else if (p.size == 3) added.add(Rider(p[0].toIntOrNull() ?: return@forEach, p[2], p[1].toIntOrNull() ?: 1))
        }
        rides.addAll(lines("rides.txt").mapNotNull(SavedRide::parse))
        Log.i(TAG, "loaded ${added.size} added riders and ${rides.size} rides")
    }

    private fun lines(name: String) = try {
        File(folder, name).takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() } ?: emptyList()
    } catch (e: Exception) { Log.e(TAG, "can't read $name", e); emptyList() }

    /** Writes beside the old file and swaps, so a power cut leaves one or the other. */
    private fun write(name: String, lines: List<String>) = disk.execute {
        try {
            val next = File(folder, "$name.new")
            next.outputStream().use { it.write(lines.joinToString("\n", postfix = "\n").toByteArray()); it.fd.sync() }
            if (!next.renameTo(File(folder, name))) Log.e(TAG, "can't replace $name")
        } catch (e: Exception) { Log.e(TAG, "can't write $name", e) }
    }
    private fun writeRiders() = write("riders.txt", listOf("current|$currentId", "world|$world") + added.map { "${it.id}|${it.colour}|${it.name}" })
    private fun writeRides() = write("rides.txt", rides.map { it.line() })

    fun select(r: Rider) { currentId = r.id; writeRiders() }

    fun add(name: String): Rider {
        // Never an id that old rides still carry.
        val id = maxOf(added.maxOfOrNull { it.id } ?: 0, rides.maxOfOrNull { it.rider } ?: 0) + 1
        val r = Rider(id, tidy(name), id)
        added.add(r)
        select(r)
        return r
    }

    fun rename(r: Rider, name: String) {
        val i = added.indexOfFirst { it.id == r.id }
        if (i >= 0) { added[i] = r.copy(name = tidy(name)); writeRiders() }
    }

    /** Takes their rides too. */
    fun remove(r: Rider) {
        if (r.id == GUEST.id) return
        added.removeAll { it.id == r.id }
        rides.removeAll { it.rider == r.id }
        if (currentId == r.id) currentId = GUEST.id
        writeRiders(); writeRides()
    }

    fun ridesOf(r: Rider): List<SavedRide> = rides.filter { it.rider == r.id }

    /** Keeps a ride, replacing an earlier copy of the same one. */
    fun keep(ride: SavedRide) {
        if (!loaded || ride.ms < WORTH_KEEPING_MS) return
        rides.removeAll { it.start == ride.start }
        rides.add(ride)
        writeRides()
    }

    fun tidy(name: String) = name.replace(Regex("\\s+"), " ").trim().take(16)
}
