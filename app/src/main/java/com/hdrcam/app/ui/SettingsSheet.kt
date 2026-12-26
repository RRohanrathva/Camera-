package com.hdrcam.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hdrcam.app.camera.CameraInfo
import com.hdrcam.app.data.*
import java.util.Locale
import kotlin.math.roundToInt

private typealias Update = ((CameraSettings) -> CameraSettings) -> Unit
private val mint=Color(0xff66e2ac)
private val muted=Color(0xffb3b7be)

@Composable
private fun Group(title:String,content:@Composable ColumnScope.()->Unit) {
    Text(title,Modifier.padding(start=16.dp,top=18.dp,bottom=8.dp),
        fontSize=13.sp,color=muted,fontWeight=FontWeight.Medium)
    Surface(shape=RoundedCornerShape(22.dp),color=Color(0xff1b1c20),contentColor=Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal=17.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(5.dp),content=content)
    }
}

@Composable
private fun Entry(icon:ImageVector,title:String,value:String,open:(String)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable { open(title) }.padding(vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Icon(icon,null,tint=mint,modifier=Modifier.size(22.dp))
        Text(title,Modifier.weight(1f),fontSize=16.sp)
        Text(value,color=muted,fontSize=13.sp)
        Icon(Icons.Default.ChevronRight,null,tint=muted,modifier=Modifier.size(19.dp))
    }
}

@Composable
fun StabilizationControls(s:CameraSettings,info:CameraInfo,edit:Update) {
    Choice("Electronic stabilization",Steady.entries,s.steady,{it.label}) { v -> edit { it.copy(steady=v) } }
    Text(when {
        s.steady==Steady.OFF -> "Full view • electronic correction off"
        info.hardwareSteady -> "Standard camera EIS only on this profile"
        info.photos==null && info.cameraId.isNotBlank() && !info.videoFilters -> "App EIS unavailable • try 1080p at 30 fps"
        else -> "Recorded video • "+String.format(Locale.US,"%.2f× crop",s.steady.crop)+" • stronger levels show less of the scene"
    },color=muted,fontSize=13.sp)
    Toggle("Optical stabilization",s.oisPriority) { v -> edit { it.copy(oisPriority=v) } }
    Text(when {
        !info.oisAvailable -> "OIS unavailable on this camera"
        s.oisPriority -> "OIS requested on supported lenses"
        else -> "Optical stabilization disabled"
    },color=muted,fontSize=13.sp)
}

