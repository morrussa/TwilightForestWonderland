package dev.twilightwonderland.grapple;

import net.minecraft.world.entity.player.Player;

import java.util.function.Predicate;

/**
 * Clean extension hook so the Grappling Hook queries Mad Hatter bond perks and the 10/6 Seat-Tag Brooch
 * without tight cyclic coupling between packages. Populated during mod init / bond & item registration.
 */
public final class GrappleBonuses {
    private static volatile Predicate<Player> hatterLv1Perk = player -> false;
    private static volatile Predicate<Player> seatTagBroochEquipped = player -> false;

    public static void setHatterLv1PerkProvider(Predicate<Player> provider) {
        hatterLv1Perk = provider == null ? player -> false : provider;
    }

    public static void setSeatTagBroochProvider(Predicate<Player> provider) {
        seatTagBroochEquipped = provider == null ? player -> false : provider;
    }

    public static boolean hasHatterLv1Perk(Player player) {
        return player != null && hatterLv1Perk.test(player);
    }

    public static boolean hasSeatTagBrooch(Player player) {
        return player != null && seatTagBroochEquipped.test(player);
    }

    public static double swingRange(Player player) {
        return GrappleConfig.BASE_SWING_RANGE + (hasHatterLv1Perk(player) ? GrappleConfig.HATTER_PERK_RANGE_BONUS : 0.0D);
    }

    public static double seatPlantRange(Player player) {
        return GrappleConfig.BASE_SEAT_PLANT_RANGE + (hasHatterLv1Perk(player) ? GrappleConfig.HATTER_PERK_RANGE_BONUS : 0.0D);
    }

    public static double maxTetherLength(Player player) {
        return GrappleConfig.BASE_TETHER_MAX_LENGTH + (hasSeatTagBrooch(player) ? GrappleConfig.BROOCH_TETHER_BONUS : 0.0D);
    }

    private GrappleBonuses() {}
}
