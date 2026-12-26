package com.hdrcam.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.hdrcam.app.CameraViewModel
import com.hdrcam.app.data.*
import kotlin.math.roundToInt

private enum class Retouch(val title:String,val get:(BeautyValues)->Int,val update:BeautyValues.(Int)->BeautyValues) {
    SKIN("Skin",{it.smooth},{copy(smooth=it)}),
    TEXTURE("Texture",{it.textureKeep},{copy(textureKeep=it)}),
    SHINE("De-shine",{it.shine},{copy(shine=it)}),
    CHEEKS("Cheeks",{it.cheeks},{copy(cheeks=it)}),
    EYES("Eye size",{it.eyeSize},{copy(eyeSize=it)}),
    NOSE("Nose",{it.nose},{copy(nose=it)}),
    CHIN("Chin",{it.chin},{copy(chin=it)}),
    HEAD("Head",{it.head},{copy(head=it)}),
    TOUCH("Touch up",{it.blemish},{copy(blemish=it)}),
    LIGHT("3D",{it.contour},{copy(contour=it)}),
    TONE("Tone",{it.tone},{copy(tone=it)}),
    RELIGHT("Lighting",{it.relight},{copy(relight=it)}),
    BRIGHT("Bright eyes",{it.eyes},{copy(eyes=it)}),
    LIP("Lip tint",{it.lips},{copy(lips=it)}),
    JAW("Jawline",{it.jaw},{copy(jaw=it)}),
    UNDEREYE("Under eye",{it.underEye},{copy(underEye=it)}),
    DETAIL("Detail",{it.detail},{copy(detail=it)})
}

@Composable
fun LooksPanel(vm:CameraViewModel,s:CameraSettings,panel:String,sample:Bitmap?,
               compare:(Boolean)->Unit,close:()->Unit) {
    val filters=panel=="Filters"
    val video=vm.mode==CaptureMode.VIDEO
    val currentLook=if(video) s.videoLook else s.look
    val amountNow=if(video) s.videoAmount else s.filterAmount
    var selected by remember(panel) { mutableStateOf(Retouch.SKIN) }
    val previews=listOf(Icons.Default.Face,Icons.Default.Texture,Icons.Default.BrightnessLow,Icons.Default.Mood,Icons.Default.Visibility,
        Icons.Default.ChangeHistory,Icons.Default.KeyboardArrowDown,Icons.Default.Person,
        Icons.Default.AutoFixHigh,Icons.Default.Tonality,Icons.Default.WbSunny,Icons.Default.LightMode,
        Icons.Default.RemoveRedEye,Icons.Default.Palette,Icons.Default.Face,Icons.Default.Visibility,Icons.Default.Details)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart=24.dp,topEnd=24.dp))
        .background(Color(0xF514171A)).padding(horizontal=16.dp,vertical=5.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(panel,fontWeight=FontWeight.SemiBold,fontSize=17.sp)
            if(!filters) {
                Spacer(Modifier.width(8.dp))
                Switch(s.beautyOn,{on->vm.edit { it.setRetouch(on) }})
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.Compare,"Hold for original",Modifier.size(38.dp)
                .pointerInput(Unit) { detectTapGestures(onPress={ compare(true); try { tryAwaitRelease() } finally { compare(false) } }) }.padding(7.dp))
            TextButton(onClick={
                vm.edit { if(video) it.copy(videoLook=Look.ORIGINAL,videoAmount=75)
                    else if(filters) it.copy(look=Look.ORIGINAL,filterAmount=75)
                    else it.copy(beauty=BeautyValues(),beautyOn=false,density=60) }
            }) { Text("Reset") }
            IconButton(close) { Icon(Icons.Default.Check,"Done",tint=Accent) }
        }
        if (!filters) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                if(s.beautyOn && BeautyPreset.entries.none { it.values==s.beauty }) {
                    Text("Custom",Modifier.align(Alignment.CenterVertically),color=Accent,fontSize=13.sp)
                }
                for (preset in BeautyPreset.entries) {
                    val active=if(s.beautyOn) preset.values==s.beauty else preset==BeautyPreset.OFF
                    FilterChip(active, {
                        vm.edit { cfg -> if(preset==BeautyPreset.OFF) cfg.copy(beautyOn=false)
                            else cfg.copy(beauty=preset.values,beautyOn=true,density=cfg.density.takeIf { it>0 } ?: 60) }
                    }, { Text(preset.label) })
                }
            }
        }
        val current=if(filters) amountNow else selected.get(s.beauty)
        var local by remember(selected,panel) { mutableFloatStateOf(current.toFloat()) }
        var sliding by remember { mutableStateOf(false) }
        LaunchedEffect(current,selected) { if(!sliding) local=current.toFloat() }
        Row(verticalAlignment=Alignment.CenterVertically) {
            val tool=selected
            Text(if(filters) "Strength" else selected.title,Modifier.width(76.dp),fontSize=12.sp)
            Slider(local,{ v ->
                local=v; sliding=true
                val amount=v.roundToInt()
                vm.adjust { cfg ->
                    if(video) cfg.copy(videoAmount=amount)
                    else if(filters) cfg.copy(filterAmount=amount)
                    else cfg.copy(beautyOn=true,density=cfg.density.takeIf { it>0 } ?: 80,beauty=tool.update(cfg.beauty,amount))
                }
            },Modifier.weight(1f),enabled=!filters || currentLook!=Look.ORIGINAL,
                valueRange=0f..100f,onValueChangeFinished={ sliding=false; vm.commit() })
            Text(if (filters && currentLook==Look.ORIGINAL) "–" else local.roundToInt().toString(),
                Modifier.width(34.dp).padding(start=6.dp),fontSize=13.sp,color=Accent)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom=8.dp),
            horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            if (filters) {
                for(look in Look.entries) {
                    val active=currentLook==look
                    Column(Modifier.width(64.dp).clickable { vm.edit { if(video) it.copy(videoLook=look) else it.copy(look=look) } },
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        val shape=RoundedCornerShape(13.dp)
                        Box(Modifier.size(60.dp,62.dp).clip(shape).background(Color.DarkGray)
                            .border(if(active) 2.dp else 0.dp,if(active) Accent else Color.Transparent,shape),
                            contentAlignment=Alignment.Center) {
                            if(sample!=null) Image(sample.asImageBitmap(),look.title,Modifier.fillMaxSize(),
                                colorFilter=ColorFilter.colorMatrix(ColorMatrix(look.matrix(90))),contentScale=ContentScale.Crop)
                            else Icon(Icons.Default.Filter,look.title)
                        }
                        Text(look.title,fontSize=11.sp,color=if(active) Accent else Color.White,maxLines=1)
                    }
                }
            } else {
                for(tool in Retouch.entries) {
                    val active=selected==tool
                    Column(Modifier.width(68.dp).clickable { selected=tool },horizontalAlignment=Alignment.CenterHorizontally) {
                        Box(Modifier.size(45.dp).clip(CircleShape).background(if(active) Accent else Color.White.copy(.11f)),
                            contentAlignment=Alignment.Center) {
                            Icon(previews.getOrElse(tool.ordinal) { Icons.Default.Tune },tool.title,tint=if(active) Color.Black else Color.White)
                        }
                        Text(tool.title,fontSize=11.sp,color=if(active) Accent else Color.White,maxLines=1)
                    }
                }
            }
        }
    }
}
