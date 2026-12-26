# Camera

Android 12+ · arm64-v8a · Camera2 · Kotlin · Jetpack Compose · 3.5.1

## નવા controls

- **Settings → Mirror selfie** ચાલુ કરવાથી આગળના કૅમેરાનો તૈયાર ફોટો previewની જેમ સેવ થશે. મૂળ JPEG અને RAWને બદલવામાં આવતા નથી. પાછળના કૅમેરા અને વિડિયો પર આ સેટિંગ લાગતું નથી.
- **Settings → Composition**માં 3×3, 4×4, Golden અને Diagonal grid મળે છે. **Anti-banding**માં પસંદ કરેલા લેન્સના supported modes દેખાય છે. Auto exposure વખતે જ આ નિયંત્રણ વપરાય છે.
- **Portrait**માં 1×, 2× અથવા pinch zoom પછી થોડું સ્થિર રાખો. વાળ અને કપડાં સહિત subject અલગ કરવા માટે નવા modelનો ઉપયોગ થાય છે. સંગત depth કે mask ન મળે તો ખોટો blur ટાળવા માટે મૂળ background રાખવામાં આવે છે.
- **Beauty → Soft**થી શરૂ કરો. **Settings → Beauty**માં Density, Jawline, Under-eye light અને Clean low-light captures છે. AI lighting બંધ હોય ત્યારે પણ Beautyમાં noise ઘટાડવા માટે Multi-frame denoise અને Shadow and colour noise reduction ચાલુ રાખો. Night modeની processing અલગ છે.
- **Video → Stabilization**માં Normal, High અને Extreme માટે અનુક્રમે 1.08×, 1.16× અને 1.27× crop છે. OIS supported હોય તો ચાલુ રહે છે. અલગ ultra-wide લેન્સ હોય ત્યારે recording પહેલાં પસંદ કરો. ફોન camera appને જે lens ઉપલબ્ધ કરાવે છે તે જ દેખાય છે.

## ફોટાનું રિઝોલ્યુશન

- Previewની ઉપર **MP** પર ટૅપ કરો. Photo, Portrait અને Proમાં આ બટન HDRની બાજુમાં છે. Nightમાં તે ચંદ્રના ચિહ્નની બાજુમાં છે. Videoમાં અલગથી resolution અને FPS પસંદ કરી શકાય છે.
- MP મેનુમાં ફક્ત **12 MP**, **16 MP** અને **50 MP** છે. પસંદગી આગળ અને પાછળના કૅમેરા માટે અલગ સચવાય છે. એક Camera ID વાપરતા લેન્સ એક જ પસંદગી વાપરે છે. બહાર ટૅપ કરવાથી મેનુ બંધ થાય છે.
- શક્ય હોય ત્યાં ઍપ સીધી કૅમેરાની 4:3 સાઇઝ વાપરે છે. 12 MP કે 16 MP માટે જરૂર પડે તો મોટા ફોટાને નાનો કરે છે. આવી સાઇઝ પાસે **Downsampled** દેખાય છે. ઍપ નાનો ફોટો મોટો કરતી નથી. 50 MP માટે ફોનની Camera2 સિસ્ટમે ઍપને તે રિઝોલ્યુશન આપવું જરૂરી છે.
- જે સાઇઝ ઉપલબ્ધ ન હોય એનું બટન બંધ રહે છે. ત્રણેય સાઇઝ ઉપલબ્ધ ન હોય તો પણ એ લેન્સના મૂળ રિઝોલ્યુશન પર ફોટો લઈ શકાય છે. ફોન પસંદ કરેલી સાઇઝ સાથે preview સ્વીકારતો ન હોય તો ઍપ એ સાઇઝ છોડીને ફરી પ્રયત્ન કરે છે.
- MPનો આંકડો ગોળ કરેલો છે. મેનુમાં પિક્સેલમાં માપ પણ દેખાય છે. જેમ કે 4000 × 3000ના ફોટામાં 16:9 પસંદ કરવાથી 4000 × 2250 અને 1:1 પસંદ કરવાથી 3000 × 3000 પિક્સેલ મળે છે.
- **50 MP**માં મૂળ JPEG પૂરા રિઝોલ્યુશનમાં સાચવવામાં આવે છે. Crop કે effectવાળા ફોટાની અલગ કૉપીની લાંબી બાજુ વધુમાં વધુ 4096 પિક્સેલ હોય છે. આથી Galleryમાં બે ફોટા દેખાઈ શકે છે.
- Slower લખેલી સાઇઝમાં HDR અને Nightના ફોટા માટે વધારે સમય લાગી શકે છે. Maximum sensor modeમાં RAW અને RAW-assisted HDR અટકે છે. સામાન્ય સાઇઝ પસંદ કરવાથી સાચવેલી RAW settings ફરી લાગુ થાય છે.

