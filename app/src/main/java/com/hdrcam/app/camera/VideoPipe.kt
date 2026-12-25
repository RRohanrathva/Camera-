package com.hdrcam.app.camera

import android.graphics.SurfaceTexture
import android.opengl.EGL14.*
import android.opengl.EGLExt
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES20.*
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.hdrcam.app.data.*
import java.nio.*
import kotlinx.coroutines.CompletableDeferred

/** Camera2 -> external texture -> encoder surface. Only this thread owns GL.
 * The finder uses the same RGB matrix. Camera audio goes directly to MediaRecorder. */
class VideoPipe(private val spec:VideoSpec,private val warn:(String)->Unit) {
    private val thread=HandlerThread("VideoGL").apply { start() }
    private val handler=Handler(thread.looper)
    private var display=EGL_NO_DISPLAY
    private var context=EGL_NO_CONTEXT
    private var window=EGL_NO_SURFACE
    private lateinit var texture:SurfaceTexture
    private lateinit var input:Surface
    private val transform=FloatArray(16)
    private var program=0
    private var matrixLocation=0
    private var rowsLocation=0
    private val vertices=ByteBuffer.allocateDirect(8*4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f)); position(0) }
    @Volatile private var rows=rgbRows(Look.ORIGINAL,0)
    @Volatile private var enabled=false
    @Volatile private var closed=false

    fun look(look:Look,amount:Int) { rows=rgbRows(look,amount) }
    fun start() { enabled=true }
    suspend fun stop() {
        enabled=false
        if(closed) return
        val idle=CompletableDeferred<Unit>()
        if(handler.post { idle.complete(Unit) }) idle.await()
    }
    suspend fun prepare(encoder:Surface):Surface {
        val ready=CompletableDeferred<Surface>()
        handler.post {
            try {
                initGl(encoder)
                ready.complete(input)
            } catch(e:Throwable) { ready.completeExceptionally(e) }
        }
        return ready.await()
    }
    private fun initGl(encoder:Surface) {
        display=eglGetDisplay(EGL_DEFAULT_DISPLAY)
        val version=IntArray(2)
        check(eglInitialize(display,version,0,version,1))
        val configs=arrayOfNulls<android.opengl.EGLConfig>(1)
        val count=IntArray(1)
        val attrs=intArrayOf(EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,EGL_SURFACE_TYPE,EGL_WINDOW_BIT,
            EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,0x3142,1,EGL_NONE)
        check(eglChooseConfig(display,attrs,0,configs,0,1,count,0) && count[0]>0)
        val cfg=checkNotNull(configs[0])
        context=eglCreateContext(display,cfg,EGL_NO_CONTEXT,intArrayOf(EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE),0)
        window=eglCreateWindowSurface(display,cfg,encoder,intArrayOf(EGL_NONE),0)
        check(window!=EGL_NO_SURFACE && eglMakeCurrent(display,window,window,context))
        program=glCreateProgram()
        fun attach(kind:Int,code:String) {
            val shader=glCreateShader(kind)
            glShaderSource(shader,code)
            glCompileShader(shader)
            glGetShaderiv(shader,GL_COMPILE_STATUS,count,0)
            check(count[0]!=0) { glGetShaderInfoLog(shader) }
            glAttachShader(program,shader)
            glDeleteShader(shader)
        }
        attach(GL_VERTEX_SHADER,"""
            attribute vec2 pos;
            uniform mat4 st;
            varying vec2 uv;
            void main() {
                gl_Position=vec4(pos,0.,1.);
                uv=(st*vec4(pos*.5+.5,0.,1.)).xy;
            }
        """)
        attach(GL_FRAGMENT_SHADER,"""#extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 uv;
            uniform samplerExternalOES frame;
            uniform vec4 coeff[3];
            void main() {
                vec4 v=vec4(texture2D(frame,uv).rgb,1.);
                gl_FragColor=vec4(clamp(vec3(dot(v,coeff[0]),dot(v,coeff[1]),dot(v,coeff[2])),0.,1.),1.);
            }
        """)
        glLinkProgram(program)
        glGetProgramiv(program,GL_LINK_STATUS,count,0)
        check(count[0]!=0) { glGetProgramInfoLog(program) }
        glUseProgram(program)
        matrixLocation=glGetUniformLocation(program,"st")
        rowsLocation=glGetUniformLocation(program,"coeff[0]")
        val pos=glGetAttribLocation(program,"pos")
        glEnableVertexAttribArray(pos)
        glVertexAttribPointer(pos,2,GL_FLOAT,false,0,vertices)
        glUniform1i(glGetUniformLocation(program,"frame"),0)
        glViewport(0,0,spec.width,spec.height)
        val id=IntArray(1)
        glGenTextures(1,id,0)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_EXTERNAL_OES,id[0])
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_MIN_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
        texture=SurfaceTexture(id[0])
        texture.setDefaultBufferSize(spec.width,spec.height)
        input=Surface(texture)
        texture.setOnFrameAvailableListener({
            if(!closed) try {
                it.updateTexImage()
                if(enabled) {
                    it.getTransformMatrix(transform)
                    glUniformMatrix4fv(matrixLocation,1,false,transform,0)
                    glUniform4fv(rowsLocation,3,rows,0)
                    glDrawArrays(GL_TRIANGLE_STRIP,0,4)
                    EGLExt.eglPresentationTimeANDROID(display,window,it.timestamp)
                    check(eglSwapBuffers(display,window))
                }
            } catch(e:RuntimeException) {
                if(enabled) warn("Video renderer interrupted • stop recording")
                enabled=false
            }
        },handler)
    }
    fun close() {
        if(closed) return
        closed=true
        enabled=false
        handler.post {
            if(::input.isInitialized) input.release()
            if(::texture.isInitialized) texture.release()
            if(display!=EGL_NO_DISPLAY) {
                eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT)
                if(window!=EGL_NO_SURFACE) eglDestroySurface(display,window)
                if(context!=EGL_NO_CONTEXT) eglDestroyContext(display,context)
                eglReleaseThread()
                eglTerminate(display)
            }
            thread.quitSafely()
        }
    }
    companion object {
        @JvmStatic fun rgbRows(look:Look,amount:Int):FloatArray {
            val m=look.matrix(amount)
            return FloatArray(12) { i ->
                val j=i/4*5
                if(i%4==3) m[j+4]/255f else m[j+i%4]
            }
        }
    }
}
