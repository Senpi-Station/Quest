package com.quest;

import com.quest.chains.ChainManager;
import com.quest.chains.QuestChain;
import com.quest.command.QuestAdminCommand;
import com.quest.command.QuestCommand;
import com.quest.command.QuestTabCompleter;
import com.quest.config.ChainLoader;
import com.quest.config.ConfigManager;
import com.quest.config.GuiConfig;
import com.quest.config.Messages;
import com.quest.config.QuestTemplateLoader;
import com.quest.economy.EconomyManager;
import com.quest.economy.RewardService;
import com.quest.generation.QuestGenerator;
import com.quest.gui.GuiItemFactory;
import com.quest.gui.GuiListener;
import com.quest.gui.GuiManager;
import com.quest.listener.PlayerJoinListener;
import com.quest.listener.PlayerQuitListener;
import com.quest.objective.BuildingListener;
import com.quest.objective.CombatListener;
import com.quest.objective.CraftingListener;
import com.quest.objective.ExplorationListener;
import com.quest.objective.FarmingListener;
import com.quest.objective.FishingListener;
import com.quest.objective.GatheringListener;
import com.quest.objective.MiningListener;
import com.quest.objective.ObjectiveService;
import com.quest.objective.PlacedBlockTracker;
import com.quest.player.PlayerQuestManager;
import com.quest.quest.QuestTemplate;
import com.quest.reset.QuestCycleService;
import com.quest.reset.QuestResetManager;
import com.quest.storage.BackupService;
import com.quest.storage.ChainRepository;
import com.quest.storage.DatabaseManager;
import com.quest.storage.PlayerRepository;
import com.quest.storage.QuestRepository;
import com.quest.storage.RewardRepository;
import com.quest.util.MessageUtil;

import org.bukkit.command.PluginCommand;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * Quest - randomized daily/weekly RPG quests with chains, a journal GUI,
 * SQLite persistence and Vault money rewards.
 */
public final class QuestPlugin extends JavaPlugin {

    private volatile ConfigManager configManager;
    private Messages messages;
    private GuiConfig guiConfig;
    private volatile Map<String, QuestTemplate> questTemplates = Map.of();
    private Map<String, QuestChain> questChains = Map.of();

    private DatabaseManager database;
    private PlayerRepository playerRepository;
    private QuestRepository questRepository;
    private RewardRepository rewardRepository;
    private ChainRepository chainRepository;
    private BackupService backupService;

    private EconomyManager economyManager;
    private RewardService rewardService;
    private QuestCycleService cycleService;
    private QuestGenerator generator;
    private PlayerQuestManager playerQuests;
    private ObjectiveService objectiveService;
    private ChainManager chainManager;
    private PlacedBlockTracker placedBlockTracker;
    private GuiItemFactory guiItemFactory;
    private GuiManager guiManager;
    private ExplorationListener explorationListener;
    private QuestAdminCommand adminCommand;
    private QuestResetManager resetManager;
    private boolean debug;

