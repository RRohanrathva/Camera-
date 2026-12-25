# HdrCam 3.2

Camera2 · Kotlin · Jetpack Compose · Android 12 and later · arm64-v8a

## ફોટો લેવા માટે

- રોજિંદા ફોટા માટે HDR → Auto અને Style → Natural પસંદ કરો. એપ પહેલા લીધેલા ફોટામાં પ્રકાશ અને પડછાયા માપીને Off, Normal, High અથવા Extreme પસંદ કરે છે. તમે જાતે પણ ત્રણમાંથી કોઈ એક સ્તર પસંદ કરી શકો છો.
- કાળા કપડાં, વાળ કે દીવાલમાં દાણાદાર noise દેખાય તો AI → Balanced અજમાવો. અંધારામાં વ્યક્તિ સ્થિર હોય તો પાંચ ફ્રેમ સુધી લઈ શકે છે. હલનચલન હોય ત્યારે ઓછી ફ્રેમ લે છે.
- Beautyમાં Natural, Light અને Studio પ્રીસેટ છે. Texture વધારવાથી સ્કિનની ઝીણી વિગતો વધુ જળવાય છે. De-shine ચહેરા પરની ચમક ઘટાડે છે. ચહેરાના આકારના ફેરફારો માટે અલગ સ્લાઇડર છે.
- GitHub Actionsમાં main branch પર push કર્યા પછી build શરૂ થાય છે. સફળ runના Artifactsમાંથી HdrCam-3.2-debug ડાઉનલોડ કરીને ZIP ખોલો. તેમાં app-debug.apk મળશે. GitHub buildનું package અલગ છે એટલે અગાઉની 3.1ની સાથે રાખી શકાય છે. નવા runnerની signing key બદલાઈ શકે એટલે બે GitHub builds વચ્ચે સીધું update ન પણ થાય.

## બારી સામે ફોટો

- બારીની સામે વ્યક્તિનો ફોટો લેતી વખતે Photo → HDR → Extreme → Natural પસંદ કરો. Flash, AI, Beauty બંધ અને Filtersમાં Original રાખો. Settingsમાં Underexposure (EV) → Auto અને Subject Lock ચાલુ રાખો.
- પહેલા સામાન્ય ફોટો દેખાશે. રિંગ પૂરી થયા પછી Galleryમાં HDR_EXTREME_ નામથી શરૂ થતો ફોટો તપાસો. HDR_ORIG_ નામથી શરૂ થતો ફોટો મૂળ છે. HDR_EDIT_ અન્ય ફેરફારો માટે છે. એપ છેલ્લી તસવીરમાં કેટલા વિસ્તારમાં HDR લાગ્યું અથવા કેમ ઓછું લાગ્યું એ ટૂંકમાં બતાવે છે.
- જરૂર હોય ત્યારે જ Settingsમાં Save short HDR test frame ચાલુ કરો. અલગ HDR_SHORT_ ફોટો સૌથી ઓછા નોંધાયેલા exposureનો JPEG છે. એમાં પણ બારી સાવ સફેદ હોય તો મૂળ બહારની વિગતો ઉપલબ્ધ ન હોઈ શકે. પરીક્ષણ પછી આ વિકલ્પ બંધ કરી શકો છો.

## ફોન પર શરૂઆત

આ APK **HdrCam 3.2** તરીકે જૂની appની સાથે install થાય છે. જૂની appની private files અને settings આમાં આવતી નથી. જૂની app કાઢવાની જરૂર નથી. Camera permission આપો. Video પસંદ કરો ત્યારે microphoneની પરવાનગી આપો.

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

