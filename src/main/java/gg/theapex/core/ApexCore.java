package gg.theapex.core;

import gg.theapex.core.duels.*;
import gg.theapex.core.envoy.*;
import gg.theapex.core.events.*;
import gg.theapex.core.gui.*;
import gg.theapex.core.hooks.*;
import gg.theapex.core.listeners.*;
import gg.theapex.core.lottery.*;
import gg.theapex.core.managers.*;
import gg.theapex.core.menus.*;
import gg.theapex.core.npc.*;
import gg.theapex.core.pets.*;
import gg.theapex.core.tasks.*;
import gg.theapex.core.tournament.*;
import gg.theapex.core.utils.ChatUtil;
import gg.theapex.core.utils.HiddenItemLore;
import gg.theapex.core.utils.StaffVisibilityUtil;
import gg.theapex.core.commands.*;
import gg.theapex.core.discordlink.DiscordLinkHttpServer;
import gg.theapex.core.discordlink.DiscordLinkManager;
import gg.theapex.core.economy.ApexEconomy;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Filter;
import java.util.logging.LogRecord;

public class ApexCore extends JavaPlugin {

    private static ApexCore instance;

    /**
     * When true, core managers skip Mongo writes so a season wipe is not undone by
     * quit handlers, auto-save, or stats flush tasks.
     */
    private volatile boolean mongoWritesSuspended;

    private final ConcurrentHashMap<UUID, Location> cachedLastLocs = new ConcurrentHashMap<>();

    private final Map<UUID, String> resolveInputMap = new ConcurrentHashMap<>();

    private File warpsFile;
    private FileConfiguration warpsConfig;
    private Economy vaultEconomy;
    private ApexEconomy apexEconomy;

    private MongoManager mongoManager;
    private ServerMetaStore serverMetaStore;
    private PlayerDataManager playerDataManager;
    private EconomyManager economyManager;
    private StatsManager statsManager;
    private LeaderboardManager leaderboardManager;
    private gg.theapex.core.hooks.ApexExpansion apexExpansion;
    private FilterManager filterManager;
    private PunishmentManager punishmentManager;
    private PunishmentCommand punishmentCommand;
    private RulesManager rulesManager;
    private CommandLogManager commandLogManager;
    private StaffLogManager staffLogManager;
    private KillDeathHistoryManager killDeathHistoryManager;
    private AnalyticsManager analyticsManager;
    private AltManager altManager;
    private AltAuditManager altAuditManager;
    private GiftManager giftManager;
    private NPCManager npcManager;
    private ClanTopNPCManager clanTopNPCManager;
    private StatsTopNPCManager statsTopNPCManager;

    private SpawnManager spawnManager;
    private KitManager kitManager;
    private VaultManager vaultManager;
    private WarpManager warpManager;
    private ClanManager clanManager;
    private WagerManager wagerManager;
    private SeriesManager seriesManager;
    private TeamTokenManager teamTokenManager;
    private TeamChallengeManager teamChallengeManager;
    private TeamSprintManager teamSprintManager;
    private TebexGiftCardManager tebexGiftCardManager;
    private AccoladeManager accoladeManager;
    private CombatManager combatManager;
    private KillFarmGuard killFarmGuard;
    private CooldownManager cooldownManager;
    private DuelManager duelManager;
    private DuelKitManager duelKitManager;
    private NicknameManager nicknameManager;
    private DuelKitSelectorGUI duelKitSelectorGUI;
    private OutpostManager outpostManager;
    private KothManager kothManager;
    private TournamentManager tournamentManager;
    private gg.theapex.core.gui.TournamentArenaGUIHandler tournamentArenaGUIHandler;
    private gg.theapex.core.gui.TournamentKitEditorGUIHandler tournamentKitEditorGUIHandler;
    private gg.theapex.core.gui.KitEditorGUIHandler kitEditorGUIHandler;
    private gg.theapex.core.gui.TournamentPrizeEditorGUIHandler tournamentPrizeEditorGUIHandler;
    private gg.theapex.core.gui.TournamentSpecialGUIHandler tournamentSpecialGUIHandler;
    private gg.theapex.core.managers.ClanWarManager clanWarManager;
    private EventManager eventManager;
    private QueueManager queueManager;
    private TargetEventManager targetEventManager;
    private BloodbathManager bloodbathManager;
    private DTCManager dtcManager;
    private LockedAirdropManager lockedAirdropManager;
    private ApexEnvoy envoyManager;
    private VaultHubGUI vaultHubGUI;
    private ShopManager shopManager;
    private AuctionManager auctionManager;
    private TradeManager tradeManager;
    private FishingManager fishingManager;
    private FishingCaptchaListener fishingCaptchaListener;
    private CoinflipManager coinflipManager;
    private ItemCoinflipManager itemCoinflipManager;
    private RPSManager rpsManager;
    private LotteryManager lotteryManager;
    private BountyManager bountyManager;
    private ItemManager itemManager;
    private MoneyPouchManager moneyPouchManager;
    private gg.theapex.core.managers.TeamBundleManager teamBundleManager;
    private gg.theapex.core.gui.TeamBundlesAdminGUI teamBundlesAdminGUI;
    private gg.theapex.core.gui.TeamAdminHubGUI teamAdminHubGUI;
    private gg.theapex.core.gui.ClanAdminGUI clanAdminGUI;
    private gg.theapex.core.gui.TagsAdminGUI tagsAdminGUI;
    private CrateManager crateManager;
    private EnchantManager enchantManager;
    private EnchantSettings enchantSettings;
    private CombatEnchantListener combatEnchantListener;
    private gg.theapex.core.gui.EnchantEditorGUI enchantEditorGUI;
    private ConsumablePacketListener consumablePacketListener;
    private ChatListener chatListener;
    private EnchantListCommand enchantListCommand;
    private RepairManager repairManager;
    private ShowcaseManager showcaseManager;
    private CombatWebManager combatWebManager;
    private SupplySignalManager supplySignalManager;
    private SupplyCacheManager supplyCacheManager;
    private SetBonusManager setBonusManager;
    private PetRepairGUI petRepairGUI;
    private QuestManager questManager;
    private CompetitiveQuestManager competitiveQuestManager;
    private QuestGUI questGUI;
    private RetentionManager retentionManager;
    private ApexPassManager apexPassManager;
    private ApexPassMenu apexPassMenu;
    private BalanceTopManager balanceTopManager;
    private VoteManager voteManager;
    private AFKPoolManager afkPoolManager;

    private NameMCManager nameMCManager;
    private InventoryManager inventoryManager;
    private ParkourManager parkourManager;
    private GrindingMobManager grindingMobManager;
    private MobCoinManager mobCoinManager;
    private KillMoneyBoosterManager killMoneyBoosterManager;
    private ClanBoosterManager clanBoosterManager;
    private BloodbathEventManager bloodbathEventManager;
    private volatile boolean bloodbathTurn;
    private gg.theapex.core.managers.BossManager bossManager;
    private gg.theapex.core.managers.HardpointManager hardpointManager;
    private ChatFilterManager chatFilterManager;
    private PetManager petManager;
    private ChatTagManager chatTagManager;
    private ChatGameManager chatGameManager;
    private JailManager jailManager;
    private RollbackManager rollbackManager;
    private PlayerWipeManager playerWipeManager;
    private SeasonResetManager seasonResetManager;
    private SeasonArchiveManager seasonArchiveManager;
    private gg.theapex.core.gui.SeasonFinaleGUI seasonFinaleGUI;
    private gg.theapex.core.gui.ApexManageGUI apexManageGUI;
    private gg.theapex.core.gui.ReclaimEditorGUI reclaimEditorGUI;
    private gg.theapex.core.gui.BattlePassEditorGUI battlePassEditorGUI;
    private StaffChatManager staffChatManager;

