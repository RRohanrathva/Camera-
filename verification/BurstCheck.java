import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import com.hdrcam.app.processor.*;
import com.hdrcam.app.data.*;
import java.util.Random;
import java.util.Arrays;

/** Registration, local movement, colour consistency and stripe overlap checks. */
public class BurstCheck {
    static void check(boolean test,String why){if(!test) throw new AssertionError(why);}
    public static void main(String[] args) {
        nu.pattern.OpenCV.loadLocally();
        int w=640,h=480;
        Mat base=new Mat(h,w,CvType.CV_8UC3,Scalar.all(110));
        var random=new Random(928);
        for(int i=0;i<850;i++){
            int x=random.nextInt(w),y=random.nextInt(h);
            Imgproc.circle(base,new Point(x,y),3+random.nextInt(7),Scalar.all(30+random.nextInt(210)),-1);
        }
        Mat shift=Mat.eye(2,3,CvType.CV_32F);
        shift.put(0,2,new float[]{8}); shift.put(1,2,new float[]{-4});
        Mat moved=new Mat();
        Imgproc.warpAffine(base,moved,shift,base.size());
        Mat patch=moved.submat(132,268,202,320).clone();
        moved.submat(132,268,216,334).setTo(Scalar.all(110));
        patch.copyTo(moved.submat(132,268,216,334));
        moved.convertTo(moved,-1,.5);
        try(var reg=Alignment.INSTANCE.register(base,moved)) {
            check(reg!=null,"registration rejected");
            Mat restored=new Mat();
            reg.getRgb().convertTo(restored,-1,2);
            double mean=Core.norm(base.submat(20,460,360,600),restored.submat(20,460,360,600),
                Core.NORM_L1)/(440*240*3.);
            check(mean<4,"alignment residual "+mean);
            check(reg.getMotion()!=null && Core.countNonZero(reg.getMotion().submat(132,268,202,335))>40,
                "no moving feature evidence");
            System.out.printf("PASS alignment MAE %.2f, local outliers detected%n",mean);
            restored.release();
        }
        base.setTo(Scalar.all(254)); moved.setTo(Scalar.all(122));
        Mat mask=Mat.zeros(h,w,CvType.CV_8U);
        mask.submat(120,300,130,270).setTo(Scalar.all(255));
        try(var merge=new ProportionalHdrMerger(base,null,new CameraSettings())) {
            merge.merge(moved,-2f,mask); merge.finish();
            Mat out=merge.getOutput();
            check(out.get(180,210)[0]==254 && out.get(180,390)[0]<235,"motion rejection");
            out.release();
        }
        base.setTo(Scalar.all(165)); moved.setTo(new Scalar(76,80,84));
        mask.setTo(Scalar.all(0));
        float[] gain=HdrFinish.INSTANCE.balance(base,moved,mask,true);
        check(gain[0]>0 && gain[2]<0 && Math.abs(54*gain[0]+183*gain[1]+19*gain[2])<.001,"white balance");
        byte[] raw=new byte[w*h*3];
        for(int i=0;i<raw.length;i++) raw[i]=(byte)(196+random.nextInt(13));
        base.put(0,0,raw);
        byte[] confidence=new byte[w*h];
        Arrays.fill(confidence,0,(h-20)*w,(byte)50);
        Mat before=base.clone();
        HdrFinish.INSTANCE.clean(base,confidence);
        check(Core.norm(before.rowRange(h-20,h),base.rowRange(h-20,h),Core.NORM_INF)==0,"untouched area changed");
        check(Core.norm(before,base,Core.NORM_INF)>0,"noise unchanged");
        MatOfDouble mean=new MatOfDouble(),s0=new MatOfDouble(),s1=new MatOfDouble();
        Core.meanStdDev(before,mean,s0);Core.meanStdDev(base,mean,s1);
        check(s1.toArray()[0]<s0.toArray()[0],"grain increased");
        System.out.printf("PASS motion mask, neutral correction and noise SD %.2f -> %.2f%n",s0.toArray()[0],s1.toArray()[0]);
    }
}
