import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import com.hdrcam.app.processor.*;
import com.hdrcam.app.data.*;
import java.util.Arrays;

/** JVM regression images with known masks and depths. No handset photos. */
public final class EdgeCheck {
    static void check(boolean ok,String msg) {
        if(!ok) throw new AssertionError(msg);
    }
    public static void main(String[] args) {
        nu.pattern.OpenCV.loadLocally();
        for(String mode:new String[]{"NORMAL","HIGH","EXTREME"}) {
            var s=CameraSettings.Companion.fromJson("{\"hdr\":\""+mode+"\",\"style\":\"NATURAL\"}");
            for(int tint:new int[]{0,28}) ramp(s,tint);
            pole(s);
        }
        selection();
        wires();
    }
    static void ramp(CameraSettings s,int tint) {
        final int w=960,h=240;
        Mat a=new Mat(h,w,CvType.CV_8UC3),b=a.clone();
        byte[] row=new byte[w*3],dark=new byte[w*3];
        for(int x=0;x<w;x++) for(int c=0;c<3;c++) {
            int y=196+x/16-(c==0?0:tint);
            row[x*3+c]=(byte)y; dark[x*3+c]=(byte)(y-103);
        }
        for(int i=0;i<h;i++){a.put(i,0,row); b.put(i,0,dark);}
        try(var merger=new ProportionalHdrMerger(a,null,s)) {
            merger.merge(b,-3f);
            Mat out=merger.getOutput();
            int worst=0;
            for(int x=1;x<w;x++) {
                int drop=(int)(out.get(120,x-1)[0]-out.get(120,x)[0]);
                worst=Math.max(worst,drop);
            }
            System.out.printf("%s tint %d worst drop %d%n",s.getHdr(),tint,worst);
            check(worst<=4 && merger.getRecovered()>2000,"tone jump or disabled recovery");
            out.release();
        }
        a.release();b.release();
    }
    static void pole(CameraSettings s) {
        Mat base=new Mat(1536,1152,CvType.CV_8UC3,Scalar.all(254));
        Mat dark=new Mat(base.size(),base.type(),Scalar.all(142));
        base.colRange(576,594).setTo(Scalar.all(54));
        dark.colRange(576,594).setTo(Scalar.all(16));
        Mat m=Mat.zeros(256,256,CvType.CV_32F);
        m.colRange(128,132).setTo(Scalar.all(1));
        Mat lock=SceneModels.INSTANCE.protection(m,null,true);
        try(var merger=new ProportionalHdrMerger(base,lock,s)) {
            merger.merge(dark,-3f);
            Mat out=merger.getOutput();
            int white=0;
            for(int x=540;x<624;x++) {
                if(x>=576&&x<594) check(out.get(750,x)[0]==54,"pole changed");
                else if(out.get(750,x)[0]>248) white++;
            }
            System.out.printf("%s white sky pixels either side of pole %d%n",s.getHdr(),white);
            check(white<=2,"white contour");
            out.release();
        }
        m.release(); lock.release(); base.release(); dark.release();
    }
    static void selection() {
        int w=640,h=480;
        Mat base=new Mat(h,w,CvType.CV_8UC3);
        for(int x=0;x<w;x+=4) base.colRange(x,x+4).setTo(Scalar.all((x%8==0)?40:220));
        Mat mask=Mat.zeros(h,w,CvType.CV_32F);
        Mat z=new Mat(h,w,CvType.CV_32F,Scalar.all(2));
        mask.submat(80,410,230,420).setTo(Scalar.all(1));
        z.submat(80,410,230,420).setTo(Scalar.all(9));
        mask.submat(160,320,32,128).setTo(Scalar.all(1));
        z.submat(160,320,32,128).setTo(Scalar.all(4));
        var select=PortraitSelection.INSTANCE;
        float[] shape=new float[96*160]; Arrays.fill(shape,1f);
        var region=new PortraitSelection.Region(32,160,96,160,shape);
        Mat person=region.mask(w,h);
        check(Core.sumElems(person).val[0]==96*160 && person.get(162,33)[0]==1,"individual mask coordinates");
        person.release();
        for(var mode:PortraitMode.values()) {
            var aim=new PortraitPoint(.51f,.48f);
            var chosen=select.select(mask,null,aim,mode);
            check(chosen!=null && chosen.get(200,280)[0]>.95,"main subject lost");
            var settings=CameraSettings.Companion.fromJson("{\"portraitMode\":\""+mode.name()+"\"}");
            var matte=select.refine(base,chosen,mask,z,aim,settings);
            Mat out=base.clone();
            var status=PortraitBokehEngine.INSTANCE.apply(out,matte,z,BlurStyle.CIRCULAR,2.8f,false,true,mode,aim,mask);
            double change=Core.norm(base.submat(190,290,52,100),out.submat(190,290,52,100),Core.NORM_INF);
            check(Core.norm(base.submat(190,290,280,328),out.submat(190,290,280,328),Core.NORM_INF)==0,"subject changed");
            check(mode==PortraitMode.GROUP?change==0:change>40,"second subject in "+mode);
            System.out.printf("%s %s second subject change %.1f%n",mode,status,change);
            chosen.release();matte.release();out.release();
        }
        var tapped=select.select(mask,null,new PortraitPoint(.12f,.45f),PortraitMode.SINGLE);
        check(tapped.get(200,80)[0]>.95 && tapped.get(200,280)[0]<.05,"tap ignored");
        tapped.release();base.release();mask.release();z.release();
    }
    static void wires() {
        Mat gray=new Mat(480,640,CvType.CV_8U,Scalar.all(205));
        Mat m=Mat.zeros(gray.size(),CvType.CV_32F);
        m.submat(70,145,280,360).setTo(Scalar.all(1));
        m.submat(235,400,210,460).setTo(Scalar.all(1));
        Imgproc.line(gray,new Point(320,140),new Point(320,244),Scalar.all(12),2);
        Imgproc.line(gray,new Point(190,140),new Point(190,244),Scalar.all(12),2);
        PortraitSelection.INSTANCE.restoreLines(gray,m);
        check(m.get(190,320)[0]>.6,"mirror stem missed");
        check(m.get(190,190)[0]==0 && m.get(190,325)[0]==0,"background line attached");
        System.out.println("PASS slim stem, adjacent gap and detached line");
        gray.release();m.release();
    }
}