## Portrait

- **Portrait → f/2.8 → Subject**માં **Auto**, **Single Subject**, **Group** અને **Object** મળે છે. એક વ્યક્તિ માટે Single Subject પસંદ કરીને એ વ્યક્તિ પર ટૅપ કરો. Groupમાં એકથી વધુ વ્યક્તિઓને સાથે સ્પષ્ટ રાખવાનો પ્રયાસ થાય છે.
- સાઇકલ અથવા સ્કૂટી માટે Object પસંદ કરીને તેની મુખ્ય ફ્રેમ કે બોડી પર ટૅપ કરો. આ મોડમાં ફોટો લીધા પછી બ્લર દેખાશે. દરેક ફોટા સાથે એ વખતે પસંદ કરેલી જગ્યા સચવાય છે.
- **Ultra Quality** ચાલુ હોય ત્યારે વધુ રિઝોલ્યુશન પર કિનારી તપાસાય છે. વાળ, પાતળા તાર અને મિરરનો સળિયો સાચવવાનો પ્રયાસ થાય છે. આમાં વધુ સમય અને મેમરી વપરાય છે. મુશ્કેલ દૃશ્યમાં કિનારી ખોટી પડી શકે છે. મૂળ ફોટો પણ રાખવા માટે Settings → Capture → Keep unedited original ચાલુ કરો.

- Portrait પસંદ કરીને Zoomની ઉપરના **f/2.8** પર ટૅપ કરો. એક વ્યક્તિ માટે f/2.8, ગ્રુપ માટે f/4 અથવા f/5.6 અજમાવો. f/1.4 પર સૌથી વધુ blur અને f/16 પર blur બંધ છે. આ સોફ્ટવેર effect છે. ફોનનું લેન્સ બદલાતું નથી.
- Natural, Cat Eye અને Hexagonમાંથી bokeh પસંદ કરી શકો છો. 1× અને 2×ના વિકલ્પ લેન્સની ક્ષમતા પ્રમાણે દેખાય છે. 2× ડિજિટલ ઝૂમ પણ હોઈ શકે છે.
- Live previewમાં વ્યક્તિ પાછળનો અંદાજિત blur દેખાય છે. કેમેરા કે વ્યક્તિ ઝડપથી હલે ત્યારે preview થોડી વાર માટે અટકે છે. Settingsમાં Gradual blur with depth ચાલુ હોય તો ફોટો લીધા પછી અંતર પ્રમાણે blur થાય છે. Subject ઓળખાય નહીં તો ફોટો blur વગર સાચવવામાં આવે છે.
- HDR, AI અને Beauty અલગ રહે છે. મૂળ રંગો માટે Beauty બંધ અને Filter → Original રાખો.

## Night