    @Override
    public void onEnable() {
        try {
            boot();
        } catch (Exception exception) {
            getLogger().log(Level.SEVERE, "Quest could not start: " + exception.getMessage(), exception);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void boot() throws Exception {
        long started = System.currentTimeMillis();
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            throw new IOException("Could not create plugin data folder " + getDataFolder());
        }
        saveDefaultConfig();
        for (String resource : new String[]{"quests.yml", "gui.yml", "messages.yml", "chains.yml"}) {
            if (!new File(getDataFolder(), resource).exists()) {
                saveResource(resource, false);
            }
        }

        configManager = new ConfigManager(this);
        configManager.load();
        messages = new Messages(this);
        messages.load();
        guiConfig = new GuiConfig(this);
        guiConfig.load();
        questTemplates = new QuestTemplateLoader(getLogger())
                .load(new File(getDataFolder(), "quests.yml"));
        questChains = configManager.chainsEnabled()
                ? new ChainLoader(getLogger()).load(new File(getDataFolder(), "chains.yml"))
                : Map.of();
        cycleService = buildCycleService();
        debug = configManager.debug();

        Path databaseFile = getDataFolder().toPath().resolve(configManager.database().file());
        database = new DatabaseManager(databaseFile, getLogger());
        database.open();
        playerRepository = new PlayerRepository(database);
        questRepository = new QuestRepository(database);
        rewardRepository = new RewardRepository(database);
        chainRepository = new ChainRepository(database);
        backupService = new BackupService(database, databaseFile,
                getDataFolder().toPath().resolve("backups"), getLogger());

        economyManager = new EconomyManager(this);
        if (configManager.economy().enabled()) {
            economyManager.setup();
        } else {
            getLogger().warning("economy.enabled is false in config.yml: quest rewards will not be paid.");
        }

        generator = new QuestGenerator(getLogger());
        placedBlockTracker = new PlacedBlockTracker(
                Duration.ofMinutes(configManager.antiFarming().placedBlockMemoryMinutes()));
        objectiveService = new ObjectiveService(this);
        playerQuests = new PlayerQuestManager(this);
        chainManager = new ChainManager(this, questChains, chainRepository);
        rewardService = new RewardService(this, rewardRepository, questRepository, economyManager);
        guiItemFactory = new GuiItemFactory(this);
        guiManager = new GuiManager(this);
        adminCommand = new QuestAdminCommand(this);
        explorationListener = new ExplorationListener(this);

        registerListeners();
        registerCommands();

        resetManager = new QuestResetManager(this);
        resetManager.start();

        rewardRepository.flagUncertainOnStartup(Instant.now()).thenAccept(count -> {
            if (count > 0) {
                getLogger().warning(count + " reward transaction(s) were mid-payment during a restart. "
                        + "They are marked NEEDS_RECONCILIATION: inspect with /quest admin transactions <player> "
                        + "and resolve with /quest admin reconcile <id>.");
            }
        }).exceptionally(error -> {
            getLogger().warning("Could not check reward transactions: "
                    + DatabaseManager.unwrap(error).getMessage());
            return null;
        });

        getLogger().info("Quest enabled in " + (System.currentTimeMillis() - started) + " ms (Java "
                + Runtime.version().feature() + ", Paper API 26.4)");
    }

    private void registerListeners() {
        List<Listener> listeners = List.of(
                new PlayerJoinListener(this),
                new PlayerQuitListener(this),
                new MiningListener(this),
                new CombatListener(this),
                new FarmingListener(this),
                new FishingListener(this),
                new CraftingListener(this),
                new GatheringListener(this),
                explorationListener,
                new BuildingListener(this),
                new GuiListener(this));
        for (Listener listener : listeners) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
    }

    private void registerCommands() {
        QuestTabCompleter tabCompleter = new QuestTabCompleter(this);
        PluginCommand questsCommand = getCommand("quests");
        if (questsCommand != null) {
            questsCommand.setExecutor(new QuestCommand(this));
            questsCommand.setTabCompleter(tabCompleter);
        }
        PluginCommand questCommand = getCommand("quest");
        if (questCommand != null) {
            questCommand.setExecutor((sender, command, label, args) -> {
                if (args.length == 0 || !args[0].equalsIgnoreCase("admin")) {
                    sender.sendMessage(MessageUtil.parse("&6Quest admin: &f/quest admin <reload|info|debug|reset|"
                            + "regenerate|resetall|transactions|reconcile|backup>"));
                    return true;
                }
                return adminCommand.execute(sender, Arrays.copyOfRange(args, 1, args.length));
            });
            questCommand.setTabCompleter(tabCompleter);
        }
    }

    @Override
    public void onDisable() {
        if (resetManager != null) {
            resetManager.stop();
        }
        if (playerQuests != null) {
            playerQuests.saveAll();
        }
        if (database != null) {
            database.close();
        }
        getLogger().info("Quest disabled");
    }

    /**
     * Validates every YAML file into fresh objects first and swaps them in only
     * when all of them are valid. Active quests keep their stored data.
     */
    public void reloadAll() {
        ConfigManager newConfig = new ConfigManager(this);
        newConfig.load();
        Messages newMessages = new Messages(this);
        newMessages.load();
        GuiConfig newGui = new GuiConfig(this);
        newGui.load();
        Map<String, QuestTemplate> newTemplates = new QuestTemplateLoader(getLogger())
                .load(new File(getDataFolder(), "quests.yml"));
        Map<String, QuestChain> newChains = newConfig.chainsEnabled()
                ? new ChainLoader(getLogger()).load(new File(getDataFolder(), "chains.yml")) : Map.of();

        configManager = newConfig;
        messages = newMessages;
        guiConfig = newGui;
        questTemplates = newTemplates;
        questChains = newChains;
        cycleService = buildCycleService();
        chainManager.chains(newChains);
        debug = configManager.debug();
        getLogger().info("Configuration reloaded (" + questTemplates.size() + " templates, "
                + newChains.size() + " chains)");
    }

    private QuestCycleService buildCycleService() {
        ConfigManager.ResetSettings reset = configManager.reset();
        return new QuestCycleService(reset.zone(), reset.dailyTime(), reset.weeklyDay(), reset.weeklyTime());
    }

    public boolean toggleDebug() {
        debug = !debug;
        return debug;
    }

    // ---------------------------------------------------------------- getters

    public ConfigManager configManager() {
        return configManager;
    }

    public Messages messages() {
        return messages;
    }

    public GuiConfig guiConfig() {
        return guiConfig;
    }

    public Map<String, QuestTemplate> questTemplates() {
        return questTemplates;
    }

    public PlayerRepository playerRepository() {
        return playerRepository;
    }

    public QuestRepository questRepository() {
        return questRepository;
    }

    public ChainRepository chainRepository() {
        return chainRepository;
    }

    public BackupService backupService() {
        return backupService;
    }

    public EconomyManager economyManager() {
        return economyManager;
    }

    public RewardService rewardService() {
        return rewardService;
    }

    public QuestCycleService cycleService() {
        return cycleService;
    }

    public QuestGenerator generator() {
        return generator;
    }

    public PlayerQuestManager playerQuests() {
        return playerQuests;
    }

    public ObjectiveService objectiveService() {
        return objectiveService;
    }

    public ChainManager chainManager() {
        return chainManager;
    }

    public PlacedBlockTracker placedBlockTracker() {
        return placedBlockTracker;
    }

    public GuiItemFactory guiItemFactory() {
        return guiItemFactory;
    }

    public GuiManager guiManager() {
        return guiManager;
    }

    public ExplorationListener explorationListener() {
        return explorationListener;
    }

    public QuestAdminCommand adminCommand() {
        return adminCommand;
    }

    public boolean debug() {
        return debug;
    }
}
