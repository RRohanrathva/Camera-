package com.hdrcam.app.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import com.hdrcam.app.CameraViewModel
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.delay

private fun zoomLabel(z:Float)=if(z%1f==0f) "${z.toInt()}×" else String.format(Locale.US,"%.1f×",z)

@Composable
fun ZoomPills(vm:CameraViewModel) {
    var wheel by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val levels=if(vm.recording && vm.info.separateWide)
        vm.info.zoomLevels.filter { (it<1f)==vm.info.wideActive } else vm.info.zoomLevels
    val z=vm.zoom
    LaunchedEffect(z,wheel,dragging) {
        if(wheel && !dragging) { delay(1900); wheel=false }
    }
    Column(horizontalAlignment=Alignment.CenterHorizontally,
        modifier=Modifier.pointerInput(levels) {
            detectHorizontalDragGestures(
                onDragStart={ wheel=true; dragging=true },onDragEnd={ dragging=false },
                onDragCancel={ dragging=false }) { change,dx ->
                change.consume()
                vm.dragZoom(vm.zoom*exp(-dx/(density*154f)))
            }
        }) {
        AnimatedVisibility(wheel,enter=fadeIn()+expandVertically(),exit=fadeOut()+shrinkVertically()) {
            Box(Modifier.width(292.dp).height(98.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val r=size.width*.64f
                    val c=Offset(size.width/2,r+2.dp.toPx())
                    drawCircle(Pill,r,c)
                    val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textSize=12.sp.toPx()
                        textAlign=android.graphics.Paint.Align.CENTER
                        color=android.graphics.Color.WHITE
                    }
                    val first=max((vm.info.zoomMin*10).roundToInt(),floor(z*.27f*10).toInt())
                    val end=min((vm.info.zoomMax*10).toInt(),ceil(z*3.7f*10).toInt())
                    val stride=when { z>15f->10; z>5f->5; else->1 }
                    for(n in first..end) {
                        if(n%stride!=0) continue
                        val angle=ln((n/10f)/z)*.82f
                        if(abs(angle)>.88f) continue
                        val v=Offset(sin(angle),-cos(angle))
                        val major=n%(10*stride)==0 || n==first && n<10
                        drawLine(Color.White.copy(if(major)1f else .6f),c+v*(r-9.dp.toPx()),
                            c+v*(r-(if(major) 25.dp else 17.dp).toPx()),1.dp.toPx())
                        if(major) {
                            val pos=c+v*(r-42.dp.toPx())
                            drawContext.canvas.nativeCanvas.drawText(zoomLabel(n/10f),pos.x,pos.y,p)
                        }
                    }
                    drawLine(Accent,Offset(c.x,0f),Offset(c.x,30.dp.toPx()),2.5.dp.toPx())
                }
                Text(zoomLabel(z),Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp),fontSize=21.sp,color=Accent)
            }
        }
        Row(Modifier.clip(CircleShape).background(Pill).padding(4.dp),verticalAlignment=Alignment.CenterVertically) {
            val nearest=levels.minByOrNull { abs(it-z) }
            for (level in levels) {
                val active=level==nearest
                val sz by animateDpAsState(if(active) 42.dp else 36.dp,label="zoom selection")
                Box(Modifier.padding(horizontal=1.dp).size(sz).clip(CircleShape)
                    .background(if(active) Accent else Color.Transparent)
                    .pointerInput(level) {
                        detectTapGestures(onTap={ vm.selectZoom(level) },onLongPress={ wheel=true })
                    },contentAlignment=Alignment.Center) {
                    Text(zoomLabel(if(active) z else level),color=if(active) Color.Black else Color.White,
                        fontSize=if(active && z>9.9) 11.sp else 13.sp)
                }
            }
        }
    }
}
