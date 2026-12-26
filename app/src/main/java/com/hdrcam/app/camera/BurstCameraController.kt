package com.hdrcam.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.ImageReader
import android.media.MediaRecorder
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import com.hdrcam.app.data.*
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt
import android.media.Image
import kotlin.math.pow

data class CameraInfo(
    val zoomLevels: List<Float> = listOf(1f, 2f),
    val oisAvailable: Boolean = false,
    val evRange: Range<Int> = Range(0, 0),
    val evStep: Float = 0f,
    val previewSize: Size = Size(1440, 1080),
    val isoRange: Range<Int> = Range(100, 1600),
    val zoomMin:Float=1f, val zoomMax:Float=2f, val separateWide:Boolean=false,
    val afRegions:Boolean=false, val focusable:Boolean=false, val aeLock:Boolean=false,
    val rawSupported:Boolean=false, val rawActive:Boolean=false,
    val torchAvailable:Boolean=false,
    val cameraId:String="",
    val photos:PhotoCatalog?=null,
    val photo:PhotoChoice?=null,
    val videoOptions:List<VideoSpec> = emptyList(),
    val videoSpec:VideoSpec=VideoSpec(),
    val videoFilters:Boolean=false,
    val antiModes:List<AntiBanding> = emptyList(),
    val hardwareSteady:Boolean=false,
    val softwareSteady:Steady=Steady.OFF,
    val wideActive:Boolean=false,
    val wideMax:Float=1f,
    val minFocus: Float = 0f
) {
    val photoSpec get()=photo?.source
}

data class ProControls(val iso: Int = 0, val shutterNs: Long = 0, val focus: Float = -1f, val wb: Int = CaptureRequest.CONTROL_AWB_MODE_AUTO)

class CaptureOutput(val uri: Uri, val frames: List<File>, val stops:FloatArray,
    val reopen:Boolean, val generation:Long, val resolved:CameraSettings, val measuredShort:Float?,
    val photo:PhotoChoice)

/**
 * Direct Camera2 session on a TextureView. This is needed for a real captureBurst() with
 * different exposure per frame. All calls are made on the main thread; callbacks use a camera thread.
 */
