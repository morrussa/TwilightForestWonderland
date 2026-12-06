package dev.twilightwonderland.client.naga;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.combat.naga.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import twilightforest.entity.boss.Naga;

/** Three intersecting pressure rings, plus their intersection with the arena floor. */
final class NagaRoarRenderer {
    static void render(Naga naga, NagaCombat combat, float partial, PoseStack stack, MultiBufferSource buffers) {
        if (combat.action() != NagaAction.ROAR || combat.recovering() || !combat.hasPose()) return;
        double age = combat.renderAge(partial);
        int release = NagaAction.ROAR.eventTick();
        if (age < release || age >= release + NagaRoar.WAVE_TICKS + 5) return;
        Vec3 root = new Vec3(Mth.lerp(partial, naga.xOld, naga.getX()),
                Mth.lerp(partial, naga.yOld, naga.getY()), Mth.lerp(partial, naga.zOld, naga.getZ()));
        Vec3 center = combat.roarOrigin().subtract(root);
        var vertices = buffers.getBuffer(RenderType.lightning());
        var matrix = stack.last().pose();
        for (int echo = 0; echo < 3; echo++) {
            double waveAge = age - echo * 2;
            if (waveAge <= release || waveAge > release + NagaRoar.WAVE_TICKS) continue;
            double radius = NagaRoar.radius(waveAge);
            float alpha = (float) ((1 - (waveAge - release) / (NagaRoar.WAVE_TICKS + 2)) * (.7 - echo * .18));
            float red = combat.enraged() ? 1 : .65F, green = combat.enraged() ? .45F : 1;
            for (int plane = 0; plane < 3; plane++)
                ring(vertices, matrix, center, radius, .09 + radius * .012, plane, red, green, .8F, alpha);
            double height = center.y;
            if (radius > Math.abs(height))
                ring(vertices, matrix, new Vec3(center.x, .08, center.z), Math.sqrt(radius * radius - height * height),
                        .18, 0, 1, .84F, .4F, alpha);
        }
    }
    private static void ring(VertexConsumer vertices, Matrix4f matrix, Vec3 center, double radius, double width,
                             int plane, float red, float green, float blue, float alpha) {
        for (int i = 0; i < 64; i++) {
            double a = i * Math.PI / 32, b = (i + 1) * Math.PI / 32;
            double inner = Math.max(0, radius - width), outer = radius + width;
            quad(vertices, matrix, center, inner, outer, a, b, plane, red, green, blue, alpha);
            quad(vertices, matrix, center, inner, outer, b, a, plane, red, green, blue, alpha);
        }
    }
    private static void quad(VertexConsumer vertices, Matrix4f matrix, Vec3 center, double inner, double outer,
                             double a, double b, int plane, float red, float green, float blue, float alpha) {
        vertex(vertices, matrix, center, inner, a, plane, red, green, blue, alpha);
        vertex(vertices, matrix, center, outer, a, plane, red, green, blue, alpha);
        vertex(vertices, matrix, center, outer, b, plane, red, green, blue, alpha);
        vertex(vertices, matrix, center, inner, b, plane, red, green, blue, alpha);
    }
    private static void vertex(VertexConsumer vertices, Matrix4f matrix, Vec3 center, double r, double angle,
                               int plane, float red, float green, float blue, float alpha) {
        double a = Math.cos(angle) * r, b = Math.sin(angle) * r;
        Vec3 point = center.add(plane == 2 ? 0 : a, plane == 0 ? 0 : plane == 1 ? b : a, plane == 1 ? 0 : b);
        vertices.vertex(matrix, (float) point.x, (float) point.y, (float) point.z).color(red, green, blue, alpha).endVertex();
    }
    private NagaRoarRenderer() {}
}
