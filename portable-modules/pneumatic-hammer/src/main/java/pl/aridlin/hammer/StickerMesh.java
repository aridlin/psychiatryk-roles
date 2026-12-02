package pl.aridlin.hammer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.EnumMap;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

final class StickerMesh {
    private static final int GRID=8;
    private static final double EPS=.00001;
    record Frame(float width,float height,float centerX,float centerY) {}
    record Hit(float depth,int part) {}
    record SurfacePoint(float u,float v) {}
    record Bounds(Vec3 min,Vec3 max) {
        Vec3 span() { return max.subtract(min); }

        Vec3 normalize(Vec3 p) {
            Vec3 span=span();
            return new Vec3((p.x-min.x)/span.x,(p.y-min.y)/span.y,(p.z-min.z)/span.z);
        }

        Frame frame(Direction face) {
            float u=(StickerWorld.faceU(face,min.x,min.z)+StickerWorld.faceU(face,max.x,max.z))*.5F-.5F;
            float v=(StickerWorld.faceV(face,min.y,min.z)+StickerWorld.faceV(face,max.y,max.z))*.5F-.5F;
            Vec3 span=span();
            return new Frame((float)(face.getAxis()==Direction.Axis.X?span.z:span.x),
                (float)(face.getAxis()==Direction.Axis.Y?span.z:span.y),u,v);
        }
    }

    private record Triangle(Vec3 a,Vec3 b,Vec3 c,Vec3 normal,BakedQuad texture,int corner,int part) {}
    private record Projected(float ax,float ay,float bx,float by,float cx,float cy,float za,float zb,float zc,
                             float inv,BakedQuad texture,int corner,int part) {
        static Projected make(Triangle t,Bounds box,Direction face) {
            Vec3 a=box.normalize(t.a), b=box.normalize(t.b), c=box.normalize(t.c);
            float ax=StickerWorld.faceU(face,a.x,a.z), bx=StickerWorld.faceU(face,b.x,b.z), cx=StickerWorld.faceU(face,c.x,c.z);
            float ay=StickerWorld.faceV(face,a.y,a.z), by=StickerWorld.faceV(face,b.y,b.z), cy=StickerWorld.faceV(face,c.y,c.z);
            float det=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy);
            return Math.abs(det)<EPS?null:new Projected(ax,ay,bx,by,cx,cy,depth(a,face),depth(b,face),depth(c,face),1/det,t.texture,t.corner,t.part);
        }
        private static float depth(Vec3 p,Direction face) {
            return (float)switch (face) {
                case SOUTH->p.z; case NORTH->1-p.z; case EAST->p.x; case WEST->1-p.x; case UP->p.y; case DOWN->1-p.y;
            };
        }
        private float weightA(float u,float v) { return ((by-cy)*(u-cx)+(cx-bx)*(v-cy))*inv; }
        private float weightB(float u,float v) { return ((cy-ay)*(u-cx)+(ax-cx)*(v-cy))*inv; }

        private float plane(float u,float v) {
            float a=weightA(u,v), b=weightB(u,v);
            return a*za+b*zb+(1-a-b)*zc;
        }

