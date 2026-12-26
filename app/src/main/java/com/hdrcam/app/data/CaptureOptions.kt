package com.hdrcam.app.data

/** Values correspond to the public Camera2 AE modes. Never send an unsupported mode. */
enum class AntiBanding(val label:String, val code:Int) {
    AUTO("Auto",3), HZ50("50 Hz",1), HZ60("60 Hz",2), OFF("Off",0);
    fun resolve(available:List<AntiBanding>) = when {
        this in available -> this
        AUTO in available -> AUTO
        else -> null // use the camera template's default
    }
}

enum class Steady(val label:String, val crop:Float, val seconds:Double) {
    OFF("Off",1f,0.0), NORMAL("Normal",1.08f,.115), HIGH("High",1.16f,.24), EXTREME("Extreme",1.27f,.43)
}

object LensScale {
    // Focal length alone misidentifies small macro sensors as ultra-wide.
    fun relative(mainF:Float, mainWidth:Float, otherF:Float, otherWidth:Float):Float? {
        if(listOf(mainF,mainWidth,otherF,otherWidth).any { !it.isFinite() || it<=0 }) return null
        return (otherF*mainWidth/(mainF*otherWidth)).takeIf { it in .2f.. .85f }
    }
    fun digital(requested:Float, base:Float, lower:Float, upper:Float) =
        (requested/base).coerceIn(lower,upper)
}
