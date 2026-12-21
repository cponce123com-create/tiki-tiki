package pe.tikitiki.app.engine

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.sqrt

/** Intervalos entre confirmaciones de gestos, sin incluir pausas ni cuenta atrás. */
internal class TimingWindow {
    private val values = LongArray(128)
    private val sorted = LongArray(values.size)
    private var lastReport: Long? = null
    private var previous: Long? = null
    private var count = 0
    private var index = 0

    fun reset() {
        lastReport = null
        previous = null
        count = 0
        index = 0
    }

    fun add(now: Long) {
        previous?.let { last ->
            values[index] = (now-last).coerceAtLeast(0)
            index = (index+1)%values.size
            count = minOf(count+1,values.size)
        }
        previous = now
    }

    fun due(): Boolean {
        val now = previous ?: return false
        return count > 0 && (lastReport?.let { now-it >= 2000L } ?: true)
    }

    fun summary(): String {
        if (count == 0) return "Sin intervalos medidos"
        lastReport = previous
        values.copyInto(sorted,endIndex=count)
        sorted.sort(0,count)
        var sum = 0.0
        for (i in 0 until count) sum += sorted[i]
        val mean = sum/count
        var variance = 0.0
        for (i in 0 until count) variance += (sorted[i]-mean)*(sorted[i]-mean)
        val sd = sqrt(variance/count)
        val median = (sorted[(count-1)/2].toDouble()+sorted[count/2])/2
        fun percentile(p: Double) = sorted[ceil(p*count).toInt()-1]
        val rate = if (mean > 0) String.format(Locale.US,"%.2f gestos/s",1000/mean) else "Sin frecuencia"
        return String.format(Locale.US,
            "%s · %d intervalos (ms) · media %.1f · mediana %.1f · σ %.1f · P95 %d · P99 %d",
            rate,count,mean,median,sd,percentile(.95),percentile(.99))
    }
}