- ચંદ્રના ચિહ્ન પર ટૅપ કરીને Auto, Handheld અથવા Tripod પસંદ કરો. Tripod માટે ફોન સ્થિર ટેકા પર મૂકો. પ્રકાશ અને હલનચલન પ્રમાણે 3થી 12 ફ્રેમનું આયોજન થાય છે. Flash On હોય તો એક ફોટો લેવાય છે. Nightમાં Auto flash બંધ રહે છે.
- Protect street lights ચાલુ હોય ત્યારે તેજ લાઇટ માટે ટૂંકા exposureની વધારાની ફ્રેમ વપરાઈ શકે છે. Shadow brightness ડાર્ક ભાગોમાં પ્રકાશ વધારવાનું પ્રમાણ નક્કી કરે છે. રંગીન લાઇટ અને એકદમ કાળા ભાગો પર તેની અસર મર્યાદિત છે.
- Hold still દેખાય ત્યાં સુધી ફોન સ્થિર રાખો. પછી થંબનેલ પરની રિંગમાં background processing ચાલુ રહે છે. Galleryમાં તૈયાર ફોટાના નામની શરૂઆત HDR_PORTRAIT_ અથવા HDR_NIGHT_ થી થાય છે.

## ફોટો લેવા માટે

- રોજિંદા ફોટા માટે HDR → Auto અને Style → Natural પસંદ કરો. એપ પહેલા લીધેલા ફોટામાં પ્રકાશ અને પડછાયા માપીને Off, Normal, High અથવા Extreme પસંદ કરે છે. તમે જાતે પણ ત્રણમાંથી કોઈ એક સ્તર પસંદ કરી શકો છો.
- કાળા કપડાં, વાળ કે દીવાલમાં દાણાદાર noise દેખાય તો AI → Balanced અજમાવો. અંધારામાં વ્યક્તિ સ્થિર હોય તો પાંચ ફ્રેમ સુધી લઈ શકે છે. હલનચલન હોય ત્યારે ઓછી ફ્રેમ લે છે.
- Beautyમાં Natural, Fresh, Soft અને Studio પ્રીસેટ છે. Texture વધારવાથી સ્કિનની ઝીણી વિગતો વધુ જળવાય છે. De-shine ચહેરા પરની ચમક ઘટાડે છે. ચહેરાના આકારના ફેરફારો માટે અલગ સ્લાઇડર છે.

## બારી સામે ફોટો

- બારીની સામે વ્યક્તિનો ફોટો લેતી વખતે Photo → HDR → Extreme → Natural પસંદ કરો. Flash, AI, Beauty બંધ અને Filtersમાં Original રાખો. Settingsમાં Underexposure (EV) → Auto અને Subject Lock ચાલુ રાખો.
- પહેલા સામાન્ય ફોટો દેખાશે. રિંગ પૂરી થયા પછી Galleryમાં HDR_EXTREME_ નામથી શરૂ થતો ફોટો તપાસો. HDR_ORIG_ નામથી શરૂ થતો ફોટો મૂળ છે. HDR_EDIT_ અન્ય ફેરફારો માટે છે. એપ છેલ્લી તસવીરમાં કેટલા વિસ્તારમાં HDR લાગ્યું અથવા કેમ ઓછું લાગ્યું એ ટૂંકમાં બતાવે છે.
- જરૂર હોય ત્યારે જ Settingsમાં Save short HDR test frame ચાલુ કરો. અલગ HDR_SHORT_ ફોટો સૌથી ઓછા નોંધાયેલા exposureનો JPEG છે. એમાં પણ બારી સાવ સફેદ હોય તો મૂળ બહારની વિગતો ઉપલબ્ધ ન હોઈ શકે. પરીક્ષણ પછી આ વિકલ્પ બંધ કરી શકો છો.

## ફોન પર શરૂઆત

Camera ખોલીને Camera permission આપો. Video પસંદ કરો ત્યારે microphoneની પરવાનગી આપો.

