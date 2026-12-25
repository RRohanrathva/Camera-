package com.hdrcam.app.camera

import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraCharacteristics.*
import android.media.Image
import android.os.Handler
import android.os.HandlerThread
import java.io.*
import java.nio.*
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Optional highlight guide from the two green sites of each Bayer quad.
 * Save linear values without demosaicing or tone mapping on the camera thread.
 * Only complete frames with matching sensor timestamps are admitted to fusion.
 */
class RawGuide private constructor(private val rect:Rect,private val evenGreen:Boolean,
    private val black:Int, private val white:Int,private val rotation:Int) {
    private val thread=HandlerThread("RawGuide").apply { start() }
    val handler=Handler(thread.looper)
    @Volatile var dir:File?=null
    private val completed=AtomicInteger()
    fun store(image:Image) {
        val folder=dir ?: return
        val dst=File(folder,"${image.timestamp}.green")
        val part=File(folder,"${dst.name}.part")
        try {
            val plane=image.planes[0]
            if(plane.pixelStride!=2 || white<=black || rect.right>image.width || rect.bottom>image.height) return
            val pixels=plane.buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
            val row=plane.rowStride/2
            val width=rect.width()/2
            val height=rect.height()/2
            val x0=rect.left
            val y0=rect.top
            val offset=if(((x0+y0)%2==0)==evenGreen) 0 else 1
            val line=ByteBuffer.allocate(2*width).order(ByteOrder.LITTLE_ENDIAN)
            DataOutputStream(part.outputStream().buffered(65536)).use { out ->
                out.writeInt(width)
                out.writeInt(height)
                out.writeInt(rotation)
                out.writeInt(white-black)
                for(y in 0 until height) {
                    val start=(y0+2*y)*row+x0
                    line.clear()
                    for(x in 0 until width) {
                        val a=pixels[start+2*x+offset].toInt() and 65535
                        val b=pixels[start+row+2*x+1-offset].toInt() and 65535
                        val g=((a+b+1)/2-black).coerceIn(0,white-black)
                        line.putShort(g.toShort())
                    }
                    out.write(line.array())
                }
            }
            if(part.renameTo(dst)) completed.incrementAndGet()
        } catch(e:Exception) { part.delete() }
    }
    suspend fun finish(expected:Int) {
        withTimeoutOrNull(2400) { while(completed.get()<expected) delay(35) }
    }
    fun close() { thread.quitSafely() }
    companion object {
        fun create(c:CameraCharacteristics,rotation:Int):RawGuide? {
            val rect=c.get(SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE) ?: return null
            val pattern=c.get(SENSOR_INFO_COLOR_FILTER_ARRANGEMENT) ?: return null
            val white=c.get(SENSOR_INFO_WHITE_LEVEL) ?: return null
            val levels=c.get(SENSOR_BLACK_LEVEL_PATTERN) ?: return null
            val even=when(pattern) {
                SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGGB,SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_BGGR -> false
                SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GRBG,SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GBRG -> true
                else -> return null
            }
            val x=if(even) 0 else 1
            val black=(levels.getOffsetForIndex(x,0)+levels.getOffsetForIndex(1-x,1))/2
            return RawGuide(rect,even,black,white,rotation)
        }
    }
}
