package com.trozovka.wxlite.pictures

import com.trozovka.wxlite.chart.LandShape
import com.trozovka.wxlite.chart.WeatherField
import com.trozovka.wxlite.data.WeatherBook
import com.trozovka.wxlite.data.WeatherFileRef
import com.trozovka.wxlite.data.WeatherIndex
import com.trozovka.wxlite.data.WxlFile
import com.trozovka.wxlite.map.CoastlineData
import java.io.File

/**
 * Real published weather files read from a folder laid out like the app's own storage
 * (one folder per sea area, f000.wxl ... inside), for the picture test.
 */
object SampleWeather {
    /** The small set kept with the tests: two sea areas of the North Atlantic, three times. */
    val bundled = File("src/test/resources/sample-weather")

    /** A full download, when the WX_SAMPLE_DIR environment variable points at one; else null. */
    val full: File? = System.getenv("WX_SAMPLE_DIR")?.let { File(it) }?.takeIf { it.isDirectory }

    val masks by lazy { com.trozovka.wxlite.chart.LandMasks(land()) }

    fun land(): List<LandShape> = LandShape.of(CoastlineData.parse(File("../core/src/main/assets/coastline.bin").readBytes()))

    fun book(dir: File, maxHour: Int = 240, tiles: Set<String>? = null): WeatherBook {
        val refs = ArrayList<WeatherFileRef>()
        for (tileDir in dir.listFiles { f -> f.isDirectory }.orEmpty()) {
            if (tiles != null && tileDir.name !in tiles) continue
            for (file in tileDir.listFiles().orEmpty()) {
                val hour = WeatherIndex.hourOfFileName(file.name) ?: continue
                if (hour > maxHour) continue
                val valid = WxlFile.validTimeOf(file.readBytes().copyOf(WxlFile.HEADER_SIZE)) ?: continue
                refs.add(WeatherFileRef(tileDir.name, hour, valid))
            }
        }
        val index = WeatherIndex(refs)
        return WeatherBook(index, masks) { time ->
            WeatherField.of(index.filesAt(time).map { WxlFile.parse(File(File(dir, it.tileId), WeatherIndex.fileName(it.hour)).readBytes()) })
        }
    }
}