- બારી પાસે વ્યક્તિના ફોટા માટે **HDR → Extreme → Natural** અજમાવો. Settingsમાં Subject Lock અને Protect foreground with depth ચાલુ રાખો. ચહેરો અને કપડાં મૂળ ફોટાની સૌથી નજીક રાખવા AI અને Beauty બંધ રાખો અને Filtersમાં Original પસંદ કરો.
- ઓરડામાં noise માટે **AI → Balanced** અજમાવો. સ્થિર દૃશ્ય માટે Ultra વધુ ફ્રેમ લઈ શકે છે. AI અને HDR સ્વતંત્ર છે. AI, Beauty અને Filters ચાલુ કરશો તો તેમની અસર subject પર પણ થઈ શકે છે.
- Modeના નામ પર tap કરો અથવા preview કે mode bar પર આડું swipe કરો. પસંદ કરેલો mode shutterની ઉપર આવશે. ખુલ્લું menu બંધ કરવા બહાર tap કરો કે Back કરો.
- Focus માટે tap કરો. ઊભું swipe કરવાથી exposure બદલાય છે. લાંબું દબાવવાથી ઉપલબ્ધ હોય ત્યાં focus અને exposure lock થાય છે. Double tapથી tracking શરૂ થાય છે. Zoom માટે pinch કરો અથવા zoomના આંકડા પર આંગળી ફેરવો.
- Videoમાં ઉપરથી લાઇટ, resolution અને FPS પસંદ કરો. નીચે Filtersમાં દેખાવ અને strength સેટ કરો. ફોટો અને વિડિયોની filter settings અલગ રહે છે. Resolution અને FPS બદલવા પહેલાં recording બંધ કરો.
- પ્રથમ સામાન્ય ફોટો **DCIM/HdrCam**માં જાય છે. ત્યાર પછી વધારાની ફ્રેમ લેવામાં આવે છે. Shutter ફરી તૈયાર થાય ત્યારે બીજા ફોટા લઈ શકાય છે. થંબનેલની રિંગ background processing બતાવે છે. Video **Movies/HdrCam**માં જાય છે. ફોનની Gallery refresh થવામાં સમય લાગી શકે છે.
- **Keep unedited original** ચાલુ રાખશો તો મૂળ અને સફળતાથી process થયેલો ફોટો બંને રહે છે. પહેલો ફોટો sensorના મૂળ પ્રમાણમાં હોય છે. Ratio crop અને effects અંતિમ ફોટામાં લાગુ પડે છે.
- 1× પર RAW-assisted HDR વધારાનો સમય, memory અને storage લઈ શકે છે. પહેલાં આ વિકલ્પ બંધ રાખીને અજમાવો. RAW copy અલગ DNG ફાઇલ તરીકે save કરી શકાય છે.

## Android Studio build

Open the directory with settings.gradle.kts. Use JDK 17, SDK 35, build tools 34.0.0 and the included Gradle 8.9 wrapper. The first sync needs a network connection. A complete source archive includes the models. A Git checkout downloads the same models using the script below. It checks their SHA-256 hashes. GitHub Actions runs it automatically.

```sh
bash verification/fetch_models.sh
chmod +x gradlew
./gradlew testDebugUnitTest assembleDebug
```

