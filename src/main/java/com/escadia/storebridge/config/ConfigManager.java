package com.escadia.storebridge.config;

import org.bukkit.configuration.file.FileConfiguration;
import com.escadia.storebridge.EscadiaStoreBridge;

public class ConfigManager {
    private final EscadiaStoreBridge plugin;
    private String serverKey;
    private String baseUrl;
    private int pollIntervalSeconds;
    private int timeoutMillis;
    private int maxRewardsPerPoll;
    private boolean logVerbose;
    private boolean useLuckPerms;
    private int grantRetrySeconds;
    private int offlineGrantExpireDays;

    public ConfigManager(EscadiaStoreBridge plugin) { this.plugin = plugin; }

    public void reload() {
        plugin.reloadConfig();
        FileConfiguration c = plugin.getConfig();
        this.serverKey = c.getString("serverKey", "CHANGE_ME");
        this.baseUrl = c.getString("baseUrl", "https://store.invalid");
        if (!baseUrl.startsWith("https://")) {
            throw new IllegalArgumentException("baseUrl must start with https://");
        }
        this.pollIntervalSeconds = c.getInt("pollIntervalSeconds", 60);
        this.timeoutMillis = c.getInt("timeoutMillis", 5000);
        this.maxRewardsPerPoll = c.getInt("maxRewardsPerPoll", 100);
        this.logVerbose = c.getBoolean("logVerbose", false);
        this.useLuckPerms = c.getBoolean("useLuckPerms", true);
        this.grantRetrySeconds = c.getInt("grantRetrySeconds", 30);
        this.offlineGrantExpireDays = c.getInt("offlineGrantExpireDays", 30);
    }

    public String getServerKey() { return serverKey; }
    public String getBaseUrl() { return baseUrl; }
    public int getPollIntervalSeconds() { return pollIntervalSeconds; }
    public int getTimeoutMillis() { return timeoutMillis; }
    public int getMaxRewardsPerPoll() { return maxRewardsPerPoll; }
    public boolean isLogVerbose() { return logVerbose; }
    public boolean isUseLuckPerms() { return useLuckPerms; }
    public int getGrantRetrySeconds() { return grantRetrySeconds; }
    public int getOfflineGrantExpireDays() { return offlineGrantExpireDays; }
}