        float at(float u,float v) {
            float a=weightA(u,v), b=weightB(u,v);
            float c=1-a-b;
            if (a<-.0002F||b<-.0002F||c<-.0002F||texture!=null&&!StickerClient.opaque(texture,corner,a,b,c)) return Float.NaN;
            return a*za+b*zb+c*zc;
        }
    }

    private final Bounds bounds;
    private final EnumMap<Direction,List<List<Projected>>> faces=new EnumMap<>(Direction.class);
    final boolean empty;

    private StickerMesh(List<Triangle> triangles) {
        empty=triangles.isEmpty();
        double[] edges={0,0,0,1,1,1};
        if (!empty) {
            java.util.Arrays.fill(edges,0,3,Double.POSITIVE_INFINITY);
            java.util.Arrays.fill(edges,3,6,Double.NEGATIVE_INFINITY);
            for (var tri:triangles) {
                fit(edges,tri.a); fit(edges,tri.b); fit(edges,tri.c);
            }
            for (int i=0;i<3;i++) if (edges[i+3]-edges[i]<.025) {
                edges[i]-=.0125;
                edges[i+3]+=.0125;
            }
        }
        bounds=new Bounds(new Vec3(edges[0],edges[1],edges[2]),new Vec3(edges[3],edges[4],edges[5]));
        for (Direction side:Direction.values()) {
            List<List<Projected>> bins=new ArrayList<>(GRID*GRID);
            for (int i=0;i<GRID*GRID;i++) bins.add(new ArrayList<>());
            for (Triangle tri:triangles) {
                if (tri.normal.dot(Vec3.atLowerCornerOf(side.getNormal()))<.14) continue;
                var quad=Projected.make(tri,bounds,side);
                if (quad==null) continue;
                int minX=cell(Math.min(quad.ax,Math.min(quad.bx,quad.cx))), maxX=cell(Math.max(quad.ax,Math.max(quad.bx,quad.cx)));
                int minY=cell(Math.min(quad.ay,Math.min(quad.by,quad.cy))), maxY=cell(Math.max(quad.ay,Math.max(quad.by,quad.cy)));
                for (int y=minY;y<=maxY;y++) for (int x=minX;x<=maxX;x++) bins.get(y*GRID+x).add(quad);
            }
            faces.put(side,bins);
        }
    }

    private static void fit(double[] edges,Vec3 p) {
        edges[0]=Math.min(edges[0],p.x); edges[3]=Math.max(edges[3],p.x);
        edges[1]=Math.min(edges[1],p.y); edges[4]=Math.max(edges[4],p.y);
        edges[2]=Math.min(edges[2],p.z); edges[5]=Math.max(edges[5],p.z);
    }

    private static int cell(float r) { return Math.clamp((int)(r*GRID),0,GRID-1); }
    Bounds bounds() { return bounds; }

    Hit hit(Direction face,float u,float v,int part) {
        if (u<0||u>1||v<0||v>1) return null;
        Hit best=null;
        for (Projected t:faces.get(face).get(cell(v)*GRID+cell(u))) {
            if (part>=0&&t.part!=part) continue;
            float value=t.at(u,v);
            if (!Float.isNaN(value)&&(best==null||value>best.depth)) best=new Hit(value,t.part);
        }
        return best;
    }

    SurfacePoint aim(Direction face,float farU,float farV,float nearU,float nearV) {
        float nearest=-1;
        SurfacePoint result=null;
        float rangeU=nearU-farU, rangeV=nearV-farV;
        var bins=faces.get(face);
        for (int y=cell(Math.min(farV,nearV));y<=cell(Math.max(farV,nearV));y++) {
            for (int x=cell(Math.min(farU,nearU));x<=cell(Math.max(farU,nearU));x++) {
                for (var surface:bins.get(y*GRID+x)) {
                    // Both the view ray and the triangle depth are linear in this coordinate.
                    float base=surface.plane(farU,farV);
                    float slope=1-surface.plane(nearU,nearV)+base;
                    if (Math.abs(slope)<EPS) continue;
                    float d=base/slope;
                    if (d<-.0002F||d>1.0002F||d<=nearest) continue;
                    float u=farU+d*rangeU, v=farV+d*rangeV;
                    if (u<0||u>1||v<0||v>1||Float.isNaN(surface.at(u,v))) continue;
                    nearest=d;
                    result=new SurfacePoint(u,v);
                }
            }
        }
        return result;
    }

    float depth(Direction face,float u,float v,int part) {
        Hit result=hit(face,u,v,part);
        return result==null?Float.NaN:result.depth;
    }

    private static Vec3 bakedPoint(BakedQuad quad,int i) {
        int[] data=quad.getVertices();
        int at=i*(data.length/4);
        return new Vec3(Float.intBitsToFloat(data[at]),Float.intBitsToFloat(data[at+1]),Float.intBitsToFloat(data[at+2]));
    }

    static StickerMesh shield() {
        var box=new Capture();
        // Vanilla's built-in renderer rotates its model by scaling Y and Z by -1.
        cuboid(box,new Vec3(-6/16.0,-11/16.0,1/16.0),new Vec3(6/16.0,11/16.0,2/16.0));
        cuboid(box,new Vec3(-1/16.0,-3/16.0,-5/16.0),new Vec3(1/16.0,3/16.0,1/16.0));
        return box.finish();
    }

    private static void cuboid(Capture mesh,Vec3 min,Vec3 max) {
        for (Direction side:Direction.values()) {
            var normal=Vec3.atLowerCornerOf(side.getNormal());
            Direction.Axis axis=side.getAxis();
            var a=new Vec3(axis==Direction.Axis.X && side.getStepX()>0?max.x:min.x,
                axis==Direction.Axis.Y && side.getStepY()>0?max.y:min.y,
                axis==Direction.Axis.Z && side.getStepZ()>0?max.z:min.z);
            var u=axis==Direction.Axis.X?new Vec3(0,0,max.z-min.z):new Vec3(max.x-min.x,0,0);
            var v=axis==Direction.Axis.Y?new Vec3(0,0,max.z-min.z):new Vec3(0,max.y-min.y,0);
            mesh.triangle(a,a.add(u),a.add(u).add(v),normal,0);
            mesh.triangle(a,a.add(u).add(v),a.add(v),normal,0);
        }
    }

    static StickerMesh baked(BakedModel model) {
        return baked(model, index->0);
    }

    static StickerMesh baked(BakedModel model,java.util.function.IntUnaryOperator parts) {
        List<Triangle> triangles=new ArrayList<>();
        int index=0;
        for (int d=-1;d<6;d++) {
            for (BakedQuad quad:model.getQuads(null,d<0?null:Direction.from3DDataValue(d),RandomSource.create(42))) {
                Vec3 normal=Vec3.atLowerCornerOf(quad.getDirection().getNormal());
                int part=parts.applyAsInt(index++);
                for (int i=1;i<=2;i++) triangles.add(new Triangle(bakedPoint(quad,0),bakedPoint(quad,i),
                    bakedPoint(quad,i+1),normal,quad,i,part));
            }
        }
        return new StickerMesh(triangles);
    }

    static final class Capture implements VertexConsumer {
        private final List<Triangle> data=new ArrayList<>();
        private final Vec3[] current=new Vec3[4];
        private final Vec3[] normals=new Vec3[4];
        private int size;

        void triangle(Vec3 a,Vec3 b,Vec3 c,Vec3 normal,int part) {
            data.add(new Triangle(a,b,c,normal,null,0,part));
        }

        @Override public VertexConsumer addVertex(float x,float y,float z) {
            size++;
            current[(size-1)%4]=new Vec3(x,y,z);
            return this;
        }
        @Override public VertexConsumer setColor(int r,int g,int b,int a) { return this; }
        @Override public VertexConsumer setUv(float u,float v) { return this; }
        @Override public VertexConsumer setUv1(int u,int v) { return this; }
        @Override public VertexConsumer setUv2(int u,int v) { return this; }
        @Override public VertexConsumer setNormal(float x,float y,float z) {
            normals[(size-1)%4]=new Vec3(x,y,z);
            if (size%4==0) {
                var normal=normals[0].add(normals[1]).add(normals[2]).add(normals[3]).normalize();
                triangle(current[0],current[1],current[2],normal,0);
                triangle(current[0],current[2],current[3],normal,0);
            }
            return this;
        }

        StickerMesh finish() { return new StickerMesh(data); }
    }
}