On Windows use `gradlew.bat testDebugUnitTest assembleDebug`. Output is in `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions passes `-PciCamera=true` for `com.hdrcam.app.ci`. The default local debug package is `com.hdrcam.app.v3`. Release retains the original project identifier `com.hdrcam.app`. Release builds are unsigned until the signing step. A push to main with a commit message starting with `[release v3.5.1] ` builds, signs, verifies and publishes the APK and checksum for this version. Other pushes only build the debug artifact. Keep the signing key out of Git. To reuse a PKCS12 key with matching key and store passwords, configure the Actions secrets `HDRCAM_KEYSTORE_BASE64`, `HDRCAM_KEYSTORE_PASSWORD` and `HDRCAM_KEY_ALIAS`. Without them the 3.5.1 workflow uses a temporary key discarded after signing. A locally rebuilt APK needs the same key as an installed copy for an in-place update.

## Camera2 + OpenCV HDR

આ કોડ Camera 3.5.1ના Android 12+ પ્રોજેક્ટ માટે છે. Camera2 Android SDKમાં મળે છે. [app/build.gradle.kts](app/build.gradle.kts)માં HDR માટે વપરાતી મુખ્ય dependencies અહીં છે.

```kotlin
dependencies {
    implementation("org.opencv:opencv:4.10.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
```

Subject Lock અને Portrait માટે પ્રોજેક્ટની ML Kit, MediaPipe અને TensorFlow Lite dependencies પણ રાખવી. [મોડેલ સ્ક્રિપ્ટ](verification/fetch_models.sh) દરેક મોડેલની ફાઇલ ચકાસે છે.

1. [BurstCameraController](app/src/main/java/com/hdrcam/app/camera/BurstCameraController.kt) પહેલા 0 EV ફોટો સાચવે છે. [ShotPlan](app/src/main/java/com/hdrcam/app/data/ShotPlan.kt) પ્રકાશ અને હલનચલન પ્રમાણે બીજા એક્સપોઝર પસંદ કરે છે. Manual sensor હોય તો shutter time અને ISO બદલાય છે. બાકીના લેન્સ માટે ઉપલબ્ધ EV compensation વપરાય છે. વાસ્તવિક એક્સપોઝર મળ્યું હોય તો કૅમેરાના પરિણામથી ચકાસાય છે.
2. [Alignment](app/src/main/java/com/hdrcam/app/processor/Alignment.kt) નાના ગ્રે ફ્રેમ પર Lucas–Kanade optical flow આગળ અને પાછળ ચલાવે છે. RANSACથી વિશ્વસનીય પોઇન્ટ્સ પરથી ખસેડો, ફેરવણ અને સ્કેલનો અંદાજ મળે છે. પૂરતા પોઇન્ટ્સ ન મળે તો ECC અને ત્યારબાદ MTB અજમાવાય છે. મૂળ ફ્રેમ પર એક જ વાર warp થાય છે.
3. [ProportionalHdrMerger](app/src/main/java/com/hdrcam/app/processor/ProportionalHdrMerger.kt)માં બે સ્તરે બ્લેન્ડિંગ થાય છે. પ્રકાશની ધીમી બદલાવવાળી સપાટી અને બારીક ડિટેઇલને અલગ વજન મળે છે. [HighlightCurve](app/src/main/java/com/hdrcam/app/data/HighlightCurve.kt) ઓછા એક્સપોઝરવાળા ઉપયોગી પિક્સેલનો હિસ્ટોગ્રામ વાપરે છે.
4. હલતા પોઇન્ટ્સ અને લોકલ બ્રાઇટનેસનો તફાવત મળીને motion mask બનાવે છે. [EdgeMatte](app/src/main/java/com/hdrcam/app/processor/EdgeMatte.kt) મૂળ ફોટામાં કિનારીની આસપાસના રંગો પ્રમાણે Subject Lockની સીમા સુધારે છે. કૅમેરા હલે કે વિષય ખસે ત્યારે શંકાસ્પદ ભાગમાં મૂળ ફોટાને પ્રાધાન્ય મળે છે.
5. [HdrFinish](app/src/main/java/com/hdrcam/app/processor/HdrFinish.kt) સ્થિર, લગભગ તટસ્થ રંગવાળા ભાગોને આધારે ફ્રેમ વચ્ચેનો રંગભેદ ઘટાડે છે. છેવટે નવા પિક્સેલનું યોગદાન મળ્યું હોય ત્યાં bilateral filter નોઈઝ ઘટાડે છે. બધા એક્સપોઝરમાં સફેદ થઈ ગયેલી માહિતી પાછી મેળવી શકાતી નથી.

### Worker integration

[ImageProcessorWorker](app/src/main/java/com/hdrcam/app/processor/ImageProcessorWorker.kt)માં સંપૂર્ણ કોડ છે. નીચેનું Kotlin ઉદાહરણ એ જ પ્રોજેક્ટમાં એક ટૂંકા એક્સપોઝરને મર્જ કરે છે. OpenCV એક વાર ચાલુ કરીને આ ફંક્શન બેકગ્રાઉન્ડ થ્રેડ પર ચલાવવું. બંને ઇનપુટ એક જ દિશા અને માપના RGB CV_8UC3 અને guard એક ચેનલનો CV_32F confidence mask છે. પરત મળતા Matને વાપર્યા પછી release કરવો.

```kotlin
import com.hdrcam.app.data.CameraSettings
import com.hdrcam.app.processor.Alignment
import com.hdrcam.app.processor.ProportionalHdrMerger
import org.opencv.core.Mat

fun mergeShort(base: Mat, short: Mat, ev: Float, guard: Mat?, settings: CameraSettings): Mat {
    require(ev < 0f)
    val frame = Alignment.register(base, short) ?: return base.clone()
    frame.use {
        ProportionalHdrMerger(base, guard, settings).use { fusion ->
            try {
                fusion.merge(frame.rgb, ev, frame.motion)
                fusion.finish()
                return fusion.output
            } catch (e: Throwable) {
                fusion.output.release()
                throw e
            }
        }
    }
}
```

બર્સ્ટ માટે એક જ merger વાપરવો. સરખા EVના ફોટા પહેલા [TemporalStack](app/src/main/java/com/hdrcam/app/processor/TemporalStack.kt) વડે જોડવા. દરેક અલગ EVના ફ્રેમ માટે register અને merge ચલાવીને આખરે finish એક વાર ચલાવવું. WorkManagerમાં દરેક ફોટાની સેટિંગ્સ અને પસંદ કરેલી ફોકસની જગ્યા અલગ સચવાય છે.

## Capture and delivery

- An independent normal JPEG is written to private storage, flushed, copied to MediaStore, sample-decoded and published before the optional burst. A zero-row update is an error. The app retries unpublished, complete 3.x originals at next launch. If the camera never delivers a JPEG or storage is full, a save may be impossible.
- Additional requests arrive in groups of up to three. Equal exposures are grouped. The worker ranks the first three downscaled samples, aligns to the sharpest, then accumulates compatible pixels using local movement and colour checks. It processes photos sequentially through WorkManager. Android battery limits and thermal throttling can delay completion.
- A processed image uses a separate MediaStore item. Only after it passes verification can the unchanged safety item be removed. A concurrent edit, unknown generation or Keep original setting preserves it. Processing errors leave the original. An interrupted capture before queue submission can leave only the safety photo.
- Normal, High and Extreme target up to 3, 5 and 9 total frames with AI and Beauty off. Bright areas determine the shorter exposure. Manual underexposure, including −4 EV, is constrained by the lens and sensor. Normal can skip a burst when there is no clipping. Extreme with automatic underexposure probes at −4 EV. Where the frame budget allows, it also requests −2 EV and a deeper sample. If the first short JPEG still clips, the next deep request can reach −6 or −7 EV. If most of the sample is black, it can use −3 EV instead. Motion reduces this set. Hardware can clamp the requested exposure. Manual settings take precedence. Camera2 compensation-only lenses get a preview settling window. The merger blends usable samples according to signal level and ignores nearly identical, clipped or black samples. High and Extreme handle near-white windows below a peak of 250. The area message counts pixels receiving a highlight contribution before crop and further effects. It does not measure recovered detail. Smart permits an extra shadow exposure inside the budget. Flash, Night and manual Pro have separate capture paths.
- The first still provides the reference shutter time and ISO. Per-frame metadata is paired to JPEG timestamps. Changes in shutter time, ISO and reported post-RAW boost determine effective EV estimates, grouped to the closest quarter stop. Images with unchanged or reversed exposure are excluded from the short group. If metadata is missing, the app uses the requested manual value or the device-limited compensation. The measured EV message refers to the darkest saved short sample, which can still be rejected by alignment. When the first short frame still contains a blown area, automatic High and Extreme can direct exposure metering at that area on compensation-only lenses with AE regions. The display curve is fitted to the short-frame histogram over bright, unprotected background. No processing can recover detail missing from all frames.
- Natural separates the smooth exposure correction from fine detail in the aligned short frame. The two weights vary continuously with brightness and channel saturation. Subject Lock combines foreground confidence with optional relative depth, then uses local colour samples to position the transition in the full-size photo. Uncertain masks can suppress recovery. People, movement, green coverage, bright sky, backlighting, ISO and shadow area guide the burst length or exposure. Pets and other objects use general foreground segmentation, depth and motion cues. There is no dedicated animal species or animal eye classifier.
- AI profiles use up to 3, 5 or 8 equal-exposure frames in Photo and Portrait. Motion or faces can shorten the burst. Combined AI and HDR are capped at 12 frames. Tone, luma and chroma cleanup, dehaze, local detail and colour have separate controls. Eye AF uses human face landmarks and available focus regions. Detection and the ability to physically refocus vary by lens.
- Noise reduction estimates grain using local differences in shadows. It applies edge-aware lighting and separate luma and chroma cleanup. Beauty uses a separate colour guide from each face's cheek samples, landmark exclusions and user-adjustable texture retention. Preset shape controls are zero. Segmentation and landmarks use trained models. Noise reduction, scene choice and retouching use image-processing algorithms.
- The approach is inspired by Hasinoff et al., *Burst photography for high dynamic range and low-light imaging on mobile cameras* (2016). The primary merge operates on camera JPEGs with a safety exposure. Optional 1× RAW assistance integrates matched linear green-site samples from short Bayer frames, using local detail to supplement the darker JPEG before the masked merge. Mismatched timestamps, incompatible crops, poor correlation or unavailable RAW streams skip that enhancement. This is a hybrid implementation. Clipping in every frame, movement and segmentation errors can limit quality. JPEG re-encoding can change pixels.
- Video uses standard Camera2 sessions, H.264 and AAC. Offered profiles depend on the selected lens, exposed size and frame-duration information, available AE ranges and codec reports. Rates are targets. Actual frame delivery depends on lighting, GPU and device limits. Filters use an external texture and a shared RGB transform before the recorder. The fallback direct recorder offers Original only if the GPU session cannot be configured.
- Local models and licensing details are in licenses/MODELS.md. The optional general segmentation module is delivered by Play services. There is no photo upload in this processing pipeline.

## Portrait and Night processing

Each shot stores its tap or tracked point before the burst, in upright JPEG coordinates. Preview mirroring is undone before this point is used. The worker asks ML Kit for individual masks when available. It ranks foreground pixels by tap distance or by size and position, with connected regions and relative depth as local fallbacks. Group keeps the person mask. HDR and AI retain the combined scene mask independently. Overlapping subjects, low light and missing model data can reduce accuracy.

The portrait renderer uses inverse depth near the tap or a robust percentile across the chosen subject. It integrates three blur radii, or five at Ultra Quality when the depth range and blur radius allow. Ultra also checks fine line segments and refines alpha in overlapping full-resolution stripes. Object blur runs after capture. The person preview uses a lighter mask without depth. A missing depth map permits mask-only blur. If no valid mask remains the worker keeps the photo clear.

Night reserves an independent safety JPEG. When supported, subsequent nominally equal exposures trade integration time against ISO according to the profile, motion and people in the scene. Captures are checked against sensor results. Short exposures for lamps are merged separately. Temporal alignment and motion rejection precede a single denoising pass and edge-aware shadow lift. Night controls remain separate from the saved Photo HDR choice. Flash, low storage, movement, unsupported requests and alignment failure can reduce the usable count. All processing runs on-device.

## Stabilization and portrait implementation

The app requests optical stabilization on supported cameras. The GL encoder uses a 160 × 90 luminance probe with exposure-independent block matching, a consensus check, time-based motion smoothing and bounded horizontal and vertical correction. The finder shows the crop margin. The correction itself runs on recorded frames. It cannot repair motion blur, roll or rolling shutter. If GL is unavailable, a direct recorder may use standard Camera2 EIS up to 1080p30 when optical stabilization is inactive. See [Camera2 video stabilization](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#CONTROL_VIDEO_STABILIZATION_MODE) and [zoom ratio](https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#CONTROL_ZOOM_RATIO).

The saved image uses a six-class MediaPipe model for foreground, hair and facial skin in addition to the existing models. Facial hair protection uses local contrast and landmarks. The app processes photos on the device, including a fallback if model inference fails. No feature requires uploading a photo. When light is low and the subject stays still, Beauty can request 4–8 aligned exposures even with AI lighting off. Motion, flash, available storage, camera controls and alignment can limit the actual stack.

## Verification on a phone

- Compare saved selfies with readable text in both mirror settings. Switch to the rear camera during processing and check that the queued selfie keeps its original setting.
- Check grids at every ratio. Verify that the selected anti-banding option is supported after a lens change.
- Use the same subject at 1×, 1.5×, 2× and a higher supported zoom. Compare capture and preview with Beauty on and off.
- Record a walking clip at 1080p30 using Off, Normal, High and Extreme. Try both main and exposed ultra-wide cameras. Check field of view, borders, AV sync and dropped frames. Repeat at other supported rates.


1. With Original and Keep unedited original enabled, shoot a backlit subject and a bright window. Check both items in Gallery after processing. Compare hair, clothing, shadows and the window. Repeat with a moving subject.
2. With HDR off compare AI off, Balanced and Ultra on a textured, dark room. Check moving fingers and edges for ghosting. Test a few consecutive shots and switch apps after the queue starts.
3. Check all five mode centres and tap outside every panel. A dismissal should leave focus alone. Verify the shutter stays on the same axis.
4. Try each offered profile using both cameras. Compare a clip with Original and one with Mono. Check audio sync, orientation, torch, recording timer, playback and Gallery visibility.
5. Try optional RAW at 1× only after the standard path works. Check camera stability, duration and storage.

6. Compare Portrait at f/1.4, f/2.8 and f/16 against foliage and small lights. Check fine hair, glasses, a group, near objects, a scene without people, each bokeh shape and the unblurred fallback.
7. Compare Night Auto, Handheld and Tripod on the same street at dusk. Try a moving person, a static sign and a frame with a bright street light. Verify actual progress, follow-up shots and completion in Gallery.

8. Compare the MP rows with the Gallery details for an unedited 4:3 capture. Check the cropped result at 16:9 and 1:1. Select separate front and rear sizes, relaunch, switch to Video and return. Check for exactly 12 MP, 16 MP and 50 MP, including disabled rows. Verify that switching presets during processing preserves the size requested for each shot.
9. If offered, try a maximum-resolution capture and a slow JPEG burst. Check the full JPEG dimensions, the processed copy and RAW status. If the session is rejected, check that the retry avoids the rejected stream. Check a lens with no supported presets, then a downsampled capture with effects and HDR off.

10. Tap between two people at different distances. Repeat in Single Subject and Group. In Object, inspect both mirror stems, wheel spokes and open spaces between them. Compare Auto, Normal, High and Extreme on a dark pole against the sky and a wall near a window. Keep the original and a short frame for comparison.

Local tests exercise native and downsampled preset selection, crop estimates, settings, exposure planning, filters, failure paths and storage decisions. See verification/PipelineCheck.java and verification/ModeCheck.java for synthetic desktop OpenCV checks. These cannot prove device-specific Camera2, MediaStore, GPU or thermal behaviour.

## Reproducing the offline checks

After Gradle generates the debug classes, run the Java fixtures in `verification` with JDK 17. The classpath needs the debug classes, Kotlin stdlib 2.0.21, OpenPnP OpenCV 4.9.0-0, org.json 20240303 and SDK 35 android.jar in that order. Use a separate output folder for javac. Run BurstCheck, EdgeCheck, ModeCheck, PipelineCheck, UpdateCheck and VideoMotionCheck. The fixtures use synthetic images and motion. VideoShaderCheck.py checks the two encoder shaders on a desktop with EGL and GLES. These tests do not measure dropped frames, actual camera access, image quality or OIS on a physical device.
