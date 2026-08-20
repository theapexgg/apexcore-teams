package gg.theapex.core.quests;

import org.bukkit.inventory.ItemStack;

public class Quest {

    private final String name;
    private final QuestType type;
    private final int target;
    private int progress;
    private final ItemStack reward;

    public Quest(String name, QuestType type, int target, ItemStack reward) {
        this.name = name;
        this.type = type;
        this.target = target;
        this.reward = reward;
        this.progress = 0;
    }

    public String getName() { return name; }
    public QuestType getType() { return type; }
    public int getTarget() { return target; }
    public int getProgress() { return progress; }
    public ItemStack getReward() { return reward; }

    public void addProgress(int amount) {
        this.progress += amount;
        if (this.progress > this.target) {
            this.progress = this.target;
        }
    }

    public boolean isCompleted() {
        return progress >= target;
    }
}