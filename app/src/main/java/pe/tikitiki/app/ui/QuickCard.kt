package pe.tikitiki.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.tikitiki.app.data.*

@Composable
fun QuickCard(saved: Profile?, enabled: Boolean, open: (Profile) -> Unit, permission: () -> Unit) {
    val metrics = LocalContext.current.resources.displayMetrics
    var count by rememberSaveable { mutableIntStateOf(saved?.points?.size?.coerceIn(1,10) ?: QuickLayout.DEFAULT_COUNT) }
    var speed by rememberSaveable { mutableLongStateOf(saved?.intervalMs?.takeIf { it in QuickLayout.speeds } ?: 100L) }
    var varied by rememberSaveable { mutableStateOf(saved?.sameInterval == false) }
    val quick = remember(metrics.widthPixels,metrics.heightPixels,metrics.density,count,speed,varied) {
        QuickLayout.create(metrics.widthPixels,metrics.heightPixels,count,speed,varied && count>1,
            (38*metrics.density+0.5f).toInt())
    }
    val existing = saved?.onScreen(metrics.widthPixels,metrics.heightPixels)?.takeIf { it.points.size==count }
    val chosen = when {
        existing == null -> quick
        existing.manual && (existing.intervalMs != speed || existing.sameInterval != quick.sameInterval) ->
            existing.copy(intervalMs=speed,sameInterval=quick.sameInterval,points=existing.points.mapIndexed { i,p ->
                p.copy(intervalMs=quick.points[i].intervalMs)
            })
        existing.manual -> existing
        existing.intervalMs == speed && existing.sameInterval == quick.sameInterval -> {
            val layout = runCatching { pe.tikitiki.app.overlay.Zone.decode(existing.zone) }.getOrNull()
            val centers = existing.points.map { pe.tikitiki.app.overlay.XY(it.x,it.y) }
            val diameter = (existing.markerSize*metrics.density+0.5f).toInt()
            val recognized = layout != null && pe.tikitiki.app.overlay.Figure.entries.any {
                it.positions(layout,count,diameter) == centers
            }
            // Distinguir cuadrículas antiguas de ediciones manuales sin metadatos.
            val old = QuickLayout.create(metrics.widthPixels,metrics.heightPixels,count,speed,varied,0)
            when {
                recognized -> existing
                existing.zone == old.zone && existing.points.map { it.x to it.y } == old.points.map { it.x to it.y } ->
                    existing.copy(points=quick.points.mapIndexed { i,p -> p.copy(intervalMs=existing.points[i].intervalMs) })
                else -> existing.copy(manual=true)
            }
        }
        else -> quick
    }
    val mint = Color(0xFF67EADD)
    val muted = Color(0xFFB5C9D9)
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF112B39),Color(0xFF0C1325))),shape)
        .border(1.dp,Color(0xFF294454),shape).padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("INICIO RÁPIDO", color=mint, letterSpacing=2.sp, fontSize=11.sp,fontWeight=FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Puntos",Modifier.weight(1f),color=Color.White,fontSize=19.sp)
            IconButton(onClick={ count-- },enabled=count>1) { Text("−",color=if(count>1) mint else muted,fontSize=26.sp) }
            Text(count.toString(),color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)
            IconButton(onClick={ count++ },enabled=count<Profile.MAX_POINTS) { Text("+",color=if(count<10) mint else muted,fontSize=24.sp) }
        }
        Text("Intervalo solicitado",color=muted)
        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            QuickLayout.speeds.forEach { ms ->
                Button(onClick={ speed=ms },modifier=Modifier.weight(1f),shape=RoundedCornerShape(14.dp),
                    contentPadding=PaddingValues(2.dp),colors=ButtonDefaults.buttonColors(
                        containerColor=if(speed==ms) mint else Color(0xFF24394A),
                        contentColor=if(speed==ms) Color(0xFF08222B) else Color.White)) { Text("$ms ms") }
            }
        }
        if (count>1) Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Intervalos por punto",Modifier.weight(1f),color=Color.White)
            Switch(checked=varied,onCheckedChange={ varied=it },colors=SwitchDefaults.colors(checkedTrackColor=mint,checkedThumbColor=Color(0xFF112B39)))
        }
        if (varied && count>1) Text(chosen.points.map { it.intervalMs }.joinToString(" · ")+" ms",color=mint)
        Text(chosen.timingSummary(),color=muted,fontSize=13.sp)
        val mode = when {
            count < 3 -> "Las figuras necesitan tres puntos"
            chosen.manual -> "Manual · pulsa M en el panel para activar figuras"
            else -> "Figuras cada 200 toques"
        }
        Text("$mode\nPausa desde el panel · Toca un número para ajustar su intervalo.",color=muted,fontSize=13.sp,lineHeight=19.sp)
        Button(onClick={
            if (!enabled) permission() else {
                ProfileStore.save(chosen)
                open(chosen)
            }
        },modifier=Modifier.fillMaxWidth().height(50.dp),shape=RoundedCornerShape(16.dp),
            colors=ButtonDefaults.buttonColors(containerColor=mint,contentColor=Color(0xFF092431))) {
            Text(if(enabled) "Mostrar puntos" else "Activar accesibilidad",fontWeight=FontWeight.Bold)
        }
    }
}
