package com.hdrcam.app.ui

import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import com.hdrcam.app.CameraViewModel
import com.hdrcam.app.camera.PreviewTracker
import com.hdrcam.app.data.*
import kotlinx.coroutines.*
import kotlin.math.*

@Composable
fun Finder(vm:CameraViewModel,s:CameraSettings,panel:String,compare:Boolean,
           onSample:(Bitmap)->Unit, onModeStep:(Int)->Unit, modifier:Modifier) {
    val ctx=LocalContext.current
    val preview=vm.info.previewSize
    val ratio=preview.height.toFloat()/preview.width
    var view by remember { mutableStateOf<TextureView?>(null) }
    var effectFrame by remember { mutableStateOf<Bitmap?>(null) }
    val state by rememberUpdatedState(s)
    val activePanel by rememberUpdatedState(panel)
    val stepMode by rememberUpdatedState(onModeStep)
    val onFrame by rememberUpdatedState(onSample)
    val video=vm.mode==CaptureMode.VIDEO
    val portrait=vm.mode==CaptureMode.PORTRAIT
    val showBokeh=portrait && s.portraitBlur && s.portraitPreview && s.aperture<16f
    val filter=when {
        compare || video && !vm.info.videoFilters -> Look.ORIGINAL
        video -> s.videoLook
        else -> s.look
    }
    val amount=if(video) s.videoAmount else s.filterAmount
    val paint=remember(filter,amount) {
        Paint().apply {
            if(filter!=Look.ORIGINAL) colorFilter=ColorMatrixColorFilter(filter.matrix(amount))
        }
    }
    LaunchedEffect(view,vm.ready,vm.front,preview,portrait,showBokeh) {
        effectFrame=null
        val source=view ?: return@LaunchedEffect
        if(!vm.ready) return@LaunchedEffect
        val tracker=PreviewTracker(ctx.applicationContext)
        var touch=-1
        try {
            while(isActive) {
                val options=state
                val beauty=activePanel=="Beauty" && options.beautyOn
                val filters=activePanel=="Filters"
                val bokeh=showBokeh && !vm.busy
                val w=if(beauty) 384 else 288
                val h=((w/ratio).roundToInt()/2)*2
                if(touch!=vm.touchVersion) {
                    touch=vm.touchVersion
                    tracker.select(vm.selection)
                }
                val image=if(source.isAvailable) runCatching { source.getBitmap(w,h) }.getOrNull() else null
                if(image!=null) {
                    val zoom=vm.zoom
                    val focus=vm.tapped?.let { PortraitPoint(it.x,it.y) }
                    val output=try {
                        withContext(Dispatchers.Default) { tracker.analyze(image,options,zoom,beauty,bokeh,focus) }
                    } catch(e:CancellationException) { throw e }
                      catch(e:Exception) { android.util.Log.w("Finder","Frame skipped",e); null }
                    if(filters) onFrame(Bitmap.createScaledBitmap(image,78,104,true))
                    image.recycle()
                    if (output!=null && touch==vm.touchVersion && abs(vm.zoom-zoom)<.025f*zoom) {
                        vm.analysis(output)
                        effectFrame=output.preview
                    }
                }
                delay(if(beauty || bokeh) 42L else if(vm.recording) 155L else 83L)
            }
        } finally { tracker.close() }
    }

    BoxWithConstraints(modifier.clipToBounds().background(Color.Black),contentAlignment=Alignment.Center) {
        // Reserve the same motion margin as the encoder. Touch and AF use this crop too.
        val margin=if(video) vm.info.softwareSteady.crop else 1f
        val displayWidth=maxOf(maxWidth,maxHeight*ratio)*margin
        val displayHeight=displayWidth/ratio
        val crop=Crop.center(ratio,maxWidth/maxHeight).let {
            Crop((1-it.width/margin)/2,(1-it.height/margin)/2,it.width/margin,it.height/margin)
        }
        val actual=Modifier.requiredSize(displayWidth,displayHeight)
        AndroidView(modifier=actual,factory={ context ->
            TextureView(context).also { tv ->
                view=tv
                tv.surfaceTextureListener=object:TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(t:SurfaceTexture,w:Int,h:Int)=vm.onSurface(t)
                    override fun onSurfaceTextureSizeChanged(t:SurfaceTexture,w:Int,h:Int) {}
                    override fun onSurfaceTextureUpdated(t:SurfaceTexture) {}
                    override fun onSurfaceTextureDestroyed(t:SurfaceTexture):Boolean {
                        vm.onSurface(null)
                        return true
                    }
                }
            }
        }, update={ it.setLayerPaint(paint) })
        if (!compare && ((panel=="Beauty" && s.beautyOn) || (showBokeh && !vm.busy))) effectFrame?.let { frame ->
            Image(frame.asImageBitmap(),null,actual,contentScale=ContentScale.FillBounds,
                colorFilter=ColorFilter.colorMatrix(ColorMatrix(filter.matrix(amount))))
        }
        Box(Modifier.fillMaxSize()
            .pointerInput(crop) {
                detectTapGestures(
                    onLongPress={ vm.tap(crop.x(it.x/size.width),crop.y(it.y/size.height),hold=true) },
                    onDoubleTap={ vm.tap(crop.x(it.x/size.width),crop.y(it.y/size.height),follow=true) },
                    onTap={ p ->
                        if(vm.locked || vm.selection!=null) vm.resetFocus()
                        else vm.tap(crop.x(p.x/size.width),crop.y(p.y/size.height))
                    })
            }
            .pointerInput(crop) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed=false)
                    var scaled=false
                    var dx=0f
                    var dy=0f
                    val initial=vm.ev
                    val range=vm.info.evRange
                    do {
                        val event=awaitPointerEvent()
                        if(event.changes.count { it.pressed }>=2) {
                            scaled=true
                            vm.dragZoom(vm.zoom*event.calculateZoom())
                            event.changes.forEach { it.consume() }
                        } else if(!scaled) {
                            val pan=event.calculatePan()
                            dx+=pan.x
                            dy+=pan.y
                            if(abs(dx)>abs(dy) && abs(dx)>viewConfiguration.touchSlop) {
                                event.changes.forEach { it.consume() }
                            } else if(vm.tapped!=null && !vm.locked && abs(dy)>viewConfiguration.touchSlop) {
                                val value=initial-(dy*(range.upper-range.lower)*1.8f/size.height).roundToInt()
                                vm.setExposure(range.clamp(value))
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if(!scaled && abs(dx)>58.dp.toPx() && abs(dx)>1.6f*abs(dy))
                        stepMode(if(dx<0) 1 else -1)
                }
            })
        Canvas(Modifier.fillMaxSize()) {
            val lines=when(s.grid) {
                GridMode.OFF,GridMode.DIAGONAL -> emptyList()
                GridMode.FOUR -> listOf(.25f,.5f,.75f)
                GridMode.THIRDS -> listOf(1/3f,2/3f)
                GridMode.GOLDEN -> listOf(.382f,.618f)
            }
            if(s.grid==GridMode.DIAGONAL) {
                drawLine(Color.White.copy(.55f),Offset.Zero,Offset(size.width,size.height),.8.dp.toPx())
                drawLine(Color.White.copy(.55f),Offset(size.width,0f),Offset(0f,size.height),.8.dp.toPx())
            }
            lines.forEach {
                drawLine(Color.White.copy(.4f),Offset(size.width*it,0f),Offset(size.width*it,size.height))
                drawLine(Color.White.copy(.4f),Offset(0f,size.height*it),Offset(size.width,size.height*it))
            }
        }
        if (s.histogram && !video) Canvas(Modifier.align(Alignment.TopEnd).padding(10.dp)
                .size(84.dp,44.dp).background(Pill)) {
            val high=vm.histogram.maxOrNull()?.coerceAtLeast(1) ?: 1
            val bar=size.width/vm.histogram.size
            vm.histogram.forEachIndexed { i,v ->
                val h=size.height*v/high
                drawRect(if(i>60) Color.Red else Color.White,Offset(i*bar,size.height-h),Size(bar,h))
            }
        }
        FocusOverlay(vm,s,crop)
        if(vm.countdown>0) Text(vm.countdown.toString(),fontSize=84.sp,color=Color.White)
    }
}

