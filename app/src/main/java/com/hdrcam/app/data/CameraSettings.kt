package com.hdrcam.app.data

import org.json.JSONObject

enum class FlashMode(val label: String) { AUTO("Auto"), ON("On"), OFF("Off") }
enum class HdrMode(val label: String) { OFF("Off"), AUTO("Auto"), NORMAL("Normal"), HIGH("High"), EXTREME("Extreme") }
enum class TimerMode(val seconds: Int) { OFF(0), S3(3), S10(10) }
enum class CaptureMode(val label: String) { PHOTO("Photo"), PORTRAIT("Portrait"), NIGHT("Night"), VIDEO("Video"), PRO("Pro") }
enum class UnderExposure(val label: String, val ev: Float) { AUTO("Auto", 0f), EV15("-1.5", -1.5f), EV2("-2.0", -2f), EV3("-3.0", -3f), EV4("−4.0", -4f) }
enum class BlurStyle(val label: String) { CIRCULAR("Natural"), CAT_EYE("Cat Eye"), HEXAGON("Hexagon") }
enum class Quality(val label: String, val maxSide: Int) { BALANCED("Balanced", 3000), HIGH("High", 4096), ULTRA("Ultra", Int.MAX_VALUE) }
enum class GridMode(val label: String) { OFF("Off"), THIRDS("3×3"), GOLDEN("Golden"), DIAGONAL("Diagonal"), FOUR("4×4") }
enum class SaveFormat(val label: String, val ext: String, val mime: String) {
    JPEG("JPEG", "jpg", "image/jpeg"), HEIF("HEIF", "heic", "image/heic")
}

data class BeautyValues(
    val smooth: Int = 0, val blemish: Int = 0, val tone: Int = 0, val relight: Int = 0,
    val eyes: Int = 0, val lips: Int = 0, val detail: Int = 0,
    val cheeks: Int = 0, val eyeSize: Int = 0, val nose: Int = 0, val chin: Int = 0,
    val head: Int = 0, val contour: Int = 0,
    val shine: Int = 0, val textureKeep: Int = 0, val underEye:Int=0, val jaw:Int=0
)

enum class BeautyPreset(val label: String, val values: BeautyValues) {
    OFF("Off", BeautyValues()),
    NATURAL("Natural", BeautyValues(30, 18, 10, 22, 12, 0, 10, shine=28, textureKeep=80)),
    FRESH("Fresh", BeautyValues(48, 35, 22, 38, 22, 12, 15, shine=38, textureKeep=65, underEye=20)),
    SOFT("Soft", BeautyValues(76, 60, 16, 35, 18, 0, 6, shine=48, textureKeep=32, underEye=28)),
    STUDIO("Studio", BeautyValues(63, 55, 36, 52, 35, 20, 24, shine=60, textureKeep=52, underEye=32))
}

enum class HdrStyle(val label: String) { NATURAL("Natural"), SMART("Smart") }
enum class FrameRatio(val label: String) { STANDARD("4:3"), WIDE("16:9"), SQUARE("1:1"), FULL("Full") }

