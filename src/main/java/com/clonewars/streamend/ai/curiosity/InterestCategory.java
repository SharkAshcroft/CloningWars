package com.clonewars.streamend.ai.curiosity;

/** What kind of thing caught the clone's attention, with how interesting that kind is to start with. */
public enum InterestCategory {
    ANIMAL(45),
    UNFAMILIAR_MOB(50),
    HOSTILE(42),
    MOVING_OBJECT(38),
    BLOCK(40),
    PLAYER_ACTION(40),
    ENVIRONMENT(36),
    SOUND(32),
    LOCATION(34);

    private final int base;

    InterestCategory(int base) {
        this.base = base;
    }

    public int base() {
        return base;
    }
}
