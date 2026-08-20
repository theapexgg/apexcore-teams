package gg.theapex.core.duels;

public enum DuelState {
    WAITING(1, "§7Checking opponent's inventory..."),
    STARTING(2, "§cDuel starting in 5 seconds!"),
    FIGHTING(3, "§cFight!"),
    LOOTING(4, "§aLooting the loser's items..."),
    AVAILABLE(5, "§aThis arena are available now!");

    private final int id;
    private final String description;

    DuelState(int id, String description) {
        this.id = id;
        this.description = description;
    }

    public int getId() {
        return id;
    }

    public String getDescription() {
        return description;
    }
}