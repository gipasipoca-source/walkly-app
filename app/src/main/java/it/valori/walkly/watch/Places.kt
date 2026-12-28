package it.valori.walkly.watch

import android.content.Context
import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Il nome del luogo in cui ci si trova, cercato in un elenco dentro l'app: la posizione non va a nessuno.
 * L'elenco viene da GeoNames, vedi tools/places.py.
 */
internal object Places {
    /** Oltre questa distanza, in km, un nome non direbbe più dove ci si trova. */
    private const val FAR = 40.0

    fun near(c: Context, latitude: Double, longitude: Double): String? = try {
        c.assets.open("places.bin").use { near(it, latitude, longitude) }
    } catch (e: java.io.IOException) {
        null
    }

    /**
     * Il centro più vicino. Una città grande si estende lontano dal suo centro: a parità di distanza vince su una frazione,
     * e per questo la distanza si divide per un numero che cresce con gli abitanti.
     */
    fun near(input: InputStream, latitude: Double, longitude: Double): String? {
        val data = DataInputStream(input.buffered(1 shl 16))
        val shrink = cos(Math.toRadians(latitude))
        var best: ByteArray? = null
        var least = Double.MAX_VALUE
        val name = ByteArray(255)
        while (true) {
            val first = data.read()
            if (first < 0) break
            val north = ((first.toByte().toInt() shl 16) or data.readUnsignedShort()) / 1000.0
            val east = ((data.readByte().toInt() shl 16) or data.readUnsignedShort()) / 1000.0
            val people = data.readUnsignedByte()
            val size = data.readUnsignedByte()
            data.readFully(name, 0, size)
            val y = (north - latitude) * KM
            if (y > FAR || y < -FAR) continue
            var turn = east - longitude
            if (turn > 180) turn -= 360 else if (turn < -180) turn += 360
            val x = turn * KM * shrink
            val distance = sqrt(x * x + y * y)
            if (distance > FAR) continue
            val score = distance / (1 + sqrt(2.0.pow(people / 8.0)) / 100)
            if (score < least) {
                least = score
                best = name.copyOf(size)
            }
        }
        return best?.toString(Charsets.UTF_8)
    }

    /** Chilometri in un grado di latitudine. */
    private const val KM = 111.2
}