On Windows use `gradlew.bat testDebugUnitTest assembleDebug`. Output is in `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions passes `-PciCamera=true` for `com.hdrcam.app.ci`. The default local debug package is `com.hdrcam.app.v3`. Release retains the original project identifier `com.hdrcam.app`. To publish, configure a private release signing key. The inherited release build type points to the debug key. Signing keys are excluded from this archive. A locally rebuilt APK needs the same key as an installed copy for an in-place update.

## Capture and delivery

- An independent normal JPEG is written to private storage, flushed, copied to MediaStore, sample-decoded and published before the optional burst. A zero-row update is an error. The app retries unpublished, complete 3.x originals at next launch. If the camera never delivers a JPEG or storage is full, a save may be impossible.
- Additional requests arrive in groups of up to three. Equal exposures are grouped. The worker ranks the first three downscaled samples, aligns to the sharpest, then accumulates compatible pixels using local movement and colour checks. It processes photos sequentially through WorkManager. Android battery limits and thermal throttling can delay completion.
- A processed image uses a separate MediaStore item. Only after it passes verification can the unchanged safety item be removed. A concurrent edit, unknown generation or Keep original setting preserves it. Processing errors leave the original. An interrupted capture before queue submission can leave only the safety photo.
- Normal, High and Extreme target up to 3, 5 and 9 total frames with AI off. Bright areas determine the shorter exposure. Manual underexposure, including −4 EV, is constrained by the lens and sensor. Normal can skip a burst when there is no clipping. Extreme with automatic underexposure probes at −4 EV. Where the frame budget allows, it also requests −2 EV and a deeper sample. If the first short JPEG still clips, the next deep request can reach −6 or −7 EV. If most of the sample is black, it can use −3 EV instead. Motion reduces this set. Hardware can clamp the requested exposure. Manual settings take precedence. Camera2 compensation-only lenses get a preview settling window. The merger blends usable samples according to signal level and ignores nearly identical, clipped or black samples. High and Extreme handle near-white windows below a peak of 250. The area message counts pixels receiving a highlight contribution before crop and further effects. It does not measure recovered detail. Smart permits an extra shadow exposure inside the budget. Flash, Night and manual Pro have separate capture paths.
- The first still provides the reference shutter time and ISO. Per-frame metadata is paired to JPEG timestamps. Changes in shutter time, ISO and reported post-RAW boost determine effective EV estimates, grouped to the closest quarter stop. Images with unchanged or reversed exposure are excluded from the short group. If metadata is missing, the app uses the requested manual value or the device-limited compensation. The measured EV message refers to the darkest saved short sample, which can still be rejected by alignment. When the first short frame still contains a blown area, automatic High and Extreme can direct exposure metering at that area on compensation-only lenses with AE regions. The display curve is fitted to the short-frame histogram over bright, unprotected background. No processing can recover detail missing from all frames.
- Natural uses a narrow highlight gate. Subject Lock combines foreground confidence with optional relative depth. Uncertain masks can suppress recovery. People, movement, green coverage, bright sky, backlighting, ISO and shadow area guide the burst length or exposure. Pets and other objects use general foreground segmentation, depth and motion cues. There is no dedicated animal species or animal eye classifier.
- AI profiles use up to 3, 5 or 8 equal-exposure frames in Photo and Portrait. Motion or faces can shorten the burst. Combined AI and HDR are capped at 12 frames. Tone, luma and chroma cleanup, dehaze, local detail and colour have separate controls. Eye AF uses human face landmarks and available focus regions. Detection and the ability to physically refocus vary by lens.
- Noise reduction estimates grain using local differences in shadows. It applies edge-aware lighting and separate luma and chroma cleanup. Beauty uses a separate colour guide from each face's cheek samples, landmark exclusions and user-adjustable texture retention. Preset shape controls are zero. Segmentation and landmarks use trained models. Noise reduction, scene choice and retouching use image-processing algorithms.
- The approach is inspired by Hasinoff et al., *Burst photography for high dynamic range and low-light imaging on mobile cameras* (2016). The primary merge operates on camera JPEGs with a safety exposure. Optional 1× RAW assistance integrates matched linear green-site samples from short Bayer frames, using local detail to supplement the darker JPEG before the masked merge. Mismatched timestamps, incompatible crops, poor correlation or unavailable RAW streams skip that enhancement. This is a hybrid implementation. Clipping in every frame, movement and segmentation errors can limit quality. JPEG re-encoding can change pixels.
- Video uses standard Camera2 sessions, H.264 and AAC. Offered profiles depend on the selected lens, exposed size and frame-duration information, available AE ranges and codec reports. Rates are targets. Actual frame delivery depends on lighting, GPU and device limits. Filters use an external texture and a shared RGB transform before the recorder. The fallback direct recorder offers Original only if the GPU session cannot be configured.
- Local models and licensing details are in licenses/MODELS.md. The optional general segmentation module is delivered by Play services. There is no photo upload in this processing pipeline.

## Verification on a phone

1. With Original and Keep unedited original enabled, shoot a backlit subject and a bright window. Check both items in Gallery after processing. Compare hair, clothing, shadows and the window. Repeat with a moving subject.
2. With HDR off compare AI off, Balanced and Ultra on a textured, dark room. Check moving fingers and edges for ghosting. Test a few consecutive shots and switch apps after the queue starts.
3. Check all five mode centres and tap outside every panel. A dismissal should leave focus alone. Verify the shutter stays on the same axis.
4. Try each offered profile using both cameras. Compare a clip with Original and one with Mono. Check audio sync, orientation, torch, recording timer, playback and Gallery visibility.
5. Try optional RAW at 1× only after the standard path works. Check camera stability, duration and storage.

Local tests exercise settings, exposure planning, filters, failure paths and storage decisions. See verification/PipelineCheck.java for synthetic desktop OpenCV checks. These cannot prove device-specific Camera2, MediaStore, GPU or thermal behaviour.
