package com.hdrcam.app.processor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.heifwriter.HeifWriter
import androidx.work.*
import com.hdrcam.app.camera.MediaSaver
import com.hdrcam.app.data.*
import kotlinx.coroutines.*
import org.opencv.android.OpenCVLoader
import org.opencv.core.*
import java.io.File

/** One work unit per shot. The immutable settings and bracket survive process death. */
class ImageProcessorWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val ctx get() = applicationContext
    private var warning = ""
    private var recoveredHighlights=false
    private var status=""
    private var nightMerged=1
    // Stored per shot so switching cameras or changing MP cannot resize queued photos.
    private val resizeSide by lazy { inputData.getInt("resizeSide",0) }

    override suspend fun doWork(): Result = withContext(Dispatchers.Default) {
        val uri = Uri.parse(inputData.getString(KEY_URI) ?: return@withContext Result.success())
        val files = inputData.getStringArray(KEY_FRAMES)?.map(::File).orEmpty()
        val settings = CameraSettings.fromJson(inputData.getString(KEY_SETTINGS))
        val original = files.firstOrNull()
        val generation=inputData.getLong("generation",-1L)
        val tmp=File(ctx.cacheDir,"$id.tmp")
        var result=uri
        try {
            check(original?.exists()==true)
            if(settings.saveShort && runAttemptCount==0) {
                val stops=inputData.getFloatArray("exposures")
                if(stops!=null && stops.size==files.size) {
                    val short=stops.indices.filter { stops[it]<0f }.minByOrNull { stops[it] }
                    if(short!=null) runCatching {
                        MediaSaver.storeImage(ctx,files[short],"HDR_SHORT_${id}.jpg","image/jpeg")
                    }.onFailure { Log.w("HdrWorker","Optional test JPEG skipped",it) }
                }
            }
            check(OpenCVLoader.initLocal())
            val format=render(files,settings,tmp)
            ensureActive()
            if(format!=null) {
                stage("Saving")
                val label=when(inputData.getString(KEY_MODE)) {
                    CaptureMode.NIGHT.name -> "HDR_NIGHT_"
                    CaptureMode.PORTRAIT.name -> "HDR_PORTRAIT_"
                    else -> if(recoveredHighlights) "HDR_${settings.hdr.name}_" else "HDR_EDIT_"
                }
                val name=label+MediaSaver.name(format.ext).removePrefix("HDR_")
                result=Delivery.finish(settings.keepOriginal,generation,
                    current={ MediaSaver.generation(ctx,uri) },
                    publishNew={ MediaSaver.storeImage(ctx,tmp,name,format.mime) },
                    removeOriginal={ ctx.contentResolver.delete(uri,null,null) })
            }
        } catch(cancel:CancellationException) { throw cancel }
          catch(e:Throwable) {
            if(e !is Exception && e !is OutOfMemoryError && e !is LinkageError) throw e
            Log.w("HdrWorker","Preserving the published capture",e)
            if(runAttemptCount<2 && e is java.io.IOException) return@withContext Result.retry()
            warning="Processing incomplete • original kept"
        } finally { tmp.delete() }
        val dir=original?.parentFile
        if(dir?.parentFile==File(ctx.noBackupFilesDir,"shots-v3") && File(dir,"saved").exists()) {
            dir.deleteRecursively()
        }
        Result.success(workDataOf(KEY_URI to result.toString(),"warning" to warning.ifBlank { status }))
    }

    /** Rank downscaled samples to avoid decoding every full image twice. */
    private suspend fun stack(group:List<File>,s:CameraSettings, label:String,strict:Boolean):Mat {
        val limit=if(resizeSide>0) resizeSide else s.quality.maxSide
        if(group.size==1) return ImageOps.load(group.first(),limit)
        val best=group.take(if(label=="Night") 5 else 3).maxBy { file ->
            val sample=ImageOps.load(file,720)
            try { TemporalStack.sharpness(sample) } finally { sample.release() }
        }
        val anchor=ImageOps.load(best,limit)
        val stack=TemporalStack(anchor,strict)
        try {
            var i=1
            for(file in group) {
                if(file==best) continue
                ensureRunning()
                stage("$label ${++i}/${group.size}")
                val next=ImageOps.load(file,limit)
                val aligned=try { Alignment.align(anchor,next) } finally { next.release() }
                if(aligned!=null) try {
                    stack.add(aligned)
                    if(label=="Night") nightMerged++
                } finally { aligned.release() }
            }
            return stack.output
        } catch(err:Throwable) {
            stack.output.release()
            throw err
        } finally { anchor.release() }
    }

    private suspend fun ensureRunning()=currentCoroutineContext().ensureActive()

    private suspend fun render(files:List<File>, s:CameraSettings, tmp:File):SaveFormat? {
        val mode = CaptureMode.valueOf(inputData.getString(KEY_MODE) ?: CaptureMode.PHOTO.name)
        val exposure = inputData.getFloatArray("exposures")
        val ratio = inputData.getFloat("ratio",.75f)
        val beauty = s.beautyOn && s.density>0
        val groups=files.indices.groupBy({ exposure?.getOrNull(it) ?: if(it==0) 0f else -2f },{files[it]})
        val night=mode==CaptureMode.NIGHT
        val portrait=mode==CaptureMode.PORTRAIT && s.portraitBlur && s.aperture<16f
        val hdr=groups.keys.any { it!=0f } && (!night || s.nightLights)
        // Lamp recovery has a separate setting and cannot mutate the saved Photo HDR state.
        val hdrSettings=if(night) s.copy(hdr=HdrMode.HIGH,style=HdrStyle.NATURAL,cutoff=242,
            recovery=82,subjectLock=true,useDepth=false,rawHdr=false) else s
        val plain=resizeSide==0 && mode==CaptureMode.PHOTO && !beauty && !s.ai && !s.mirrorSelfie &&
            s.look==Look.ORIGINAL && s.ratio==FrameRatio.STANDARD && s.format==SaveFormat.JPEG &&
            inputData.getBoolean("sourceStandard",true)
        if(!hdr && s.hdr==HdrMode.EXTREME && (mode==CaptureMode.PHOTO || mode==CaptureMode.PORTRAIT))
            status="HDR skipped • no short exposure. Check flash and storage."
        if (files.size==1 && plain) return null
        var image=stack(groups.getValue(0f),s,if(night) "Night" else "Clean", night || !s.ai || s.motionGuard)
        val aim=PortraitPoint.read(inputData.getFloat("aimX",-1f),inputData.getFloat("aimY",-1f))
        var selected:Mat?=null
        var subject:Mat? = null
        var depth:Mat? = null
        var parts:PortraitParts?=null
        try {
            if(beauty || portrait) {
                stage("Hair and skin")
                parts=PortraitParts.detect(ctx,image)
            }
            if (s.ai || portrait || hdr && hdrSettings.subjectLock) {
                stage("Subject")
                val masks=SubjectMasker.analyze(ctx,image,2+s.feather/6,parts.takeIf { portrait },
                    if(portrait) s else null,aim)
                subject=masks.all
                selected=masks.selected
            }
            if ((hdr && hdrSettings.subjectLock && hdrSettings.useDepth) ||
                (portrait && s.portraitDepth)) {
                stage("Depth")
                depth=SceneModels.estimate(ctx,image,true)
            }
            if (hdr) {
                val guard = SceneModels.protection(subject,depth.takeIf { hdrSettings.useDepth },hdrSettings.subjectLock)
                val fusion = ProportionalHdrMerger(image,guard,hdrSettings)
                guard?.release()
                try {
                    var alignedShort=0
                    for ((ev,frames) in groups) {
                        if(ev==0f) continue
                        stage("Align")
                        val next=stack(frames,s,"Stack",true)
                        if(hdrSettings.rawHdr && ev<0f && frames.any { File(it.parentFile,it.nameWithoutExtension+".stamp").exists() }) {
                            stage("RAW")
                            if(!runCatching { RawHighlights.apply(next,frames) }.getOrDefault(false))
                                warning="RAW guide unavailable • JPEG HDR used"
                        }
                        val frame=try { Alignment.register(image,next) } finally { next.release() } ?: continue
                        try {
                            stage("HDR")
                            fusion.merge(frame.rgb,ev,frame.motion)
                            if(ev<0f) alignedShort++
                        } finally { frame.close() }
                    }
                    fusion.finish()
                    recoveredHighlights=fusion.recovered>0
                    val area=100.0*fusion.recovered/image.total()
                    if(s.hdr==HdrMode.EXTREME || groups.keys.any { it<0 }) {
                        status=when {
                            s.recovery==0 -> "Highlight recovery is set to zero"
                            alignedShort==0 -> "HDR skipped • no aligned short frame"
                            area>=.1 -> java.lang.String.format(java.util.Locale.US,
                                "%s HDR • highlights adjusted in %.1f%% of the frame",s.hdr.label,area)
                            fusion.candidates>0 && fusion.protectedSamples>fusion.candidates*.8 ->
                                "HDR limited • subject protection covered the highlights"
                            fusion.candidates>0 && fusion.noDarkerData>fusion.candidates*.6 ->
                                "HDR limited • highlights still bright in short frames"
                            recoveredHighlights -> "HDR • less than 0.1% of the frame adjusted"
                            else -> "HDR • no usable highlight detail"
                        }
                    }
                    val measured=inputData.getFloat("measuredShort",0f)
                    if (status.isNotEmpty() && measured<0f) {
                        status+=java.lang.String.format(java.util.Locale.US," • %.1f EV measured",measured)
                    }
                    image.release()
                    image=fusion.output
                    if(plain && !recoveredHighlights && fusion.shadows==0) return null
                } finally { fusion.close() }
            }
            if (night) {
                stage("Night light")
                NightFinish.apply(image,subject,s)
                status=if(nightMerged>1) "Night • $nightMerged aligned frames" else "Night • single frame"
                if(recoveredHighlights) status+=" • lights protected"
            } else if ((s.ai && s.aiStrength>0) || s.cleanBeauty) {
                val useAi=s.ai && s.aiStrength>0
                val strength=if(useAi) s.aiStrength else 0
                stage(if(useAi) "AI light" else "Noise reduction")
                // Only denoise when Beauty is used by itself. Never enable AI tone changes.
                Finish.enhance(image,subject,if(useAi) strength else 80,
                    if(useAi) s else s.copy(smartLight=false,color=false,dehaze=false,texture=false))
            }
            if(portrait) {
                stage("Portrait")
                try {
                    val z=depth.takeIf { s.portraitDepth }
                    val matte=PortraitSelection.refine(image,selected,subject,z,aim,s)
                    val effect=try {
                        PortraitBokehEngine.apply(image,matte,z,s.blurStyle,s.aperture,
                            false,s.portraitUltra,s.portraitMode,aim,subject)
                    } finally { matte?.release() }
                    when(effect) {
                        PortraitBokehEngine.Result.NO_SUBJECT -> warning="No clear subject • saved without blur"
                        PortraitBokehEngine.Result.MASK -> if(s.portraitDepth) status="Portrait • subject blur without depth"
                        else -> Unit
                    }
                } catch(e:CvException) {
                    Log.w("HdrWorker","Bokeh unavailable",e)
                    warning="Saved without portrait blur"
                }
            }
            if (beauty) {
                stage("Beauty")
                runCatching { BeautyEngine.apply(ctx,image,s.beauty,s.density,parts) }
                    .onSuccess { count ->
                        val note=if(count>0) "Beauty applied" else "Beauty • no face detected"
                        status=listOf(status,note).filter { it.isNotBlank() }.joinToString(" • ")
                    }
                    .onFailure { warning="Beauty skipped"; Log.w("HdrWorker",warning,it) }
            }
            val crop=Finish.crop(image,ratio)
            stage("Finishing")
            Finish.filter(crop,s.look,s.filterAmount)
            if(s.mirrorSelfie) Core.flip(crop,crop,1)
            val bitmap=ImageOps.toBitmap(crop)
            crop.release()
            image.release()
            return try {
                if (s.format==SaveFormat.HEIF && runCatching {
                    HeifWriter.Builder(tmp.path,bitmap.width,bitmap.height,HeifWriter.INPUT_MODE_BITMAP)
                        .setQuality(98).build().use {
                            it.start(); it.addBitmap(bitmap); it.stop(15_000)
                        }
                }.isSuccess && tmp.length()>0) SaveFormat.HEIF else {
                    tmp.outputStream().buffered().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,100,it)) }
                    SaveFormat.JPEG
                }
            } finally { bitmap.recycle() }
        } finally { image.release(); selected?.release(); subject?.release(); depth?.release(); parts?.close() }
    }

    private suspend fun stage(name:String) {
        currentCoroutineContext().ensureActive()
        setProgress(workDataOf(KEY_STAGE to name))
    }

    companion object {
        const val WORK_TAG="process"
        const val KEY_STAGE="stage"
        const val KEY_URI="uri"
        private const val KEY_FRAMES="frames"
        private const val KEY_SETTINGS="settings"
        private const val KEY_MODE="mode"
        fun enqueue(context:Context, uri:Uri, frames:List<File>, settings:CameraSettings,
                    mode:CaptureMode, stops:FloatArray=floatArrayOf(), ratio:Float=.75f, generation:Long=-1L, measuredShort:Float?=null,
                    sourceStandard:Boolean=true,resizeSide:Int=0,aim:PortraitPoint?=null):java.util.UUID {
            val request=OneTimeWorkRequestBuilder<ImageProcessorWorker>()
                .addTag(WORK_TAG)
                .addTag("shot-"+frames.first().parentFile!!.name)
                .setInputData(workDataOf(KEY_URI to uri.toString(),
                    KEY_FRAMES to frames.map { it.path }.toTypedArray(), KEY_SETTINGS to settings.toJson(),
                    KEY_MODE to mode.name, "generation" to generation, "exposures" to stops, "ratio" to ratio,
                    "aimX" to (aim?.x ?: -1f), "aimY" to (aim?.y ?: -1f),
                    "sourceStandard" to sourceStandard, "resizeSide" to resizeSide, "measuredShort" to (measuredShort ?: 0f)))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("image_queue",
                ExistingWorkPolicy.APPEND_OR_REPLACE,request)
            return request.id
        }
    }
}