    private WarpGUI warpGUI;
    private KothFlareScanner kothFlareScanner;
    private KothGUI kothGUI;
    private KothSetupGUI kothSetupGUI;
    private KothScheduleGUI kothScheduleGUI;
    private KothRewardsGUI kothRewardsGUI;
    private HardpointEditorGUI hardpointEditorGUI;
    private HardpointRewardsGUI hardpointRewardsGUI;
    private BossGUI bossGUI;
    private BossModuleEditorGUI bossModuleEditorGUI;
    private PetUpgradeGUI petUpgradeGUI;
    private LeaderboardGUI leaderboardGUI;
    private StatsGUI statsGUI;
    private RetentionGUI retentionGUI;
    private RetentionAdminGUI retentionAdminGUI;
    private RollbackGUI rollbackGUI;
    private JailGUI jailGUI;
    private GiftGUI giftGUI;
    private CommandLogGUI commandLogGUI;
    private StaffLogBrowseGUI staffLogBrowseGUI;
    private StaffLogHubGUI staffLogHubGUI;
    private gg.theapex.core.gui.AltsGUI altsGUI;
    private gg.theapex.core.gui.AltAuditGUI altAuditGUI;
    private gg.theapex.core.gui.StarMerchantGUI starMerchantGUI;
    private gg.theapex.core.gui.EmeraldMerchantGUI emeraldMerchantGUI;
    private gg.theapex.core.gui.FishMerchantGUI fishMerchantGUI;
    private OutpostGUI outpostGUI;
    private OutpostAdminGUI outpostAdminGUI;
    private ArsenalLootEditorGUI arsenalLootEditorGUI;
    private ClanTopCache clanTopCache;
    private RegionPortalTask regionPortalTask;
    private BoardTask boardTask;
    private AutoBroadcastManager autoBroadcastManager;
    /** Guards nested {@link #reloadConfig()} from /boss reload, /hardpoint reload, etc. */
    private boolean reloadingConfig;
    private AdminItemGUI adminItemGUI;
    private EnchantRemovalGUI enchantRemovalGUI;
    private EnchantRecycleGUI enchantRecycleGUI;
    private EnchantCombineGUI enchantCombineGUI;
    private GiveItemCommand giveItemCommand;
    private SpawnListener spawnListener;
    private KillListener killListener;
    private AdminInventoryListener adminInventoryListener;
    private StaffManager staffManager;
    private RefundManager refundManager;
    private StaffListener staffListener;
    private ReportManager reportManager;
    private ReportGUI reportGUI;
    private RankChatColorGUI rankChatColorGUI;
    private RankColorGUI rankColorGUI;
    private gg.theapex.core.gui.FilterGUI filterGUI;
    private VoteGUI voteGUI;
    private RulesGUI rulesGUI;
    private GuideGUI guideGUI;
    private OnboardingGUI onboardingGUI;
    private EnderChestCommand enderChestCommand;
    private KingOfTheLadderManager kingOfTheLadderManager;
    private BackManager backManager;
    private MessageManager messageManager;
    private ClearLagCommand clearLagCommand;

    private DiscordLinkManager discordLinkManager;
    private DiscordLinkHttpServer discordLinkHttpServer;
    private gg.theapex.core.websiteverify.WebsiteVerifyManager websiteVerifyManager;

    @Override
    public void onEnable() {
        long startTime = System.currentTimeMillis();
        instance = this;

        setupConsoleFilter();
        saveDefaultConfig();
        TeamPointsSeed.migrate(this);
        loadWarpsConfig();

        setupDatabases();
        setupManagers();
        setupGUIs();
        registerListeners();
        registerCommands();
        startDiscordLinkApi();
        startTasks();
        setupHooks();
        handleReloadFix();

        long timeTaken = System.currentTimeMillis() - startTime;
        getLogger().info(ChatUtil.color("&aApexCore successfully initialized in &f" + timeTaken + "ms&a!"));
    }

    @Override
    public void onDisable() {
        LunarNametagHook.stop();
        StaffVisibilityUtil.resumeAllTabTeamHandling();
        if (combatEnchantListener != null) combatEnchantListener.clearPassivesOnShutdown();
        if (eventManager != null) eventManager.endEvent("Plugin Disabled", true);
        if (wagerManager != null) wagerManager.shutdown();
        if (seriesManager != null) seriesManager.shutdown();
        if (clanWarManager != null) clanWarManager.shutdown();
        if (playerDataManager != null && !mongoWritesSuspended) {
            persistOpenItemStores(true);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (playerDataManager.getData(p) != null) {
                    playerDataManager.saveInventoryToData(p);
                }
            }
        }
        if (clanManager != null && !mongoWritesSuspended) clanManager.shutdown();
        if (bountyManager != null) bountyManager.shutdown();
        if (playerDataManager != null && !mongoWritesSuspended) playerDataManager.saveAll();
        if (competitiveQuestManager != null) competitiveQuestManager.shutdown();
        if (teamChallengeManager != null) teamChallengeManager.shutdown();
        if (statsManager != null) statsManager.shutdown();
        // Stop async tasks that schedule follow-up work or touch Mongo before the client is closed.
        if (balanceTopManager != null) balanceTopManager.shutdown();
        if (leaderboardManager != null) leaderboardManager.shutdown();
        if (statsTopNPCManager != null) statsTopNPCManager.shutdown();
        if (analyticsManager != null) analyticsManager.shutdown();
        if (mongoManager != null) mongoManager.shutdown();

        if (jailManager != null) jailManager.saveData();
        if (refundManager != null) refundManager.shutdown();
        if (punishmentManager != null) {
            punishmentManager.shutdownNetworkSync();
            punishmentManager.saveData();
        }
        if (npcManager != null) {
            for(Player p : Bukkit.getOnlinePlayers()) npcManager.uninject(p);
        }
        if (consumablePacketListener != null) {
            consumablePacketListener.shutdown();
        }
        if (outpostManager != null) outpostManager.shutdown();
        if (bossManager != null) bossManager.shutdown();
        if (hardpointManager != null) hardpointManager.shutdown();
        if (dtcManager != null) dtcManager.shutdown();
        if (lockedAirdropManager != null) lockedAirdropManager.shutdown();
        instance = null;

        if (fishingManager != null) fishingManager.shutdown();
        if (petManager != null) petManager.cleanupAllCages();
        if (itemCoinflipManager != null) itemCoinflipManager.shutdown();
        if (rpsManager != null) rpsManager.shutdown();
        if (crateManager != null) crateManager.shutdown();
        gg.theapex.core.crates.cosmetics.Crate3DViewCosmetic.cleanupAll();