@Composable
fun SettingsSheet(s:CameraSettings,edit:Update,info:CameraInfo,onDismiss:()->Unit) {
    var page by remember { mutableStateOf("") }
    fun back() { if(page.isEmpty()) onDismiss() else page="" }
    val homeScroll=rememberScrollState()
    Dialog(onDismissRequest=::back,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        MaterialTheme(colorScheme=MaterialTheme.colorScheme.copy(primary=mint,secondaryContainer=Color(0xff164637),
            onSecondaryContainer=mint,onPrimary=Color.Black)) {
            Surface(modifier=Modifier.fillMaxSize(),color=if(s.amoled) Color.Black else Color(0xff101114),contentColor=Color.White) {
                Column(Modifier.safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=6.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        IconButton(onClick=::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack,"Back") }
                        Text(page.ifEmpty { "Settings" },fontWeight=FontWeight.SemiBold,fontSize=23.sp)
                    }
                    AnimatedContent(page,label="Settings section") { current ->
                        val scroll=if(current.isEmpty()) homeScroll else rememberScrollState()
                        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal=16.dp).padding(bottom=28.dp)) {
                            when(current) {
                                "" -> {
                                    Group("General") {
                                        Toggle("Mirror selfie",s.mirrorSelfie) { v -> edit { it.copy(mirrorSelfie=v) } }
                                        Text("Save front camera photos as seen in the preview",color=muted,fontSize=13.sp)
                                        HorizontalDivider(color=Color.White.copy(.09f))
                                        Entry(Icons.Default.GridOn,"Composition",s.grid.label) { page=it }
                                        Entry(Icons.Default.CenterFocusStrong,"Focus",if(s.eyeAf) "Eye AF" else "") { page=it }
                                        Entry(Icons.Default.Tune,"Anti-banding",s.antiBanding.resolve(info.antiModes)?.label ?: "Default") { page=it }
                                        Toggle("Haptics",s.haptic) { v -> edit { it.copy(haptic=v) } }
                                    }
                                    Group("Photos") {
                                        Entry(Icons.Default.CameraAlt,"Capture",s.ratio.label) { page=it }
                                        Entry(Icons.Default.HdrStrong,"HDR & exposure",s.hdr.label) { page=it }
                                        Entry(Icons.Default.AutoAwesome,"AI enhancement",if(s.ai) s.aiProfile.label else "Off") { page=it }
                                        Entry(Icons.Default.Portrait,"Portrait",s.blurStyle.label) { page=it }
                                        Entry(Icons.Default.Face,"Beauty",if(s.beautyOn) "On" else "Off") { page=it }
                                        Entry(Icons.Default.Photo,"Quality & format",s.format.label) { page=it }
                                    }
                                    Group("Video") {
                                        Entry(Icons.Default.Vibration,"Stabilization",s.steady.label) { page=it }
                                    }
                                    Group("Display") {
                                        Toggle("Pure black",s.amoled) { v -> edit { it.copy(amoled=v) } }
                                    }
                                }
                                "Composition" -> Group("Viewfinder") {
                                    Choice("Grid lines",GridMode.entries,s.grid,{it.label}) { v -> edit { it.copy(grid=v) } }
                                    Toggle("Histogram",s.histogram) { v -> edit { it.copy(histogram=v) } }
                                    Text("Guides appear in the preview only.",color=muted,fontSize=13.sp)
                                }
                                "Anti-banding" -> Group("Indoor lighting") {
                                    if(info.antiModes.isEmpty()) Text("Managed by the current lens")
                                    else for(v in info.antiModes) {
                                        Row(Modifier.fillMaxWidth().heightIn(min=52.dp).clickable { edit { it.copy(antiBanding=v) } },
                                            verticalAlignment=Alignment.CenterVertically) {
                                            Text(v.label,Modifier.weight(1f))
                                            RadioButton(selected=s.antiBanding.resolve(info.antiModes)==v,onClick=null)
                                        }
                                    }
                                    Text("Reduces flicker under artificial lights with automatic exposure. Options vary by lens.",color=muted,fontSize=13.sp)
                                }
                                "Stabilization" -> Group("Video and lens") { StabilizationControls(s,info,edit) }
                                "Beauty" -> Group("Face adjustments") {
                                    Toggle("Clean low-light captures",s.beautyClean) { v -> edit { it.copy(beautyClean=v) } }
                                    Text("Uses the noise reduction and multi-frame settings even with AI lighting off.",color=muted,fontSize=13.sp)
                                    BeautyControls(s,edit)
                                }
                                "Capture" -> Group("Photo options") {
                                    Choice("Timer",TimerMode.entries,s.timer,{if(it.seconds==0) "Off" else "${it.seconds}s"}) { v -> edit { it.copy(timer=v) } }
                                    Choice("Photo shape",FrameRatio.entries,s.ratio,{it.label}) { v -> edit { it.copy(ratio=v) } }
                                    Toggle("Keep unedited original",s.keepOriginal) { v -> edit { it.copy(keepOriginal=v) } }
                                    if(info.rawSupported || s.raw || s.rawHdr) {
                                        Toggle("RAW-assisted HDR · 1×",s.rawHdr) { v -> edit { it.copy(rawHdr=v) } }
                                        Toggle("Save a RAW copy (DNG)",s.raw) { v -> edit { it.copy(raw=v) } }
                                        androidx.compose.material3.Text(when {
                                            info.photoSpec?.maxMode==true -> "RAW paused at this resolution"
                                            info.rawActive && s.raw && s.rawHdr -> "DNG original and RAW highlight detail at 1×"
                                            info.rawActive && s.raw -> "One full sensor DNG per capture"
                                            info.rawActive && s.rawHdr -> "Extra RAW detail for bright areas at 1×. Slower capture."
                                            s.rawHdr -> "Using JPEG on this lens"
                                            s.raw -> "RAW unavailable on this lens"
                                            else -> "Takes extra storage and capture time"
                                        })
                                    }
                                }
                                "Focus" -> Group("Autofocus") {
                                    Toggle("Face priority",s.faceAf) { v -> edit { it.copy(faceAf=v) } }
                                    Toggle("Eye tracking",s.eyeAf) { v -> edit { it.copy(eyeAf=v,faceAf=it.faceAf || v) } }
                                    Toggle("Double tap to track",s.tracking) { v -> edit { it.copy(tracking=v) } }
                                    if(!info.focusable || !info.afRegions) androidx.compose.material3.Text("This lens cannot target an individual eye. Detection remains available.")
                                }
                                "HDR & exposure" -> Group("Dynamic range") {
                                    Choice("HDR processing",HdrStyle.entries,s.style,{it.label}) { v -> edit { it.copy(style=v) } }
                                    Toggle("Protect foreground with depth",s.useDepth) { v -> edit { it.copy(useDepth=v) } }
                                    Toggle("Save short HDR test frame",s.saveShort) { v -> edit { it.copy(saveShort=v) } }
                                    if(s.saveShort) androidx.compose.material3.Text("Saves an extra dark JPEG in Gallery for comparison.")
                                    Toggle("Scene detection",s.sceneDetection) { v -> edit { it.copy(sceneDetection=v) } }
                                    SettingSlider("Highlight recovery",s.recovery.toFloat(),0f..100f) { v -> edit { it.copy(recovery=v.roundToInt()) } }
                                    Choice("Underexposure (EV)", UnderExposure.entries, s.underExposure, { it.label }) { v -> edit { it.copy(underExposure = v) } }
                                    SettingSlider("Highlight cutoff", s.cutoff.toFloat(), 228f..254f) { v -> edit { it.copy(cutoff = v.roundToInt()) } }
                                    Toggle("Subject Lock", s.subjectLock) { v -> edit { it.copy(subjectLock = v) } }
                                }
                                "AI enhancement" -> Group("Processing") {
                                    Toggle("AI lighting",s.ai) { v -> edit { it.copy(ai=v) } }
                                    SettingSlider("AI strength",s.aiStrength.toFloat(),0f..100f) { v -> edit { it.copy(aiStrength=v.roundToInt()) } }
                                    Choice("Profile",AiProfile.entries,s.aiProfile,{it.label}) { v -> edit { it.copy(aiProfile=v) } }
                                    Toggle("Multi-frame denoise",s.stack) { v -> edit { it.copy(stack=v) } }
                                    Toggle("Protect people and subjects",s.aiProtect) { v -> edit { it.copy(aiProtect=v) } }
                                    Toggle("Smart lighting",s.smartLight) { v -> edit { it.copy(smartLight=v) } }
                                    Toggle("Shadow and colour noise reduction",s.noise) { v -> edit { it.copy(noise=v) } }
                                    Toggle("Detail recovery",s.texture) { v -> edit { it.copy(texture=v) } }
                                    Toggle("Natural colour",s.color) { v -> edit { it.copy(color=v) } }
                                    Toggle("Local haze reduction",s.dehaze) { v -> edit { it.copy(dehaze=v) } }
                                    Toggle("Motion protection",s.motionGuard) { v -> edit { it.copy(motionGuard=v) } }
                                }
                                "Portrait" -> Group("Background blur") {
                                    Toggle("Portrait background blur",s.portraitBlur) { v -> edit { it.copy(portraitBlur=v) } }
                                    SubjectControls(s,edit)
                                    Toggle("Gradual blur with depth",s.portraitDepth) { v -> edit { it.copy(portraitDepth=v) } }
                                    Toggle("Live portrait preview",s.portraitPreview) { v -> edit { it.copy(portraitPreview=v) } }
                                    Choice("Blur style", BlurStyle.entries, s.blurStyle, { it.label }) { v -> edit { it.copy(blurStyle = v) } }
                                    SettingSlider("Aperture", s.aperture, 1.4f..16f, { String.format(Locale.US, "f/%.1f", it) }) { v ->
                                        edit { it.copy(aperture = v) }
                                    }
                                    SettingSlider("Edge feathering", s.feather.toFloat(), 0f..100f) { v -> edit { it.copy(feather = v.roundToInt()) } }
                                }
                                "Quality & format" -> Group("Saving") {
                                    when {
                                        info.photo?.fullOriginal==true -> androidx.compose.material3.Text("Full original JPEG · edited copies up to 4096 px")
                                        info.photo?.preset!=null -> Text("${info.photo.preset.label} before cropping")
                                        else -> Choice("Processing quality", Quality.entries, s.quality, { it.label }) { v -> edit { it.copy(quality = v) } }
                                    }
                                    Choice("Save format", SaveFormat.entries, s.format, { it.label }) { v -> edit { it.copy(format = v) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
