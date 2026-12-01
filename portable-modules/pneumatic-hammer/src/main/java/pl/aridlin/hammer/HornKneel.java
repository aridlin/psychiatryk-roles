package pl.aridlin.hammer;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

public final class HornKneel {
    private final ModelPart right = leg(0, 16, false, 0);
    private final ModelPart left = leg(16, 48, true, 0);
    private final ModelPart rightPants = leg(0, 32, false, .25F);
    private final ModelPart leftPants = leg(0, 48, true, .25F);
    private ModelPart[] shifted;
    private PartPose[] standing;

    public static float amount(Player player, float partial) {
        float amount = 0;
        for (var horn : player.level().getEntitiesOfClass(HornOBoom.Mounted.class, player.getBoundingBox().inflate(3))) {
            amount = Math.max(amount, horn.kneel(player, partial));
        }
        return amount;
    }

    public void restore() {
        if (shifted == null) return;
        for (int i = 0; i < shifted.length; i++) shifted[i].loadPose(standing[i]);
        shifted = null;
    }

    public void apply(PlayerModel<?> model, Player player, float amount) {
        shifted = new ModelPart[] {model.head, model.hat, model.body, model.jacket,
            model.rightArm, model.leftArm, model.rightSleeve, model.leftSleeve};
        standing = new PartPose[shifted.length];
        for (int i = 0; i < shifted.length; i++) {
            standing[i] = shifted[i].storePose();
            shifted[i].y += 4.7F * amount;
            shifted[i].z -= .6F * amount;
        }
        model.body.xRot += .16F * amount;
        model.jacket.copyFrom(model.body);
        boolean leftLeads = player.getMainArm() == HumanoidArm.RIGHT;
        poseLeg(right, model.rightLeg, !leftLeads, amount);
        poseLeg(left, model.leftLeg, leftLeads, amount);
        poseLeg(rightPants, model.rightPants, !leftLeads, amount);
        poseLeg(leftPants, model.leftPants, leftLeads, amount);
    }

    public Iterable<ModelPart> parts(PlayerModel<?> model, Iterable<ModelPart> parts) {
        if (shifted == null) return parts;
        var adjusted = new ArrayList<ModelPart>();
        for (var part : parts) {
            if (part == model.rightLeg) adjusted.add(right);
            else if (part == model.leftLeg) adjusted.add(left);
            else if (part == model.rightPants) adjusted.add(rightPants);
            else if (part == model.leftPants) adjusted.add(leftPants);
            else adjusted.add(part);
        }
        return adjusted;
    }

    private static void poseLeg(ModelPart part, ModelPart standing, boolean lead, float amount) {
        part.copyFrom(standing);
        part.visible = standing.visible;
        part.skipDraw = standing.skipDraw;
        part.y += 4.7F * amount;
        part.xRot = Mth.lerp(amount, standing.xRot, lead ? -1.32F : .36F);
        part.yRot = Mth.lerp(amount, standing.yRot, 0);
        part.zRot = Mth.lerp(amount, standing.zRot, 0);
        part.getChild("shin").xRot = (lead ? 1.32F : 1.20F) * amount;
    }

    private static ModelPart leg(int u, int v, boolean mirror, float inflate) {
        var calf = new ModelPart(List.of(cube(u, v + 6, mirror, inflate)), Map.of());
        calf.setPos(0, 6, 0);
        return new ModelPart(List.of(cube(u, v, mirror, inflate)), Map.of("shin", calf));
    }

    private static ModelPart.Cube cube(int u, int v, boolean mirror, float inflate) {
        return new ModelPart.Cube(u, v, -2, 0, -2, 4, 6, 4, inflate, inflate, inflate,
            mirror, 64, 64, EnumSet.allOf(Direction.class));
    }
}
