package dev.twilightwonderland.charcoal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class IdentificationTest {
    @Test
    void thresholdsDiscountOnlyTheCost() {
        for (int ticks : new int[]{0, 1, 9, 10, 19, 20, 29, 30, 31, 71999}) {
            var hit = Identification.quote(ticks, 80);
            assertEquals(ticks < 10 ? 0 : 80, hit.damage());
            float cost = ticks < 10 ? 0 : ticks < 20 ? 40 : ticks < 30 ? 24 : 12;
            assertEquals(cost, hit.cost(), .00001F);
            assertEquals(hit.damage() - cost, hit.remaining(), .00001F);
        }
    }

    @Test
    void fractionalHeartsAreNotRoundedAndInvalidPoolsCannotPay() {
        var hit = Identification.quote(30, .25F);
        assertEquals(.25F, hit.damage());
        assertEquals(.0375F, hit.cost(), .00001F);
        assertEquals(.2125F, hit.remaining(), .00001F);
        for (float amount : new float[]{-1, 0, Float.NaN, Float.POSITIVE_INFINITY}) {
            assertEquals(new Identification(0, 0), Identification.quote(30, amount));
        }
    }
}
