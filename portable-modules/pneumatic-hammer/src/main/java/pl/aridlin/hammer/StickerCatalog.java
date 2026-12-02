package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class StickerCatalog {
    static final int COLORS = 8;
    static final List<String> DESIGNS = List.of(
        "Flame", "Soft Landing", "Made by Dwarfs", "Void Door Approved", "KuKirin Service",
        "Freshly Questionable", "Easily Distracted", "Emergency Goose", "Pretend It's Fine", "No Parking",
        "Ask Me About Cobblestone", "Warranty Void", "Loose Screws", "Shop Certified", "Read the Manual",
        "Barka FM", "Keep Upright", "Unpaid Overtime", "Handle with Snacks", "One More Block",
        "Potion Inspector", "Half Charged", "Top Heavy", "Qualified to Operate", "Less Than Perfect",
        "Warehouse Rat", "Watch Your Step", "No Sheep Were Consulted", "Mind the Gap", "Stick Around",
        "Mine Club", "Disco Mode", "Definitely Level", "The Good Pickaxe", "Suspicious Dust",
        "Permanently Temporary", "Rent Me", "Made Underground", "Do Not Feed", "Pocket Approved",
        "Lessa Silly", "KuKirin Service Department", "Barka FM Broadcast", "Wieśniuk & Sons", "Void Door Co.",
        "Rivet Works", "No Step", "Loaner Tool", "Hold My Birch", "Inspected by Nobody",
        "Do Not Lick", "Very Precise Estimates", "Heavy Equipment", "Two-Person Job", "Time Is Fake", "Quality Control");
    static final int COUNT = DESIGNS.size() * COLORS;
    static final int SHEET_WIDTH = 236, SHEET_HEIGHT = 122;
    static final int STICKERS_PER_SHEET = 10;

    static boolean valid(int id) { return id >= 0 && id < COUNT; }
    static String name(int id) { return DESIGNS.get(id / COLORS); }
    static int finish(int id) { return id % COLORS / 2; }
    static boolean fire(int id) { return id / COLORS == 0; }
    static boolean landing(int id) { return id / COLORS == 1; }

    record Print(int id, int x, int y, int width, int height, int rotation) {
        double radians() { return Math.toRadians(rotation); }

        boolean contains(double mx, double my) {
            double dx=mx-x, dy=my-y, c=Math.cos(radians()), s=Math.sin(radians());
            return Math.abs(dx*c+dy*s) <= width*.5 && Math.abs(-dx*s+dy*c) <= height*.5;
        }

        boolean inside() {
            double c=Math.abs(Math.cos(radians())), s=Math.abs(Math.sin(radians()));
            double xRadius=(width*c+height*s)*.5, yRadius=(width*s+height*c)*.5;
            return x-xRadius>=4 && x+xRadius<=SHEET_WIDTH-4 && y-yRadius>=4 && y+yRadius<=SHEET_HEIGHT-4;
        }

        boolean touches(Print other) {
            double dx=other.x-x, dy=other.y-y;
            for (double axis : new double[]{radians(),radians()+Math.PI/2,other.radians(),other.radians()+Math.PI/2}) {
                if (Math.abs(dx*Math.cos(axis)+dy*Math.sin(axis)) >= radius(axis)+other.radius(axis)+1.5) return false;
            }
            return true;
        }

        private double radius(double axis) {
            double relative=axis-radians();
            return (width*Math.abs(Math.cos(relative))+height*Math.abs(Math.sin(relative)))*.5;
        }
    }

    static List<Print> roll(long seed) {
        Random random=new Random(seed);
        List<Integer> ids=new ArrayList<>(STICKERS_PER_SHEET);
        int functional=-1;
        if (random.nextInt(7)==0) functional=random.nextInt(2*COLORS);
        while (ids.size()<STICKERS_PER_SHEET) {
            int id=ids.isEmpty() && functional>=0 ? functional : 2*COLORS+random.nextInt(COUNT-2*COLORS);
            if (ids.stream().noneMatch(known->known/COLORS==id/COLORS)) ids.add(id);
        }
        List<Print> placed=new ArrayList<>(ids.size());
        for (int id : ids) {
            int width=38+random.nextInt(14), height=Math.round(width*.75F);
            Print best=null;
            double bestScore=-Double.MAX_VALUE;
            for (int sample=0;sample<145;sample++) {
                int rotation=random.nextInt(39)-19;
                int x=13+random.nextInt(SHEET_WIDTH-26);
                double a=Math.toRadians(rotation);
                int surface=(int)Math.ceil((Math.abs(Math.sin(a))*width+Math.abs(Math.cos(a))*height)*.5)+5;
                Print candidate=new Print(id,x,surface,width,height,rotation);
                if (!fits(candidate,placed)) continue;
                // Feed in a rotated blank and settle it against the outlines beneath it.
                for (int y=surface+2;y<SHEET_HEIGHT;y+=2) {
                    Print next=new Print(id,x,y,width,height,rotation);
                    if (!fits(next,placed)) break;
                    candidate=next;
                }
                double score=candidate.y+random.nextDouble()*29-Math.abs(x-SHEET_WIDTH/2)*.018;
                if (score>bestScore) { best=candidate; bestScore=score; }
            }
            // Fall back to an exact broad search if an earlier label sheltered a free cavity.
            if (best==null) {
                for (int y=SHEET_HEIGHT-9;y>=10 && best==null;y--) {
                    for (int x=14;x<SHEET_WIDTH-14;x+=2) {
                        Print tucked=new Print(id,x,y,32,24,random.nextInt(31)-15);
                        if (fits(tucked,placed)) { best=tucked; break; }
                    }
                }
            }
            if (best==null) return roll(random.nextLong());
            placed.add(best);
        }
        double low=SHEET_HEIGHT, high=0;
        for (var sticker:placed) {
            double reach=sticker.radius(Math.PI/2);
            low=Math.min(low,sticker.y-reach);
            high=Math.max(high,sticker.y+reach);
        }
        int center=(int)Math.round((SHEET_HEIGHT-low-high)*.5);
        return placed.stream().map(sticker->new Print(sticker.id,sticker.x,sticker.y+center,sticker.width,sticker.height,sticker.rotation)).toList();
    }

    private static boolean fits(Print print,List<Print> placed) {
        return print.inside() && placed.stream().noneMatch(print::touches);
    }
}
