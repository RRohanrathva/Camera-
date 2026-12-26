import com.hdrcam.app.data.*;
import com.hdrcam.app.processor.*;
import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import java.util.Random;
import java.util.ArrayList;
import java.util.List;
import kotlin.Pair;

/** Synthetic camera fixtures, no photos required. Classpath as in PipelineCheck. */
public final class UpdateCheck {
    static void check(boolean ok,String why) { if(!ok) throw new AssertionError(why); }
    static double sigma(Mat x) {
        MatOfDouble a=new MatOfDouble(),b=new MatOfDouble();
        Core.meanStdDev(x,a,b); double s=b.toArray()[0]; a.release(); b.release(); return s;
    }
    public static void main(String[] args) {
        nu.pattern.OpenCV.loadLocally();
        int n=256;
        float[] logits=new float[n*n*6];
        for(int i=0;i<n*n;i++) {
            int x=i%n;
            int part=x<50 || x>205?0:i/n<60?1:3;
            logits[6*i+part]=8;
        }
        var parts=PortraitParts.Companion.decode(logits);
        check(parts.getHair().get(22,130)[0]>.96,"hair label");
        check(parts.getSkin().get(110,126)[0]>.96,"facial skin label");
        var saturated=Mat.ones(n,n,CvType.CV_32FC1);
        var matte=PortraitMasks.INSTANCE.combine(saturated,saturated,parts,new Size(n,n));
        check(matte.get(128,12)[0]<.1 && matte.get(128,120)[0]>.94,"overfilled mask fallback");
        var z=Mat.ones(n,n,CvType.CV_32FC1);
        check(PortraitMasks.INSTANCE.depthSubject(z)==null,"reject flat depth");
        z.colRange(50,206).setTo(new Scalar(8));
        var alternate=PortraitMasks.INSTANCE.depthSubject(z);
        check(alternate!=null && alternate.get(115,20)[0]<.05 && alternate.get(122,112)[0]>.95,"depth fallback");
        for(double zoom:new double[]{1,1.5,2,3}) {
            int size=480;
            Mat image=new Mat(size,size,CvType.CV_8UC3);
            var mask=Mat.zeros(size,size,CvType.CV_32FC1);
            int start=(int)(size*(.5-.145*zoom));
            mask.colRange(start,size-start).setTo(Scalar.all(1));
            byte[] b=new byte[size*size*3];
            new Random(49).nextBytes(b);
            image.put(0,0,b);
            var before=image.clone();
            var result=PortraitBokehEngine.INSTANCE.apply(image,mask,null,BlurStyle.CIRCULAR,2.0f,false);
            check(result==PortraitBokehEngine.Result.MASK,"no bokeh at "+zoom);
            check(Core.norm(before.colRange(start+1,size-start-1),image.colRange(start+1,size-start-1),Core.NORM_INF)==0,"subject changed");
            check(sigma(image.colRange(0,start-8))<sigma(before.colRange(0,start-8))*.5,"background stayed sharp");
            image.release(); mask.release(); before.release();
        }
        System.out.println("PASS simulated 1x, 1.5x, 2x, 3x portraits, subject preservation, label mapping and mask fallback");
        var face=new Mat(512,512,CvType.CV_8UC3,new Scalar(142,110,85));
        var patch=parts.patch(parts.getHair(),new Rect(80,10,180,200),face);
        check(patch.get(20,110)[0]>.9 && patch.get(155,110)[0]<.1,"mask placement");
        var allow=Mat.ones(face.size(),CvType.CV_32FC1);
        var skin=new Mat(face.size(),CvType.CV_8UC1,Scalar.all(255));
        Imgproc.circle(face,new Point(230,260),3,new Scalar(80,48,23),-1);
        Imgproc.line(face,new Point(210,340),new Point(350,340),new Scalar(64,38,20),2);
        FaceRetouch.INSTANCE.spots(face,skin,allow,1);
        check(face.get(260,230)[0]>110,"localized spot healing");
        check(face.get(340,280)[0]==64,"long detail changed");
        var points=new ArrayList<Pair<Double,Double>>();
        for(int i=0;i<478;i++) points.add(new Pair<>(.5,.5));
        int[] oval={10,338,297,332,284,251,389,356,454,323,361,288,397,365,379,378,400,377,152,148,176,149,150,136,172,58,132,93,234,127,162,21,54,103,67,109};
        for(int i=0;i<oval.length;i++) {
            double theta=2*Math.PI*i/oval.length;
            points.set(oval[i],new Pair<>(.5+.32*Math.sin(theta),.5-.42*Math.cos(theta)));
        }
        var config=CameraSettings.Companion.fromJson("{\"jaw\":60,\"underEye\":70,\"tone\":45,\"detail\":70,\"textureKeep\":100,\"smooth\":100,\"blemish\":90,\"relight\":60,\"contour\":80,\"eyeSize\":40}");
        var engine=BeautyEngine.INSTANCE;
        check(engine.applyFaces(face,config.getBeauty(),1,List.of(),parts)==0,"empty face should not be counted");
        check(engine.applyFaces(face,config.getBeauty(),1,List.of(points),parts)==1,"processing status");
        check(face.get(250,175)[0]>144,"full texture blocked lighting");
        check(face.get(0,0)[0]==142,"outside face changed");
        System.out.println("PASS localized retouch, protected line, face detection status and full texture lighting");
        parts.close();
    }
}
