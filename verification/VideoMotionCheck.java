import com.hdrcam.app.camera.FrameStabilizer;
import com.hdrcam.app.data.Steady;
import java.util.Random;

/** Synthetic integer-pixel jitter, changing exposure and an independent moving patch.
 * Measures residual translation of a textured background in the 160x90 probe.
 * Not a device benchmark or an end-to-end recording test. */
public final class VideoMotionCheck {
    static final int W=FrameStabilizer.W, H=FrameStabilizer.H;
    public static void main(String[] args) {
        var noise=new Random(238);
        int[] base=noise.ints(W*H,24,220).toArray();
        int[] frame=new int[W*H];
        double last=Double.POSITIVE_INFINITY;
        for(Steady level:Steady.values()) {
            var filter=new FrameStabilizer(level);
            var jitter=new Random(79);
            double total=0;
            int previousX=0,previousY=0;
            for(int i=0;i<180;i++) {
                int dx=jitter.nextInt(5)-2, dy=jitter.nextInt(5)-2;
                for(int y=0;y<H;y++) for(int x=0;x<W;x++) {
                    int sx=Math.floorMod(x-dx,W), sy=Math.floorMod(y-dy,H);
                    if(Math.abs(x-W/2)<24 && Math.abs(y-H/2)<22) sx=(x+i*5)%W;
                    frame[y*W+x]=base[sy*W+sx]+i%12;
                }
                filter.push(frame,(i+1)*33_333_333L);
                double rx=dx-filter.getTx()*W, ry=dy-filter.getTy()*H;
                int x=(int)Math.round(rx*1000), y=(int)Math.round(ry*1000);
                if(i>0) total+=Math.pow((x-previousX)/1000.,2)+Math.pow((y-previousY)/1000.,2);
                previousX=x; previousY=y;
            }
            double rms=Math.sqrt(total/179);
            System.out.printf("Residual translation, %s: %.3f probe pixels/frame%n",level.getLabel(),rms);
            if(rms>=last || (level!=Steady.OFF && rms>1)) throw new AssertionError("residual movement");
            last=rms;
        }
    }
}
