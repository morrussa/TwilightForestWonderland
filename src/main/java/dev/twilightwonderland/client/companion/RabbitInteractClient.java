package dev.twilightwonderland.client.companion;

import com.mojang.blaze3d.platform.InputConstants;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.lake.PastRabbitStrangleCinematicClient;
import dev.twilightwonderland.companion.CompanionDialogue;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionNetwork.DialogueAction;
import dev.twilightwonderland.companion.CompanionNetwork.DialogueSpeaker;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerBook;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * TouhouLittleMaid-inspired quick-talk keybind ([G]) and subtle diegetic crosshair prompt
 * when aiming directly at the White Rabbit companion.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class RabbitInteractClient {
    public static final KeyMapping TALK_KEY = new KeyMapping(
            "key.twilight_wonderland.talk_rabbit",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.twilight_wonderland");

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(TALK_KEY);
        }
    }

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        if (!player.isAlive() || player.isSpectator()) return;
        if (GuillotineCinematicClient.isLockingInput() || RabbitHugCinematicClient.isLockingInput()
                || PastRabbitStrangleCinematicClient.isLockingInput()) return;
        if (PocketWatchCommandWheel.showsWheel(mc)) return;
        if (!TALK_KEY.matches(event.getKey(), event.getScanCode())) return;

        boolean lookingAtOwnRabbit = aimedOwnCompanion(mc) != null;
        if (!lookingAtOwnRabbit && !ClientCompanionState.isContractEquipped()) return;
        if (ClientCompanionState.isEmbodiedAsRabbit()) {
            while (TALK_KEY.consumeClick()) {}
            var tickSound = dev.twilightwonderland.companion.PocketWatchSounds.TICK.isPresent()
                    ? dev.twilightwonderland.companion.PocketWatchSounds.TICK.get()
                    : net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value();
            player.playSound(tickSound, 0.45F, 0.62F);
            // A deliberate talk-key press is a conversation attempt, so the hollow-watch whisper
            // belongs in our dialogue box rather than on the vanilla action bar.
            RabbitDialogueScreen.receiveState(CompanionNetwork.OpenDialoguePacket.narration(
                    DialogueSpeaker.INNER_VOICE,
                    Component.translatable("message.twilight_wonderland.embodied_watch_empty")
                            .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC),
                    (byte) CompanionDialogue.Mood.NEUTRAL.ordinal(),
                    true));
            return;
        }

        while (TALK_KEY.consumeClick()) {
            // Drain queued clicks so the screen does not immediately close.
        }
        CompanionNetwork.sendDialogueRequest(DialogueAction.OPEN);
    }

    @SubscribeEvent
    public static void onRenderHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null || mc.options.hideGui) return;
        if (GuillotineCinematicClient.isLockingInput() || RabbitHugCinematicClient.isLockingInput()
                || PastRabbitStrangleCinematicClient.isLockingInput()) return;
        if (PocketWatchCommandWheel.showsWheel(mc) || PocketWatchDragHandler.isDragging()) return;

        WonderlandCompanion companion = aimedOwnCompanion(mc);
        LocalPlayer player = mc.player;
        if (companion == null || player == null) return;

        Component prompt = buildCrosshairPrompt(player, companion);
        GuiGraphics g = event.getGuiGraphics();
        int cx = g.guiWidth() / 2;
        int cy = g.guiHeight() / 2 + 16;
        int textW = mc.font.width(prompt);
        int padX = 6;
        int boxW = textW + padX * 2;
        int boxH = mc.font.lineHeight + 5;
        int left = cx - boxW / 2;
        int top = cy;

        g.fill(left, top, left + boxW, top + boxH, 0x9C151120);
        g.fill(left, top, left + boxW, top + 1, 0x99C5A467);
        g.fill(left, top + boxH - 1, left + boxW, top + boxH, 0x88564739);
        g.drawCenteredString(mc.font, prompt, cx, top + 3, 0xFFF2E8D5);
    }

    private static WonderlandCompanion aimedOwnCompanion(Minecraft mc) {
        if (mc.player == null || !(mc.hitResult instanceof EntityHitResult hit)) return null;
        if (!(hit.getEntity() instanceof WonderlandCompanion companion)) return null;
        if (!companion.isAlive() || !companion.belongsTo(mc.player)) return null;
        if (mc.player.distanceToSqr(companion) > 25.0) return null;
        return companion;
    }

    private static Component buildCrosshairPrompt(LocalPlayer player, WonderlandCompanion companion) {
        Component talkKey = TALK_KEY.getTranslatedKeyMessage();
        ItemStack held = player.getMainHandItem();
        String sitKey = companion.seated()
                ? "hud.twilight_wonderland.rabbit_prompt.follow"
                : "hud.twilight_wonderland.rabbit_prompt.sit";

        if (held.is(WonderlandItems.RABBIT_CHARM.get())) {
            return Component.translatable("hud.twilight_wonderland.rabbit_prompt.charm", talkKey);
        }
        if (WonderlandArchiveBooks.identify(held).isPresent()) {
            return Component.translatable("hud.twilight_wonderland.rabbit_prompt.folio", talkKey);
        }
        if (CompanionSync.isCareItem(held)) {
            return Component.translatable("hud.twilight_wonderland.rabbit_prompt.feed", talkKey);
        }
        if (WonderlandCompanion.isRightClickPatItem(held)) {
            return Component.translatable("hud.twilight_wonderland.rabbit_prompt.pat", talkKey);
        }
        boolean memoryItem = held.is(Items.CLOCK)
                || (held.is(Items.WRITTEN_BOOK) && held.hasTag() && held.getTag().getBoolean(MessengerBook.MARKER));
        if (held.isEmpty() || memoryItem) {
            return Component.translatable("hud.twilight_wonderland.rabbit_prompt.talk",
                    Component.translatable(sitKey), talkKey);
        }
        return Component.translatable("hud.twilight_wonderland.rabbit_prompt.bag",
                Component.translatable(sitKey), talkKey);
    }

    private RabbitInteractClient() {}
}
