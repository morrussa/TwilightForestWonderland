package dev.twilightwonderland.dealer;

import java.util.Random;

/** Server-only shoe. Neither the order nor a random seed is part of the dialogue snapshot. */
public final class Roulette {
    public static final int FIRE_TICK = 15;
    public enum Action { DEAL, RAISE, SELF, OTHER, PEEK, REWIND, PRAY, SWITCH, STRIKE, LEAVE }
    public enum Scene {
        ARRIVE(44), TERMS(0), LOAD(26), TURN(0), PLAYER_SELF(28), PLAYER_OTHER(28),
        HOUSE_SELF(28), HOUSE_OTHER(28), LAUGH(24), OFFER(28), WIN(0), LOSS(0), BREACH(36), VANISH(24),
        INSPECT(28), REVERSE(28), EXCHANGE(28), AWAKEN(130);
        public final int ticks;
        Scene(int ticks) { this.ticks = ticks; }
        public boolean playerShot() { return this == PLAYER_SELF || this == PLAYER_OTHER; }
        public boolean shot() { return playerShot() || this == HOUSE_SELF || this == HOUSE_OTHER; }
        public boolean handling() { return this == INSPECT || this == REVERSE || this == EXCHANGE; }

        public String clip(boolean live) {
            return switch (this) {
                case ARRIVE -> "appear";
                case TERMS, TURN, LOSS -> "idle";
                case LOAD -> "load";
                case HOUSE_OTHER -> live ? "aim" : "aim_blank";
                case HOUSE_SELF -> live ? "inward" : "inward_blank";
                case PLAYER_OTHER -> live ? "hit" : "offer";
                case PLAYER_SELF -> "watch";
                case INSPECT -> "inspect";
                case EXCHANGE -> "exchange";
                case REVERSE -> "rewind";
                case LAUGH -> "laugh";
                case OFFER, WIN -> "defeat";
                case BREACH -> "breach";
                case VANISH -> "vanish";
                case AWAKEN -> "awaken";
            };
        }
    }

    private final Random random;
    private final boolean[] drum = new boolean[6];
    private int next;
    int player, house, wins, losses;
    boolean playerTurn, peeked, rewound, prayed, switched;

    Roulette(Random random) { this.random = random; }

    void startRound() {
        player = house = 3;
        playerTurn = (wins + losses) != 1;
        rewound = prayed = switched = false;
        reload();
    }

    void reload() {
        next = 0;
        peeked = false;
        int count = 2 + random.nextInt(3);
        for (int i = 0; i < drum.length; i++) {
            drum[i] = random.nextInt(drum.length - i) < count;
            if (drum[i]) count--;
        }
    }

    int remaining() { return drum.length - next; }
    int live() {
        int count = 0;
        for (int i = next; i < drum.length; i++) if (drum[i]) count++;
        return count;
    }
    boolean current() { return drum[next]; }
    boolean canRewind() { return !rewound && next > 0; }
    void rewind() {
        if (!canRewind()) throw new IllegalStateException("No previous chamber");
        rewound = true;
        peeked = true;
        next--;
    }
    void swap() {
        if (switched || remaining() == 0) throw new IllegalStateException("Cannot swap this chamber");
        switched = true;
        peeked = true;
        drum[next] = !drum[next];
    }

    // The house knows exactly the public counts, never the order.
    Scene houseChoice() {
        return live() * 3 < remaining() ? Scene.HOUSE_SELF : Scene.HOUSE_OTHER;
    }

    void fire(Scene scene) {
        if (!scene.shot() || scene.playerShot() != playerTurn || remaining() == 0 || roundOver())
            throw new IllegalStateException("Out of turn");
        boolean hit = drum[next++];
        peeked = false;
        if (hit) {
            if (scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER) player--;
            else house--;
        }
        if (hit || scene == Scene.PLAYER_OTHER || scene == Scene.HOUSE_OTHER) playerTurn = !playerTurn;
        if (house == 0) wins++;
        if (player == 0) losses++;
    }

    boolean roundOver() { return player == 0 || house == 0; }
    boolean finished() { return wins == 2 || losses == 2; }
}
