package com.escadia.storebridge.poll;

import com.escadia.storebridge.config.ConfigManager;
import com.escadia.storebridge.state.StateStore;
import com.escadia.storebridge.EscadiaStoreBridge;
import com.escadia.storebridge.reward.RewardDispatcher;
import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import org.bukkit.Bukkit;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.logging.Logger;

public class PollService {
    private final EscadiaStoreBridge plugin;
    private final ConfigManager config;
    private final StateStore state;
    private final Logger log;
    private final HttpClient http;
    private final Gson gson = new Gson();
    private int taskId = -1;
    private final RewardDispatcher dispatcher;
    private final java.util.List<String> deliveredAcks = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<String> failedAcks = new java.util.concurrent.CopyOnWriteArrayList<>();

    public PollService(EscadiaStoreBridge plugin, ConfigManager config, StateStore state) {
        this.plugin = plugin; this.config = config; this.state = state; this.log = plugin.getLogger();
        this.http = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofMillis(config.getTimeoutMillis())).build();
        this.dispatcher = new RewardDispatcher(plugin, state, config, gson);
    }

    public void start() {
        long intervalTicks = config.getPollIntervalSeconds() * 20L;
        this.taskId = Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> pollAsync(0), 40L, intervalTicks);
    }

    public void shutdown() {
        if (taskId != -1) Bukkit.getScheduler().cancelTask(taskId);
    }

    private void pollAsync(int attempt) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> doPoll(attempt));
    }

    private void doPoll(int attempt) {
        try {
            String since = state.getLastFetchTimestamp().toString();
            String url = config.getBaseUrl() + "/api/plugin/pending-rewards?serverKey=" + config.getServerKey() + "&since=" + since + "&limit=" + config.getMaxRewardsPerPoll();
            if (config.isLogVerbose()) log.info("[StoreBridge] Polling rewards since=" + since);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "EscadiaStoreBridge/1.0")
                    .header("X-Server-Key", config.getServerKey())
                    .GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                if (config.isLogVerbose()) {
                    log.warning("[StoreBridge] Poll failed status=" + resp.statusCode() + " body=" + truncate(resp.body(), 180));
                }
                throw new IllegalStateException("Non-200: " + resp.statusCode());
            }
            PendingRewardsResponse pr = gson.fromJson(resp.body(), PendingRewardsResponse.class);
            if (config.isLogVerbose()) log.info("[StoreBridge] Poll ok rewards=" + (pr.rewards==null?0:pr.rewards.size()));
            if (pr.rewards != null) {
                for (PendingReward r : pr.rewards) {
                    if (state.isRewarded(r.rewardId)) continue;
                    // Capture createdAt progression early to avoid missing later rewards even if dispatch delayed
                    state.setLastFetchTimestamp(Instant.parse(r.createdAt));
                    dispatcher.dispatch(r,
                        () -> { deliveredAcks.add(r.purchaseId); sendAckAsync(); },
                        ex -> { failedAcks.add(r.purchaseId); log.warning("Dispatch error for reward " + r.rewardId + ": " + ex.getMessage()); sendAckAsync(); }
                    );
                }
                state.save();
            } else if (config.isLogVerbose()) {
                log.info("[StoreBridge] No rewards returned");
            }
        } catch (Exception ex) {
            if (attempt < 2) { // exponential backoff attempts 0,1,2
                int nextAttempt = attempt + 1;
                long delay = (long) Math.pow(2, attempt) * 20L; // ticks approx (1s,2s,4s)
                Bukkit.getScheduler().runTaskLater(plugin, () -> pollAsync(nextAttempt), delay);
            } else {
                log.warning("[StoreBridge] Poll failed after retries: " + ex.getMessage());
            }
        }
    }

    private String truncate(String s, int max){
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private void sendAckAsync() {
        java.util.List<String> success = new java.util.ArrayList<>(deliveredAcks); deliveredAcks.clear();
        java.util.List<String> failed = new java.util.ArrayList<>(failedAcks); failedAcks.clear();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> doSendAck(success, failed, 0));
    }

    private void doSendAck(java.util.List<String> success, java.util.List<String> failed, int attempt) {
        try {
            String url = config.getBaseUrl() + "/api/plugin/rewards/ack";
            AckBody body = new AckBody(); body.success = success; body.failed = failed;
            String json = gson.toJson(body);
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .header("X-Server-Key", config.getServerKey())
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if(resp.statusCode() != 200) throw new IllegalStateException("Ack non-200: " + resp.statusCode());
        } catch (Exception ex) {
            if (attempt < 2) {
                long delay = (long) Math.pow(2, attempt) * 20L;
                Bukkit.getScheduler().runTaskLater(plugin, () -> doSendAck(success, failed, attempt+1), delay);
            } else {
                log.warning("Failed to ack rewards after retries: " + ex.getMessage());
            }
        }
    }

    public static class PendingRewardsResponse { public java.util.List<PendingReward> rewards; public String nextCursor; }
    public static class PendingReward {
        @SerializedName("rewardId") public String rewardId;
        public String purchaseId; public String username; public String platform; public String perkSlug; public String pricingLabel; public java.util.List<Action> actions; public String createdAt;
    }
    public static class Action { public String type; public String node; public Long durationSeconds; public String cmd; public String material; public Integer amount; public String nbt; }
    public static class AckBody { public java.util.List<String> success; public java.util.List<String> failed; }
}
