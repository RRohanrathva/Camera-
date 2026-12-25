package com.hdrcam.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.hdrcam.app.data.CaptureMode
import kotlin.math.*

val modeOrder=listOf(CaptureMode.NIGHT,CaptureMode.PORTRAIT,CaptureMode.PHOTO,CaptureMode.VIDEO,CaptureMode.PRO)

/** Every button's position is measured from the shutter axis, including both ends. */
@Composable fun ModeRail(selected:CaptureMode,enabled:Boolean,onSelect:(CaptureMode)->Unit) {
    val index=modeOrder.indexOf(selected)
    val select by rememberUpdatedState(onSelect)
    val spacing=with(LocalDensity.current) { 82.dp.toPx()*fontScale.coerceIn(1f,1.35f) }
    var drag by remember(index,enabled) { mutableFloatStateOf(0f) }
    val offset by animateFloatAsState(index-drag/spacing,if(drag!=0f) snap() else tween(230),
        label="Mode centre")
    Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds().background(Color.Black.copy(.78f))
        .pointerInput(index,enabled,spacing) {
            if(enabled) detectHorizontalDragGestures(
                onDragEnd={
                    val steps=if(abs(drag)<spacing*.27f) 0 else
                        (if(drag>0) -1 else 1)*max(1,abs(drag/spacing).roundToInt())
                    drag=0f
                    select(modeOrder[(index+steps).coerceIn(modeOrder.indices)])
                },
                onDragCancel={ drag=0f }) { event,dx ->
                event.consume()
                drag=(drag+dx).coerceIn((index-modeOrder.lastIndex)*spacing,index*spacing)
            }
        },contentAlignment=Alignment.Center) {
        modeOrder.forEachIndexed { i,mode ->
            val chosen=mode==selected
            val color=if(chosen) Accent else Color.White.copy(if(abs(i-offset)>1.5f) .63f else .94f)
            Box(Modifier.offset { IntOffset(((i-offset)*spacing).roundToInt(),0) }
                .width(with(LocalDensity.current) { spacing.toDp() }).fillMaxHeight()
                .selectable(selected=chosen,enabled=enabled,role=Role.Tab,onClick={ select(mode) }),
                contentAlignment=Alignment.Center) {
                Text(mode.label,Modifier.padding(bottom=4.dp),color=color,fontSize=14.sp,maxLines=1,
                    fontWeight=if(chosen) FontWeight.Bold else FontWeight.Medium)
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom=5.dp).size(22.dp,3.dp)
            .clip(CircleShape).background(Accent))
    }
}