data class CameraSettings(
    val flash: FlashMode = FlashMode.OFF,
    val hdr: HdrMode = HdrMode.NORMAL,
    val timer: TimerMode = TimerMode.OFF,
    val underExposure: UnderExposure = UnderExposure.AUTO,
    val cutoff: Int = 242,
    val subjectLock: Boolean = true,
    val oisPriority: Boolean = true,
    val steady:Steady=Steady.NORMAL,
    val mirrorSelfie:Boolean=false,
    val antiBanding:AntiBanding=AntiBanding.AUTO,
    val beautyClean:Boolean=true,
    val blurStyle: BlurStyle = BlurStyle.CIRCULAR,
    val aperture: Float = 2.8f,
    val portraitMode:PortraitMode=PortraitMode.AUTO,
    val portraitUltra:Boolean=true,
    val portraitBlur:Boolean=true,
    val portraitDepth:Boolean=true,
    val portraitPreview:Boolean=true,
    val nightProfile:NightProfile=NightProfile.AUTO,
    val nightLights:Boolean=true,
    val nightLift:Int=58,
    val feather: Int = 50,
    val beautyOn: Boolean = false,
    val density: Int = 60,
    val beauty: BeautyValues = BeautyPreset.NATURAL.values,
    val quality: Quality = Quality.ULTRA,
    val grid: GridMode = GridMode.OFF,
    val format: SaveFormat = SaveFormat.JPEG,
    val amoled: Boolean = true,
    val histogram: Boolean = false,
    val style: HdrStyle = HdrStyle.NATURAL,
    val ai: Boolean = false,
    val aiStrength: Int = 60,
    val look: Look = Look.ORIGINAL,
    val filterAmount: Int = 75,
    val ratio: FrameRatio = FrameRatio.STANDARD,
    val eyeAf: Boolean = true,
    val faceAf: Boolean = true,
    val tracking: Boolean = true,
    val haptic: Boolean = true,
    val keepOriginal: Boolean = false,
    val useDepth: Boolean = true,
    val aiProfile: AiProfile = AiProfile.BALANCED,
    val stack: Boolean = true,
    val aiProtect: Boolean = true,
    val smartLight: Boolean = true,
    val texture: Boolean = true,
    val color: Boolean = true,
    val dehaze: Boolean = true,
    val noise: Boolean = true,
    val motionGuard: Boolean = true,
    val sceneDetection: Boolean = true,
    val recovery: Int = 88,
    val videoLook: Look = Look.ORIGINAL,
    val videoAmount: Int = 75,
    val videoHeight: Int = 1080,
    val videoFps: Int = 30,
    val saveShort:Boolean=false,
    val rawHdr:Boolean=false,
    val photoSizes: Map<String, String> = emptyMap(),
    val raw: Boolean = false
) {
    /** Snapshot the capture camera before the UI can switch lenses. */
    fun forLens(front:Boolean)=copy(mirrorSelfie=front && mirrorSelfie)
    fun setRetouch(enabled:Boolean):CameraSettings {
        if(!enabled) return copy(beautyOn=false)
        return copy(beautyOn=true,density=density.takeIf { it>0 } ?: 80,
            beauty=beauty.takeUnless { it==BeautyValues() } ?: BeautyPreset.NATURAL.values)
    }
    val cleanBeauty get()=beautyOn && density>0 && beautyClean && noise
    fun toJson(): String = JSONObject()
        .put("flash", flash.name)
        .put("hdr", hdr.name)
        .put("timer", timer.name)
        .put("under", underExposure.name)
        .put("cutoff", cutoff)
        .put("lock", subjectLock)
        .put("ois", oisPriority)
        .put("steady",steady.name).put("mirrorSelfie",mirrorSelfie)
        .put("antiBanding",antiBanding.name).put("beautyClean",beautyClean)
        .put("underEye",beauty.underEye).put("jaw",beauty.jaw)
        .put("blur", blurStyle.name)
        .put("aperture", aperture.toDouble())
        .put("portraitMode",portraitMode.name)
        .put("portraitUltra",portraitUltra)
        .put("portraitBlur",portraitBlur)
        .put("portraitDepth",portraitDepth)
        .put("portraitPreview",portraitPreview)
        .put("nightProfile",nightProfile.name)
        .put("nightLights",nightLights)
        .put("nightLift",nightLift)
        .put("feather", feather)
        .put("beautyOn", beautyOn)
        .put("density", density)
        .put("quality", quality.name)
        .put("grid", grid.name)
        .put("format", format.name)
        .put("amoled", amoled)
        .put("histogram", histogram)
        .put("style", style.name)
        .put("ai", ai)
        .put("aiStrength", aiStrength)
        .put("look", look.name)
        .put("filterAmount", filterAmount)
        .put("ratio", ratio.name)
        .put("eyeAf", eyeAf)
        .put("faceAf", faceAf)
        .put("tracking", tracking)
        .put("haptic", haptic)
        .put("keepOriginal", keepOriginal)
        .put("useDepth", useDepth)
        .put("aiProfile", aiProfile.name)
        .put("stack", stack)
        .put("aiProtect", aiProtect)
        .put("smartLight", smartLight)
        .put("texture", texture)
        .put("color", color)
        .put("dehaze", dehaze)
        .put("noise", noise)
        .put("motionGuard", motionGuard)
        .put("sceneDetection", sceneDetection)
        .put("recovery", recovery)
        .put("videoLook", videoLook.name)
        .put("videoAmount", videoAmount)
        .put("videoHeight", videoHeight)
        .put("videoFps", videoFps)
        .put("saveShort",saveShort)
        .put("rawHdr",rawHdr)
        .put("photoSizes", JSONObject(photoSizes))
        .put("raw", raw)
        .put("smooth", beauty.smooth)
        .put("blemish", beauty.blemish)
        .put("tone", beauty.tone)
        .put("relight", beauty.relight)
        .put("eyes", beauty.eyes)
        .put("lips", beauty.lips)
        .put("detail", beauty.detail)
        .put("cheeks", beauty.cheeks)
        .put("eyeSize", beauty.eyeSize)
        .put("nose", beauty.nose)
        .put("chin", beauty.chin)
        .put("head", beauty.head)
        .put("contour", beauty.contour)
        .put("shine",beauty.shine)
        .put("textureKeep",beauty.textureKeep)
        .toString()

    companion object {
        private inline fun <reified E : Enum<E>> JSONObject.enum(key: String, def: E): E =
            enumValues<E>().firstOrNull { it.name == optString(key) } ?: def

        fun fromJson(json: String?): CameraSettings {
            val d = CameraSettings()
            val o = runCatching { JSONObject(json ?: return d) }.getOrNull() ?: return d
            val b = d.beauty
            return CameraSettings(
                flash = o.enum("flash", d.flash),
                hdr = if(o.optString("hdr")=="PRO") HdrMode.HIGH else o.enum("hdr", d.hdr),
                timer = o.enum("timer", d.timer),
                underExposure = o.enum("under", if(o.optString("hdr")=="PRO") UnderExposure.EV3 else d.underExposure),
                cutoff = o.optInt("cutoff", d.cutoff).let { if (it < 228) 242 else it.coerceAtMost(254) },
                subjectLock = o.optBoolean("lock", d.subjectLock),
                oisPriority = o.optBoolean("ois", d.oisPriority),
                steady=o.enum("steady",d.steady),
                mirrorSelfie=o.optBoolean("mirrorSelfie",d.mirrorSelfie),
                antiBanding=o.enum("antiBanding",d.antiBanding),
                beautyClean=o.optBoolean("beautyClean",d.beautyClean),
                blurStyle = o.enum("blur", d.blurStyle),
                aperture = o.optDouble("aperture", 2.8).toFloat().coerceIn(1.4f, 16f),
                portraitMode=o.enum("portraitMode",d.portraitMode),
                portraitUltra=o.optBoolean("portraitUltra",d.portraitUltra),
                portraitBlur=o.optBoolean("portraitBlur",d.portraitBlur),
                portraitDepth=o.optBoolean("portraitDepth",d.portraitDepth),
                portraitPreview=o.optBoolean("portraitPreview",d.portraitPreview),
                nightProfile=o.enum("nightProfile",d.nightProfile),
                nightLights=o.optBoolean("nightLights",d.nightLights),
                nightLift=o.optInt("nightLift",d.nightLift).coerceIn(0,100),
                feather = o.optInt("feather", d.feather).coerceIn(0, 100),
                beautyOn = o.optBoolean("beautyOn", d.beautyOn),
                density = o.optInt("density", d.density).coerceIn(0, 100),
                beauty = BeautyValues(
                    underEye=o.optInt("underEye",0).coerceIn(0,100),
                    jaw=o.optInt("jaw",0).coerceIn(0,100),
                    smooth = o.optInt("smooth", b.smooth).coerceIn(0, 100),
                    blemish = o.optInt("blemish", b.blemish).coerceIn(0, 100),
                    tone = o.optInt("tone", b.tone).coerceIn(0, 100),
                    relight = o.optInt("relight", b.relight).coerceIn(0, 100),
                    eyes = o.optInt("eyes", b.eyes).coerceIn(0, 100),
                    lips = o.optInt("lips", b.lips).coerceIn(0, 100),
                    detail = o.optInt("detail", b.detail).coerceIn(0, 100),
                    cheeks = o.optInt("cheeks", b.cheeks).coerceIn(0, 100),
                    eyeSize = o.optInt("eyeSize", b.eyeSize).coerceIn(0, 100),
                    nose = o.optInt("nose", b.nose).coerceIn(0, 100),
                    chin = o.optInt("chin", b.chin).coerceIn(0, 100),
                    head = o.optInt("head", b.head).coerceIn(0, 100),
                    contour = o.optInt("contour", b.contour).coerceIn(0, 100),
                    shine = o.optInt("shine", if(o.has("smooth")) 0 else b.shine).coerceIn(0,100),
                    textureKeep = o.optInt("textureKeep", if(o.has("smooth")) 0 else b.textureKeep).coerceIn(0,100)
                ),
                quality = o.enum("quality", d.quality),
                grid = o.enum("grid", d.grid),
                format = o.enum("format", d.format),
                amoled = o.optBoolean("amoled", d.amoled),
                histogram = o.optBoolean("histogram", d.histogram),
                style = o.enum("style", d.style),
                ai = o.optBoolean("ai", d.ai),
                aiStrength = o.optInt("aiStrength", d.aiStrength).coerceIn(0, 100),
                look = o.enum("look", d.look),
                filterAmount = o.optInt("filterAmount", d.filterAmount).coerceIn(0, 100),
                ratio = o.enum("ratio", d.ratio),
                eyeAf = o.optBoolean("eyeAf", d.eyeAf),
                faceAf = o.optBoolean("faceAf", d.faceAf),
                tracking = o.optBoolean("tracking", d.tracking),
                haptic = o.optBoolean("haptic", d.haptic),
                keepOriginal = o.optBoolean("keepOriginal", d.keepOriginal),
                useDepth = o.optBoolean("useDepth", d.useDepth),
                aiProfile = o.enum("aiProfile", d.aiProfile),
                stack = o.optBoolean("stack", d.stack),
                aiProtect = o.optBoolean("aiProtect", d.aiProtect),
                smartLight = o.optBoolean("smartLight", d.smartLight),
                texture = o.optBoolean("texture", d.texture),
                color = o.optBoolean("color", d.color),
                dehaze = o.optBoolean("dehaze", d.dehaze),
                noise = o.optBoolean("noise", d.noise),
                motionGuard = o.optBoolean("motionGuard", d.motionGuard),
                sceneDetection = o.optBoolean("sceneDetection", d.sceneDetection),
                recovery = o.optInt("recovery", d.recovery).coerceIn(0,100),
                videoLook = o.enum("videoLook", d.videoLook),
                videoAmount = o.optInt("videoAmount", d.videoAmount).coerceIn(0,100),
                videoHeight = o.optInt("videoHeight", d.videoHeight),
                videoFps = o.optInt("videoFps", d.videoFps),
                saveShort=o.optBoolean("saveShort",false),
                rawHdr=o.optBoolean("rawHdr",false),
                photoSizes = o.optJSONObject("photoSizes")?.let { saved ->
                    saved.keys().asSequence().mapNotNull { lens ->
                        val key = saved.optString(lens)
                        PhotoPreset.fromSaved(key)?.let { lens to it.key }
                    }.toMap()
                }.orEmpty(),
                raw = o.optBoolean("raw", d.raw)
            )
        }
    }
}
