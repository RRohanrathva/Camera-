package com.hdrcam.app.camera

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import com.hdrcam.app.data.Delivery
import androidx.work.WorkManager
import java.io.File
import android.graphics.BitmapFactory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaSaver {
    fun name(ext: String) = "HDR_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".$ext"

    fun create(context: Context, name: String, mime: String, video: Boolean = false): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH,
                (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DCIM) + "/HdrCam")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        return checkNotNull(context.contentResolver.insert(collection, values)) { "MediaStore insert failed" }
    }

    fun publish(context: Context, uri: Uri) {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        Delivery.requirePublished(context.contentResolver.update(uri,values,null,null))
    }

    // Decode a sample from the actual MediaStore item before publishing.
    // Never truncate a visible photo to write a processed one.
    fun storeImage(context:Context, source:File, name:String, mime:String):Uri {
        check(source.length()>0)
        val resolver=context.contentResolver
        val uri=create(context,name,mime)
        try {
            checkNotNull(resolver.openOutputStream(uri,"wt")).use { dest ->
                source.inputStream().use { check(it.copyTo(dest)==source.length()) }
            }
            checkNotNull(resolver.openInputStream(uri)).use {
                val options=BitmapFactory.Options().apply { inSampleSize=16 }
                checkNotNull(BitmapFactory.decodeStream(it,null,options)) { "Unreadable image" }.recycle()
            }
            publish(context,uri)
            return uri
        } catch(e:Throwable) {
            runCatching { resolver.delete(uri,null,null) }
            throw e
        }
    }

    fun generation(context:Context, uri:Uri): Long? = runCatching {
        val column=MediaStore.MediaColumns.GENERATION_MODIFIED
        context.contentResolver.query(uri,arrayOf(column),null,null,null)?.use {
            if(it.moveToFirst()) it.getLong(0) else null
        }
    }.getOrNull()
}

/** Keep the safety JPEG independent of all optional frames. An interrupted
 * .part file is never published to the user's Gallery. */
object ShotStore {
    private val lock=Mutex()
    private fun root(ctx:Context)=File(ctx.noBackupFilesDir,"shots-v3")
    fun write(dir:File,index:Int,bytes:ByteArray):File {
        val partial=File(dir,"$index.part")
        val frame=File(dir,"$index.jpg")
        partial.outputStream().use {
            it.write(bytes)
            if(index==0) it.fd.sync()
        }
        check(partial.renameTo(frame))
        return frame
    }
    suspend fun first(ctx:Context,bytes:ByteArray):Pair<Uri,File> = lock.withLock {
        val dir=File(root(ctx),java.util.UUID.randomUUID().toString())
        check(dir.mkdirs()) { "No space for capture" }
        val base=write(dir,0,bytes)
        val uri=publish(ctx,dir,base)
        uri to base
    }
    private fun publish(ctx:Context,dir:File,base:File):Uri {
        val uri=MediaSaver.storeImage(ctx,base,"HDR_ORIG_${dir.name}.jpg","image/jpeg")
        File(dir,"saved").writeText(uri.toString())
        return uri
    }
    suspend fun recover(ctx:Context):Int=lock.withLock {
        var count=0
        root(ctx).listFiles()?.forEach { dir ->
            val base=File(dir,"0.jpg")
            if(base.exists() && !File(dir,"saved").exists()) {
                runCatching { publish(ctx,dir,base) }.onSuccess {
                    count++
                    dir.deleteRecursively()
                }
            } else if(System.currentTimeMillis()-dir.lastModified()>86_400_000L && File(dir,"saved").exists()) {
                // A crash between publishing the original and queueing the worker
                // may leave private frames with no job. Keep all active queues.
                runCatching {
                    val work=WorkManager.getInstance(ctx).getWorkInfosByTag("shot-"+dir.name).get()
                    val original=Uri.parse(File(dir,"saved").readText())
                    if(work.none { !it.state.isFinished } && MediaSaver.generation(ctx,original)!=null)
                        dir.deleteRecursively()
                }
            }
        }
        count
    }
}
