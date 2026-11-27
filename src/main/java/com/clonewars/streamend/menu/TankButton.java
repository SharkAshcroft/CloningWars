package com.clonewars.streamend.menu;

/** Button ids the tank screen sends; the server decides what each one does and whether it is allowed. */
public enum TankButton {
    DEPLOY,
    RECALL,
    TOGGLE_RECOVERY,
    SET_RETURN,
    CANCEL_INCUBATION,
    ADOPT;

    public static TankButton byId(int id) {
        TankButton[] all = values();
        return id >= 0 && id < all.length ? all[id] : null;
    }
}
