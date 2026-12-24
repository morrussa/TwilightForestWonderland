package dev.twilightwonderland.client.hatter;

import dev.twilightwonderland.client.bond.BondDialogueScreen;
import dev.twilightwonderland.hatter.MadHatterDialogue.Action;
import dev.twilightwonderland.hatter.MadHatterNetwork;
import dev.twilightwonderland.hatter.MadHatterNetwork.OpenDialoguePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class MadHatterDialogueScreen extends BondDialogueScreen {
    private OpenDialoguePacket state;
    private int gift, tea;

    public MadHatterDialogueScreen(OpenDialoguePacket packet) {
        super(Component.translatable("entity.twilight_wonderland.mad_hatter"), 0xe018111d, 0xffebcf9c, 0xffed969f);
        update(packet);
    }

    public static void receiveState(OpenDialoguePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MadHatterDialogueScreen d && d.state.entityId() == packet.entityId()) {
            d.update(packet);
        } else if (packet.mayOpen()) {
            mc.setScreen(new MadHatterDialogueScreen(packet));
        }
    }

    public static void closeForScene(int id) {
        if (Minecraft.getInstance().screen instanceof MadHatterDialogueScreen d && d.state.entityId() == id) d.onClose();
    }

    private void update(OpenDialoguePacket packet) {
        state = packet;
        gift = packet.giftCooldownSec();
        tea = packet.teaCooldownSec();
        say(packet.speech(), packet.bond(), packet.lowSen());
    }

    @Override protected boolean advanceCooldowns() {
        if (tea <= 0 && gift <= 0) return false;
        if (tea > 0) tea--;
        if (gift > 0) gift--;
        return true;
    }

    @Override protected void choices() {
        option(Action.CHAT, "chat", true, false);
        option(Action.ASK_GRAPPLE, state.grappleClaimed() ? "grapple_tips" : "grapple_claim", true, !state.grappleClaimed());
        if (state.level() >= 1) option(Action.TAKE_TEA, tea > 0 ? "tea_cd" : "tea", tea <= 0, false, tea);
        if (state.level() >= 2) option(Action.CLAIM_BROOCH, state.broochClaimed() ? "brooch_reclaim" : "brooch", true, false);
        if (state.level() >= 3) option(Action.INTIMATE_TEA, "intimate", true, true);
        option(Action.GIVE_GIFT, gift > 0 ? "gift_cd" : state.hasGift() ? "gift_named" : "gift_empty",
                gift <= 0, false, gift > 0 ? gift : state.giftName());
    }

    private void option(Action action, String label, boolean enabled, boolean highlight, Object... args) {
        add(Component.translatable("gui.twilight_wonderland.mad_hatter.btn." + label, args), enabled, highlight,
                () -> MadHatterNetwork.sendAction(state.entityId(), action));
    }
}
