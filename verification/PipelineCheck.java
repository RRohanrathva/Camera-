import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import com.hdrcam.app.data.*;
import com.hdrcam.app.processor.*;
import java.util.Random;

/** Desktop smoke test. Classpath needs the app debug classes, Kotlin stdlib,
 * org.json:json:20240303 before android.jar, and org.openpnp:opencv:4.9.0-0. Uses no camera or user photos. */
public final class PipelineCheck {
    static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }
    public static void main(String[] args) {
        nu.pattern.OpenCV.loadLocally();
        var finish=Finish.INSTANCE;
        Mat original=new Mat(640,480,CvType.CV_8UC3);
        byte[] data=new byte[640*480*3];
        var random=new Random(33);
        for(int y=0;y<640;y++) for(int x=0;x<480;x++) {
            int offset=3*(480*y+x);
            int pixel=y<190?255:(int)(25+random.nextDouble()*130);
            for(int n=0;n<3;n++) data[offset+n]=(byte)(pixel);
        }
        original.put(0,0,data);
        Mat darker=new Mat();
        original.convertTo(darker,-1,.5,0);
        var ref=original.clone();
        Mat guard=Mat.zeros(256,256,CvType.CV_32F);
        guard.colRange(0,128).setTo(Scalar.all(1.0));
        Mat blocked=SceneModels.INSTANCE.protection(guard,null,true);
        Mat aligned=Alignment.INSTANCE.align(original,darker);
        check(aligned!=null,"alignment failed");
        try(var merge=new ProportionalHdrMerger(original,blocked,new CameraSettings())) {
            merge.merge(aligned,-2f);
            Mat out=merge.getOutput();
            check(Core.norm(original,ref,Core.NORM_INF)==0,"input changed");
            check(Core.norm(original.colRange(0,240),out.colRange(0,240),Core.NORM_INF)==0,"protected subject changed");
            check(Core.norm(original.rowRange(190,640),out.rowRange(190,640),Core.NORM_INF)==0,"midtones changed");
            check(out.get(90,365)[0]<250,"highlight unchanged");
            System.out.println("PASS HDR protection, exposure recovery, alignment and midtones");
        }
        // Simulate an ISP that rolls window highlights down to 247. Mount a
        // bright protected object on the left and a plain indoor wall below.
        var window=original.clone();
        window.rowRange(0,190).setTo(new Scalar(245,247,248));
        var weak=window.clone();
        weak.rowRange(0,190).setTo(Scalar.all(245));
        var shortFrame=window.clone();
        shortFrame.rowRange(0,190).setTo(Scalar.all(121));
        shortFrame.submat(20,160,330,380).setTo(Scalar.all(171));
        var extreme=CameraSettings.Companion.fromJson("{\"hdr\":\"EXTREME\"}");
        try(var merge=new ProportionalHdrMerger(window,blocked,extreme)) {
            merge.merge(weak,-2f);
            check(merge.getRecovered()==0,"a second clipped window must not count as recovered");
            merge.merge(shortFrame,-4f);
            var out=merge.getOutput();
            double one=out.get(90,300)[1],two=out.get(90,350)[1];
            check(two-one>20 && two<241,"window structure missing");
            check(merge.getRecovered()>10000,"not enough usable window pixels");
            check(Core.norm(window.colRange(0,240),out.colRange(0,240),Core.NORM_INF)==0,"bright person changed");
            check(Core.norm(window.rowRange(190,640),out.rowRange(190,640),Core.NORM_INF)==0,"room changed");
            System.out.printf("PASS window tones 247/247 -> %.0f/%.0f with a real difference in the short frame%n",one,two);
        }
        Mat failClosed=SceneModels.INSTANCE.protection(null,null,true);
        check(Core.minMaxLoc(failClosed).minVal==1.0,"unguarded fallback");
        var emptyMask=Mat.zeros(256,256,CvType.CV_32F);
        var landscape=SceneModels.INSTANCE.protection(emptyMask,null,true);
        check(Core.minMaxLoc(landscape).maxVal==0,"valid empty landscape mask blocked sky");
        System.out.println("PASS empty landscape versus unavailable subject masks");
        var wide=finish.crop(original,9f/16);
        check(wide.cols()==360 && wide.rows()==640,"wide crop");
        var square=finish.crop(original,1f);
        check(square.rows()==480 && square.cols()==480,"square crop");
        var zero=original.clone();
        for(Look look:Look.values()) {
            finish.filter(zero,look,0);
            var full=original.clone();
            finish.filter(full,look,100);
            check(full.cols()==original.cols() && full.channels()==3,"color space mismatch");
            if(look!=Look.ORIGINAL) check(Core.norm(original,full,Core.NORM_INF)>0,"no effect for "+look);
            full.release();
        }
        check(Core.norm(original,zero,Core.NORM_INF)==0,"zero filter");
        finish.enhance(zero,guard,70);
        check(Core.norm(original,zero,Core.NORM_INF)>0,"enhancement missing");
        check(Core.norm(original.colRange(0,210),zero.colRange(0,210),Core.NORM_INF) <
              Core.norm(original.colRange(290,475),zero.colRange(290,475),Core.NORM_INF),"person attenuation");
        System.out.println("PASS all looks, zero strength, crop and local enhancement");
        // Two noisy dark walls and a moving square. Stack five frames.
        var noisy=new Mat(320,240,CvType.CV_8UC3);
        var seed=new Random(1309);
        byte[] pixels=new byte[(int)noisy.total()*3];
        for(int i=0;i<pixels.length;i++) pixels[i]=(byte)(47+seed.nextInt(23));
        noisy.put(0,0,pixels);
        var stack=new TemporalStack(noisy,true);
        for (int n=0;n<4;n++) {
            for(int i=0;i<pixels.length;i++) pixels[i]=(byte)(47+seed.nextInt(23));
            var alt=noisy.clone();
            alt.put(0,0,pixels);
            alt.submat(150,230,50,140).setTo(Scalar.all(142));
            stack.add(alt);
            alt.release();
        }
        var denoised=stack.getOutput();
        check(Core.norm(noisy.submat(150,230,50,140),denoised.submat(150,230,50,140),
            Core.NORM_INF)==0,"motion leaked into reference");
        var sigma=new MatOfDouble();
        var mean=new MatOfDouble();
        Core.meanStdDev(noisy,mean,sigma);
        double before=sigma.toArray()[0];
        Core.meanStdDev(denoised.rowRange(0,100),mean,sigma);
        double after=sigma.toArray()[0];
        System.out.printf("Stationary synthetic noise sigma %.2f -> %.2f%n",before,after);
        check(after<before*.70,"weak stationary denoising");
        var grainy=noisy.clone();
        var noiseOnly=CameraSettings.Companion.fromJson(
            "{\"smartLight\":false,\"texture\":false,\"color\":false,\"dehaze\":false}");
        var estimate=NoiseModel.INSTANCE.estimate(grainy);
        check(estimate>2 && estimate<10,"noise measurement");
        finish.enhance(grainy,null,75,noiseOnly);
        Core.meanStdDev(grainy,mean,sigma);
        double single=sigma.toArray()[0];
        check(single<before*.72,"single-frame cleanup");
        check(Math.abs(mean.toArray()[0]-58)<1,"colour cast on neutral grey");
        var disabled=CameraSettings.Companion.fromJson(
            "{\"smartLight\":false,\"texture\":false,\"color\":false,\"dehaze\":false,\"noise\":false}");
        var neutral=noisy.clone();
        finish.enhance(neutral,null,100,disabled);
        check(Core.norm(neutral,noisy,Core.NORM_INF)==0,"disabled AI controls");
        System.out.printf("PASS synthetic shadow noise, single-frame sigma %.2f -> %.2f%n",before,single);
        var odd=new Mat(385,327,CvType.CV_8UC3,new Scalar(55,62,68));
        var unedited=odd.clone();
        finish.enhance(odd,null,100,noiseOnly);
        check(Core.norm(odd,unedited,Core.NORM_INF)<2,"odd dimensions or strip boundary");
        var patch=new Mat(128,160,CvType.CV_8UC3,new Scalar(155,119,93));
        patch.colRange(0,23).setTo(new Scalar(16,15,13));
        patch.colRange(125,160).setTo(new Scalar(40,97,240));
        patch.submat(36,56,45,65).setTo(new Scalar(225,195,176));
        patch.submat(70,90,60,80).setTo(new Scalar(225,195,176));
        var faceMask=new Mat(128,160,CvType.CV_8UC1,Scalar.all(255));
        faceMask.submat(70,90,60,80).setTo(Scalar.all(0));
        var cheekPoints=java.util.List.of(new Point(35,66),new Point(95,66));
        int mid=SkinGuide.INSTANCE.refine(patch,faceMask,cheekPoints,75);
        check(mid>115 && mid<155,"cheek reference");
        check(faceMask.get(60,10)[0]==0 && faceMask.get(60,150)[0]==0,"hair or background selected");
        var patch0=patch.clone();
        SkinGuide.INSTANCE.reduceShine(patch,faceMask,mid,.9);
        check(patch.get(44,54)[0]<patch0.get(44,54)[0],"shine unchanged");
        check(Core.norm(patch.rowRange(60,128),patch0.rowRange(60,128),Core.NORM_INF)==0,
            "shine changed a protected feature or midtone");
        System.out.println("PASS adaptive skin, protected features and isolated shine control");
        var softened=new Mat();
        Imgproc.GaussianBlur(ref,softened,new Size(9,9),3.0);
        check(TemporalStack.Companion.sharpness(ref)>TemporalStack.Companion.sharpness(softened),
            "sharpness ranking");
        check(Core.norm(noisy,denoised,Core.NORM_INF)>0,"unchanged stack");
        System.out.println("PASS ghost rejection, denoising and sharp reference ranking");
        var luma=ImageOps.INSTANCE.gray(softened);
        var linear=new Mat();
        luma.convertTo(linear,CvType.CV_32F,1.0/255.0);
        Core.multiply(linear,linear,linear);
        var sum=Mat.zeros(luma.size(),CvType.CV_32F);
        var weights=Mat.zeros(luma.size(),CvType.CV_32F);
        check(RawHighlights.INSTANCE.accumulate(luma,linear,sum,weights),"RAW alignment");
        check(RawHighlights.INSTANCE.accumulate(luma,linear,sum,weights),"RAW second sample");
        check(Core.minMaxLoc(weights).maxVal==2.0,"RAW sample count");
        check(!RawHighlights.INSTANCE.accumulate(luma,linear.colRange(0,160),sum,weights),"RAW crop mismatch");
        System.out.println("PASS linear highlight alignment, accumulation and wrong-crop rejection");
    }
}
