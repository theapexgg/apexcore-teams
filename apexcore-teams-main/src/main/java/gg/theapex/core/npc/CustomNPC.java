package gg.theapex.core.npc;

import net.minecraft.server.v1_8_R3.EntityPlayer;
import org.bukkit.Location;
import java.util.ArrayList;
import java.util.List;

public class CustomNPC {

    private final String id;          // YAML-safe key e.g. "Battle_Pass"
    private String displayName;       // Raw display name e.g. "&6&lBattle Pass"
    private Location location;
    private String signature;
    private String texture;
    private List<String> commands;
    private int cooldown;
    private int entityId             = -1;
    private int nameTagArmorStandId  = -1;
    private int subtitleArmorStandId = -1;
    private String subtitle          = null;

    private transient EntityPlayer cachedFakeEntity = null;

    public CustomNPC(String id, String displayName, Location location) {
        this.id          = id;
        this.displayName = displayName;
        this.location    = location;
        this.commands    = new ArrayList<>();
        this.cooldown    = 0;
    }

    public String getId()                            { return id; }
    public String getDisplayName()                   { return displayName; }
    public void   setDisplayName(String name)        { this.displayName = name; }
    public Location getLocation()                    { return location; }
    public void setLocation(Location location)       { this.location = location; }
    public String getSignature()                     { return signature; }
    public void setSignature(String signature)       { this.signature = signature; }
    public String getTexture()                       { return texture; }
    public void setTexture(String texture)           { this.texture = texture; }
    public List<String> getCommands()                { return commands; }
    public void addCommand(String cmd)               { this.commands.add(cmd); }
    public void setCommands(List<String> commands)   { this.commands = commands; }
    public int getCooldown()                         { return cooldown; }
    public void setCooldown(int cooldown)            { this.cooldown = cooldown; }
    public int getEntityId()                         { return entityId; }
    public void setEntityId(int entityId)            { this.entityId = entityId; }
    public int getNameTagArmorStandId()              { return nameTagArmorStandId; }
    public void setNameTagArmorStandId(int id)       { this.nameTagArmorStandId = id; }
    public int getSubtitleArmorStandId()             { return subtitleArmorStandId; }
    public void setSubtitleArmorStandId(int id)      { this.subtitleArmorStandId = id; }
    public String getSubtitle()                      { return subtitle; }
    public void setSubtitle(String subtitle)         { this.subtitle = subtitle; }
    public EntityPlayer getCachedFakeEntity()        { return cachedFakeEntity; }
    public void setCachedFakeEntity(EntityPlayer e)  { this.cachedFakeEntity = e; }
}