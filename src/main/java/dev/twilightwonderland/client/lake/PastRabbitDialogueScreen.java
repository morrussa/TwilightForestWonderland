package dev.twilightwonderland.client.lake;

import dev.twilightwonderland.client.bond.BondDialogueScreen;
import dev.twilightwonderland.lake.PastRabbitDialogue.Action;
import dev.twilightwonderland.lake.PastRabbitNetwork;
import dev.twilightwonderland.lake.PastRabbitNetwork.OpenPastDialoguePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class PastRabbitDialogueScreen extends BondDialogueScreen {
    private OpenPastDialoguePacket state;
    private int gift, comfort, blessing;

    public PastRabbitDialogueScreen(OpenPastDialoguePacket packet) {
        super(Component.translatable("npc.twilight_wonderland.past_rabbit"), 0xe009161e, 0xffa9dcd9, 0xffefacbf);
        update(packet);
    }

    public static void receiveState(OpenPastDialoguePacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PastRabbitDialogueScreen d && d.state.entityId() == packet.entityId()) {
            d.update(packet);
        } else if (packet.mayOpen()) {
            mc.setScreen(new PastRabbitDialogueScreen(packet));
        }
    }

    public static void closeForScene(int id) {
        if (Minecraft.getInstance().screen instanceof PastRabbitDialogueScreen d && d.state.entityId() == id) d.onClose();
    }

    private void update(OpenPastDialoguePacket packet) {
        state = packet;
        comfort = packet.comfortCdSec();
        gift = packet.giftCdSec();
        blessing = packet.blessingCdSec();
        say(packet.gesture(), packet.bond(), packet.lowSen());
    }

    @Override protected boolean advanceCooldowns() {
        if (comfort <= 0 && blessing <= 0 && gift <= 0) return false;
        if (comfort > 0) comfort--;
        if (gift > 0) gift--;
        if (blessing > 0) blessing--;
        return true;
    }

    @Override protected void choices() {
        option(Action.COMFORT, comfort > 0 ? "comfort_cd" : "comfort", true, false, comfort);
        if (state.level() >= 1) option(Action.BLESSING, blessing > 0 ? "blessing_cd" : "blessing", blessing <= 0, false, blessing);
        if (!state.pastWatchClaimed()) option(Action.CLAIM_WATCH, state.watchAvailable() ? "watch_claim" : "watch_locked",
                true, state.watchAvailable());
        if (state.level() >= 2) option(Action.CLAIM_KEEPSAKE, state.keepsakeClaimed() ? "keepsake_reclaim" : "keepsake", true, false);
        if (state.level() >= 3) option(Action.INTIMATE_EMBRACE, "embrace", true, true);
        option(Action.GIVE_GIFT, gift > 0 ? "gift_cd" : state.hasGift() ? "gift_named" : "gift_empty",
                gift <= 0, false, gift > 0 ? gift : state.giftName());
    }

    private void option(Action action, String label, boolean enabled, boolean highlight, Object... args) {
        add(Component.translatable("gui.twilight_wonderland.past_rabbit.btn." + label, args), enabled, highlight,
                () -> PastRabbitNetwork.sendDialogueAction(state.entityId(), action));
    }
}