class BurstCameraController(private val context: Context) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val thread = HandlerThread("camera").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }

    private var device: CameraDevice? = null
    @Volatile private var session: CameraCaptureSession? = null
    private var preview: Surface? = null
    private var jpeg: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var usingWide=false
    private var lensBase=1f
    private var anti:AntiBanding?=null
    private var zoomRange=Range(1f,1f)
    private var locked=false
    private var tapAf=false
    private var freeze=false
    private var afMode=CaptureRequest.CONTROL_AF_MODE_OFF
    var onOriginal:(Uri)->Unit={}
    var onNightProgress:(Int,Int)->Unit={_,_->}
    var onAf: (Boolean)->Unit={}
    var scene=Scene.GENERAL
    var shadows=.0f
    var moving=false
    private var pipe:VideoPipe?=null
    private var recordTarget:Surface?=null
    private var targetFps:Range<Int>?=null
    private var torch=false
    private var recorder: MediaRecorder? = null
    private lateinit var chars: CameraCharacteristics
    private lateinit var builder: CaptureRequest.Builder

    var info = CameraInfo(); private set
    var front = false; private set
    private var zoom = 1f
    private var ev = 0
    private var ois = true
    private var videoMode = false
    private var pro: ProControls? = null
    private var tapRegion: MeteringRectangle? = null
    @Volatile private var lastResult: TotalCaptureResult? = null
    @Volatile var clippedFraction = .02f
    var onError: (String) -> Unit = {}

    private fun mainId(facing: Int) = manager.cameraIdList.first {
        manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == facing
    }

    /** A logical ratio below 1 is preferred. Only use public, colour, stream-capable
     * alternatives with a wider field of view than the main camera. */
    private fun separateLens(main:String, video:Boolean):Pair<String,Float>? {
        val base=manager.getCameraCharacteristics(main)
        fun focal(c:CameraCharacteristics)=c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() ?: 0f
        fun width(c:CameraCharacteristics)=c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: 0f
        return manager.cameraIdList.filter { it!=main }.mapNotNull { id ->
            runCatching {
                val c=manager.getCameraCharacteristics(id)
                if(c.get(CameraCharacteristics.LENS_FACING)!=CameraCharacteristics.LENS_FACING_BACK) return@runCatching null
                val map=c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return@runCatching null
                if(map.getOutputSizes(SurfaceTexture::class.java).isNullOrEmpty()) return@runCatching null
                if(video && VideoProfiles.options(c,map).isEmpty()) return@runCatching null
                if(!video && map.getOutputSizes(ImageFormat.JPEG).isNullOrEmpty()) return@runCatching null
                val r=LensScale.relative(focal(base),width(base),focal(c),width(c)) ?: return@runCatching null
                id to r
            }.getOrNull()
        }.minByOrNull { it.second }
    }

    private fun photoCatalog(map:StreamConfigurationMap, rejected:PhotoSpec?):PhotoCatalog {
        val sizes=mutableListOf<PhotoSpec>()
        fun collect(source:StreamConfigurationMap, maximum:Boolean) {
            source.getOutputSizes(ImageFormat.JPEG)?.forEach {
                sizes.add(PhotoSpec(it.width,it.height,maximum))
            }
            runCatching { source.getHighResolutionOutputSizes(ImageFormat.JPEG) }.getOrNull()?.forEach {
                sizes.add(PhotoSpec(it.width,it.height,maximum,slow=true))
            }
        }
        collect(map,false)
        if(chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR)==true &&
            CaptureRequest.SENSOR_PIXEL_MODE in chars.availableCaptureRequestKeys) {
            runCatching {
                chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
                    ?.let { collect(it,true) }
            }
        }
        return PhotoCatalog(sizes.filterNot { it==rejected })
    }

    @SuppressLint("MissingPermission")
    suspend fun open(texture: SurfaceTexture, useFront: Boolean, requestedZoom: Float, video: Boolean, raw: Boolean = false,
                     preferredVideo:VideoSpec=VideoSpec(), gpu:Boolean=true,
                     rejected:PhotoSpec?=null, prefs:CameraSettings=CameraSettings()) {
        close()
        clippedFraction=.02f
        shadows=0f
        moving=false
        ev=0
        pro=null
        front = useFront
        videoMode = video
        val surface=Surface(texture)
        preview=surface
        val facing = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        var id = mainId(facing)
        val mainRange = manager.getCameraCharacteristics(id).get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        val logicalWide = (mainRange?.lower ?: 1f) < 1f
        val wide = if (front || logicalWide) null else separateLens(id,video)
        usingWide = !logicalWide && wide != null && requestedZoom < 1f
        if (usingWide) id = checkNotNull(wide).first
        lensBase=if(usingWide) checkNotNull(wide).second else 1f
        ois=prefs.oisPriority
        chars = manager.getCameraCharacteristics(id)
        zoomRange = chars.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE) ?: Range(1f, 1f)
        zoom = LensScale.digital(requestedZoom,lensBase,zoomRange.lower,zoomRange.upper)

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!
        val profiles=if(video) VideoProfiles.options(chars,map) else emptyMap()
        val selected=VideoSpec.choose(profiles.keys.toList(),preferredVideo)
        targetFps=profiles[selected]
        val photos=if(video) null else photoCatalog(map,rejected)
        val photo=photos?.find(prefs.photoSizes[id]) ?: photos?.default
        val jpegSize=photo?.source
        val previewAspect=if(jpegSize==null || jpegSize.standard) 4f/3f else jpegSize.width.toFloat()/jpegSize.height
        val previews=map.getOutputSizes(SurfaceTexture::class.java)
        val previewSize = previews.filter { (if(video) abs(it.width*9-it.height*16)<20 else abs(it.width.toFloat()/it.height-previewAspect)<1f/60f) && it.width<=if(video && selected.fps>30) 1280 else 1920 }
            .maxByOrNull { it.width } ?: previews.minBy { abs(it.width-1280) }
        texture.setDefaultBufferSize(previewSize.width,previewSize.height)
        val af=chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES) ?: intArrayOf()
        val preferred=if (video) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        afMode=when {
            preferred in af -> preferred
            CaptureRequest.CONTROL_AF_MODE_AUTO in af -> CaptureRequest.CONTROL_AF_MODE_AUTO
            else -> CaptureRequest.CONTROL_AF_MODE_OFF
        }
        val rawSize=if (!video && chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)==true)
            map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width*it.height } else null
        val lower=if(logicalWide) mainRange!!.lower else wide?.second ?: 1f
        val upper=mainRange?.upper ?: 1f
        // The RAW stream belongs to default sensor mode, and cannot share a maximum-mode still.
        val useRaw=raw && rawSize!=null && jpegSize?.maxMode!=true

        val bands=chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES) ?: intArrayOf()
        val options=AntiBanding.entries.filter { it.code in bands }
        anti=prefs.antiBanding.resolve(options)
        val hasOis=chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            ?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON)==true
        // Camera2 EIS only as a direct-to-recorder fallback when OIS is not used.
        val nativeEis=video && !gpu && prefs.steady!=Steady.OFF && !(hasOis && ois) &&
            selected.height<=1080 && selected.fps<=30 &&
            chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                ?.contains(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON)==true
        info = CameraInfo(
            antiModes=options,hardwareSteady=nativeEis,
            softwareSteady=if(video && gpu) prefs.steady else Steady.OFF,
            wideActive=usingWide,wideMax=if(usingWide) minOf(.999f,zoomRange.upper*lensBase) else 1f,
            cameraId=id, photos=photos, photo=photo,
            videoOptions=profiles.keys.toList().ifEmpty { listOf(selected) }, videoSpec=selected,
            torchAvailable=chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)==true,
            videoFilters=video && gpu,
            zoomLevels = buildList {
                if (lower<1f) add(lower)
                add(1f); if (upper>=2f) add(2f)
            },
            zoomMin=lower, zoomMax=upper, separateWide=!logicalWide && wide!=null,
            afRegions=(chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0)>0,
            focusable=afMode!=CaptureRequest.CONTROL_AF_MODE_OFF && (chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f)>0,
            aeLock=chars.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE)==true,
            rawSupported=rawSize!=null, rawActive=useRaw,
            oisAvailable = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
                ?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true,
            evRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(0, 0),
            evStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0f,
            previewSize = previewSize,
            isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE) ?: Range(100, 1600),
            minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        )

        val camera = suspendCancellableCoroutine<CameraDevice> { c ->
            manager.openCamera(id, executor, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    if (c.isActive) c.resume(d) else d.close()
                }
                override fun onDisconnected(d: CameraDevice) {
                    d.close()
                    if (c.isActive) c.resumeWithException(IllegalStateException("Camera disconnected"))
                }
                override fun onError(d: CameraDevice, error: Int) {
                    d.close()
                    if (c.isActive) c.resumeWithException(IllegalStateException("Camera error $error"))
                    else this@BurstCameraController.onError("Camera error $error")
                }
            })
        }
        device = camera

        val surfaces = mutableListOf(surface)
        if (video) {
            val encoder=prepareRecorder().surface
            val target=if(gpu) {
                val gl=VideoPipe(selected,prefs.steady,onError)
                pipe=gl
                gl.prepare(encoder)
            } else encoder
            recordTarget=target
            surfaces+=target
        } else {
            checkNotNull(jpegSize)
            jpeg = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG,
                if(jpegSize.serial) 2 else 8)
            surfaces += jpeg!!.surface
            if (useRaw) {
                rawReader=ImageReader.newInstance(rawSize.width,rawSize.height, ImageFormat.RAW_SENSOR,2)
                surfaces += rawReader!!.surface
            }
        }

        val outputs=surfaces.map { target ->
            OutputConfiguration(target).apply {
                if(jpegSize?.maxMode==true && target===jpeg?.surface)
                    addSensorPixelModeUsed(CaptureRequest.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
            }
        }
        session = suspendCancellableCoroutine { c ->
            camera.createCaptureSession(SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR, outputs, executor,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(s: CameraCaptureSession) { if(c.isActive) c.resume(s) else s.close() }
                    override fun onConfigureFailed(s: CameraCaptureSession) {
                        s.close()
                        if(c.isActive) c.resumeWithException(IllegalStateException("Session configuration failed"))
                    }
                }))
        }
        builder = camera.createCaptureRequest(if (video) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW)
        builder.addTarget(surface)

        refreshPreview()
    }

    private fun applyCommon(b: CaptureRequest.Builder) {
        b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
        b.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom)
        anti?.let { b.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,it.code) }
        if (info.oisAvailable) b.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
            if (ois) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
            else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF)
        b.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,if(info.hardwareSteady)
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
        b.set(CaptureRequest.CONTROL_AF_MODE, if (tapAf && info.focusable &&
            chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.contains(CaptureRequest.CONTROL_AF_MODE_AUTO)==true)
            CaptureRequest.CONTROL_AF_MODE_AUTO else afMode)
        b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        if(videoMode) {
            targetFps?.let { b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,it) }
            if(info.torchAvailable) b.set(CaptureRequest.FLASH_MODE,
                if(torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
        }
        if(info.aeLock) b.set(CaptureRequest.CONTROL_AE_LOCK,locked)
        if(info.evStep>0) b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,info.evRange.clamp(ev))
        b.set(CaptureRequest.CONTROL_AF_REGIONS,null)
        b.set(CaptureRequest.CONTROL_AE_REGIONS,null)
        tapRegion?.let {
            val maximum=info.photoSpec?.maxMode==true &&
                b.get(CaptureRequest.SENSOR_PIXEL_MODE)==CaptureRequest.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION
            setRegions(b,if(maximum) mapRegion(it,true) else it)
        }
        pro?.let { p ->
            b.set(CaptureRequest.CONTROL_AWB_MODE, p.wb)
            if (p.focus >= 0) {
                b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                b.set(CaptureRequest.LENS_FOCUS_DISTANCE, p.focus)
            }
            if (p.iso > 0 || p.shutterNs > 0) {
                b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                b.set(CaptureRequest.SENSOR_SENSITIVITY,
                    if (p.iso > 0) p.iso else lastResult?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 200)
                b.set(CaptureRequest.SENSOR_EXPOSURE_TIME,
                    if (p.shutterNs > 0) p.shutterNs else lastResult?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 10_000_000L)
            }
        }
    }

    // The preview and compensation settling use the regular sensor coordinate space.
    private fun mapRegion(region:MeteringRectangle, toMaximum:Boolean):MeteringRectangle {
        if(info.photoSpec?.maxMode!=true) return region
        fun android.graphics.Rect.area()=SensorArea(left,top,right,bottom)
        val normal=chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)?.area() ?: return region
        val maximum=chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.area()
            ?: return region
        val box=region.rect.area()
        val r=if(toMaximum) normal.project(box,maximum) else maximum.project(box,normal)
        return MeteringRectangle(r.left,r.top,r.right-r.left,r.bottom-r.top,region.meteringWeight)
    }

    private fun setRegions(b: CaptureRequest.Builder, r: MeteringRectangle) {
        if ((chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF) ?: 0) > 0)
            b.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(r))
        if ((chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0) > 0)
            b.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(r))
    }

    private val previewCallback=object:CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(s:CameraCaptureSession, request:CaptureRequest, result:TotalCaptureResult) {
            if (s!=session) return
            val af=result.get(CaptureResult.CONTROL_AF_STATE)
            val old=lastResult?.get(CaptureResult.CONTROL_AF_STATE)
            lastResult=result
            if (old!=af) onAf(af==CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
                af==CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED)
        }
    }

    private fun refreshPreview() {
        val s = session ?: return
        runCatching {
            applyCommon(builder)
            s.setRepeatingRequest(builder.build(), previewCallback, handler)
        }.onFailure { onError(it.message ?: "Preview failed") }
    }

    fun setBanding(mode:AntiBanding) {
        anti=mode.resolve(info.antiModes)
        if(anti==null && ::builder.isInitialized) builder.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,null)
        refreshPreview()
    }

    fun update(newZoom: Float? = null, newEv: Int = ev, newOis: Boolean = ois, newPro: ProControls? = pro) {
        if (newZoom!=null) {
            val ratio=LensScale.digital(newZoom,lensBase,zoomRange.lower,zoomRange.upper)
            if(abs(ratio-zoom)>.045f || (ratio<1f)!=(zoom<1f)) pipe?.lensChanged()
            zoom=ratio
        }
        ev=newEv; ois=newOis; pro=newPro
        refreshPreview()
    }

    /** Coordinates in the full portrait preview, including selfie mirroring. */
    fun focusAt(nx:Float, ny:Float, lock:Boolean=false, tracking:Boolean=false, area:Float=.055f) {
        val s=session ?: return
        if(freeze || (pro?.focus ?: -1f)>=0f || (tracking && locked)) return
        val array=chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        val u=if(front) 1f-nx else nx
        val (sx,sy)=when(jpegOrientation()) {
            270 -> (1f-ny) to u
            90 -> ny to (1f-u)
            180 -> (1f-u) to (1f-ny)
            else -> u to ny
        }
        val ar=info.previewSize.width.toFloat()/info.previewSize.height
        val crop=Crop.center(array.width().toFloat()/array.height(),ar)
        val half=(array.height()*area.coerceIn(.025f,.15f)).toInt().coerceAtLeast(1)
        val x=(array.left+crop.x(sx)*array.width()).toInt().coerceIn(array.left+half,array.right-half)
        val y=(array.top+crop.y(sy)*array.height()).toInt().coerceIn(array.top+half,array.bottom-half)
        val prev=tapRegion?.rect
        if(tracking && prev!=null && !tapAf && abs(prev.centerX()-x)<half/3 && abs(prev.centerY()-y)<half/3) return
        tapRegion=MeteringRectangle(x-half,y-half,2*half,2*half,MeteringRectangle.METERING_WEIGHT_MAX)
        locked=lock
        tapAf=!tracking
        runCatching {
            applyCommon(builder)
            if (info.focusable && (!tracking || afMode==CaptureRequest.CONTROL_AF_MODE_AUTO)) {
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL)
                s.capture(builder.build(),previewCallback,handler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_START)
                s.capture(builder.build(),previewCallback,handler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
            }
            s.setRepeatingRequest(builder.build(),previewCallback,handler)
        }.onFailure { onError("Focus unavailable") }
    }

    fun clearFocus() {
        tapRegion=null; locked=false; tapAf=false
        if (session==null || freeze) return
        runCatching {
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL)
            session?.capture(builder.build(),previewCallback,handler)
            builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
        }
        refreshPreview()
    }

    private fun jpegOrientation() = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90

    suspend fun capture(settings: CameraSettings, mode: CaptureMode): CaptureOutput {
        val camera = checkNotNull(device) { "Camera not ready" }
        val s = checkNotNull(session) { "Camera not ready" }
        val reader = checkNotNull(jpeg) { "Still capture unavailable" }
        val photo=checkNotNull(info.photo)
        val spec=photo.source
        if(mode==CaptureMode.PORTRAIT) {
            // Wait briefly for the HAL to echo a newly selected zoom ratio
            // before sampling AF, AE and motion. Some devices omit this key.
            withTimeoutOrNull(250L) {
                while(true) {
                    val live=lastResult?.get(CaptureResult.CONTROL_ZOOM_RATIO) ?: break
                    if(abs(live-zoom)<.01f) break
                    delay(12)
                }
            }
        }
        val night=mode==CaptureMode.NIGHT
        val autoFlash=!night && settings.flash==FlashMode.AUTO &&
            (lastResult?.get(CaptureResult.CONTROL_AE_STATE)==CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED ||
             ((lastResult?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0)>800 && shadows>.35f))
        val useFlash = (settings.flash==FlashMode.ON || autoFlash) &&
            pro?.let { it.iso>0 || it.shutterNs>0 }!=true && chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)==true
        val sceneAtTap=if(settings.sceneDetection) scene else Scene.GENERAL
        val motionAtTap=moving
        val people=scene==Scene.PORTRAIT || scene==Scene.GROUP
        val previewClip=clippedFraction
        val previewShadows=shadows
        val previewSensor=lastResult?.reading()
        val regular=!useFlash && (mode==CaptureMode.PHOTO || mode==CaptureMode.PORTRAIT)
        val auto=regular && settings.hdr==HdrMode.AUTO
        val mayBracket=regular && settings.hdr!=HdrMode.OFF
        val multiple=mayBracket || mode==CaptureMode.NIGHT || (regular && (settings.ai || settings.cleanBeauty) && settings.stack)
        freeze=true
        val guide=if(rawReader!=null && settings.rawHdr && zoom==1f && !usingWide && mayBracket)
            RawGuide.create(chars,jpegOrientation()) else null
        val raw=rawReader?.takeIf { settings.raw || guide!=null }
        val data=CompletableDeferred<Image>()
        val result=CompletableDeferred<TotalCaptureResult>()
        val lens=chars
        val rotation=jpegOrientation()
        val sendTrigger=info.focusable && !tapAf && multiple && (pro?.focus ?: -1f)<0f
        val frames=try {
            if (useFlash) precapture(s, FlashMode.ON)
            if (sendTrigger) {
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_START)
                s.capture(builder.build(),previewCallback,handler)
                builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
                withTimeoutOrNull(240) {
                    do {
                        delay(16)
                        val state=lastResult?.get(CaptureResult.CONTROL_AF_STATE)
                    } while (state!=CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED &&
                        state!=CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED)
                }
            }
            val distance=lastResult?.get(CaptureResult.LENS_FOCUS_DISTANCE)
            var highlightRegion:MeteringRectangle?=null
            var matchedNight:NightExposure?=null
            fun request(index:Int,stops:Float,base:SensorReading?=null,compensate:Boolean=false): CaptureRequest =
                camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(reader.surface)
                    if(spec.maxMode)
                        set(CaptureRequest.SENSOR_PIXEL_MODE,CaptureRequest.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION)
                    applyCommon(this)
                    if (raw!=null && ((index==0 && settings.raw) || (stops<0f && guide!=null))) addTarget(raw.surface)
                    setTag(index)
                    set(CaptureRequest.JPEG_ORIENTATION,rotation)
                    set(CaptureRequest.JPEG_QUALITY,100.toByte())
                    if (multiple && chars.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE)==true)
                        set(CaptureRequest.CONTROL_AWB_LOCK,true)
                    if (multiple && distance!=null && info.minFocus>0 &&
                        chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.contains(
                        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)==true) {
                        set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_OFF)
                        set(CaptureRequest.LENS_FOCUS_DISTANCE,distance.coerceIn(0f,info.minFocus))
                    }
                    if (useFlash) set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
                    else if (stops!=0f) {
                        if(info.aeLock) set(CaptureRequest.CONTROL_AE_LOCK,false)
                        bracket(this,stops,base,compensate)
                        if(stops<0f && get(CaptureRequest.CONTROL_AE_MODE)!=CaptureRequest.CONTROL_AE_MODE_OFF)
                            highlightRegion?.let { set(CaptureRequest.CONTROL_AE_REGIONS,arrayOf(mapRegion(it,true))) }
                    } else if(night && index>0 && matchedNight!=null) {
                        val exposure=checkNotNull(matchedNight)
                        if(info.aeLock) set(CaptureRequest.CONTROL_AE_LOCK,false)
                        set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_OFF)
                        set(CaptureRequest.SENSOR_EXPOSURE_TIME,exposure.nanos)
                        set(CaptureRequest.SENSOR_SENSITIVITY,exposure.iso)
                        val range=lens.get(CameraCharacteristics.CONTROL_POST_RAW_SENSITIVITY_BOOST_RANGE)
                        if(range!=null && base!=null && range.contains(base.boost) &&
                            lens.availableCaptureRequestKeys.contains(CaptureRequest.CONTROL_POST_RAW_SENSITIVITY_BOOST))
                            set(CaptureRequest.CONTROL_POST_RAW_SENSITIVITY_BOOST,base.boost)
                    } else if(multiple && info.aeLock) set(CaptureRequest.CONTROL_AE_LOCK,true)
                }.build()
            raw?.setOnImageAvailableListener({ r ->
                val img=runCatching { r.acquireNextImage() }.getOrNull()
                if(img!=null) {
                    if(settings.raw && data.complete(img)) return@setOnImageAvailableListener
                    img.use { guide?.store(it) }
                }
            },guide?.handler ?: handler)
            // A vendor rejecting the bracket must not discard the original.
            val bytes=withTimeout(if(spec.serial) 24_000L else 12_000L) { firstJpeg(s,reader,request(0,0f),result) }
            val (uri,base)=withContext(Dispatchers.IO+NonCancellable) { ShotStore.first(context,bytes) }
            onOriginal(uri)
            val generation=withContext(Dispatchers.IO) { MediaSaver.generation(context,uri) ?: -1L }
            val files=mutableListOf(base)
            val dir=checkNotNull(base.parentFile)
            guide?.dir=dir
            val reference=withTimeoutOrNull(500) { result.await() }?.reading()
            val sample=if(mayBracket || night) withContext(Dispatchers.Default) { meter(bytes) } else null
            val clipped=sample?.bright ?: previewClip
            val dark=sample?.dark ?: previewShadows
            val resolved=if(auto) settings.copy(hdr=ExposureMeter.autoLevel(clipped,dark,sceneAtTap,
                settings.underExposure!=UnderExposure.AUTO)) else settings
            val plan=when {
                useFlash || mode==CaptureMode.PRO -> listOf(0f)
                night -> NightPlan.exposures(settings.nightProfile,dark,clipped,
                    reference?.iso ?: previewSensor?.iso ?: 100,motionAtTap,people,settings.nightLights)
                else -> ShotPlan.exposures(resolved,clipped,dark,motionAtTap,sceneAtTap,
                    reference?.iso ?: previewSensor?.iso ?: 100)
            }
            if(night && plan.size>1) {
                onNightProgress(1,plan.size)
                val range=lens.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                if(reference!=null && range!=null && lens.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)==true) {
                    matchedNight=NightPlan.matched(reference,settings.nightProfile,motionAtTap,people,
                        range.lower,range.upper,info.isoRange.lower,info.isoRange.upper)
                }
            }
            val stops=mutableListOf(0f)
            var measuredShort:Float?=null
            var interrupted=false
            var received=0
            var shortCount=0
            if(plan.size>1 && dir.usableSpace>96L*1024*1024) {
                try {
                    val ok=withTimeoutOrNull(7_000L+(if(spec.serial) 5000L else 1600L)*plan.size) {
                        val baseSensor=reference ?: previewSensor
                        val probeIndex=plan.indexOfFirst { it<0f }
                        val pending=plan.indices.drop(1).toMutableList()
                        var probe:LightSample?=null
                        var compensate=false
                        var previousCompensation=ev
                        suspend fun collect(indices:List<Int>) {
                            if(indices.isEmpty()) return
                            val requested=indices.associateWith { i ->
                                ExposureMeter.refineDeepStop(sample,probe,plan[i])
                            }
                            val requests=indices.map { i -> request(i,requested.getValue(i),baseSensor,compensate) }
                            extras(s,reader,requests,previousCompensation) { image,stamp,r,metadata ->
                                received++
                                if(night) onNightProgress(received+1,plan.size)
                                val index=r.tag as Int
                                val wanted=requested.getValue(index)
                                val measured=metadata?.reading()?.relativeTo(reference)
                                val manual=r.get(CaptureRequest.CONTROL_AE_MODE)==CaptureRequest.CONTROL_AE_MODE_OFF
                                if(!manual) previousCompensation=r.get(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION) ?: ev
                                val fallback=if(manual) wanted else
                                    ((r.get(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION) ?: ev)-ev)*info.evStep
                                val group=ExposureMeter.group(wanted,measured,fallback)
                                if(wanted<0f) shortCount++
                                if(index==probeIndex) {
                                    probe=withContext(Dispatchers.Default) { meter(image) }
                                    // Some devices advertise manual controls but return unchanged frames.
                                    // The compensation path settles AE before the next still.
                                    compensate=manual && info.evStep>0f && info.evRange.lower<ev &&
                                        (group==null || (measured==null && sample!=null && sample.white>.01f &&
                                            (probe?.white ?: 0f)>sample.white*.93f))
                                    if(!night && (!manual || compensate) && settings.underExposure==UnderExposure.AUTO &&
                                        !motionAtTap && resolved.hdr in listOf(HdrMode.EXTREME,HdrMode.HIGH)) {
                                        highlightRegion=probe?.hotspot?.let { brightRegion(it) }
                                    }
                                }
                                if(group!=null) {
                                    withContext(Dispatchers.IO) {
                                        check(dir.usableSpace>image.size+64L*1024*1024)
                                        if(guide!=null && group<0f)
                                            File(dir,"${files.size}.stamp").writeText(stamp.toString())
                                        files.add(ShotStore.write(dir,files.size,image))
                                        stops.add(group)
                                    }
                                    if(group<0f && measured!=null) measuredShort=minOf(measuredShort ?: 0f,measured)
                                }
                            }
                        }
                        // Acquire normal Night frames first. Rejection of optional lamp
                        // exposures must never discard the denoising stack.
                        if(night) {
                            val normal=pending.filter { plan[it]==0f }
                            pending.removeAll(normal.toSet())
                            collect(normal.take(2))
                            // A phone can silently ignore manual exposure or post-RAW boost.
                            // Fall back to a locked reference stream for the remaining frames.
                            if(files.size==1) matchedNight=null
                            collect(normal.drop(2))
                        }
                        if(probeIndex>0) {
                            pending.remove(probeIndex)
                            collect(listOf(probeIndex))
                        }
                        collect(pending)
                        true
                    }
                    interrupted=ok!=true
                } catch(cancel:CancellationException) { throw cancel }
                  catch(e:Exception) { interrupted=true }
                if(interrupted) runCatching { s.abortCaptures() }
            }
            if(received<plan.size-1) onError("Original saved • partial burst")
            else if(plan.any { it<0f } && stops.none { it<0f })
                onError("Original saved • camera did not lower exposure")
            val processing=photo.processing(resolved).forLens(front)
            val shots=CaptureOutput(uri,files,stops.toFloatArray(),interrupted,generation,processing,measuredShort,photo)
            guide?.finish(shortCount)
            if (raw!=null && settings.raw) {
                val saved=try { withTimeoutOrNull(4000) {
                    val image=data.await()
                    image.use {
                        val meta=result.await()
                        check(meta.get(CaptureResult.SENSOR_TIMESTAMP)==image.timestamp)
                        withContext(Dispatchers.IO) {
                            val uri=MediaSaver.create(context,MediaSaver.name("dng"),"image/x-adobe-dng")
                            try {
                                DngCreator(lens,meta).use { dng ->
                                    dng.setOrientation(when(rotation){90->6; 270->8; 180->3; else->1})
                                    context.contentResolver.openOutputStream(uri)!!.use { dng.writeImage(it,image) }
                                }
                                MediaSaver.publish(context,uri)
                                true
                            } catch (e:Exception) {
                                context.contentResolver.delete(uri,null,null)
                                false
                            }
                        }
                    }
                }
                } catch (e:CancellationException) { throw e }
                  catch (e:Exception) { false }
                if(saved!=true) onError("RAW unavailable • JPEG kept")
            }
            shots
        } finally {
            runCatching { raw?.setOnImageAvailableListener(null,null) }
            guide?.close()
            data.cancel()
            if (data.isCompleted && !data.isCancelled) runCatching { data.await().close() }
            runCatching { reader.setOnImageAvailableListener(null,null) }
            freeze=false
            if (session==s) {
                if(sendTrigger) runCatching {
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_CANCEL)
                    s.capture(builder.build(),previewCallback,handler)
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER,CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
                }
                refreshPreview()
            }
        }
        return frames
    }

    private suspend fun precapture(s: CameraCaptureSession, flash: FlashMode) {
        builder.set(CaptureRequest.CONTROL_AE_MODE,
            if (flash == FlashMode.ON) CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH
            else CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH)
        s.setRepeatingRequest(builder.build(), previewCallback, handler)
        builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER_START)
        s.capture(builder.build(), previewCallback, handler)
        builder.set(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER, CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER_IDLE)
        delay(200)
        withTimeoutOrNull(1500) {
            while (lastResult?.get(CaptureResult.CONTROL_AE_STATE) == CaptureResult.CONTROL_AE_STATE_PRECAPTURE) delay(50)
        }
    }

    private fun CaptureResult.reading():SensorReading? {
        val time=get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: return null
        val iso=get(CaptureResult.SENSOR_SENSITIVITY) ?: return null
        if(time<=0 || iso<=0) return null
        return SensorReading(time,iso,get(CaptureResult.CONTROL_POST_RAW_SENSITIVITY_BOOST)?.takeIf { it>0 } ?: 100)
    }

    private fun meter(jpeg:ByteArray):LightSample? = try {
        val opts=BitmapFactory.Options().apply { inSampleSize=16 }
        BitmapFactory.decodeByteArray(jpeg,0,jpeg.size,opts)?.let { bmp ->
            try {
                val pixels=IntArray(bmp.width*bmp.height)
                bmp.getPixels(pixels,0,bmp.width,0,0,bmp.width,bmp.height)
                LightSample.measure(pixels,bmp.width,jpegOrientation())
            } finally { bmp.recycle() }
        }
    } catch (_:RuntimeException) { null }

    // Only meter a remaining blown highlight for short AE stills. Never change
    // the original exposure, the focus region or the user's preview settings.
    private fun brightRegion(point:Pair<Float,Float>):MeteringRectangle? {
        if((chars.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE) ?: 0)<1) return null
        val rect=chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return null
        val reader=jpeg ?: return null
        val crop=Crop.center(rect.width().toFloat()/rect.height(),reader.width.toFloat()/reader.height)
        val half=(minOf(rect.width(),rect.height())*.07f).roundToInt().coerceAtLeast(1)
        val x=(rect.left+crop.x(point.first)*rect.width()).roundToInt().coerceIn(rect.left+half,rect.right-half)
        val y=(rect.top+crop.y(point.second)*rect.height()).roundToInt().coerceIn(rect.top+half,rect.bottom-half)
        return MeteringRectangle(x-half,y-half,2*half,2*half,MeteringRectangle.METERING_WEIGHT_MAX)
    }

    private fun bracket(b:CaptureRequest.Builder,stops:Float,base:SensorReading?,compensate:Boolean) {
        val time=base?.nanos
        val iso=base?.iso
        val manual = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true
        val minTime = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.lower ?: 100_000L
        if (!compensate && manual && time != null && iso != null) {
            val wanted = (time * 2.0.pow(stops.toDouble())).toLong()
            val maxTime=chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.upper ?: 125000000L
            val used=wanted.coerceIn(minTime, minOf(maxTime,maxOf(time,66000000L)))
            val remaining = used.toDouble() / wanted.coerceAtLeast(1)
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, used)
            b.set(CaptureRequest.SENSOR_SENSITIVITY, info.isoRange.clamp((iso / remaining).toInt()))
        } else if (info.evStep > 0f) {
            // Fallback for sensors without manual control: AE compensation (less exact in a burst).
            b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,
                (ev + (stops / info.evStep).roundToInt()).coerceIn(info.evRange.lower, info.evRange.upper))
        }
    }

    private suspend fun firstJpeg(s:CameraCaptureSession, reader:ImageReader, request:CaptureRequest,
                                  meta:CompletableDeferred<TotalCaptureResult>):ByteArray {
        val first=CompletableDeferred<ByteArray>()
        while(true) (reader.acquireNextImage() ?: break).close()
        reader.setOnImageAvailableListener({ r ->
            try {
                r.acquireNextImage()?.use { image ->
                    val b=image.planes[0].buffer
                    first.complete(ByteArray(b.remaining()).also { b.get(it) })
                }
            } catch(e:Exception) { first.completeExceptionally(e) }
        },handler)
        s.capture(request,object:CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s:CameraCaptureSession,r:CaptureRequest,result:TotalCaptureResult) {
                meta.complete(result)
            }
            override fun onCaptureSequenceAborted(s:CameraCaptureSession,id:Int) {
                first.completeExceptionally(IllegalStateException("Capture interrupted"))
            }
            override fun onCaptureFailed(s:CameraCaptureSession,r:CaptureRequest,f:CaptureFailure) {
                if(!f.wasImageCaptured()) first.completeExceptionally(IllegalStateException("No camera frame"))
            }
        },handler)
        return first.await()
    }

    // On cameras with compensation only, changing the requested EV in a single
    // still burst can deliver several copies of the original AE state. Wait
    // for the camera to acknowledge the new value on the preview stream.
    private suspend fun settleExposure(s:CameraCaptureSession, compensation:Int, region:MeteringRectangle?) {
        val settled=CompletableDeferred<Unit>()
        val target=checkNotNull(device).createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(checkNotNull(preview))
            applyCommon(this)
            if(info.aeLock) set(CaptureRequest.CONTROL_AE_LOCK,false)
            if(info.evStep>0f) set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,compensation)
            if(region!=null) set(CaptureRequest.CONTROL_AE_REGIONS,arrayOf(region))
            if(chars.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE)==true)
                set(CaptureRequest.CONTROL_AWB_LOCK,true)
        }.build()
        s.setRepeatingRequest(target,object:CameraCaptureSession.CaptureCallback() {
            private var count=0
            override fun onCaptureCompleted(s:CameraCaptureSession,r:CaptureRequest,result:TotalCaptureResult) {
                if(info.evStep>0f && result.get(CaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION)!=compensation) return
                count++
                val state=result.get(CaptureResult.CONTROL_AE_STATE)
                if(count>=3 && (state==CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                            state==CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED || count>=8)) settled.complete(Unit)
            }
        },handler)
        withTimeoutOrNull(700) { settled.await() }
    }

    /** Buffer at most three requests at a time. Never advance to the next
     * group after a missing frame or write failure. */
    private suspend fun extras(s:CameraCaptureSession,reader:ImageReader,requests:List<CaptureRequest>,previousCompensation:Int,
                               save:suspend (ByteArray,Long,CaptureRequest,TotalCaptureResult?)->Unit) {
        val limit=if(info.photoSpec?.serial==true) 1 else 3
        val channel=kotlinx.coroutines.channels.Channel<Pair<Long,ByteArray>>(limit+1)
        val stamps=requests.associate { it.tag to CompletableDeferred<TotalCaptureResult>() }
        reader.setOnImageAvailableListener({ r ->
            try {
                r.acquireNextImage()?.use { img ->
                    val b=img.planes[0].buffer
                    val jpeg=ByteArray(b.remaining()).also { b.get(it) }
                    if(channel.trySend(img.timestamp to jpeg).isFailure)
                        channel.close(IllegalStateException("Storage busy"))
                }
            } catch(e:Exception) { channel.close(e) }
        },handler)
        val cb=object:CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s:CameraCaptureSession,r:CaptureRequest,result:TotalCaptureResult) {
                stamps[r.tag]?.complete(result)
            }
            override fun onCaptureSequenceAborted(s:CameraCaptureSession,id:Int) {
                channel.close(IllegalStateException("Interrupted burst"))
            }
            override fun onCaptureFailed(s:CameraCaptureSession,r:CaptureRequest,f:CaptureFailure) {
                channel.close(IllegalStateException("Incomplete burst"))
            }
        }
        try {
            fun ae(r:CaptureRequest):Int? =
                if(r.get(CaptureRequest.CONTROL_AE_MODE)==CaptureRequest.CONTROL_AE_MODE_OFF) null
                else r.get(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION) ?: 0
            fun region(r:CaptureRequest)=r.get(CaptureRequest.CONTROL_AE_REGIONS)?.firstOrNull()?.let { mapRegion(it,false) }
            var lastRegion=tapRegion
            var cursor=0
            var lastCompensation=previousCompensation
            while(cursor<requests.size) {
                val start=cursor
                val target=ae(requests[start])
                val area=region(requests[start])
                do { cursor++ } while(cursor<requests.size && cursor-start<limit &&
                    ae(requests[cursor])==target && region(requests[cursor])==area)
                val group=requests.subList(start,cursor)
                if(target!=null && (target!=lastCompensation || lastRegion!=area)) {
                    settleExposure(s,target,area)
                    lastRegion=area
                    lastCompensation=target
                }
                s.captureBurst(group,cb,handler)
                val images=LinkedHashMap<Long,ByteArray>()
                repeat(group.size) {
                    val (stamp,data)=channel.receive()
                    images[stamp]=data
                }
                check(images.size==group.size)
                val results=group.map { stamps.getValue(it.tag).await() }
                val times=results.map { it.get(CaptureResult.SENSOR_TIMESTAMP) ?: -1L }
                val matched=times.all { images.containsKey(it) } && times.distinct().size==group.size
                val ordered=if(matched) times else images.keys.sorted()
                ordered.forEachIndexed { i,stamp ->
                    save(images.getValue(stamp),stamp,group[i],if(matched) results[i] else null)
                }
            }
        } finally { channel.cancel() }
    }

    // ---- Video ----

    private var videoFile:File?=null
    private var videoStarted=false

    fun setTorch(enabled:Boolean) {
        torch=enabled && info.torchAvailable && videoMode
        refreshPreview()
    }
    fun setVideoLook(look:Look,amount:Int) { pipe?.look(look,amount) }


    private fun prepareRecorder(): MediaRecorder = MediaRecorder(context).apply {
        recorder=this
        videoFile=File(context.cacheDir,MediaSaver.name("mp4"))
        setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
        setVideoSource(MediaRecorder.VideoSource.SURFACE)
        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        setOutputFile(checkNotNull(videoFile).absolutePath)
        setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        val spec=info.videoSpec
        setVideoSize(spec.width,spec.height)
        setVideoFrameRate(spec.fps)
        setVideoEncodingBitRate(spec.bitrate)
        setAudioEncodingBitRate(128_000)
        setAudioSamplingRate(48_000)
        setOrientationHint(jpegOrientation())
        prepare()
    }

    fun startRecording() {
        val r = checkNotNull(recorder) { "Recorder not ready" }
        builder.addTarget(checkNotNull(recordTarget))
        applyCommon(builder)
        r.start()
        videoStarted=true
        pipe?.start()
        checkNotNull(session).setRepeatingRequest(builder.build(),previewCallback,handler)
    }

    /** The caller must reopen the camera afterwards to get a fresh recorder. */
    suspend fun stopRecording(): Uri? {
        val r = recorder ?: return null
        runCatching { session?.stopRepeating() }
        val file=checkNotNull(videoFile)
        pipe?.stop()
        val ok=withContext(Dispatchers.IO) { runCatching { r.stop() }.isSuccess }
        if (!ok) return null
        return withContext(Dispatchers.IO) {
            val uri = MediaSaver.create(context, MediaSaver.name("mp4"), "video/mp4", video = true)
            try {
                check(file.length()>0)
                context.contentResolver.openOutputStream(uri)!!.use { out ->
                    file.inputStream().use { check(it.copyTo(out)==file.length()) }
                }
                MediaSaver.publish(context,uri)
                file.delete()
                uri
            } catch(e:Exception) {
                runCatching { context.contentResolver.delete(uri,null,null) }
                throw e
            }
        }
    }

    fun close() {
        runCatching { session?.close() }
        runCatching { device?.close() }
        pipe?.close()
        pipe=null
        recordTarget=null
        torch=false
        runCatching { recorder?.release() }
        videoFile?.let { if(!videoStarted || it.length()==0L) it.delete() }
        videoFile=null
        videoStarted=false
        jpeg?.close(); rawReader?.close(); preview?.release(); preview=null
        session = null; device = null; recorder = null; jpeg = null; rawReader = null
        tapRegion=null; lastResult=null; locked=false; tapAf=false; freeze=false
    }

    fun release() {
        close()
        thread.quitSafely()
    }
}
