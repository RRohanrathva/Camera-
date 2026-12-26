package com.hdrcam.app

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import android.graphics.SurfaceTexture
import com.hdrcam.app.camera.*
import kotlin.math.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.hdrcam.app.data.*
import com.hdrcam.app.processor.ImageProcessorWorker
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CameraViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SettingsStore(app)
    val controller = BurstCameraController(app)
    private val cameraLock = Mutex()
    private var surface: SurfaceTexture? = null

    private val live=MutableStateFlow(CameraSettings())
    val settings=live.asStateFlow()
    private var changed=false
    fun adjust(transform:(CameraSettings)->CameraSettings) {
        changed=true
        live.value=transform(live.value)
        if(mode==CaptureMode.VIDEO) controller.setVideoLook(live.value.videoLook,live.value.videoAmount)
    }
    fun commit() {
        val newSettings=live.value
        viewModelScope.launch { store.update { newSettings } }
    }

    var count by mutableStateOf(0); private set
    var ready by mutableStateOf(false); private set
    var focused by mutableStateOf(false); private set
    var target by mutableStateOf<FocusTarget?>(null); private set
    var tapped by mutableStateOf<FocusTarget?>(null); private set
    var locked by mutableStateOf(false); private set
    var screenRatio=.47f
    private var restartJob:Job?=null
    private var tapJob:Job?=null
    private var zoomJob:Job?=null
    private var zoomTarget=1f
    private var paused=false
    private var timerJob:Job?=null
    private var lastAf=0L
    private var missed=0
    private var lastWork:java.util.UUID?=null
    var selection by mutableStateOf<Pair<Float,Float>?>(null)
    var touchVersion by mutableStateOf(0)
    val stage: StateFlow<String?> = WorkManager.getInstance(app)
        .getWorkInfosByTagFlow(ImageProcessorWorker.WORK_TAG)
        .map { list ->
            val pending=list.count { !it.state.isFinished }
            val finished=list.firstOrNull { it.id==lastWork && it.state.isFinished }
            if(finished!=null) {
                lastWork=null
                finished.outputData.getString("uri")?.let { lastUri=Uri.parse(it) }
                finished.outputData.getString("warning")?.takeIf { it.isNotBlank() }?.let { message=it }
                refreshThumbnail()
            }
            count=pending
            list.firstOrNull { it.state == WorkInfo.State.RUNNING }
                ?.progress?.getString(ImageProcessorWorker.KEY_STAGE)
                ?: if (list.any { !it.state.isFinished }) "Processing" else null
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    var mode by mutableStateOf(CaptureMode.PHOTO); private set
    var front by mutableStateOf(false); private set
    var zoom by mutableStateOf(1f); private set
    var ev by mutableStateOf(0); private set
    var pro by mutableStateOf(ProControls()); private set
    var info by mutableStateOf(CameraInfo()); private set
    var busy by mutableStateOf(false); private set
    var torch by mutableStateOf(false); private set
    private var savingVideo=false
    var recording by mutableStateOf(false); private set
    var countdown by mutableStateOf(0); private set
    var nightProgress by mutableStateOf<Pair<Int,Int>?>(null); private set
    var sceneMoving by mutableStateOf(false); private set
    var portraitReady by mutableStateOf(false); private set
    var histogram by mutableStateOf(IntArray(64)); private set
    var lastUri by mutableStateOf<Uri?>(null); private set
    var thumbnail by mutableStateOf<Bitmap?>(null); private set
    var message by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch {
            val saved=store.settings.first()
            if (!changed) live.value=saved
        }
        viewModelScope.launch {
            val recovered=withContext(Dispatchers.IO) { ShotStore.recover(app) }
            if(recovered>0) { message="Recovered $recovered photo(s)"; refreshThumbnail() }
        }
        controller.onNightProgress = { current,total -> nightProgress=current to total }
        controller.onOriginal = { uri ->
            lastWork=null
            lastUri=uri
            refreshThumbnail()
        }
        controller.onAf = { ok -> viewModelScope.launch { focused=ok } }
        controller.onError = { text -> viewModelScope.launch { message = text } }
        // Refresh the thumbnail when processing ends.
        viewModelScope.launch { stage.collect { if (it == null) refreshThumbnail() } }
    }

    fun edit(transform:(CameraSettings)->CameraSettings) {
        val old=settings.value
        adjust(transform)
        val value=settings.value
        commit()
        if(value.antiBanding!=old.antiBanding && ready) controller.setBanding(value.antiBanding)
        if(mode==CaptureMode.VIDEO && !recording && !busy &&
            (value.steady!=old.steady || value.oisPriority!=old.oisPriority)) restart()
        else if(value.oisPriority!=old.oisPriority && ready) controller.update(newOis=value.oisPriority)
        if((value.raw!=old.raw || value.rawHdr!=old.rawHdr) && !busy && mode!=CaptureMode.VIDEO) restart()
        if(value.faceAf!=old.faceAf || value.tracking!=old.tracking || value.eyeAf!=old.eyeAf) resetFocus()
    }

    fun toggleTorch() {
        if(mode!=CaptureMode.VIDEO || !ready || !info.torchAvailable) return
        torch=!torch
        controller.setTorch(torch)
    }

    fun configurePhoto(preset:PhotoPreset) {
        if(mode==CaptureMode.VIDEO || busy || recording || !ready) return
        val lens=info.cameraId
        val selected=info.photos?.get(preset) ?: return
        if(settings.value.photoSizes[lens]==preset.key && selected==info.photo) return
        edit { it.copy(photoSizes=it.photoSizes+(lens to preset.key)) }
        if(selected!=info.photo) restart()
    }

    fun configureVideo(spec:VideoSpec) {
        if(mode!=CaptureMode.VIDEO || recording || busy || !ready) return
        val chosen=VideoSpec.choose(info.videoOptions,spec)
        if(chosen==info.videoSpec) return
        edit { it.copy(videoHeight=chosen.height,videoFps=chosen.fps) }
        restart()
    }

    fun onSurface(s: SurfaceTexture?) {
        surface = s
        if (s == null) {
            ready=false; restartJob?.cancel()
            if (recording) stopVideo(reopen = false) else if(!savingVideo) controller.close()
        } else restart()
    }

    fun resume() { paused=false; if(!ready) restart() }

    fun onPause() {
        if(countdown>0) timerJob?.cancel()
        torch=false
        paused=true; ready=false; restartJob?.cancel(); zoomJob?.cancel()
        if (recording) stopVideo(reopen = false) else if(!savingVideo) controller.close()
    }

    private suspend fun openPhoto(surface:SurfaceTexture, pref:CameraSettings) {
        val raw=pref.raw || pref.rawHdr
        suspend fun open(rejected:PhotoSpec?=null) {
            try {
                controller.open(surface,front,zoom,false,raw,rejected=rejected,prefs=pref)
            } catch(cancel:CancellationException) { throw cancel }
              catch(error:Exception) {
                if(!raw || !controller.info.rawActive) throw error
                controller.open(surface,front,zoom,false,false,rejected=rejected,prefs=pref)
            }
        }

        try {
            open()
        } catch(cancel:CancellationException) { throw cancel }
          catch(error:Exception) {
            // Retry once without the rejected stream. The picker must describe
            // the replacement session, including any remaining downsample paths.
            val failed=controller.info.photo ?: throw error
            if(failed.preset==null) throw error
            open(failed.source)
        }
        val active=controller.info
        val lens=active.cameraId
        if(lens in pref.photoSizes && pref.photoSizes[lens]!=active.photo?.preset?.key) {
            edit { it.copy(photoSizes=it.photoSizes-lens) }
            message="Size unavailable • using " + (active.photo?.preset?.label ?: "lens resolution")
        } else if(raw && !active.rawActive) {
            message="RAW unavailable • using JPEG"
        }
    }

    fun restart() {
        val s = surface?.takeIf { !it.isReleased } ?: return
        if(paused || savingVideo) return
        ready=false
        restartJob?.cancel()
        restartJob=viewModelScope.launch {
            cameraLock.withLock {
                try {
                    val pref=if(changed) live.value else store.settings.first()
                    val video=mode==CaptureMode.VIDEO
                    val wanted=VideoSpec(pref.videoHeight,pref.videoFps)
                    if(!video) openPhoto(s,pref)
                    else try { controller.open(s,front,zoom,true,false,wanted,prefs=pref) }
                    catch (cancel:CancellationException) { throw cancel }
                    catch (err:Exception) {
                        try { controller.open(s,front,zoom,true,false,wanted,false,prefs=pref) }
                        catch(cancel:CancellationException) { throw cancel }
                        catch(e:Exception) { controller.open(s,front,zoom,true,false,VideoSpec(),false,prefs=pref) }
                        message=when {
                            controller.info.hardwareSteady -> "Standard camera EIS • no filters"
                            pref.steady!=Steady.OFF -> "EIS and filters unavailable on this profile"
                            else -> "Original video only"
                        }
                    }
                    torch=video && torch && controller.info.torchAvailable
                    if(video) {
                        controller.setTorch(torch)
                        controller.setVideoLook(pref.videoLook,pref.videoAmount)
                        if(controller.info.videoSpec!=wanted) message="Using ${controller.info.videoSpec.label} at ${controller.info.videoSpec.fps} fps"
                    }
                    ready=true
                    focused=false
                    resetFocus()
                    info = controller.info
                    zoom=zoom.coerceIn(info.zoomMin,if(info.wideActive) info.wideMax else info.zoomMax)
                    ev = 0
                    controller.update(newZoom=zoom,newEv = 0, newOis = settings.value.oisPriority,
                        newPro = pro.takeIf { mode == CaptureMode.PRO })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if(zoom<1f && !front) {
                        zoomJob?.cancel()
                        zoom=1f
                        message="Wide lens unavailable • returning to 1×"
                        viewModelScope.launch { yield(); restart() }
                    } else message = e.message ?: "Camera could not open"
                }
            }
        }
    }

    fun selectMode(m: CaptureMode) {
        if (recording || busy || m == mode) return
        val videoChanged = (m == CaptureMode.VIDEO) != (mode == CaptureMode.VIDEO)
        torch=false
        portraitReady=false
        if(mode==CaptureMode.PORTRAIT || m==CaptureMode.PORTRAIT) resetFocus()
        mode = m
        if (videoChanged) restart() else controller.update(newPro = pro.takeIf { m == CaptureMode.PRO })
    }

    fun selectZoom(z:Float) {
        zoomJob?.cancel()
        val from=zoom
        val end=z.coerceIn(info.zoomMin,info.zoomMax)
        zoomTarget=end
        zoomJob=viewModelScope.launch {
            for (n in 1..14) {
                val t=1f-(1f-n/14f).pow(3)
                zoomTo(from*(end/from).pow(t))
                delay(16)
            }
            zoomTo(end)
        }
    }
    fun dragZoom(value:Float) { zoomJob?.cancel(); zoomTo(value) }
    private fun zoomTo(value:Float) {
        if (busy) return
        val fixed=recording && info.separateWide
        val z=value.coerceIn(if(fixed && !info.wideActive) 1f else info.zoomMin,
            if(fixed && info.wideActive) info.wideMax else info.zoomMax)
        val swap=info.separateWide && (z<1f)!=(zoom<1f)
        if(swap && recording) return
        if(mode==CaptureMode.PORTRAIT && abs(z-zoom)>.005f) {
            portraitReady=false
            if(!locked && (selection!=null || tapped!=null)) resetFocus()
        }
        zoom=z
        if (swap) restart() else if(ready) controller.update(newZoom=z)
    }

    fun resetFocus() {
        tapJob?.cancel()
        tapped=null; locked=false; selection=null; touchVersion++
        target=null; missed=0
        controller.clearFocus()
    }
    fun tap(x:Float,y:Float,hold:Boolean=false,follow:Boolean=false) {
        if (!ready || busy) return
        resetFocus()
        if(follow && settings.value.tracking) {
            selection=x to y
            return
        }
        locked=hold
        tapped=FocusTarget(x,y,.18f,.135f,when {
            hold && info.aeLock && info.focusable -> "AE/AF LOCK"
            hold && info.aeLock -> "AE LOCK"
            hold && info.focusable -> "AF LOCK"
            info.focusable -> "Focus"
            else -> "Exposure"
        })
        controller.focusAt(x,y,hold)
        if(!hold && mode!=CaptureMode.PORTRAIT) tapJob=viewModelScope.launch { delay(3500); resetFocus() }
    }
    fun analysis(a:Analysis) {
        if(!ready) return
        if(settings.value.histogram) histogram=a.histogram
        controller.clippedFraction=a.clipped
        controller.shadows=a.shadows
        controller.moving=a.moving
        controller.scene=a.scene
        sceneMoving=a.moving
        portraitReady=mode==CaptureMode.PORTRAIT && a.hasPortrait
        if((busy && countdown==0) || tapped!=null || mode==CaptureMode.PRO && pro.focus>=0f) return
        val next=a.target
        if (next==null) {
            if(++missed>=3 && target!=null) { target=null; controller.clearFocus() }
            return
        }
        missed=0
        target=next
        val now=android.os.SystemClock.elapsedRealtime()
        if(now-lastAf>=110 && info.afRegions && info.focusable) {
            controller.focusAt(next.x,next.y,tracking=true,area=(next.width*.44f).coerceIn(.032f,.1f))
            lastAf=now
        }
    }

    fun setExposure(value: Int) { ev = value; controller.update(newEv = value) }
    fun setProControls(p: ProControls) { pro = p; controller.update(newPro = p) }

    fun flip() {
        if (recording || busy) return
        torch=false
        zoomJob?.cancel()
        front = !front
        zoom = 1f
        restart()
    }

    fun shutter() {
        if(busy) return
        if (!ready) { if(restartJob?.isActive!=true) restart(); return }
        if (mode == CaptureMode.VIDEO) {
            if (recording) stopVideo(reopen = true)
            else runCatching { lastWork=null; controller.startRecording(); recording = true }
                .onFailure { message = "Recording failed: ${it.message}"; restart() }
            return
        }
        if(zoomJob?.isActive==true) {
            zoomJob?.cancel()
            // A fast shutter tap after selecting 2× should capture the chosen
            // ratio instead of freezing the animation at an intermediate step.
            zoomTo(zoomTarget)
            if(!ready) return
        }
        busy = true
        timerJob=viewModelScope.launch {
            try {
                for (i in settings.value.timer.seconds downTo 1) { countdown = i; delay(1000) }
                countdown = 0
                val snapshot = settings.value
                val shotMode = mode
                val ratio=snapshot.ratio.portrait(screenRatio)
                // Snapshot the user's choice before the burst, even if processing queues up.
                val tracked=selection?.let { selected -> target?.let { it.x to it.y } ?: selected }
                val focus=tapped?.let { it.x to it.y } ?: tracked
                val spec=info.photoSpec
                val aim=if(shotMode==CaptureMode.PORTRAIT && spec!=null && focus!=null)
                    PortraitPoint.fromPreview(focus.first,focus.second,front,
                        info.previewSize.height.toFloat()/info.previewSize.width,spec.height.toFloat()/spec.width)
                    else null
                val out = cameraLock.withLock { controller.capture(snapshot, shotMode) }
                lastWork=ImageProcessorWorker.enqueue(getApplication(),out.uri,out.frames,out.resolved,shotMode,out.stops,ratio,out.generation,out.measuredShort,
                    sourceStandard=out.photo.source.standard,resizeSide=out.photo.resizeSide,aim=aim)
                if(out.reopen) restart()
            } catch (timeout:TimeoutCancellationException) {
                message="Camera timed out. Reopening…"
                restart()
            } catch (cancel:CancellationException) { throw cancel } catch (e: Exception) {
                message = "Capture failed: ${e.message}"
                restart()
            } finally {
                countdown = 0
                nightProgress=null
                busy = false
            }
        }
    }

    private fun stopVideo(reopen: Boolean) {
        recording=false
        busy=true
        ready=false
        savingVideo=true
        viewModelScope.launch {
            cameraLock.withLock {
                try {
                    val uri=controller.stopRecording()
                    if(uri!=null) { lastUri=uri; refreshThumbnail() }
                    else message="Video too short or interrupted"
                } catch(e:Exception) { message="Video save failed" }
                finally {
                    controller.close()
                    savingVideo=false
                    busy=false
                }
            }
            if (reopen || !paused && surface!=null) restart()
        }
    }

    private fun refreshThumbnail() {
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val requested=lastUri
            var uri = requested
            var bmp = uri?.let { runCatching { resolver.loadThumbnail(it, Size(256, 256), null) }.getOrNull() }
            if (bmp == null) {
                // Latest own photo (also covers a HEIF file that replaced the JPEG).
                runCatching { resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Images.Media._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf("HDR_%"),
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use {
                    if (it.moveToFirst()) {
                        uri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.getString(0))
                        bmp = runCatching { resolver.loadThumbnail(uri!!, Size(256, 256), null) }.getOrNull()
                    }
                } }
            }
            withContext(Dispatchers.Main) { if(lastUri==requested) { thumbnail = bmp; lastUri = uri } }
        }
    }

    override fun onCleared() = controller.release()
}
