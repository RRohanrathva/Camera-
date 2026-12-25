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
        Box(Modifier.height(45.dp).width(78.dp).clip(box).clickable(enabled=enabled) { toggle(name) },
            contentAlignment=Alignment.Center) {
            Text(if(name=="FPS") "${spec.fps} FPS" else spec.label,
                Modifier.clip(box).background(if(active) Accent else Color.White.copy(.12f))
                    .padding(horizontal=10.dp,vertical=6.dp),fontSize=14.sp,maxLines=1,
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
    } else Text("16:9",color=Color.LightGray,fontSize=12.sp)
}
