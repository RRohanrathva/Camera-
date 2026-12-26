package com.hdrcam.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.hdrcam.app.CameraViewModel
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun VideoBar(vm:CameraViewModel,panel:String,toggle:(String)->Unit) {
    val spec=vm.info.videoSpec
    val enabled=vm.ready && !vm.recording && !vm.busy
    IconButton(onClick={ toggle(""); vm.toggleTorch() },enabled=vm.info.torchAvailable && vm.ready) {
        Icon(if(vm.torch) Icons.Default.FlashOn else Icons.Default.FlashOff,
            if(vm.torch) "Turn torch off" else "Turn torch on",
            tint=when { !vm.info.torchAvailable -> Color.Gray; vm.torch -> Accent; else -> Color.White })
    }
    for(name in listOf("Resolution","FPS")) {
        val active=panel==name
        val box=RoundedCornerShape(10.dp)
        Box(Modifier.height(45.dp).width(72.dp).clip(box).clickable(enabled=enabled) { toggle(name) },
            contentAlignment=Alignment.Center) {
            Text(if(name=="FPS") "${spec.fps} FPS" else spec.label,
                Modifier.clip(box).background(if(active) Accent else Color.White.copy(.12f))
                    .padding(horizontal=7.dp,vertical=6.dp),fontSize=14.sp,maxLines=1,
                fontWeight=FontWeight.SemiBold,color=if(active) Color.Black else Color.White)
        }
    }
    if(vm.recording) {
        var elapsed by remember { mutableLongStateOf(0) }
        LaunchedEffect(Unit) {
            val start=android.os.SystemClock.elapsedRealtime()
            while(true) { delay(250); elapsed=(android.os.SystemClock.elapsedRealtime()-start)/1000 }
        }
        Text(String.format(Locale.US,"● %02d:%02d",elapsed/60,elapsed%60),color=Color(0xffff7373),
            fontWeight=FontWeight.Bold,fontSize=13.sp)
    } else {
        val mode=vm.info.softwareSteady
        val label=when {
            vm.info.hardwareSteady -> "Auto"
            !vm.info.videoFilters -> "—"
            else -> mode.label
        }
        Column(Modifier.height(48.dp).width(58.dp).clip(RoundedCornerShape(14.dp))
            .clickable(enabled=enabled) { toggle("Steady") },
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            Icon(Icons.Default.Vibration,"Video stabilization",Modifier.size(21.dp),
                tint=if(mode.crop>1f || vm.info.hardwareSteady) Accent else Color.White)
            Text(label,color=Color.White,fontSize=11.sp,maxLines=1,lineHeight=14.sp)
        }
    }
}