        if (discordLinkHttpServer != null) {
            discordLinkHttpServer.stop();
            discordLinkHttpServer = null;
        }
        if (discordLinkManager != null) {
            discordLinkManager.shutdown();
        }
        if (afkPoolManager != null) afkPoolManager.shutdown();
        if (killFarmGuard != null) killFarmGuard.shutdown();
        if (chatGameManager != null) chatGameManager.shutdown();
    }

    private void setupDatabases() {
        this.mongoManager = new MongoManager(this);
        this.serverMetaStore = new ServerMetaStore(this);
        this.playerDataManager = new PlayerDataManager(this);
        this.statsManager = new StatsManager(this);

        if (!setupVaultEconomy()) {
            if (getServer().getPluginManager().getPlugin("Vault") == null) {
                getLogger().warning("[Economy] Vault plugin not found — economy features disabled.");
            } else {
                getLogger().warning("[Economy] No Vault economy provider available — economy features disabled.");
            }
        }

        this.economyManager = new EconomyManager(this);
    }

    private void setupManagers() {
        this.spawnManager = new SpawnManager(this);
        this.itemManager = new ItemManager(this);
        getServer().getPluginManager().registerEvents(itemManager, this);
        this.kitManager = new KitManager(this);
        this.kitEditorGUIHandler = new gg.theapex.core.gui.KitEditorGUIHandler(this);
        getServer().getPluginManager().registerEvents(kitEditorGUIHandler, this);
        this.vaultManager = new VaultManager(this);
        this.warpManager = new WarpManager(this);
        this.tradeManager = new TradeManager(this);
        this.clanManager = new ClanManager(this);
        this.wagerManager = new WagerManager(this);
        this.teamTokenManager = new TeamTokenManager(this);
        this.accoladeManager = new AccoladeManager(this);
        this.teamChallengeManager = new TeamChallengeManager(this);
        this.teamSprintManager = new TeamSprintManager(this);
        this.tebexGiftCardManager = new TebexGiftCardManager(this);
        this.cooldownManager = new CooldownManager(this);
        this.combatManager = new CombatManager(this);
        this.killFarmGuard = new KillFarmGuard(this);
        this.duelKitManager = new DuelKitManager(this);
        this.nicknameManager = new NicknameManager(this);
        this.duelManager = new DuelManager(this);
        this.duelKitSelectorGUI = new DuelKitSelectorGUI(this);
        this.moneyPouchManager = new MoneyPouchManager(this);
        this.teamBundleManager = new gg.theapex.core.managers.TeamBundleManager(this);
        this.teamBundlesAdminGUI = new gg.theapex.core.gui.TeamBundlesAdminGUI(this);
        getServer().getPluginManager().registerEvents(this.teamBundlesAdminGUI, this);
        this.crateManager = new CrateManager(this);
        this.seriesManager = new SeriesManager(this);

        this.outpostManager = new OutpostManager(this);
        this.outpostGUI = new OutpostGUI(this);
        this.outpostAdminGUI = new OutpostAdminGUI(this);
        getServer().getPluginManager().registerEvents(this.outpostAdminGUI, this);
        this.arsenalLootEditorGUI = new ArsenalLootEditorGUI(this);
        getServer().getPluginManager().registerEvents(this.arsenalLootEditorGUI, this);
        this.parkourManager = new ParkourManager(this);
        this.combatWebManager = new CombatWebManager(this);
        this.fishingManager = new FishingManager(this);
        this.enchantManager = new EnchantManager(this);
        this.enchantSettings = new EnchantSettings(this);
        this.enchantEditorGUI = new gg.theapex.core.gui.EnchantEditorGUI(this);
        getServer().getPluginManager().registerEvents(this.enchantEditorGUI, this);
        this.repairManager = new RepairManager(this);

        this.shopManager = new ShopManager(this);
        this.auctionManager = new AuctionManager(this);
        this.coinflipManager = new CoinflipManager(this);
        this.itemCoinflipManager = new ItemCoinflipManager(this);
        this.clanTopCache = new ClanTopCache(this);
        this.rpsManager = new RPSManager(this);
        this.bountyManager = new BountyManager(this);
        if (getConfig().getBoolean("lottery.enabled", true)) {
            this.lotteryManager = new LotteryManager(this);
        }

        this.questManager = new QuestManager(this);
        this.competitiveQuestManager = new CompetitiveQuestManager(this);
        this.apexPassManager = new ApexPassManager(this);
        this.apexPassMenu = new ApexPassMenu(this);
        this.showcaseManager = new ShowcaseManager(this);
        this.balanceTopManager = new BalanceTopManager(this);
        this.leaderboardManager = new LeaderboardManager(this);
        this.retentionManager = new RetentionManager(this);
        this.voteManager = new VoteManager(this);
        this.afkPoolManager = new AFKPoolManager(this);
        getServer().getPluginManager().registerEvents(afkPoolManager, this);
        this.nameMCManager = new NameMCManager(this);
        this.setBonusManager = new SetBonusManager(this);
        getServer().getPluginManager().registerEvents(setBonusManager, this);
        this.petManager = new PetManager(this);
        if (this.crateManager != null) this.crateManager.refreshPetPreviews();
        this.petRepairGUI = new PetRepairGUI(this);
        this.eventManager = new EventManager(this);
        this.queueManager = new QueueManager(this);
        this.tournamentManager = new TournamentManager(this);
        this.tournamentArenaGUIHandler = new gg.theapex.core.gui.TournamentArenaGUIHandler(this);
        getServer().getPluginManager().registerEvents(tournamentArenaGUIHandler, this);
        this.tournamentKitEditorGUIHandler = new gg.theapex.core.gui.TournamentKitEditorGUIHandler(this);
        getServer().getPluginManager().registerEvents(tournamentKitEditorGUIHandler, this);
        this.tournamentPrizeEditorGUIHandler = new gg.theapex.core.gui.TournamentPrizeEditorGUIHandler(this);
        getServer().getPluginManager().registerEvents(tournamentPrizeEditorGUIHandler, this);
        this.tournamentSpecialGUIHandler = new gg.theapex.core.gui.TournamentSpecialGUIHandler(this);
        getServer().getPluginManager().registerEvents(tournamentSpecialGUIHandler, this);
        this.clanWarManager = new gg.theapex.core.managers.ClanWarManager(this);
        this.kothManager = new KothManager(this);
        this.targetEventManager = new TargetEventManager(this);
        this.bloodbathManager = new BloodbathManager(this);
        this.dtcManager = new DTCManager(this);
        this.lockedAirdropManager = new LockedAirdropManager(this);
        this.supplyCacheManager = new SupplyCacheManager(this);
        this.envoyManager = new ApexEnvoy(this);
        this.supplySignalManager = new SupplySignalManager(this);
        this.grindingMobManager = new GrindingMobManager(this);
        this.mobCoinManager = new MobCoinManager(this);
        this.killMoneyBoosterManager = new KillMoneyBoosterManager(this);
        this.bloodbathEventManager = new BloodbathEventManager(this);
        this.clanBoosterManager = new ClanBoosterManager(this);
        this.bossManager = new gg.theapex.core.managers.BossManager(this);
        this.hardpointManager = new gg.theapex.core.managers.HardpointManager(this);
        this.chatGameManager = new ChatGameManager(this);

        this.chatFilterManager = new ChatFilterManager(this);
        this.chatTagManager = new ChatTagManager(this);
        this.filterManager = new FilterManager(this);
        this.punishmentManager = new PunishmentManager(this);
        this.rulesManager = new RulesManager(this);
        this.jailManager = new JailManager(this);
        this.punishmentManager.startNetworkSync();
        this.rollbackManager = new RollbackManager(this);
        this.playerWipeManager = new PlayerWipeManager(this);
        this.seasonResetManager = new SeasonResetManager(this);
        this.seasonArchiveManager = new SeasonArchiveManager(this);
        this.seasonFinaleGUI = new gg.theapex.core.gui.SeasonFinaleGUI(this);
        getServer().getPluginManager().registerEvents(this.seasonFinaleGUI, this);
        this.apexManageGUI = new gg.theapex.core.gui.ApexManageGUI(this);
        getServer().getPluginManager().registerEvents(this.apexManageGUI, this);
        this.reclaimEditorGUI = new gg.theapex.core.gui.ReclaimEditorGUI(this);
        getServer().getPluginManager().registerEvents(this.reclaimEditorGUI, this);
        this.battlePassEditorGUI = new gg.theapex.core.gui.BattlePassEditorGUI(this);
        getServer().getPluginManager().registerEvents(this.battlePassEditorGUI, this);
        this.staffChatManager = new StaffChatManager(this);
        this.commandLogManager = new CommandLogManager(this);
        this.staffLogManager = new StaffLogManager(this);
        this.killDeathHistoryManager = new KillDeathHistoryManager(this);
        this.analyticsManager = new AnalyticsManager(this);
        this.altManager = new AltManager(this);
        this.altAuditManager = new AltAuditManager(this);
        this.clearLagCommand = new ClearLagCommand(this);
        this.backManager = new BackManager();
        this.messageManager = new MessageManager(this);
        this.giftManager = new GiftManager(this);
        this.npcManager = new NPCManager(this);
        this.clanTopNPCManager = new ClanTopNPCManager(this);
        this.statsTopNPCManager = new StatsTopNPCManager(this);

        this.inventoryManager = new InventoryManager();
        this.spawnListener = new SpawnListener(this);
        this.adminInventoryListener = new AdminInventoryListener(this);

        this.staffManager = new StaffManager(this);
        this.refundManager = new RefundManager(this);
        this.reportManager = new ReportManager(this);
        this.kingOfTheLadderManager = new KingOfTheLadderManager(this);
        this.enderChestCommand = new EnderChestCommand(this);

        this.discordLinkManager = new DiscordLinkManager(this);
        this.websiteVerifyManager = new gg.theapex.core.websiteverify.WebsiteVerifyManager(this);
    }

    private void setupGUIs() {
        this.leaderboardGUI = new LeaderboardGUI(this);
        this.statsGUI = new StatsGUI(this);
        getServer().getPluginManager().registerEvents(this.statsGUI, this);
        this.retentionGUI   = new RetentionGUI(this);
        this.retentionAdminGUI = new RetentionAdminGUI(this);
        getServer().getPluginManager().registerEvents(this.retentionAdminGUI, this);
        this.warpGUI        = new WarpGUI(this);
        this.rollbackGUI    = new RollbackGUI(this);
        this.jailGUI        = new JailGUI(this);
        this.giftGUI        = new GiftGUI(this);
        this.commandLogGUI  = new CommandLogGUI();
        this.staffLogBrowseGUI = new StaffLogBrowseGUI(this);
        this.staffLogHubGUI = new StaffLogHubGUI(this, staffLogBrowseGUI);
        this.altsGUI        = new gg.theapex.core.gui.AltsGUI(this);
        this.altAuditGUI    = new gg.theapex.core.gui.AltAuditGUI(this);
        this.starMerchantGUI = new gg.theapex.core.gui.StarMerchantGUI(this);
        this.emeraldMerchantGUI = new gg.theapex.core.gui.EmeraldMerchantGUI(this);
        this.fishMerchantGUI = new gg.theapex.core.gui.FishMerchantGUI(this);
        this.petUpgradeGUI  = new PetUpgradeGUI(this);
        this.adminItemGUI   = new AdminItemGUI(this);
        getServer().getPluginManager().registerEvents(this.adminItemGUI, this);
        this.enchantRemovalGUI = new EnchantRemovalGUI(this);
        this.enchantRecycleGUI = new EnchantRecycleGUI(this);
        this.enchantCombineGUI = new EnchantCombineGUI(this);
        this.vaultHubGUI    = new VaultHubGUI(this);
        this.kothFlareScanner = new KothFlareScanner(this);
        this.kothGUI        = new KothGUI(this);
        this.kothSetupGUI   = new KothSetupGUI(this);
        this.kothScheduleGUI = new KothScheduleGUI(this);
        this.kothRewardsGUI = new KothRewardsGUI(this);
        this.hardpointEditorGUI = new HardpointEditorGUI(this);
        this.hardpointRewardsGUI = new HardpointRewardsGUI(this);
        this.bossGUI = new BossGUI(this);
        getServer().getPluginManager().registerEvents(this.bossGUI, this);
        this.bossModuleEditorGUI = new BossModuleEditorGUI(this);
        getServer().getPluginManager().registerEvents(this.bossModuleEditorGUI, this);
        this.reportGUI      = new ReportGUI(this);
        this.rankChatColorGUI = new RankChatColorGUI(this);
        this.rankColorGUI = new RankColorGUI(this);
        this.voteGUI = new VoteGUI(this);
        getServer().getPluginManager().registerEvents(this.voteGUI, this);

        // ── ClanAdminGUI / TeamAdminHubGUI / TagsAdminGUI ─────────────────
        this.clanAdminGUI = new ClanAdminGUI(this);
        getServer().getPluginManager().registerEvents(this.clanAdminGUI, this);
        this.teamAdminHubGUI = new gg.theapex.core.gui.TeamAdminHubGUI(this);
        getServer().getPluginManager().registerEvents(this.teamAdminHubGUI, this);
        this.tagsAdminGUI = new gg.theapex.core.gui.TagsAdminGUI(this);
        getServer().getPluginManager().registerEvents(this.tagsAdminGUI, this);
        ClanPointHistoryGUI clanPointHistoryGUI = new ClanPointHistoryGUI(this);
        getServer().getPluginManager().registerEvents(clanPointHistoryGUI, this);
        getServer().getPluginManager().registerEvents(new TeamPermissionsGUI(this), this);

        this.rulesGUI = new RulesGUI(this);
        getServer().getPluginManager().registerEvents(this.rulesGUI, this);

        this.guideGUI = new GuideGUI(this);
        this.onboardingGUI = new OnboardingGUI(this);
        getServer().getPluginManager().registerEvents(this.guideGUI, this);
        getServer().getPluginManager().registerEvents(this.onboardingGUI, this);
    }

    private void startDiscordLinkApi() {
        if (!getConfig().getBoolean("discord-link-api.enabled", false)) {
            getLogger().info("[DiscordLink] HTTP API disabled — set discord-link-api.enabled: true to accept Discord bot verification.");
            return;
        }
        String secret = getConfig().getString("discord-link-api.api-secret", "");
        if (secret == null || secret.isEmpty() || "change-me".equalsIgnoreCase(secret.trim())) {
            getLogger().severe("[DiscordLink] HTTP API not started: set discord-link-api.api-secret (must match VERIFY_API_SECRET on the Discord bot).");
            return;
        }
        String host = getConfig().getString("discord-link-api.bind-host", "127.0.0.1");
        int port = getConfig().getInt("discord-link-api.bind-port", 9847);
        try {
            discordLinkHttpServer = new DiscordLinkHttpServer(this, discordLinkManager, secret);
            discordLinkHttpServer.start(host, port);
        } catch (IOException e) {
            getLogger().severe("[DiscordLink] Failed to bind HTTP API on " + host + ":" + port + " — " + e.getMessage());
            discordLinkHttpServer = null;
        }
        // Purge expired pending codes every minute (async — only touches ConcurrentHashMaps)
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            if (discordLinkManager != null) {
                discordLinkManager.purgeExpired();
            }
        }, 1200L, 1200L);
    }

    private void startTasks() {
        startAsyncDataSaveTask();
        this.boardTask = new BoardTask(this);
        this.boardTask.runTaskTimer(this, 2L, 2L);

        // Portal system — event-driven (PlayerMoveEvent) for sub-tick latency
        // with a lightweight tick fallback sized by the config's poll interval.
        this.regionPortalTask = new RegionPortalTask(this);
        getServer().getPluginManager().registerEvents(regionPortalTask, this);
        long portalPoll = regionPortalTask.getPollIntervalTicks();
        regionPortalTask.runTaskTimer(this, portalPoll, portalPoll);

        clanTopCache.runTaskTimerAsynchronously(this, 0L, 600L);

        new EnchantTask(this, combatEnchantListener).runTaskTimer(this, 40L, 40L);

        this.autoBroadcastManager = new AutoBroadcastManager(this);

        // Lunar Client HCF nametags (team / name / hearts) — live health refresh.
        LunarNametagHook.start(this);

        // Auto-bootstrap Silvermite grinder from WG region so spawning works
        // without requiring an external manual start call after reboot.
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (grindingMobManager != null && !grindingMobManager.isActive()) {
                grindingMobManager.autoStartFromRegion("silvermite_spawn");
            }
        }, 40L);
    }

    private void setupHooks() {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            this.apexExpansion = new gg.theapex.core.hooks.ApexExpansion(this);
            if (!this.apexExpansion.register()) {
                this.apexExpansion = null;
                getLogger().warning("ApexExpansion failed to register!");
            } else {
                getLogger().info("ApexExpansion registered successfully.");
            }
        }
    }

    /** Clears cached %apex_top_*% lists so holos/TAB match the latest leaderboard snapshot. */
    public void invalidateApexLeaderboardPlaceholders() {
        if (apexExpansion != null) {
            apexExpansion.invalidateLeaderboardTopCache();
        }
    }

    private void handleReloadFix() {
        List<Player> onlinePlayers = new ArrayList<>(Bukkit.getOnlinePlayers());

        for (Player p : onlinePlayers) {
            UUID uuid = p.getUniqueId();

            MongoManager mongo = this.mongoManager;
            Runnable load = () -> {
                playerDataManager.loadProfile(uuid, p.getName());

                Bukkit.getScheduler().runTask(this, () -> {
                    if (p.isOnline() && npcManager != null) {
                        npcManager.inject(p);
                    }
                });
            };
            if (mongo != null && mongo.isConnected()) {
                mongo.executeIo(load);
            } else {
                Bukkit.getScheduler().runTaskAsynchronously(this, load);
            }

            JoinListener.stripLegacyNightVision(p);
            HiddenItemLore.sanitizePlayer(p);

            if (jailManager.isJailed(p)) {
                p.kickPlayer(ChatUtil.color("&c&lJAIL SYSTEM &8» &7Server reloaded. Please rejoin to continue your labor."));
            }
        }
    }



    private void registerListeners() {
        this.questGUI = new QuestGUI(this);
        CooldownListener cooldownListener = new CooldownListener(this);
        this.consumablePacketListener = new ConsumablePacketListener(this, cooldownListener);
        registerEvents(
                spawnListener,
                adminInventoryListener,
                warpGUI,
                rollbackGUI,

                jailGUI,
                giftGUI,
                commandLogGUI,
                staffLogBrowseGUI,
                staffLogHubGUI,
                new ClanVaultLogListener(this),
                starMerchantGUI,
                emeraldMerchantGUI,
                fishMerchantGUI,
                new JoinListener(this),
                new PunishmentLoginListener(this),
                // Public chat owned by ApexCore-Teams on this realm (NetworkCore defers).
                chatListener = new ChatListener(this),
                killListener = new KillListener(this),
                new PlayerQuitVisibilityListener(),
                new RespawnListener(this),
                new GUIListener(this),
                new BlockListener(this),
                cooldownListener,
                consumablePacketListener,
                new CombatMechanicsListener(this),
                new DeathRollbackListener(this),
                new DonorFlightListener(this),
                new TradeListener(this),
                new TagsGUIListener(this),
                new TagVoucherListener(this),
                new MoneyPouchListener(this),
                new gg.theapex.core.listeners.TeamBundleListener(this),
                new VaultListener(this),
                new SupplyChestListener(this),
                new CoinflipGUI(this),
                new ShopGUI(this),
                new ClanListener(this),
                new ClanChatListener(this),
                new gg.theapex.core.listeners.AuctionListener(this),
                new LeaderboardListener(this),
                new FishingListener(this),
                this.fishingCaptchaListener = new FishingCaptchaListener(this),
                new FishMerchantProtectionListener(this),
                questGUI,
                new BountyListener(this),
                new HeadSellListener(this),
                new CombatWebListener(this),
                new SwitchSnowballListener(this),
                new WebBreakerListener(this),
                new SupplySignalListener(this),
                new DeathDropDebugListener(this),
                new StackableItemListener(this),
                new VoteListener(this),
                new TournamentListener(this),
                new GameListener(eventManager),
                new LobbyListener(eventManager),
                new LmsListener(eventManager),
                new TokenListener(this),
                new EnchantListener(this),
                new AnvilListener(this),
                new RepairAnvilListener(this),
                new BanAliasListener(),
                new CommandBypassBlockListener(),
                this.combatEnchantListener = new CombatEnchantListener(this),
                new JailListener(this),
                new OutpostBuffListener(this),
                new gg.theapex.core.listeners.CapKnockbackListener(this),
                new PunishmentListener(this),
                asListener(parkourManager),
                asListener(targetEventManager),
                asListener(combatManager),
                asListener(kitManager),
                asListener(grindingMobManager),
                asListener(envoyManager),
                asListener(kingOfTheLadderManager),
                asListener(warpManager),
                apexPassMenu,
                this.staffListener = new StaffListener(this),
                refundManager,
                kothGUI,
                kothSetupGUI,
                kothScheduleGUI,
                kothRewardsGUI,
                hardpointEditorGUI,
                hardpointRewardsGUI,
                new CrateOpenGUI(),
                enderChestCommand,
                new BackLocationListener(this)
        );
        if (enchantSettings != null && combatEnchantListener != null) {
            combatEnchantListener.applyEnchantSettings(enchantSettings);
        }
    }

    private void registerEvents(Listener... listeners) {
        for (Listener listener : listeners) {
            if (listener != null) {
                getServer().getPluginManager().registerEvents(listener, this);
            }
        }
    }

    private Listener asListener(Object object) {
        if (object instanceof Listener) {
            return (Listener) object;
        }
        return null;
    }

    private void registerCommands() {
        reg("team", new ClanCommand(this));
        reg("series", new gg.theapex.core.commands.SeriesCommand(this));
        reg("ah", new AuctionCommand(this));
        reg("stats", new StatsCommand(this));
        reg("pv", new VaultCommand(this));
        reg("fishingcontest", new FishingContestCommand(this));
        reg("silverfishcontest", new SilverfishContestCommand(this));
        RetentionCommand retentionCommand = new RetentionCommand(this);
        reg("daily", retentionCommand);
        reg("playtime", retentionCommand);
        reg("rewards", retentionCommand);
        reg("retention", retentionCommand);
        reg("afk", new AfkCommand(this));
        reg("afkpool", new AFKPoolCommand(this));
        reg("apexpass", new ApexPassCommand(this));
        reg("shop", new ShopCommand(this));
        reg("ec", enderChestCommand);
        reg("echest", enderChestCommand);
        reg("enderchest", enderChestCommand);
        reg("keyall", new KeyAllCommand(crateManager));
        reg("lottery", new LotteryCommand(this));
        reg("gorlock", new GorlockCommand(this));
        // Claim unprefixed labels so NetworkCore (softdepend, loads first) cannot
        // keep /spawn or /warp. NetworkCore /spawn teleports without leaveEvent,
        // so FFA/TDM kits walk out of the arena.
        SpawnCommand spawnCommand = new SpawnCommand(this);
        regClaim("spawn", spawnCommand);
        PluginCommand spawnPluginCommand = getCommand("spawn");
        if (spawnPluginCommand != null) {
            String previousHome = claimCommandLabel("home", spawnPluginCommand);
            if (previousHome != null) {
                getLogger().info("Claimed /home for ApexCore (was " + previousHome + ").");
            }
        }
        reg("setspawn", new SetSpawnCommand(this));
        regClaim("warp", new WarpCommand(this));
        regClaim("setwarp", new SetWarpCommand(this));
        reg("trade", new TradeCommand(this));
        reg("tournament", new TournamentCommand(this));
        reg("clanwar", new gg.theapex.core.commands.ClanWarCommand(this));
        reg("tag", new TagsCommand(this));
        if (chatListener != null) {
            reg("apexshowcase", chatListener);
        }
        reg("kit", new KitCommand(this));
        DuelCommand duelCommand = new DuelCommand(this);
        reg("duel", duelCommand);
        reg("spectate", duelCommand);
        reg("sellfish", new FishCommand(this));
        reg("starmerchant", new StarMerchantCommand(this));
        reg("emeraldmerchant", new EmeraldMerchantCommand(this));
        reg("giveflare", new SupplySignalCommand(this));
        reg("supply", new SupplyCommand(this));
        reg("quests", new QuestCommand(this));
        reg("invsee", new InventoryAdminCommand(this));
        reg("endersee", new InventoryAdminCommand(this));
        InventoryTransferCommand inventoryTransferCommand = new InventoryTransferCommand();
        reg("setinv", inventoryTransferCommand);
        reg("copyinv", inventoryTransferCommand);
        reg("bounty", new BountyCommand(this));
        reg("coinflip", new CoinflipCommand(this));
        reg("envoy", envoyManager);
        reg("rps", new RPSCommand(this));
        reg("forcetarget", new ForceTargetCommand(this));
        reg("forcebloodbath", new ForceBloodbathCommand(this));
        reg("dtc", new DTCCommand(this));
        reg("forceairdrop", new ForceAirdropCommand(this));
        reg("airdrop", new AirdropCommand(this));
        reg("event", new EventCommand(this));
        reg("leave", new LeaveCommand(this));
        reg("koth", new KothCommand(this));
        reg("kotl", new KingOfTheLadderCommand(this));
        reg("outpost", new OutpostCommand(this));
        reg("setoutpost", new OutpostCommand(this));
        reg("parkour", parkourManager);
        reg("namemc", new NameMCCommand(this));
        reg("store", new StoreCommand());
        reg("discord", new LinkCommand(discordLinkManager, "Discord", "discord.gg/theapex", true));
        reg("website", new gg.theapex.core.commands.WebsiteCommand(websiteVerifyManager));
        reg("ndt", new NdtCommand(this));
        reg("combatdebug", new CombatDebugCommand(this));
        GuideCommand guideCommand = new GuideCommand(this);
        reg("help", guideCommand);
        // Guide clicks live on GuideGUI (registered in setupGUIs). GuideCommand is executor-only.
        reg("ranks", new RanksCommand(this));
        reg("rules", new gg.theapex.core.commands.RulesCommand(this, rulesGUI));
        reg("sets", new SetsCommand(this));
        reg("vote", new VoteCommand(this));
        reg("weekendrewards", new WeekendRewardsCommand(this));
        reg("fix", new FixCommand(this));
        GamemodeCommand gmCmd = new GamemodeCommand();
        reg("gamemode", gmCmd);
        reg("gmc", gmCmd);
        reg("gms", gmCmd);
        reg("gma", gmCmd);
        reg("gmsp", gmCmd);
        TeleportAdminCommand tpCmd = new TeleportAdminCommand(this);
        reg("tp", tpCmd);
        reg("tphere", tpCmd);
        reg("tpall", tpCmd);
        reg("tppos", tpCmd);
        GiveCommand giveCmd = new GiveCommand();
        reg("give", giveCmd);
        reg("i", giveCmd);
        StaffUtilityCommand utilCmd = new StaffUtilityCommand();
        reg("heal", utilCmd);
        reg("feed", utilCmd);
        reg("fly", utilCmd);
        reg("speed", utilCmd);
        reg("flyspeed", utilCmd);
        reg("walkspeed", utilCmd);
        reg("clear", utilCmd);
        reg("more", utilCmd);
        CrateCommand crateCommand = new CrateCommand(this);
        reg("crate", crateCommand);
        reg("keys", crateCommand);
        reg("reclaim", new ReclaimCommand(this));
        reg("pet", new PetCommand(this));
        reg("cooldownbypass", new CooldownBypassCommand(this));
        reg("cooldown", new CooldownCommand(this));
        reg("cooldownadmin", new CooldownAdminCommand(this));
        reg("setupgrade", new SetUpgradeCommand());
        reg("upgrade", new UpgradeCommand());
        reg("mobcoins", new MobCoinsCommand(this));
        reg("mobshop", new MobShopCommand(this));
        reg("boss", new BossCommand(this));
        reg("bosscrate", new BosscrateCommand(this));
        reg("hardpoint", new HardpointCommand(this));
        this.giveItemCommand = new GiveItemCommand(this, adminItemGUI);
        reg("giveitem", giveItemCommand);
        if (crateManager != null) {
            crateManager.refreshPetPreviews();
        }
        this.enchantListCommand = new EnchantListCommand(this);
        reg("enchants", enchantListCommand);

        // Tinker removed — Custom Enchants now roll on vanilla enchanting (EnchantListener).

        reg("ce", enchantListCommand);
        reg("combine", new CombineCommand(this));
        EnchantAdminCommand enchantAdminCmd = new EnchantAdminCommand(this);
        reg("ceadmin", enchantAdminCmd);
        getServer().getPluginManager().registerEvents(enchantAdminCmd, this);
        reg("ct", new CombatTagCommand(this));
        reg("combattag", new CombatTagCommand(this));
        reg("baltop", new BalanceTopCommand(balanceTopManager));
        reg("jail", new JailCommand(this));
        reg("clearlag", clearLagCommand);
        reg("unjail", new JailCommand(this));
        reg("setjaillocation", new JailCommand(this));
        reg("rollback", new RollbackCommand(this, rollbackGUI));
        // Staff chat disabled — NetworkCore owns chat channels.
        // reg("sc", new StaffChatCommand(this));
        // reg("staffchat", new StaffChatCommand(this));

        reg("apexlog", new ApexLogCommand(this));
        StaffLogsCommand staffLogsCommand = new StaffLogsCommand(this);
        reg("stafflogs", staffLogsCommand);
        reg("logs", staffLogsCommand);
        reg("alts", new gg.theapex.core.commands.AltsCommand(this, altsGUI));
        ApexCoinsCommand acCmd = new ApexCoinsCommand(this);
        reg("ac", acCmd);
        reg("apexcoins", acCmd);
        reg("gc", acCmd);
        reg("payout", acCmd);
        getServer().getPluginManager().registerEvents(acCmd, this);
        GiftCardCommand giftCardCmd = new GiftCardCommand(this);
        reg("giftcard", giftCardCmd);
        TrashCommand trashCmd = new TrashCommand();
        reg("trash", trashCmd);
        getServer().getPluginManager().registerEvents(trashCmd, this);
        reg("gift", new GiftCommand(this));
        reg("gifts", new GiftCommand(this));
        reg("npc", new NPCCommand(this));
        reg("chatcolor", new ChatColorCommand(this));
        reg("rankcolor", new RankColorCommand(this));
        reg("nick", new NickCommand(this));

        reg("acban", new gg.theapex.core.commands.AcBanCommand(this));
        reg("migratepunishments", new gg.theapex.core.commands.MigratePunishmentsCommand(this));
        this.punishmentCommand = new gg.theapex.core.commands.PunishmentCommand(this);
        // Claim unprefixed labels so NetworkCore cannot keep /punish /unmute /punishments.
        String[] punishLabels = {
            "punish", "ban", "mute", "unmute", "unban", "kick", "warn",
            "blacklist", "unblacklist", "history", "staffhistory", "punishments"
        };
        for (int i = 0; i < punishLabels.length; i++) {
            regClaim(punishLabels[i], this.punishmentCommand);
        }
        PluginCommand punishmentsCommand = getCommand("punishments");
        if (punishmentsCommand != null) {
            claimCommandLabel("banlist", punishmentsCommand);
            claimCommandLabel("activelist", punishmentsCommand);
        }

        gg.theapex.core.commands.JailCreditsCommand jailCreditsCmd = new gg.theapex.core.commands.JailCreditsCommand(this);
        reg("jailcredits", jailCreditsCmd);
        reg("jc", jailCreditsCmd);

        reg("ipreport", new gg.theapex.core.commands.IpReportCommand(this));

        StaffModeCommand staffCmd = new StaffModeCommand(this);
        getCommand("staffmode").setExecutor(staffCmd);
        getCommand("sm").setExecutor(staffCmd);
        if (getCommand("mod") != null) getCommand("mod").setExecutor(staffCmd);
        if (getCommand("h") != null) getCommand("h").setExecutor(staffCmd);
        getCommand("vanish").setExecutor(staffCmd);
        getCommand("freeze").setExecutor(staffCmd);
        getCommand("unfreeze").setExecutor(staffCmd);
        getCommand("chat").setExecutor(new ChatFilterCommand(this));
        reg("refund", new RefundCommand(this));

        getCommand("report").setExecutor(new ReportCommand(this));
        getCommand("player").setExecutor(new PlayerAdminCommand(this));

        // ── Player utilities ──────────────────────────────────────────────
        // NetworkCore owns global /msg /r /ignore (MessagingCore). ApexCore used
        // to keep plugin.yml copies of those labels, which stole /r after
        // NetworkCore registered it — incoming PMs still arrived, but /r hit
        // the empty local reply map: "You have no recent conversation".
        if (!getServer().getPluginManager().isPluginEnabled("NetworkCore")) {
            MsgCommand msgCmd = new MsgCommand(this);
            reg("msg", msgCmd);
            reg("tell", msgCmd);
            reg("w", msgCmd);
            ReplyCommand replyCmd = new ReplyCommand(this);
            reg("r", replyCmd);
            reg("reply", replyCmd);
            reg("ignore", new IgnoreCommand(this));
            reg("spy", new SocialSpyCommand(this));
        }
        reg("pay", new PayCommand(this));
        reg("balance", new BalanceCommand(this));
        reg("back", new BackCommand(this));

        // ── Clan chat toggle / one-off (/cc) ──────────────────────────────
        reg("cc", new gg.theapex.core.commands.ClanChatCommand(this));

        // ── Portal admin (WorldGuard-region portals) ──────────────────────
        reg("portal", new PortalCommand(this));
        SeasonResetCommand seasonResetCmd = new SeasonResetCommand(this);
        reg("apexcore", seasonResetCmd);
        if (getCommand("apexcore") != null) {
            getCommand("apexcore").setTabCompleter(seasonResetCmd);
        }
        EconomyImportCommand economyImportCmd = new EconomyImportCommand(this);
        reg("economyimport", economyImportCmd);
        if (getCommand("economyimport") != null) {
            getCommand("economyimport").setTabCompleter(economyImportCmd);
        }
    }

    private void reg(String label, CommandExecutor executor) {
        if (getCommand(label) != null) {
            getCommand(label).setExecutor(executor);
            if (executor instanceof TabCompleter) {
                getCommand(label).setTabCompleter((TabCompleter) executor);
            }
        } else {
            getLogger().warning("Command '" + label + "' could not be registered! Is it in plugin.yml?");
        }
    }

    /**
     * Register our executor, then overwrite the unprefixed command-map entry.
     * NetworkCore loads first (softdepend) and otherwise keeps {@code /warp} / {@code /setwarp}.
     */
    private void regClaim(String label, CommandExecutor executor) {
        reg(label, executor);
        PluginCommand ours = getCommand(label);
        if (ours == null) return;
        String previous = claimCommandLabel(label, ours);
        if (previous != null) {
            getLogger().info("Claimed /" + label + " for ApexCore (was " + previous + ").");
        }
    }

    /**
     * @return owner description of the previous command, or {@code null} if unchanged / claim failed
     */
    @SuppressWarnings("unchecked")
    private String claimCommandLabel(String label, PluginCommand ours) {
        try {
            Object commandMap = Bukkit.getServer().getClass().getMethod("getCommandMap").invoke(Bukkit.getServer());
            Field knownField = findDeclaredField(commandMap.getClass(), "knownCommands");
            if (knownField == null) {
                getLogger().warning("Could not claim /" + label + " — command map has no knownCommands field.");
                return null;
            }
            knownField.setAccessible(true);
            Map<String, Command> known = (Map<String, Command>) knownField.get(commandMap);
            String key = label.toLowerCase();
            Command previous = known.get(key);
            if (previous == ours) {
                return null;
            }
            known.put(key, ours);
            ours.setLabel(key);
            if (previous == null) {
                return "unregistered";
            }
            if (previous instanceof PluginCommand) {
                return ((PluginCommand) previous).getPlugin().getName();
            }
            return previous.getClass().getSimpleName();
        } catch (Exception e) {
            getLogger().warning("Could not claim /" + label + " on the command map: " + e.getMessage());
            return null;
        }
    }

    private static Field findDeclaredField(Class<?> type, String name) {
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            try {
                return cursor.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                cursor = cursor.getSuperclass();
            }
        }
        return null;
    }

    private void setupConsoleFilter() {
        Bukkit.getLogger().setFilter(new Filter() {
            @Override
            public boolean isLoggable(LogRecord record) {
                String msg = record.getMessage();
                if (msg == null) return true;
                return !msg.contains("Disconnecting com.mojang.authlib.GameProfile") &&
                        !msg.contains("lost connection: ") &&
                        !msg.contains("You are banned from The Apex.");
            }
        });
    }

    private boolean setupVaultEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) return false;

        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp != null && rsp.getProvider() != null) {
            vaultEconomy = rsp.getProvider();
            getLogger().info("[Economy] Using external Vault economy provider: " + vaultEconomy.getName());
            return true;
        }

        this.apexEconomy = new ApexEconomy(this);
        apexEconomy.loadFromMongo();
        getServer().getServicesManager().register(Economy.class, apexEconomy, this, ServicePriority.Normal);

        rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null || rsp.getProvider() == null) return false;

        vaultEconomy = rsp.getProvider();
        getLogger().info("[Economy] Registered native ApexEconomy (" + apexEconomy.getCachedAccountCount() + " accounts preloaded).");
        return true;
    }

    private void startAsyncDataSaveTask() {
        String intervalStr = getConfig().getString("settings.data-save-interval", "15m");
        long ticks = parseTimeToTicks(intervalStr);

        new BukkitRunnable() {
            @Override
            public void run() {
                if (isMongoWritesSuspended()) return;
                persistOpenItemStores(false);
                // Step 1: Sync — grab inventory snapshots on main thread
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (playerDataManager.getData(p) != null) {
                        playerDataManager.saveInventoryToData(p);
                    }
                }

                // Step 2: Async — push MongoDB writes off main thread
                // Scheduled INSIDE the sync task so inventory data is guaranteed ready
                Bukkit.getScheduler().runTaskAsynchronously(instance, () -> {
                    try {
                        if (instance.isMongoWritesSuspended()) return;
                        playerDataManager.saveAll();
                        clanManager.saveAll();
                        getLogger().info("[APEX] Batch-saved all player and clan data.");
                    } catch (Exception e) {
                        getLogger().severe("[APEX] Database timeout during auto-save: " + e.getMessage());
                    }
                });
            }
        }.runTaskTimer(this, ticks, ticks);
    }


    public long parseTimeToTicks(String input) {
        try {
            input = input.toLowerCase().trim();
            if (input.endsWith("day") || input.endsWith("d")) {
                return Long.parseLong(input.replaceAll("[^0-9]", "")) * 1728000L;
            } else if (input.endsWith("h")) {
                return Long.parseLong(input.replaceAll("[^0-9]", "")) * 72000L;
            } else if (input.endsWith("min") || input.endsWith("m")) {
                return Long.parseLong(input.replaceAll("[^0-9]", "")) * 1200L;
            } else if (input.endsWith("sec") || input.endsWith("s")) {
                return Long.parseLong(input.replaceAll("[^0-9]", "")) * 20L;
            }
            return Long.parseLong(input) * 20L;
        } catch (Exception e) {
            return 72000L;
        }
    }

    public long timeStringToTicks(String timeStr) {
        String[] parts = timeStr.split(":");
        if (parts.length != 2) return 0L;
        try {
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            return (((hour * 60L) + minute) * 60 * 20L) / 72;
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public long getTicksUntilTime(long targetTicks) {
        World world = Bukkit.getWorlds().get(0);
        if (world == null) return 0L;
        long currentTicks = world.getTime();
        long diff = targetTicks - currentTicks;
        return diff < 0 ? diff + 24000L : diff;
    }

    public void cacheLastLoc(UUID uuid, Location loc) { cachedLastLocs.put(uuid, loc); }

    public static ApexCore getInstance() { return instance; }

    public boolean isMongoWritesSuspended() {
        return mongoWritesSuspended;
    }

    public void setMongoWritesSuspended(boolean mongoWritesSuspended) {
        this.mongoWritesSuspended = mongoWritesSuspended;
    }

    public MongoManager getMongoManager() { return mongoManager; }
    public ServerMetaStore getServerMetaStore() { return serverMetaStore; }
    public PlayerDataManager getPlayerDataManager() { return playerDataManager; }
    public ClanManager getClanManager() { return clanManager; }
    public WagerManager getWagerManager() { return wagerManager; }
    public SeriesManager getSeriesManager() { return seriesManager; }
    public TeamTokenManager getTeamTokenManager() { return teamTokenManager; }
    public TeamChallengeManager getTeamChallengeManager() { return teamChallengeManager; }
    public TeamSprintManager getTeamSprintManager() { return teamSprintManager; }
    public TebexGiftCardManager getTebexGiftCardManager() { return tebexGiftCardManager; }
    public AccoladeManager getAccoladeManager() { return accoladeManager; }
    public AuctionManager getAuctionManager() { return auctionManager; }
    public EconomyManager getEconomyManager() { return economyManager; }
    public Economy getEconomy() { return vaultEconomy; }
    public ApexEconomy getApexEconomy() { return apexEconomy; }
    public SpawnManager getSpawnManager() { return spawnManager; }
    public CombatManager getCombatManager() { return combatManager; }
    public KillListener getKillListener() { return killListener; }
    public KillFarmGuard getKillFarmGuard() { return killFarmGuard; }
    public WarpManager getWarpManager() { return warpManager; }
    public EventManager getEventManager() { return eventManager; }
    public QueueManager getQueueManager() { return queueManager; }
    public StatsManager getStatsManager() { return statsManager; }
    public KothManager getKothManager() { return kothManager; }
    public KitManager getKitManager() { return kitManager; }

    public gg.theapex.core.gui.KitEditorGUIHandler getKitEditorGUIHandler() { return kitEditorGUIHandler; }
    public VaultManager getVaultManager() { return vaultManager; }
    public EnderChestCommand getEnderChestCommand() { return enderChestCommand; }

    /**
     * Flush virtual inventories (PV, /ec, staff invsee) into PlayerData before
     * snapshotting live inventories. Otherwise a restart or autosave can keep the
     * old stash while the items are already on the player.
     */
    public void persistOpenItemStores(boolean closeSessions) {
        if (vaultManager != null) vaultManager.flushOpenVaults(closeSessions);
        if (enderChestCommand != null) enderChestCommand.flushOpenChests(closeSessions);
        if (adminInventoryListener != null) adminInventoryListener.flushOpenEditors(closeSessions);
    }

    /** Quit path: persist only this player's open stores before {@code unloadData}. */
    public void persistOpenItemStores(Player player, boolean closeSessions) {
        if (player == null) {
            persistOpenItemStores(closeSessions);
            return;
        }
        if (vaultManager != null) vaultManager.persistOpenIfAny(player, closeSessions);
        if (enderChestCommand != null) enderChestCommand.persistIfOpen(player, closeSessions);
        if (adminInventoryListener != null) adminInventoryListener.persistOpenOfflineInventories(player, closeSessions);
    }

    public ShopManager getShopManager() { return shopManager; }
    public TargetEventManager getTargetEventManager() { return targetEventManager; }
    public BloodbathManager getBloodbathManager() { return bloodbathManager; }
    public DTCManager getDTCManager() { return dtcManager; }
    public LockedAirdropManager getLockedAirdropManager() { return lockedAirdropManager; }
    public BalanceTopManager getBalanceTopManager() { return balanceTopManager; }
    public LeaderboardManager getLeaderboardManager() { return leaderboardManager; }
    public QuestManager getQuestManager() { return questManager; }

    public CompetitiveQuestManager getCompetitiveQuestManager() { return competitiveQuestManager; }

    public QuestGUI getQuestGUI() { return questGUI; }
    public LotteryManager getLotteryManager() { return lotteryManager; }
    public RetentionManager getRetentionManager() { return retentionManager; }
    public ItemManager getItemManager() { return itemManager; }
    public EnchantRemovalGUI getEnchantRemovalGUI() { return enchantRemovalGUI; }
    public EnchantRecycleGUI getEnchantRecycleGUI() { return enchantRecycleGUI; }
    public EnchantCombineGUI getEnchantCombineGUI() { return enchantCombineGUI; }
    public MoneyPouchManager getMoneyPouchManager() { return moneyPouchManager; }
    public gg.theapex.core.managers.TeamBundleManager getTeamBundleManager() { return teamBundleManager; }
    public gg.theapex.core.gui.TeamBundlesAdminGUI getTeamBundlesAdminGUI() { return teamBundlesAdminGUI; }
    public gg.theapex.core.gui.TeamAdminHubGUI getTeamAdminHubGUI() { return teamAdminHubGUI; }
    public gg.theapex.core.gui.ClanAdminGUI getClanAdminGUI() { return clanAdminGUI; }
    public gg.theapex.core.gui.TagsAdminGUI getTagsAdminGUI() { return tagsAdminGUI; }
    public CrateManager getCrateManager() { return crateManager; }
    public GiveItemCommand getGiveItemCommand() { return giveItemCommand; }
    public EnchantManager getEnchantManager() { return enchantManager; }
    public EnchantSettings getEnchantSettings() { return enchantSettings; }
    public gg.theapex.core.gui.EnchantEditorGUI getEnchantEditorGUI() { return enchantEditorGUI; }

    public CooldownManager getCooldownManager() { return cooldownManager; }
    public ApexPassManager getApexPassManager() { return apexPassManager; }
    public ApexPassMenu getApexPassMenu() { return apexPassMenu; }
    public VoteManager getVoteManager() { return voteManager; }
    public AFKPoolManager getAfkPoolManager() { return afkPoolManager; }
    public RepairManager getRepairManager() { return repairManager; }
    public ShowcaseManager getShowcaseManager() { return showcaseManager; }
    public GrindingMobManager getGrindingMobManager() { return grindingMobManager; }
    public MobCoinManager getMobCoinManager() { return mobCoinManager; }
    public KillMoneyBoosterManager getKillMoneyBoosterManager() { return killMoneyBoosterManager; }
    public BloodbathEventManager getBloodbathEventManager() { return bloodbathEventManager; }
    public ClanBoosterManager getClanBoosterManager() { return clanBoosterManager; }

    /** Target finished — next rotating warzone mini-event is Bloodbath. */
    public void markTargetEventFinished() {
        bloodbathTurn = true;
    }

    /** Bloodbath finished — next slot is Target. */
    public void markBloodbathEventFinished() {
        bloodbathTurn = false;
    }

    /**
     * Whose slot it is in the Target/Bloodbath rotation.
     * When {@link BloodbathManager} is enabled it owns the coin — the local flag
     * is only a fallback for the unused duplicate {@link BloodbathEventManager}.
     */
    public boolean isBloodbathTurn() {
        if (bloodbathManager != null && bloodbathManager.isEnabled()) {
            return bloodbathManager.isBloodbathTurn();
        }
        return bloodbathTurn;
    }

    public gg.theapex.core.managers.BossManager getBossManager() { return bossManager; }
    public gg.theapex.core.managers.HardpointManager getHardpointManager() { return hardpointManager; }
    public ChatFilterManager getChatFilterManager() { return chatFilterManager; }
    public ChatTagManager getChatTagManager() { return chatTagManager; }
    public DuelManager getDuelManager() { return duelManager; }
    public DuelKitManager getDuelKitManager() { return duelKitManager; }
    public NicknameManager getNicknameManager() { return nicknameManager; }
    public FilterManager getFilterManager() { return filterManager; }
    public ApexEnvoy getEnvoyManager() { return envoyManager; }
    public TournamentManager getTournamentManager() { return tournamentManager; }

    public gg.theapex.core.gui.TournamentArenaGUIHandler getTournamentArenaGUIHandler() {
        return tournamentArenaGUIHandler;
    }

    public gg.theapex.core.gui.TournamentKitEditorGUIHandler getTournamentKitEditorGUIHandler() {
        return tournamentKitEditorGUIHandler;
    }

    public gg.theapex.core.gui.TournamentPrizeEditorGUIHandler getTournamentPrizeEditorGUIHandler() {
        return tournamentPrizeEditorGUIHandler;
    }

    public gg.theapex.core.gui.TournamentSpecialGUIHandler getTournamentSpecialGUIHandler() {
        return tournamentSpecialGUIHandler;
    }

    public gg.theapex.core.managers.ClanWarManager getClanWarManager() { return clanWarManager; }
    public TradeManager getTradeManager() { return tradeManager; }
    public NameMCManager getNameMCManager() { return nameMCManager; }
    public InventoryManager getInventoryManager() { return inventoryManager; }
    public AdminInventoryListener getAdminInventoryListener() { return adminInventoryListener; }
    public ParkourManager getParkourManager() { return parkourManager; }
    public OutpostManager getOutpostManager() { return outpostManager; }
    public CombatWebManager getCombatWebManager() { return combatWebManager; }
    public FishingManager getFishingManager() { return fishingManager; }
    public CoinflipManager getCoinflipManager() { return coinflipManager; }
    public ItemCoinflipManager getItemCoinflipManager() { return itemCoinflipManager; }
    public RPSManager getRPSManager() { return rpsManager; }
    public ChatGameManager getChatGameManager() { return chatGameManager; }
    public SupplySignalManager getSupplySignalManager() { return supplySignalManager; }
    public SupplyCacheManager getSupplyCacheManager() { return supplyCacheManager; }
    public BountyManager getBountyManager() { return bountyManager; }
    public JailManager getJailManager() { return jailManager; }
    public RollbackManager getRollbackManager() { return rollbackManager; }
    public PlayerWipeManager getPlayerWipeManager() { return playerWipeManager; }
    public SeasonResetManager getSeasonResetManager() { return seasonResetManager; }
    public SeasonArchiveManager getSeasonArchiveManager() { return seasonArchiveManager; }
    public gg.theapex.core.gui.SeasonFinaleGUI getSeasonFinaleGUI() { return seasonFinaleGUI; }
    public gg.theapex.core.gui.ApexManageGUI getApexManageGUI() { return apexManageGUI; }
    public gg.theapex.core.gui.ReclaimEditorGUI getReclaimEditorGUI() { return reclaimEditorGUI; }
    public gg.theapex.core.gui.BattlePassEditorGUI getBattlePassEditorGUI() { return battlePassEditorGUI; }
    public RollbackGUI getRollbackGUI() { return rollbackGUI; }
    public JailGUI getJailGUI() { return jailGUI; }
    public WarpGUI getWarpGUI() { return warpGUI; }
    public LeaderboardGUI getLeaderboardGUI() { return leaderboardGUI; }
    public StatsGUI getStatsGUI() { return statsGUI; }
    public RetentionGUI getRetentionGUI() { return retentionGUI; }
    public RetentionAdminGUI getRetentionAdminGUI() { return retentionAdminGUI; }
    public ConcurrentHashMap<UUID, Location> getCachedLastLocs() { return cachedLastLocs; }
    public FishingContest getFishingContest() { return fishingManager != null ? fishingManager.getFishingContest() : null; }
    public StaffChatManager getStaffChatManager() { return staffChatManager; }
    public PunishmentManager getPunishmentManager() { return punishmentManager; }
    public PunishmentCommand getPunishmentCommand() { return punishmentCommand; }
    public RulesManager getRulesManager() { return rulesManager; }
    public RulesGUI getRulesGUI() { return rulesGUI; }
    public GuideGUI getGuideGUI() { return guideGUI; }
    public OnboardingGUI getOnboardingGUI() { return onboardingGUI; }
    public CommandLogManager getCommandLogManager() { return commandLogManager; }
    public StaffLogManager getStaffLogManager() { return staffLogManager; }
    public KillDeathHistoryManager getKillDeathHistoryManager() { return killDeathHistoryManager; }
    public AnalyticsManager getAnalyticsManager() { return analyticsManager; }
    public StaffLogBrowseGUI getStaffLogBrowseGUI() { return staffLogBrowseGUI; }
    public StaffLogHubGUI getStaffLogHubGUI() { return staffLogHubGUI; }
    public AltManager getAltManager() { return altManager; }
    public AltAuditManager getAltAuditManager() { return altAuditManager; }
    public gg.theapex.core.gui.AltsGUI getAltsGUI() { return altsGUI; }
    public gg.theapex.core.gui.AltAuditGUI getAltAuditGUI() { return altAuditGUI; }
    public gg.theapex.core.gui.StarMerchantGUI getStarMerchantGUI() { return starMerchantGUI; }
    public gg.theapex.core.gui.EmeraldMerchantGUI getEmeraldMerchantGUI() { return emeraldMerchantGUI; }
    public gg.theapex.core.gui.FishMerchantGUI getFishMerchantGUI() { return fishMerchantGUI; }
    public GiftManager getGiftManager() { return giftManager; }
    public NPCManager getNPCManager() { return npcManager; }
    public ClanTopNPCManager getClanTopNPCManager() { return clanTopNPCManager; }
    public StatsTopNPCManager getStatsTopNPCManager() { return statsTopNPCManager; }
    public PetManager getPetManager() { return petManager; }
    public VaultHubGUI getVaultHubGUI() { return vaultHubGUI; }
    public KothFlareScanner getKothFlareScanner() { return kothFlareScanner; }
    public KothGUI getKothGUI() { return kothGUI; }
    public KothSetupGUI getKothSetupGUI() { return kothSetupGUI; }
    public KothScheduleGUI getKothScheduleGUI() { return kothScheduleGUI; }
    public KothRewardsGUI getKothRewardsGUI() { return kothRewardsGUI; }
    public HardpointEditorGUI getHardpointEditorGUI() { return hardpointEditorGUI; }
    public HardpointRewardsGUI getHardpointRewardsGUI() { return hardpointRewardsGUI; }
    public BossGUI getBossGUI() { return bossGUI; }
    public BossModuleEditorGUI getBossModuleEditorGUI() { return bossModuleEditorGUI; }
    public PetUpgradeGUI getPetUpgradeGUI() { return petUpgradeGUI; }
    public CombatEnchantListener getCombatEnchantListener() { return combatEnchantListener; }
    public FishingCaptchaListener getFishingCaptchaListener() {
        return fishingCaptchaListener;
    }
    public PetRepairGUI getPetRepairGUI() { return petRepairGUI; }
    public StaffManager getStaffManager() { return staffManager; }
    public RefundManager getRefundManager() { return refundManager; }
    public StaffListener getStaffListener() { return staffListener; }
    public OutpostGUI getOutpostGUI() { return outpostGUI; }
    public OutpostAdminGUI getOutpostAdminGUI() { return outpostAdminGUI; }
    public ArsenalLootEditorGUI getArsenalLootEditorGUI() { return arsenalLootEditorGUI; }
    public ClanTopCache getClanTopCache() { return clanTopCache; }
    public RegionPortalTask getRegionPortalTask() { return regionPortalTask; }
    public BoardTask getBoardTask() { return boardTask; }

    public SetBonusManager getSetBonusManager() { return setBonusManager; }
    public ReportManager getReportManager() { return reportManager; }
    public ReportGUI getReportGUI() { return reportGUI; }
    public RankChatColorGUI getRankChatColorGUI() { return rankChatColorGUI; }
    public RankColorGUI getRankColorGUI() { return rankColorGUI; }
    public gg.theapex.core.gui.FilterGUI getFilterGUI() { return filterGUI; }
    public VoteGUI getVoteGUI() { return voteGUI; }
    public KingOfTheLadderManager getKingOfTheLadderManager() { return kingOfTheLadderManager; }
    public BackManager getBackManager() { return backManager; }
    public MessageManager getMessageManager() { return messageManager; }

    public DiscordLinkManager getDiscordLinkManager() {
        return discordLinkManager;
    }
    public Map<UUID, String> getResolveInputMap() {
        return resolveInputMap;
    }
    public EnchantListCommand getEnchantListCommand() { return enchantListCommand; }
    public DuelKitSelectorGUI getDuelKitSelectorGUI() {
        return duelKitSelectorGUI;
    }
    public FileConfiguration getWarpsConfig() { return warpsConfig; }
    public void saveWarpsConfig() { try { warpsConfig.save(warpsFile); } catch (Exception ignored) {} }
    private void loadWarpsConfig() {
        warpsFile = new File(getDataFolder(), "warps.yml");
        warpsConfig = YamlConfiguration.loadConfiguration(warpsFile);
    }

    @Override
    public void reloadConfig() {
        super.reloadConfig();
        if (reloadingConfig) {
            return;
        }
        reloadingConfig = true;
        try {
            applyHotReload();
        } finally {
            reloadingConfig = false;
        }
    }

    /**
     * Pushes a disk reload into managers that cache values. Does not kick players,
     * stop events, or reconnect Mongo / Discord.
     */
    private void applyHotReload() {
        loadWarpsConfig();
        if (moneyPouchManager != null) {
            moneyPouchManager.reload();
        }
        if (teamBundleManager != null) {
            teamBundleManager.reload();
        }
        if (adminItemGUI != null) {
            adminItemGUI.loadRegistry();
        }
        if (playerDataManager != null) {
            playerDataManager.applyProgressionXpConfig();
        }
        if (killFarmGuard != null) {
            killFarmGuard.reload();
        }
        if (enchantSettings != null) {
            enchantSettings.reload();
        }
        if (combatEnchantListener != null) {
            combatEnchantListener.reloadCombatBalanceSettings();
            if (enchantSettings != null) {
                combatEnchantListener.applyEnchantSettings(enchantSettings);
            }
        }
        if (clanManager != null) {
            clanManager.loadStrikeAnnounceConfig();
        }
        if (boardTask != null) {
            boardTask.reloadLayout();
        }
        if (autoBroadcastManager != null) {
            autoBroadcastManager.reload();
        }
        if (chatFilterManager != null) {
            chatFilterManager.loadConfig();
        }
        if (regionPortalTask != null) {
            regionPortalTask.reload();
        }
        if (hardpointManager != null) {
            hardpointManager.reload();
        }
        if (bossManager != null) {
            bossManager.reload();
        }
        if (targetEventManager != null) {
            targetEventManager.reloadWarzone();
        }
        if (dtcManager != null && !dtcManager.isActive()) {
            dtcManager.reload();
        }
        TeamPointsSeed.migrate(this);
    }

}
