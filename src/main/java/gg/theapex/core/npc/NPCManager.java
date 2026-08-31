package gg.theapex.core.npc;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import gg.theapex.core.ApexCore;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.SkullTextureUtil;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import net.minecraft.server.v1_8_R3.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.v1_8_R3.CraftServer;
import org.bukkit.craftbukkit.v1_8_R3.CraftWorld;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class NPCManager implements Listener {
    /**
     * Armor-stand feet offset from NPC feet (subtitle / lower line).
     * Vanilla player nameplates sit ~2.45m above feet (1.8 height + ~0.65 padding).
     * Small invisible stands add ~0.99m height + ~0.4m client name padding on top of this Y.
     */
    private static final double HEAD_NAME_ANCHOR = 0.90D;
    /** Extra Y between subtitle (lower) and title (upper) armor stands. */
    private static final double NAME_LINE_STEP = 0.30D;
    private static final String PIPELINE_NAME = "apex_npc_injector";

    private final ApexCore plugin;
    private final Map<String, CustomNPC> npcs = new ConcurrentHashMap<>();
    private final Set<Integer> activeNpcIds = ConcurrentHashMap.newKeySet();
    private final Map<String, Set<UUID>> npcViewers = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Long>> playerCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> clickAntiSpam = new ConcurrentHashMap<>();
    /** Players currently inside an NPC click {@code performCommand} (same tick, main thread). */
    private final Set<UUID> npcPlayerDispatch = ConcurrentHashMap.newKeySet();
    /** Last sent look bytes per viewer+npc — skip unchanged head packets. */
    private final Map<String, Integer> lastLookBytes = new ConcurrentHashMap<>();

    private File file;
    private FileConfiguration config;

    // ── Reflection fields ─────────────────────────────────────────────────────
    private static Field packetEntityIdField;
    private static Field entityIdField;

    // Scoreboard team packet fields — cached statically for performance
    private static Field teamF_name;
    private static Field teamF_displayName;
    private static Field teamF_prefix;
    private static Field teamF_suffix;
    private static Field teamF_nameTagVisibility;
    private static Field teamF_players;
    private static Field teamF_mode;

    static {
        try {
            packetEntityIdField = PacketPlayInUseEntity.class.getDeclaredField("a");
            packetEntityIdField.setAccessible(true);
        } catch (Exception ignored) {}

        try {
            entityIdField = Entity.class.getDeclaredField("id");
            entityIdField.setAccessible(true);
        } catch (Exception ignored) {}

        // Cache scoreboard team packet fields once — used to hide default player nametag
        try {
            Class<?> teamClass = PacketPlayOutScoreboardTeam.class;
            teamF_name             = teamClass.getDeclaredField("a"); // team name
            teamF_displayName      = teamClass.getDeclaredField("b"); // display name
            teamF_prefix           = teamClass.getDeclaredField("c"); // prefix
            teamF_suffix           = teamClass.getDeclaredField("d"); // suffix
            teamF_nameTagVisibility= teamClass.getDeclaredField("e"); // "never" hides tag
            teamF_players          = teamClass.getDeclaredField("g"); // member list
            teamF_mode             = teamClass.getDeclaredField("h"); // 0=create, 3=add members
            teamF_name.setAccessible(true);
            teamF_displayName.setAccessible(true);
            teamF_prefix.setAccessible(true);
            teamF_suffix.setAccessible(true);
            teamF_nameTagVisibility.setAccessible(true);
            teamF_players.setAccessible(true);
            teamF_mode.setAccessible(true);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public NPCManager(ApexCore plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        loadData();
        startProximityTracker();
        startHeadTracker();
    }

    // -------------------------------------------------------------------------
    // DATA
    // -------------------------------------------------------------------------

    public void loadData() {
        file = new File(plugin.getDataFolder(), "npcs.yml");
        if (!file.exists()) {
            try { file.createNewFile(); } catch (Exception ignored) {}
        }
        config = YamlConfiguration.loadConfiguration(file);
        if (!config.contains("npcs")) return;

        for (String key : config.getConfigurationSection("npcs").getKeys(false)) {
            String path = "npcs." + key;
            String displayName = config.getString(path + ".displayName", key);
            Location loc = new Location(
                    Bukkit.getWorld(config.getString(path + ".world")),
                    config.getDouble(path + ".x"),
                    config.getDouble(path + ".y"),
                    config.getDouble(path + ".z"),
                    (float) config.getDouble(path + ".yaw"),
                    (float) config.getDouble(path + ".pitch")
            );
            CustomNPC npc = new CustomNPC(key, displayName, loc);
            npc.setTexture(config.getString(path + ".texture"));
            npc.setSignature(config.getString(path + ".signature"));
            npc.setCooldown(config.getInt(path + ".cooldown", 0));
            npc.setCommands(config.getStringList(path + ".commands"));
            npc.setSubtitle(config.getString(path + ".subtitle", null));
            npc.setEntityId(generateSafeEntityId());
            npc.setNameTagArmorStandId(generateSafeEntityId());
            npc.setSubtitleArmorStandId(generateSafeEntityId());
            npcs.put(key, npc);
            activeNpcIds.add(npc.getEntityId());
        }
    }

    public void saveData() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            config.set("npcs", null);
            for (CustomNPC npc : npcs.values()) {
                String path = "npcs." + npc.getId();
                config.set(path + ".displayName",  npc.getDisplayName());
                config.set(path + ".world",         npc.getLocation().getWorld().getName());
                config.set(path + ".x",             npc.getLocation().getX());
                config.set(path + ".y",             npc.getLocation().getY());
                config.set(path + ".z",             npc.getLocation().getZ());
                config.set(path + ".yaw",           npc.getLocation().getYaw());
                config.set(path + ".pitch",         npc.getLocation().getPitch());
                config.set(path + ".texture",       npc.getTexture());
                config.set(path + ".signature",     npc.getSignature());
                config.set(path + ".cooldown",      npc.getCooldown());
                config.set(path + ".commands",      npc.getCommands());
                config.set(path + ".subtitle",      npc.getSubtitle());
            }
            try { config.save(file); } catch (Exception ignored) {}
        });
    }

    // -------------------------------------------------------------------------
    // NPC LIFECYCLE
    // -------------------------------------------------------------------------

    public static String sanitizeId(String displayName) {
        String sanitized = displayName.replaceAll("[^a-zA-Z0-9_ ]", "").trim().replace(" ", "_");
        return sanitized.substring(0, Math.min(32, sanitized.length()));
    }

    public void createNPC(String displayName, Location loc) {
        String id = sanitizeId(displayName);
        if (id.isEmpty()) id = "npc";
        String baseId = id;
        int suffix = 2;
        while (npcs.containsKey(id)) id = baseId + "_" + suffix++;

        CustomNPC npc = new CustomNPC(id, displayName, loc);
        npc.setEntityId(generateSafeEntityId());
        npc.setNameTagArmorStandId(generateSafeEntityId());
        npc.setSubtitleArmorStandId(generateSafeEntityId());
        npcs.put(id, npc);
        activeNpcIds.add(npc.getEntityId());
        saveData();
    }

    public void removeNPC(String id) {
        CustomNPC npc = npcs.remove(id);
        if (npc != null) {
            activeNpcIds.remove(npc.getEntityId());
            Set<UUID> viewers = npcViewers.remove(id);
            if (viewers != null) {
                for (UUID uuid : viewers) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) {
                        destroyNPCPacket(npc, p);
                        destroyNameTagPacket(npc, p);
                        destroySubtitlePacket(npc, p);
                    }
                }
            }
            saveData();
        }
    }

    public boolean moveNPC(String id, Location newLocation) {
        CustomNPC npc = npcs.get(id);
        if (npc == null || newLocation == null || newLocation.getWorld() == null) return false;

        Set<UUID> viewers = npcViewers.getOrDefault(id, Collections.emptySet());
        for (UUID uid : new HashSet<>(viewers)) {
            Player viewer = Bukkit.getPlayer(uid);
            if (viewer == null || !viewer.isOnline()) continue;
            destroyNPCPacket(npc, viewer);
            destroyNameTagPacket(npc, viewer);
            destroySubtitlePacket(npc, viewer);
        }

        npc.setLocation(newLocation.clone());
        npc.setCachedFakeEntity(null);
        saveData();

        for (UUID uid : new HashSet<>(viewers)) {
            Player viewer = Bukkit.getPlayer(uid);
            if (viewer == null || !viewer.isOnline()) continue;
            sendNPCPackets(npc, viewer);
        }
        return true;
    }

    public CustomNPC getNPC(String id)            { return npcs.get(id); }
    public Collection<CustomNPC> getAllNPCs()      { return npcs.values(); }

    private int generateSafeEntityId() {
        int id;
        do { id = 100000 + ThreadLocalRandom.current().nextInt(800000); }
        while (activeNpcIds.contains(id));
        activeNpcIds.add(id);
        return id;
    }

    // -------------------------------------------------------------------------
    // PACKETS — NPC SPAWN
    // -------------------------------------------------------------------------

    private void sendNPCPackets(CustomNPC npc, Player p) {
        if (!p.isOnline()) return;

        MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
        WorldServer world = ((CraftWorld) npc.getLocation().getWorld()).getHandle();

        // Internal GameProfile name — YAML-safe id, max 16 chars, purely internal
        String profileName = npc.getId().length() > 16
                ? npc.getId().substring(0, 16)
                : npc.getId();

        GameProfile profile = new GameProfile(UUID.randomUUID(), profileName);
        if (npc.getTexture() != null && npc.getSignature() != null) {
            profile.getProperties().put("textures",
                    new Property("textures", npc.getTexture(), npc.getSignature()));
        }

        EntityPlayer npcPlayer = new EntityPlayer(server, world, profile, new PlayerInteractManager(world));
        npcPlayer.setLocation(
                npc.getLocation().getX(), npc.getLocation().getY(), npc.getLocation().getZ(),
                npc.getLocation().getYaw(), npc.getLocation().getPitch()
        );
        // Do NOT setCustomName on EntityPlayer — ignored by 1.8 client for player entities.
        // Name is handled by the ArmorStand below.
        npcPlayer.setCustomNameVisible(false);

        if (entityIdField != null) {
            try { entityIdField.set(npcPlayer, npc.getEntityId()); } catch (Exception ignored) {}
        }
        npc.setCachedFakeEntity(npcPlayer);

        PlayerConnection connection = ((CraftPlayer) p).getHandle().playerConnection;
        connection.sendPacket(new PacketPlayOutPlayerInfo(
                PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER, npcPlayer));
        connection.sendPacket(new PacketPlayOutNamedEntitySpawn(npcPlayer));
        connection.sendPacket(new PacketPlayOutEntityHeadRotation(npcPlayer,
                (byte) (npc.getLocation().getYaw() * 256 / 360)));

        // ── KEY FIX: suppress the default GameProfile nametag the 1.8 client
        // always renders above player entities. A scoreboard team with
        // nameTagVisibility="never" is the only reliable way to hide it.
        hideDefaultNameTag(npc, profileName, p);

        // ArmorStand nametag — supports full color codes & spaces
        sendNameTagPacket(npc, p);

        if (hasSubtitle(npc)) sendSubtitlePacket(npc, p);

        // Remove from tab list — skin stays rendered client-side after this
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                connection.sendPacket(new PacketPlayOutPlayerInfo(
                        PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER, npcPlayer));
            }
        }, 100L);
    }

    /**
     * Sends a scoreboard team packet to the given player that assigns the NPC's
     * GameProfile name to a team with nameTagVisibility="never".
     * This is the ONLY way to suppress the default nametag on player-type entities
     * in 1.8 — setCustomNameVisible(false) does not work for EntityPlayer.
     *
     * Team name: "npc_<entityId>" — unique per NPC, max ~10 chars, well within 16-char limit.
     * Mode 0 = create team + add members in one packet.
     */
    private void hideDefaultNameTag(CustomNPC npc, String profileName, Player p) {
        if (teamF_name == null) return; // reflection failed — skip gracefully
        try {
            String teamName = "npc_" + npc.getEntityId();

            PacketPlayOutScoreboardTeam packet = new PacketPlayOutScoreboardTeam();
            teamF_name.set(packet,              teamName);
            teamF_displayName.set(packet,       teamName);
            teamF_prefix.set(packet,            "");
            teamF_suffix.set(packet,            "");
            teamF_nameTagVisibility.set(packet, "never"); // ← hides the GameProfile nametag
            teamF_players.set(packet,           Collections.singletonList(profileName));
            teamF_mode.set(packet,              0); // 0 = create team

            ((CraftPlayer) p).getHandle().playerConnection.sendPacket(packet);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // -------------------------------------------------------------------------
    // PACKETS — NAME TAG ARMOR STAND
    // Positioned just above NPC head. Supports full & color codes and spaces.
    // -------------------------------------------------------------------------

    private void sendNameTagPacket(CustomNPC npc, Player p) {
        if (!p.isOnline()) return;

        WorldServer world = ((CraftWorld) npc.getLocation().getWorld()).getHandle();
        Location loc = npc.getLocation();

        EntityArmorStand stand = new EntityArmorStand(world);
        stand.setLocation(loc.getX(), loc.getY() + nameTagYOffset(npc), loc.getZ(), 0, 0);
        stand.setCustomName(ChatUtil.color(npc.getDisplayName()));
        stand.setCustomNameVisible(true);
        stand.setInvisible(true);
        stand.setSmall(true);
        stand.setGravity(false);

        if (entityIdField != null) {
            try { entityIdField.set(stand, npc.getNameTagArmorStandId()); } catch (Exception ignored) {}
        }

        PlayerConnection connection = ((CraftPlayer) p).getHandle().playerConnection;
        connection.sendPacket(new PacketPlayOutSpawnEntityLiving(stand));
        connection.sendPacket(new PacketPlayOutEntityMetadata(
                npc.getNameTagArmorStandId(), stand.getDataWatcher(), true));
    }

    private void destroyNameTagPacket(CustomNPC npc, Player p) {
        if (!p.isOnline() || npc.getNameTagArmorStandId() == -1) return;
        ((CraftPlayer) p).getHandle().playerConnection
                .sendPacket(new PacketPlayOutEntityDestroy(npc.getNameTagArmorStandId()));
    }

    // -------------------------------------------------------------------------
    // PACKETS — SUBTITLE ARMOR STAND
    // -------------------------------------------------------------------------

    private void sendSubtitlePacket(CustomNPC npc, Player p) {
        if (!hasSubtitle(npc) || !p.isOnline()) return;

        WorldServer world = ((CraftWorld) npc.getLocation().getWorld()).getHandle();
        Location loc = npc.getLocation();

        EntityArmorStand stand = new EntityArmorStand(world);
        stand.setLocation(loc.getX(), loc.getY() + subtitleYOffset(), loc.getZ(), 0, 0);
        stand.setCustomName(ChatUtil.color(npc.getSubtitle()));
        stand.setCustomNameVisible(true);
        stand.setInvisible(true);
        stand.setSmall(true);
        stand.setGravity(false);

        if (entityIdField != null) {
            try { entityIdField.set(stand, npc.getSubtitleArmorStandId()); } catch (Exception ignored) {}
        }

        PlayerConnection connection = ((CraftPlayer) p).getHandle().playerConnection;
        connection.sendPacket(new PacketPlayOutSpawnEntityLiving(stand));
        connection.sendPacket(new PacketPlayOutEntityMetadata(
                npc.getSubtitleArmorStandId(), stand.getDataWatcher(), true));
    }

    private void destroySubtitlePacket(CustomNPC npc, Player p) {
        if (!p.isOnline() || npc.getSubtitleArmorStandId() == -1) return;
        ((CraftPlayer) p).getHandle().playerConnection
                .sendPacket(new PacketPlayOutEntityDestroy(npc.getSubtitleArmorStandId()));
    }

    private void destroyNPCPacket(CustomNPC npc, Player p) {
        if (!p.isOnline()) return;
        ((CraftPlayer) p).getHandle().playerConnection
                .sendPacket(new PacketPlayOutEntityDestroy(npc.getEntityId()));
    }

    private static boolean hasSubtitle(CustomNPC npc) {
        if (npc == null) return false;
        String sub = npc.getSubtitle();
        return sub != null && !sub.trim().isEmpty();
    }

    /** Title line — centered above head when alone; stacked above subtitle when present. */
    private static double nameTagYOffset(CustomNPC npc) {
        if (hasSubtitle(npc)) {
            return HEAD_NAME_ANCHOR + NAME_LINE_STEP;
        }
        // Single line: match vanilla nameplate height (~2.45m above feet)
        return HEAD_NAME_ANCHOR + 0.14D;
    }

    /** Subtitle line — lower of the two-line stack. */
    private static double subtitleYOffset() {
        return HEAD_NAME_ANCHOR;
    }

    // -------------------------------------------------------------------------
    // HEAD TRACKER
    // -------------------------------------------------------------------------

    private void startHeadTracker() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (npcViewers.isEmpty()) return;
                for (Map.Entry<String, Set<UUID>> entry : npcViewers.entrySet()) {
                    Set<UUID> viewers = entry.getValue();
                    if (viewers == null || viewers.isEmpty()) continue;
                    CustomNPC npc = npcs.get(entry.getKey());
                    if (npc == null) continue;
                    Location npcLoc = npc.getLocation();
                    for (UUID uid : viewers) {
                        Player p = Bukkit.getPlayer(uid);
                        if (p == null || !p.isOnline()) continue;
                        if (!p.getWorld().equals(npcLoc.getWorld())) continue;
                        float[] angles = getAnglesTo(npcLoc, p.getEyeLocation());
                        sendHeadRotation(npc, p, angles[0], angles[1]);
                    }
                }
            }
        }.runTaskTimer(plugin, 5L, 4L);
    }

    private float[] getAnglesTo(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - (from.getY() + 1.62);
        double dz = to.getZ() - from.getZ();
        double distXZ = Math.sqrt(dx * dx + dz * dz);
        float yaw   = (float) (-Math.toDegrees(Math.atan2(dx, dz)));
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, distXZ)));
        return new float[]{ yaw, pitch };
    }

    private void sendHeadRotation(CustomNPC npc, Player p, float yaw, float pitch) {
        byte yawByte   = (byte) (yaw   * 256f / 360f);
        byte pitchByte = (byte) (pitch * 256f / 360f);
        // Compare the packet bytes — float noise must not resend every tick.
        int packed = ((yawByte & 0xFF) << 8) | (pitchByte & 0xFF);
        String lookKey = npc.getId() + ":" + p.getUniqueId();
        Integer previous = lastLookBytes.put(lookKey, packed);
        if (previous != null && previous.intValue() == packed) {
            return;
        }

        PlayerConnection conn = ((CraftPlayer) p).getHandle().playerConnection;

        EntityPlayer cached = npc.getCachedFakeEntity();
        if (cached == null) cached = buildFakeEntityRef(npc);

        conn.sendPacket(new PacketPlayOutEntityHeadRotation(cached, yawByte));
        conn.sendPacket(new PacketPlayOutEntity.PacketPlayOutEntityLook(
                npc.getEntityId(), yawByte, pitchByte, true));
    }

    private EntityPlayer buildFakeEntityRef(CustomNPC npc) {
        MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
        WorldServer world = ((CraftWorld) npc.getLocation().getWorld()).getHandle();
        EntityPlayer fake = new EntityPlayer(server, world,
                new GameProfile(UUID.randomUUID(), "_"), new PlayerInteractManager(world));
        if (entityIdField != null) {
            try { entityIdField.set(fake, npc.getEntityId()); } catch (Exception ignored) {}
        }
        return fake;
    }

    // -------------------------------------------------------------------------
    // PROXIMITY TRACKER
    // -------------------------------------------------------------------------

    private void startProximityTracker() {
        new BukkitRunnable() {
            @Override
            public void run() {
                List<Player> onlinePlayers = new ArrayList<>(Bukkit.getOnlinePlayers());
                List<CustomNPC> npcList    = new ArrayList<>(npcs.values());
                List<Object[]> toSpawn     = new ArrayList<>();
                List<Object[]> toDestroy   = new ArrayList<>();

                for (Player p : onlinePlayers) {
                    for (CustomNPC npc : npcList) {
                        if (npc.getLocation().getWorld() == null) continue;
                        Set<UUID> viewers = npcViewers.computeIfAbsent(
                                npc.getId(), k -> ConcurrentHashMap.newKeySet());

                        boolean inRange = p.getWorld().equals(npc.getLocation().getWorld())
                                && p.getLocation().distanceSquared(npc.getLocation()) < 2500;
                        boolean isViewing = viewers.contains(p.getUniqueId());

                        if (inRange && !isViewing) {
                            viewers.add(p.getUniqueId());
                            toSpawn.add(new Object[]{p, npc});
                        } else if (!inRange && isViewing) {
                            viewers.remove(p.getUniqueId());
                            toDestroy.add(new Object[]{p, npc});
                        }
                    }
                }

                if (!toSpawn.isEmpty() || !toDestroy.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        for (Object[] entry : toSpawn)
                            sendNPCPackets((CustomNPC) entry[1], (Player) entry[0]);
                        for (Object[] entry : toDestroy) {
                            destroyNPCPacket((CustomNPC) entry[1], (Player) entry[0]);
                            destroyNameTagPacket((CustomNPC) entry[1], (Player) entry[0]);
                            destroySubtitlePacket((CustomNPC) entry[1], (Player) entry[0]);
                        }
                    });
                }
            }
        }.runTaskTimerAsynchronously(plugin, 20L, 20L);
    }

    // -------------------------------------------------------------------------
    // SKIN UPDATE
    // -------------------------------------------------------------------------

    public void applySkin(CustomNPC npc, String texture, String signature) {
        if (npc == null || texture == null || signature == null) return;
        npc.setTexture(texture);
        npc.setSignature(signature);
        Set<UUID> viewers = npcViewers.getOrDefault(npc.getId(), Collections.emptySet());
        for (UUID uid : new HashSet<>(viewers)) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                destroyNPCPacket(npc, p);
                destroyNameTagPacket(npc, p);
                destroySubtitlePacket(npc, p);
                sendNPCPackets(npc, p);
            }
        }
    }

    public void updateSkinAsync(CustomNPC npc, String username, Player sender) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SkullTextureUtil.Skin skin = SkullTextureUtil.fetchByName(username);
            if (skin == null || !skin.hasSignedTexture()) {
                if (sender != null && sender.isOnline()) {
                    sender.sendMessage(ChatUtil.color("&6&lNPC &8» &cFailed to fetch skin."));
                }
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                applySkin(npc, skin.texture, skin.signature);
                saveData();
                if (sender != null && sender.isOnline()) {
                    sender.sendMessage(ChatUtil.color("&6&lNPC &8» &aSkin applied: &f" + username));
                }
            });
        });
    }

    // -------------------------------------------------------------------------
    // PUBLIC API
    // -------------------------------------------------------------------------

    public void refreshSubtitle(CustomNPC npc) {
        Set<UUID> viewers = npcViewers.getOrDefault(npc.getId(), Collections.emptySet());
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (UUID uid : new HashSet<>(viewers)) {
                Player p = Bukkit.getPlayer(uid);
                if (p == null) continue;
                destroySubtitlePacket(npc, p);
                if (hasSubtitle(npc)) sendSubtitlePacket(npc, p);
                // Subtitle add/remove changes how high the title line should sit
                destroyNameTagPacket(npc, p);
                sendNameTagPacket(npc, p);
            }
        });
    }

    public void refreshNameTag(CustomNPC npc) {
        Set<UUID> viewers = npcViewers.getOrDefault(npc.getId(), Collections.emptySet());
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (UUID uid : new HashSet<>(viewers)) {
                Player p = Bukkit.getPlayer(uid);
                if (p == null) continue;
                destroyNameTagPacket(npc, p);
                sendNameTagPacket(npc, p);
            }
        });
    }

    // -------------------------------------------------------------------------
    // EVENTS
    // -------------------------------------------------------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { inject(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        uninject(p);
        playerCooldowns.remove(p.getUniqueId());
        clickAntiSpam.remove(p.getUniqueId());
        UUID uuid = p.getUniqueId();
        for (Set<UUID> viewers : npcViewers.values()) viewers.remove(uuid);
        String suffix = ":" + uuid;
        lastLookBytes.keySet().removeIf(key -> key.endsWith(suffix));
    }

    // -------------------------------------------------------------------------
    // NETTY INJECTION
    // -------------------------------------------------------------------------

    public void inject(Player p) {
        ChannelDuplexHandler handler = new ChannelDuplexHandler() {
            @Override
            public void channelRead(ChannelHandlerContext ctx, Object packet) throws Exception {
                if (packet instanceof PacketPlayInUseEntity && packetEntityIdField != null) {
                    int entityId = (int) packetEntityIdField.get(packet);
                    if (activeNpcIds.contains(entityId)) {
                        PacketPlayInUseEntity usePacket = (PacketPlayInUseEntity) packet;
                        if (usePacket.a() == PacketPlayInUseEntity.EnumEntityUseAction.INTERACT)
                            Bukkit.getScheduler().runTask(plugin, () -> handleNPCClick(p, entityId));
                    }
                }
                super.channelRead(ctx, packet);
            }
        };
        try {
            ChannelPipeline pipeline = ((CraftPlayer) p).getHandle()
                    .playerConnection.networkManager.channel.pipeline();
            if (pipeline.get(PIPELINE_NAME) == null)
                pipeline.addBefore("packet_handler", PIPELINE_NAME, handler);
        } catch (Throwable ignored) {
            // Channel already closing / packet_handler gone
        }
    }

    public void uninject(Player p) {
        try {
            ChannelPipeline pipeline = ((CraftPlayer) p).getHandle()
                    .playerConnection.networkManager.channel.pipeline();
            if (pipeline.get(PIPELINE_NAME) != null)
                pipeline.remove(PIPELINE_NAME);
        } catch (Throwable ignored) {
            // Kick/disconnect already tore the pipeline down (get then remove is racy)
        }
    }

    // -------------------------------------------------------------------------
    // CLICK HANDLER
    // -------------------------------------------------------------------------

    private void handleNPCClick(Player p, int entityId) {
        long now = System.currentTimeMillis();
        Long lastClick = clickAntiSpam.get(p.getUniqueId());
        if (lastClick != null && now - lastClick < 500) return;
        clickAntiSpam.put(p.getUniqueId(), now);

        for (CustomNPC npc : npcs.values()) {
            if (npc.getEntityId() != entityId) continue;
            if (npc.getCooldown() > 0) {
                Map<String, Long> pCd = playerCooldowns.computeIfAbsent(
                        p.getUniqueId(), k -> new ConcurrentHashMap<>());
                long lastUse = pCd.getOrDefault(npc.getId(), 0L);
                if (now - lastUse < npc.getCooldown() * 1000L) {
                    int left = (int) ((npc.getCooldown() * 1000L - (now - lastUse)) / 1000);
                    p.sendMessage(ChatUtil.color("&6&lNPC &8» &cWait &f" + left + "s &cbefore using again."));
                    return;
                }
                pCd.put(npc.getId(), now);
            }
            for (String cmd : npc.getCommands()) {
                String formatted = cmd.replace("%player%", p.getName());
                if (formatted.startsWith("[CONSOLE]"))
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                            formatted.replace("[CONSOLE]", "").trim());
                else
                    dispatchPlayerNpcCommand(p, formatted);
            }
            break;
        }
    }

    /**
     * True while {@link #handleNPCClick} is running {@link Player#performCommand} for this player.
     * Merchant commands use this so typed chat cannot open the sell GUI.
     */
    public boolean isNpcPlayerDispatch(UUID uuid) {
        return npcPlayerDispatch.contains(uuid);
    }

    private void dispatchPlayerNpcCommand(Player p, String command) {
        npcPlayerDispatch.add(p.getUniqueId());
        try {
            p.performCommand(command);
        } finally {
            npcPlayerDispatch.remove(p.getUniqueId());
        }
    }
}