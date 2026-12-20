package dev.twilightwonderland.companion;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RuleFortyTwoGameTests {
    @GameTest(template = "empty", batch = "rule42")
    public static void reserveIsNotAWeaponOrRefill(GameTestHelper helper) {
        var level = helper.getLevel();
        var p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "LoanTest"));
        p.connection = new ServerGamePacketListenerImpl(p.server, new Connection(PacketFlow.SERVERBOUND), p) {
            @Override public void send(Packet<?> packet) {}
            @Override public void disconnect(Component reason) {}
        };
        try {
            var slots = CuriosApi.getCuriosInventory(p).resolve().orElseThrow()
                    .getStacksHandler("charm").orElseThrow().getStacks();
            var watch = WonderlandItems.RABBIT_CHARM.get();
            var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p);
            slots.setStackInSlot(0, watch.getDefaultInstance());
            RuleFortyTwo.tick(tick);
            slots.setStackInSlot(0, ItemStack.EMPTY);
            p.setAbsorptionAmount(7);
            for (int t = 1; t < 10; t++) RuleFortyTwo.tick(tick);
            helper.assertTrue(p.getAbsorptionAmount() == 7, "Reserve arrived too soon");
            RuleFortyTwo.tick(tick);
            helper.assertTrue(p.getAbsorptionAmount() == 424249 && RuleFortyTwo.ordinary(p) == 7, "Wrong reserve");
            p.setAbsorptionAmount(424149);
            for (int t = 11; t < 180; t++) RuleFortyTwo.tick(tick);
            helper.assertTrue(!SevenCursesWatch.isEquipped(p) && p.getAbsorptionAmount() == 424149
                    && RuleFortyTwo.ordinary(p) == 7, "Reserve refilled or entered damage calculation");
            p.setAbsorptionAmount(424151);
            RuleFortyTwo.tick(tick);
            helper.assertTrue(SevenCursesWatch.isEquipped(p) && p.getAbsorptionAmount() == 9, "Incorrect return or settlement");
            helper.succeed();
        } finally {
            CompanionVessel.forgetRecord(p);
            p.discard();
        }
    }
}
