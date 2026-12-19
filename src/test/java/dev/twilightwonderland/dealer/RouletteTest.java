package dev.twilightwonderland.dealer;

import dev.twilightwonderland.dealer.Roulette.Scene;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RouletteTest {
    @Test void everyShotConsumesExactlyOneChamberAndOnlyLiveRoundsCostChips() {
        for (int seed = 0; seed < 256; seed++) {
            var game = new Roulette(new Random(seed));
            game.startRound();
            assertTrue(game.live() >= 2 && game.live() <= 4);
            for (int i = 0; i < 6 && !game.roundOver(); i++) {
                boolean live = game.current(), turn = game.playerTurn, self = (i + seed) % 2 == 0;
                int prior = game.live(), player = game.player, house = game.house;
                game.fire(turn ? (self ? Scene.PLAYER_SELF : Scene.PLAYER_OTHER)
                        : (self ? Scene.HOUSE_SELF : Scene.HOUSE_OTHER));
                assertEquals(5 - i, game.remaining());
                assertEquals(prior - (live ? 1 : 0), game.live());
                assertEquals(player - (live && turn == self ? 1 : 0), game.player);
                assertEquals(house - (live && turn != self ? 1 : 0), game.house);
                assertEquals(!live && self ? turn : !turn, game.playerTurn);
            }
        }
    }

    @Test void rewindAndSwapAreBoundedAndRevealed() {
        var game = new Roulette(new Random(16));
        game.startRound();
        assertThrows(IllegalStateException.class, game::rewind);
        assertThrows(IllegalStateException.class, () -> game.fire(Scene.HOUSE_OTHER));
        boolean initial = game.current();
        game.swap();
        assertNotEquals(initial, game.current());
        assertTrue(game.peeked);
        assertThrows(IllegalStateException.class, game::swap);
        game.fire(Scene.PLAYER_OTHER);
        assertFalse(game.peeked);
        game.rewind();
        assertEquals(6, game.remaining());
        assertNotEquals(initial, game.current());
        game.reload();
        assertTrue(game.switched && game.rewound);
        assertFalse(game.peeked);
        game.startRound();
        assertFalse(game.switched || game.rewound);
    }

    @Test void seededMatchesReachBothOutcomesAndStopAfterTwoWins() {
        int victories = 0;
        for (int seed = 0; seed < 500; seed++) {
            var game = new Roulette(new Random(seed));
            while (!game.finished()) {
                game.startRound();
                assertEquals(game.wins + game.losses != 1, game.playerTurn);
                int shots = 0;
                while (!game.roundOver()) {
                    if (game.remaining() == 0) game.reload();
                    game.fire(game.playerTurn ? Scene.PLAYER_OTHER : game.houseChoice());
                    assertTrue(++shots <= 18);
                }
                assertThrows(IllegalStateException.class, () -> game.fire(Scene.PLAYER_OTHER));
            }
            assertTrue(game.wins + game.losses <= 3);
            if (game.wins == 2) victories++;
        }
        assertTrue(victories > 0 && victories < 500);
    }
}
