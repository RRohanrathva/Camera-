package com.hdrcam.app.data

/** Deliberately keep the checks next to the only operation that retires a safety photo. */
object Delivery {
    fun requirePublished(rows:Int) {
        check(rows==1) { "Gallery did not publish the file" }
    }

    fun <T> finish(keep:Boolean,originalVersion:Long, current:()->Long?,
                   publishNew:()->T, removeOriginal:()->Unit):T {
        val final=publishNew() // may throw; in this case the safety image remains visible
        if(!keep && originalVersion>=0 && current()==originalVersion)
            runCatching { removeOriginal() }
        return final
    }
}
