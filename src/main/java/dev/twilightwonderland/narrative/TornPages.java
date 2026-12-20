package dev.twilightwonderland.narrative;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.portal.PortalTravel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.init.TFStructures;
import twilightforest.world.components.structures.finalcastle.FinalCastleBossGazeboComponent;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class TornPages {
    private static final String SEEN = "twilight_wonderland:torn_pages";

    @SubscribeEvent
    public static void atCastle(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || p.tickCount % 40 != 0 || p.isSpectator() || p.getPersistentData().getBoolean(SEEN)
                || !p.level().dimension().location().toString().equals("twilightforest:twilight_forest")) return;
        var level = p.serverLevel();
        var structure = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                .get(TFStructures.FINAL_CASTLE);
        if (structure == null) return;
        var castle = level.structureManager().getStructureAt(p.blockPosition(), structure);
        if (!castle.isValid() || !PortalTravel.hasEntryProgress(p)) return;
        for (var piece : castle.getPieces()) {
            if (!(piece instanceof FinalCastleBossGazeboComponent)
                    || !piece.getBoundingBox().inflatedBy(7).isInside(p.blockPosition())) continue;
            p.getPersistentData().putBoolean(SEEN, true);
            p.sendSystemMessage(Component.translatable("message.twilight_wonderland.torn_pages"));
            var at = p.position().add(p.getLookAngle().scale(2));
            // A private apparition, never a persistent entity in the upstream castle.
            for (int i = -5; i <= 5; i++) {
                double h = Math.sqrt(25 - i * i) * 0.06;
                for (int side : new int[]{-1, 1}) {
                    level.sendParticles(p, ParticleTypes.END_ROD, true, at.x + side * h, at.y + 0.65 + i * 0.06,
                            at.z, 1, 0, 0, 0, 0);
                    level.sendParticles(p, ParticleTypes.END_ROD, true, at.x + side * (0.17 + i * 0.015),
                            at.y + 1.08 + i * 0.04, at.z, 1, 0, 0, 0, 0);
                }
            }
            return;
        }
    }
}
