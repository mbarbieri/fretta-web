package fretta

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Properties

class Take(val name: String, val audio: FloatArray, val expected: List<Int>)

/** Le registrazioni di Fretta, con le note suonate. */
val takes = File(System.getProperty("recordings")).let { dir ->
    dir.listFiles { f -> f.extension == "wav" }!!.sorted().map { wav ->
        fun read(f: File) = Properties().apply { f.reader().use(::load) }
        val script = read(File(dir, wav.nameWithoutExtension + ".properties")).getProperty("script")
        val open = listOf(64, 59, 55, 50, 45, 40)
        val expected = read(File(dir, "scripts/$script.script")).getProperty("expected").trim().split(" ").map { open[it[1].digitToInt() - 1] + it.substring(3).toInt() }
        val bytes = ByteBuffer.wrap(wav.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var at = 12
        while (String(bytes.array(), at, 4) != "data") at += 8 + bytes.getInt(at + 4)
        Take(wav.name, FloatArray(bytes.getInt(at + 4) / 2) { bytes.getShort(at + 8 + 2 * it) / 32768f }, expected)
    }
}
