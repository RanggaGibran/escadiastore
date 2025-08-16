package com.escadia.storebridge;

import com.escadia.storebridge.command.EscadiaCommand;
import com.escadia.storebridge.config.ConfigManager;
import com.escadia.storebridge.state.StateStore;
import com.escadia.storebridge.poll.PollService;
import com.escadia.storebridge.listener.PlayerJoinListener;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Logger;

public class EscadiaStoreBridge extends JavaPlugin {
    private static EscadiaStoreBridge instance;
    private ConfigManager configManager;
    private StateStore stateStore;
    private PollService pollService;
    private final Logger log = getLogger();

    public static EscadiaStoreBridge getInstance() { return instance; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        this.configManager = new ConfigManager(this);
        this.configManager.reload();
        this.stateStore = new StateStore(this);
        this.stateStore.load();
        this.pollService = new PollService(this, configManager, stateStore);
        if (getCommand("escadiastore") != null) {
            getCommand("escadiastore").setExecutor(new EscadiaCommand(configManager, stateStore));
        }
        Bukkit.getPluginManager().registerEvents(new PlayerJoinListener(stateStore), this);
        pollService.start();
        log.info("EscadiaStoreBridge enabled.");
    }

    @Override
    public void onDisable() {
        if (pollService != null) pollService.shutdown();
        if (stateStore != null) stateStore.save();
        log.info("EscadiaStoreBridge disabled.");
    }
}
