from ctypes import *
import re,os
os.environ['EGL_PLATFORM']='surfaceless'
os.environ['LIBGL_ALWAYS_SOFTWARE']='1'
e=CDLL('libEGL.so.1')
g=CDLL('libGLESv2.so.2')
P=c_void_p
I=c_int
A=lambda *a:(I*len(a))(*a)
def configure(lib,n,typ,*args):
 f=getattr(lib,n); f.restype=typ; f.argtypes=args
 return f
d=configure(e,"eglGetDisplay",P,P)(None)
assert configure(e,"eglInitialize",I,P,P,P)(d,None,None)
cfg=P(); count=I()
assert configure(e,'eglChooseConfig',I,P,P,P,I,P)(d,A(0x3033,1,0x3040,4,0x3038),byref(cfg),1,byref(count)) and count.value==1
c=configure(e,'eglCreateContext',P,P,P,P,P)(d,cfg,None,A(0x3098,2,0x3038))
assert c and configure(e,'eglMakeCurrent',I,P,P,P,P)(d,None,None,c)
print(configure(g,'glGetString',c_char_p,I)(0x1F02))
prog=g.glCreateProgram()
source=open('app/src/main/java/com/hdrcam/app/camera/VideoPipe.kt').read()
for typ,src in zip([0x8B31,0x8B30],re.findall('attach\\(GL_\\w+_SHADER,"""(.*?)"""',source,re.S),strict=True):
 sh=g.glCreateShader(typ)
 g.glShaderSource(sh,1,byref(c_char_p(src.encode())),None)
 g.glCompileShader(sh)
 ok=I(); g.glGetShaderiv(sh,0x8B81,byref(ok))
 log=create_string_buffer(2048); g.glGetShaderInfoLog(sh,2048,None,log)
 assert ok.value,log.value
 g.glAttachShader(prog,sh)
g.glLinkProgram(prog)
g.glGetProgramiv(prog,0x8B82,byref(ok))
g.glGetProgramInfoLog(prog,2048,None,log)
assert ok.value,log.value
print('PASS encoder shaders compiled and linked')
