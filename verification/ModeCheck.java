import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import com.hdrcam.app.data.*;
import com.hdrcam.app.processor.*;
import java.util.Random;

/** Deterministic tests with artificial subjects and depth. See PipelineCheck for the classpath. */
public final class ModeCheck {
    static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static double contrast(Mat region) {
        MatOfDouble sigma=new MatOfDouble(), mean=new MatOfDouble();
        Core.meanStdDev(region, mean, sigma);
        double v=sigma.toArray()[0];
        mean.release(); sigma.release(); region.release();
        return v;
    }
    static Mat scene(int w,int h) {
        Mat im=new Mat(h,w,CvType.CV_8UC3);
        byte[] row=new byte[3*w];
        for(int y=0;y<h;y++) {
            for(int x=0;x<w;x++) {
                int light=((x/6+y/6)%2==0)?165:54;
                for(int c=0;c<3;c++) row[3*x+c]=(byte)light;
            }
            im.put(y,0,row);
        }
        return im;
    }
    public static void main(String[] args) {
        nu.pattern.OpenCV.loadLocally();
        var bokeh=PortraitBokehEngine.INSTANCE;
        Mat base=scene(600,400);
        Mat mask=Mat.zeros(400,600,CvType.CV_32F);
        Mat depth=new Mat(400,600,CvType.CV_32F,Scalar.all(2));
        depth.colRange(0,160).setTo(Scalar.all(9));
        depth.colRange(160,250).setTo(Scalar.all(6));
        mask.submat(50,350,250,350).setTo(Scalar.all(1));
        depth.submat(50,350,250,350).setTo(Scalar.all(8));
        base.submat(50,350,250,350).setTo(new Scalar(249,14,28));
        for(int i=0;i<8;i++) {
            Imgproc.line(base,new Point(340,105+i*8),new Point(378,100+i*8),new Scalar(15,18,19),2);
            Imgproc.line(mask,new Point(340,105+i*8),new Point(378,100+i*8),Scalar.all(1),2);
        }
        var selected=new Mat();
        mask.convertTo(selected,CvType.CV_8U,255);
        for(var style:BlurStyle.values()) {
            Mat out=base.clone();
            var status=bokeh.apply(out,mask,depth,style,1.4f,false);
            check(status==PortraitBokehEngine.Result.DEPTH,"missing depth");
            check(Core.norm(base,out,Core.NORM_INF,selected)==0,"changed subject or fine strands");
            double near=contrast(out.submat(45,350,20,125));
            double middle=contrast(out.submat(45,350,178,228));
            double far=contrast(out.submat(45,350,410,570));
            check(near>50 && middle<near && far<middle,"defocus must increase with distance");
            System.out.printf("PASS %s. Near/middle/far contrast %.2f / %.2f / %.2f%n",style,near,middle,far);
            out.release();
        }
        Mat clear=base.clone();
        check(bokeh.apply(clear,mask,depth,BlurStyle.CIRCULAR,16f,false)==PortraitBokehEngine.Result.DISABLED,"f16 off");
        check(bokeh.apply(clear,null,depth,BlurStyle.CIRCULAR,1.4f,false)==PortraitBokehEngine.Result.NO_SUBJECT,"missing person");
        Mat none=Mat.zeros(mask.size(),CvType.CV_32F);
        check(bokeh.apply(clear,none,null,BlurStyle.CIRCULAR,1.4f,false)==PortraitBokehEngine.Result.NO_SUBJECT,"empty scene");
        check(Core.norm(base,clear,Core.NORM_INF)==0,"unexpected defocus");
        check(bokeh.apply(clear,mask,none,BlurStyle.CIRCULAR,2.8f,false)==PortraitBokehEngine.Result.MASK,"flat depth fallback");
        var halo=new Mat(400,600,CvType.CV_8UC3,Scalar.all(73));
        halo.setTo(new Scalar(255,0,0),selected);
        var before=halo.clone();
        bokeh.apply(halo,mask,null,BlurStyle.CIRCULAR,1.4f,false);
        check(Core.norm(before,halo,Core.NORM_INF)<=1,"colour bleeding at boundary");
        var preview=base.clone();
        check(bokeh.apply(preview,mask,null,BlurStyle.CIRCULAR,2.8f,true)==PortraitBokehEngine.Result.MASK,"preview");
        check(Core.norm(base,preview,Core.NORM_INF)>20,"no preview effect");
        System.out.println("PASS no-subject guard, flat depth, hair, edge colour, live preview and blur off");
        // A full-size capture uses low-resolution model outputs. Confirm that
        // upsampling keeps a high-confidence foreground pixel sharp.
        var photo=scene(3000,4000);
        var human=Mat.zeros(256,256,CvType.CV_32F);
        human.submat(40,225,75,175).setTo(Scalar.all(1));
        var z=new Mat(256,256,CvType.CV_32F,Scalar.all(1));
        z.submat(40,225,75,175).setTo(Scalar.all(7));
        photo.submat(790,3440,930,1970).setTo(new Scalar(224,46,18));
        check(bokeh.apply(photo,human,z,BlurStyle.CIRCULAR,2.8f,false)==PortraitBokehEngine.Result.DEPTH,"full frame");
        check(photo.get(1500,1100)[0]==224 && photo.get(1500,1100)[2]==18,"full-size subject leaked");
        check(contrast(photo.submat(500,2500,200,700))<12,"full-size background remained sharp");
        photo.release(); human.release(); z.release();
        System.out.println("PASS 12 MP portrait with 256 x 256 masks");
        var shot=new Mat(385,480,CvType.CV_8UC3);
        var rand=new Random(206);
        var row=new byte[3*480];
        for(int y=0;y<shot.rows();y++) {
            for(int x=0;x<row.length;x++) row[x]=(byte)(27+rand.nextInt(21));
            shot.put(y,0,row);
        }
        shot.submat(15,130,40,180).setTo(new Scalar(255,198,86));
        shot.submat(280,370,285,430).setTo(Scalar.all(1));
        var original=shot.clone();
        var noLift=shot.clone();
        NightFinish.INSTANCE.apply(noLift,null,CameraSettings.Companion.fromJson("{\"nightLift\":0}"));
        NightFinish.INSTANCE.apply(shot,null,new CameraSettings());
        var region=new Rect(20,170,165,160);
        double outMean=Core.mean(shot.submat(region)).val[0];
        double beforeMean=Core.mean(original.submat(region)).val[0];
        double inNoise=contrast(original.submat(region)),outNoise=contrast(shot.submat(region));
        check(outMean>beforeMean+9 && outMean<80,"shadow lift");
        check(outNoise<inNoise,"night noise amplified");
        check(Math.abs(Core.mean(noLift.submat(region)).val[0]-beforeMean)<1,"zero shadow lift");
        check(Core.norm(shot.submat(30,110,60,150),original.submat(30,110,60,150),Core.NORM_INF)<=1,"lamp colour washed out");
        check(shot.get(305,345)[0]<=2,"black floor was raised");
        System.out.printf("PASS Night. Shadow mean %.2f -> %.2f, noise %.2f -> %.2f, lamp and blacks intact%n",beforeMean,outMean,inNoise,outNoise);
    }
}
