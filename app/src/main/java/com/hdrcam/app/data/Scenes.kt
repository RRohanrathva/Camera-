package com.hdrcam.app.data

enum class Scene {
    GENERAL, BACKLIGHT, LOW_LIGHT, LANDSCAPE, NATURE, PORTRAIT, GROUP, MOVEMENT;

    companion object {
        fun detect(people:Int, motion:Boolean, clipped:Float, shadows:Float, green:Float, sky:Float) = when {
            motion -> MOVEMENT
            people > 1 -> GROUP
            people == 1 -> PORTRAIT
            clipped > .025f && shadows > .16f -> BACKLIGHT
            shadows > .48f -> LOW_LIGHT
            green > .16f -> NATURE
            sky > .10f -> LANDSCAPE
            else -> GENERAL
        }
    }
}

enum class AiProfile(val label:String, val maxFrames:Int, val gain:Float) {
    NATURAL("Natural",3,.73f), BALANCED("Balanced",5,1f), ULTRA("Ultra",8,1.13f)
}

data class VideoSpec(val height:Int=1080, val fps:Int=30) {
    val width get()=height*16/9
    val label get()=if(height==2160) "4K" else "${height}p"
    val bitrate get()=((width.toLong()*height*fps*23/100).coerceIn(5_000_000L,85_000_000L)).toInt()

    companion object {
        fun choose(available:List<VideoSpec>, requested:VideoSpec): VideoSpec {
            val group=available.filter { it.height==requested.height }.ifEmpty {
                available.filter { it.height==1080 }.ifEmpty { available }
            }
            return group.firstOrNull { it.fps==requested.fps } ?: group.firstOrNull { it.fps==30 }
                ?: group.firstOrNull() ?: VideoSpec()
        }
    }
}
