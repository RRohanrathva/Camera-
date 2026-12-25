package com.hdrcam.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.hdrcam.app.CameraViewModel
import com.hdrcam.app.data.*

@Composable
fun MegapixelButton(vm:CameraViewModel, open:Boolean, onClick:()->Unit) {
    val info=vm.info
    val size=info.photoSpec
    val enabled=vm.ready && !vm.busy && size!=null
    val label=when {
        size==null || !vm.ready -> "—"
        !info.manualSize -> "Auto"
        else -> size.mp
    }
    Column(Modifier.size(48.dp,50.dp).clip(RoundedCornerShape(10.dp))
        .background(if(open) Accent.copy(alpha=.14f) else Color.Transparent)
        .semantics { contentDescription="Photo resolution, $label, ${size?.mp.orEmpty()} megapixels" }
        .clickable(enabled=enabled,role=Role.Button,onClick=onClick),
        horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
        Text("MP",fontSize=16.sp,color=if(!enabled) Color.Gray else if(open) Accent else Color.White)
        Text(label,fontSize=11.sp,lineHeight=13.sp,maxLines=1,color=if(enabled) Accent else Color.Gray)
    }
}

@Composable
fun MegapixelPanel(vm:CameraViewModel, settings:CameraSettings, ratio:Float, choose:(PhotoSpec?)->Unit) {
    val info=vm.info
    val catalog=info.photos ?: return
    val enabled=vm.ready && !vm.busy && vm.mode!=CaptureMode.VIDEO
    Text("Photo resolution",fontWeight=FontWeight.SemiBold,fontSize=17.sp)
    Text("Capture size · ${settings.ratio.label} output",color=Color.LightGray,fontSize=12.sp)
    if(catalog.options.any { it.large }) {
        Text("Over 20 MP keeps the full JPEG. Edits and crops save separately, up to 4096 px.",
            color=Accent,fontSize=12.sp,lineHeight=16.sp,modifier=Modifier.padding(top=6.dp))
    }
    Column(Modifier.selectableGroup().padding(top=8.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
        for(choice in listOf(null)+catalog.options) {
            val spec=choice ?: catalog.auto
            val selected=if(choice==null) !info.manualSize else info.manualSize && choice==info.photoSpec
            val saved=spec.cropped(ratio,spec.processing(settings,choice!=null).quality)
            val detail=buildList {
                add(spec.dimensions)
                if(saved.key!=spec.key) add("Edited ≈ ${saved.mp} MP")
                if(spec.serial) add("Slower")
                if(spec.maxMode && (settings.raw || settings.rawHdr)) add("RAW paused")
            }.joinToString("  ·  ")
            Row(Modifier.fillMaxWidth().heightIn(min=54.dp).clip(RoundedCornerShape(12.dp))
                .background(if(selected) Accent.copy(alpha=.14f) else Color.White.copy(alpha=.045f))
                .selectable(selected,enabled=enabled,role=Role.RadioButton) { choose(choice) }
                .padding(horizontal=12.dp,vertical=7.dp), verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if(choice==null) "Auto  ·  ${spec.mp} MP" else "${spec.mp} MP",
                        color=if(selected) Accent else Color.White,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                    Text(detail,color=Color.LightGray,fontSize=12.sp,lineHeight=16.sp)
                }
                if(selected) Icon(Icons.Default.CheckCircle,null,Modifier.size(22.dp),tint=Accent)
            }
        }
    }
}