@Composable
private fun FocusOverlay(vm:CameraViewModel,s:CameraSettings,crop:Crop) {
    val t=vm.tapped ?: vm.target ?: return
    val available=vm.info.focusable && vm.info.afRegions
    val accent=when {
        vm.locked -> Color(0xffffcf47)
        vm.tapped!=null || vm.focused && available -> Accent
        else -> Color.White
    }
    val x by animateFloatAsState((t.x-crop.left)/crop.width,tween(105),label="focusX")
    val y by animateFloatAsState((t.y-crop.top)/crop.height,tween(105),label="focusY")
    val haptic=LocalHapticFeedback.current
    LaunchedEffect(vm.focused,vm.tapped) {
        if (s.haptic && vm.focused && vm.tapped!=null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    if (x !in 0f..1f || y !in 0f..1f) return
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w=size.width*t.width/crop.width
            val h=size.height*t.height/crop.height
            val point=Offset(x*size.width,y*size.height)
            for(face in t.faces) {
                val fw=size.width*face.width/crop.width
                val fh=size.height*face.height/crop.height
                val start=Offset((face.x-crop.left)*size.width/crop.width-fw/2,
                    (face.y-crop.top)*size.height/crop.height-fh/2)
                for(i in 0..1) for(j in 0..1) {
                    val a=start+Offset(fw*i,fh*j)
                    drawLine(Color.White.copy(.83f),a,a+Offset((1-2*i)*fw*.18f,0f),1.5.dp.toPx())
                    drawLine(Color.White.copy(.83f),a,a+Offset(0f,(1-2*j)*fh*.15f),1.5.dp.toPx())
                }
            }
            if(t.type!="Face AF") {
                val start=point-Offset(w/2,h/2)
                drawRoundRect(Color.Black.copy(.45f),start,Size(w,h),CornerRadius(5f),style=Stroke(3.dp.toPx()))
                drawRoundRect(accent,start,Size(w,h),CornerRadius(5f),style=Stroke(1.7.dp.toPx()))
            }
            if(vm.tapped!=null && !vm.locked) {
                val r=vm.info.evRange
                if(r.upper>r.lower) {
                    val cx=if(x>.72f) point.x-w*.75f else point.x+w*.75f
                    val cy=point.y.coerceIn(size.height*.14f,size.height*.86f)
                    val span=size.height*.20f
                    val f=(vm.ev-r.lower).toFloat()/(r.upper-r.lower)
                    drawLine(Color.White,Offset(cx,cy-span/2),Offset(cx,cy+span/2),1.dp.toPx())
                    drawCircle(Color(0xffffcf47),6.dp.toPx(),Offset(cx,cy+span*(.5f-f)))
                }
            }
        }
        val label=if(!available && t.type.endsWith("AF")) t.type.removeSuffix(" AF")+" detected" else t.type
        Text(label,Modifier.align(Alignment.TopCenter).padding(top=if(s.ratio==FrameRatio.FULL || s.ratio==FrameRatio.WIDE || vm.mode==CaptureMode.VIDEO) 65.dp else 14.dp).clip(CircleShape)
            .background(Pill).padding(horizontal=14.dp,vertical=6.dp),color=accent,fontSize=12.sp)
    }
}
