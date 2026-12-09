package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionNetwork.FocusState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class FocusTargetOverlay {
    private static final int PREVIEW_COLOR = 0xFFFFD36D;
    private static final int LOCKED_COLOR = 0xFFFF8178;
    private static final int PADDING = 2;
    private static final int DASH = 4;
    private static final int GAP = 3;
    @Nullable private static Frame frame;

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) frame = null;
    }

    @SubscribeEvent
    public static void onRenderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui || mc.screen != null || mc.getOverlay() != null) return;
        if (ClientCompanionState.activeFocus() == null && !PocketWatchCommandWheel.isPreviewingFocus(mc)) return;
        var camera = event.getCamera();
        Entity cameraEntity = camera.getEntity();
        if (cameraEntity == null) return;
        Matrix4f projection = new Matrix4f(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
        frame = new Frame(mc.level, cameraEntity, camera.getPosition(), projection, event.getPartialTick());
    }

    static void render(GuiGraphics graphics, Minecraft mc, @Nullable LivingEntity preview, @Nullable FocusState focus) {
        Frame view = frame;
        if (view == null || view.level() != mc.level || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) return;
        LivingEntity locked = focus != null && view.level().getEntity(focus.targetId()) instanceof LivingEntity living
                && living.isAlive() && focus.targetUuid().equals(living.getUUID()) ? living : null;
        if (preview != null && preview != locked) drawTarget(graphics, mc, view, preview, true);
        if (locked != null) drawTarget(graphics, mc, view, locked, false);
    }

    private static void drawTarget(GuiGraphics graphics, Minecraft mc, Frame view, LivingEntity target, boolean dashed) {
        if (target.isInvisibleTo(mc.player)) return;
        Vec3 position = target.getPosition(view.partialTick());
        AABB bounds = target.getBoundingBox().move(position.subtract(target.position()));
        Vec3 camera = view.camera();
        ScreenBox box = project(bounds.move(-camera.x, -camera.y, -camera.z), view.projection(),
                graphics.guiWidth(), graphics.guiHeight());
        if (box == null || (!view.canSee(bounds.getCenter()) && !view.canSee(position.add(0, target.getEyeHeight(), 0)))) return;
        int color = dashed ? PREVIEW_COLOR : LOCKED_COLOR;
        edge(graphics, true, box.left(), box.right(), box.top(), dashed, color);
        edge(graphics, true, box.left(), box.right(), box.bottom() - 1, dashed, color);
        edge(graphics, false, box.top(), box.bottom(), box.left(), dashed, color);
        edge(graphics, false, box.top(), box.bottom(), box.right() - 1, dashed, color);
    }

    private static void edge(GuiGraphics graphics, boolean horizontal, int from, int to, int at, boolean dashed, int color) {
        if (at < 0 || at >= (horizontal ? graphics.guiHeight() : graphics.guiWidth())) return;
        int start = Math.max(0, from);
        int end = Math.min(to, horizontal ? graphics.guiWidth() : graphics.guiHeight());
        for (int cursor = start; cursor < end; cursor += DASH + GAP) {
            int next = dashed ? Math.min(end, cursor + DASH) : end;
            if (horizontal) graphics.fill(cursor, at, next, at + 1, color);
            else graphics.fill(at, cursor, at + 1, next, color);
            if (!dashed) break;
        }
    }

    @Nullable
    static ScreenBox project(AABB relativeBounds, Matrix4f projection, int width, int height) {
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        Vector4f clip = new Vector4f();
        for (int corner = 0; corner < 8; corner++) {
            clip.set((float) ((corner & 1) == 0 ? relativeBounds.minX : relativeBounds.maxX),
                    (float) ((corner & 2) == 0 ? relativeBounds.minY : relativeBounds.maxY),
                    (float) ((corner & 4) == 0 ? relativeBounds.minZ : relativeBounds.maxZ), 1.0F);
            projection.transform(clip);
            // A box crossing the near plane can cover the entire HUD after perspective division.
            if (clip.w <= 0 || clip.z < -clip.w || clip.z > clip.w) return null;
            float x = clip.x / clip.w;
            float y = clip.y / clip.w;
            if (!Float.isFinite(x) || !Float.isFinite(y)) return null;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        if (maxX < -1 || minX > 1 || maxY < -1 || minY > 1) return null;
        // Retain a pixel outside the viewport so the clipped side does not become a new border.
        int left = Mth.floor(Mth.clamp((minX + 1) * width / 2 - PADDING, -1, width + 1));
        int right = Mth.ceil(Mth.clamp((maxX + 1) * width / 2 + PADDING, -1, width + 1));
        int top = Mth.floor(Mth.clamp((1 - maxY) * height / 2 - PADDING, -1, height + 1));
        int bottom = Mth.ceil(Mth.clamp((1 - minY) * height / 2 + PADDING, -1, height + 1));
        return new ScreenBox(left, top, right, bottom);
    }

    record ScreenBox(int left, int top, int right, int bottom) {}

    private record Frame(ClientLevel level, Entity cameraEntity, Vec3 camera, Matrix4f projection, float partialTick) {
        private boolean canSee(Vec3 point) {
            Vec3 relative = point.subtract(camera);
            Vector4f clip = projection.transform(new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1.0F));
            return clip.w > 0 && Math.abs(clip.x) <= clip.w && Math.abs(clip.y) <= clip.w && Math.abs(clip.z) <= clip.w
                    && level.clip(new ClipContext(camera, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, cameraEntity))
                            .getType() == HitResult.Type.MISS;
        }
    }

    private FocusTargetOverlay() {}
}
