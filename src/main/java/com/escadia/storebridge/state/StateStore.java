package com.escadia.storebridge.state;

import com.escadia.storebridge.EscadiaStoreBridge;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.*;

public class StateStore {
    private final EscadiaStoreBridge plugin;
    private File file;
    private YamlConfiguration yaml;
    private Instant lastFetchTimestamp = Instant.EPOCH;
    private final Set<String> rewardedIds = new HashSet<>();
    private final Map<UUID, List<OfflineItemGrant>> offlineItemGrants = new HashMap<>();
    private final List<PendingPermissionRevoke> pendingPermissionRevokes = new ArrayList<>();
    // username(lowercase) -> pending permission grants to apply when player next joins
    private final Map<String, List<PendingPermissionGrant>> pendingPermissionGrants = new HashMap<>();

    public StateStore(EscadiaStoreBridge plugin) { this.plugin = plugin; }

    public void load() {
        file = new File(plugin.getDataFolder(), "state.yml");
        if (!file.exists()) {
            plugin.getDataFolder().mkdirs();
            save();
        }
        yaml = YamlConfiguration.loadConfiguration(file);
        String ts = yaml.getString("lastFetchTimestamp");
        if (ts != null) lastFetchTimestamp = Instant.parse(ts);
        rewardedIds.addAll(yaml.getStringList("rewardedIds"));
        // offline item grants
        if (yaml.isConfigurationSection("offlineItemGrants")) {
            for (String key : Objects.requireNonNull(yaml.getConfigurationSection("offlineItemGrants")).getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(key);
                    List<Map<?,?>> rawList = yaml.getMapList("offlineItemGrants."+key);
                    List<OfflineItemGrant> grants = new ArrayList<>();
                    for (Map<?,?> m : rawList) {
                        String material = Objects.toString(m.get("material"), null);
                        Object amountObj = m.containsKey("amount") ? m.get("amount") : 1;
                        int amount = amountObj instanceof Number ? ((Number) amountObj).intValue() : 1;
                        String nbt = Objects.toString(m.get("nbt"), null);
                        Object expObj = m.containsKey("expireAt") ? m.get("expireAt") : 0L;
                        long expireAt = expObj instanceof Number ? ((Number) expObj).longValue() : 0L;
                        if (material != null) grants.add(new OfflineItemGrant(material, amount, nbt, expireAt));
                    }
                    if(!grants.isEmpty()) offlineItemGrants.put(uuid, grants);
                } catch (IllegalArgumentException ignored) {}
            }
        }
        // permission revokes
        List<Map<?,?>> revokes = yaml.getMapList("pendingPermissionRevokes");
        for (Map<?,?> m : revokes) {
            String rewardId = Objects.toString(m.get("rewardId"), null);
            String node = Objects.toString(m.get("node"), null);
            Object expObj = m.containsKey("expireAt") ? m.get("expireAt") : 0L;
            long expireAt = expObj instanceof Number ? ((Number) expObj).longValue() : 0L;
            if (rewardId != null && node != null) pendingPermissionRevokes.add(new PendingPermissionRevoke(rewardId, node, expireAt));
        }
        // pending permission grants
        if (yaml.isConfigurationSection("pendingPermissionGrants")) {
            for (String user : Objects.requireNonNull(yaml.getConfigurationSection("pendingPermissionGrants")).getKeys(false)) {
                List<Map<?,?>> raw = yaml.getMapList("pendingPermissionGrants." + user);
                List<PendingPermissionGrant> grants = new ArrayList<>();
                for (Map<?,?> m : raw) {
                    String rewardId = Objects.toString(m.get("rewardId"), null);
                    String node = Objects.toString(m.get("node"), null);
                    Object expObj = m.containsKey("expireAt") ? m.get("expireAt") : 0L;
                    long expireAt = expObj instanceof Number ? ((Number) expObj).longValue() : 0L;
                    if (rewardId != null && node != null) grants.add(new PendingPermissionGrant(rewardId, node, expireAt));
                }
                if(!grants.isEmpty()) pendingPermissionGrants.put(user, grants);
            }
        }
    }

    public void save() {
        if (yaml == null) yaml = new YamlConfiguration();
        yaml.set("lastFetchTimestamp", lastFetchTimestamp.toString());
        yaml.set("rewardedIds", new ArrayList<>(rewardedIds));
        // serialize offline grants
        Map<String, List<Map<String,Object>>> grantsOut = new HashMap<>();
        for (Map.Entry<UUID, List<OfflineItemGrant>> e : offlineItemGrants.entrySet()) {
            List<Map<String,Object>> list = new ArrayList<>();
            for (OfflineItemGrant g : e.getValue()) {
                Map<String,Object> m = new LinkedHashMap<>();
                m.put("material", g.material());
                m.put("amount", g.amount());
                m.put("nbt", g.nbt());
                m.put("expireAt", g.expireAt());
                list.add(m);
            }
            if(!list.isEmpty()) grantsOut.put(e.getKey().toString(), list);
        }
        yaml.set("offlineItemGrants", grantsOut);
        // serialize permission revokes
        List<Map<String,Object>> revokeOut = new ArrayList<>();
        for (PendingPermissionRevoke r : pendingPermissionRevokes) {
            Map<String,Object> m = new LinkedHashMap<>();
            m.put("rewardId", r.rewardId());
            m.put("node", r.node());
            m.put("expireAt", r.expireAt());
            revokeOut.add(m);
        }
        yaml.set("pendingPermissionRevokes", revokeOut);
        // serialize pending permission grants
        Map<String, List<Map<String,Object>>> grantOut = new HashMap<>();
        for (Map.Entry<String, List<PendingPermissionGrant>> e : pendingPermissionGrants.entrySet()) {
            List<Map<String,Object>> list = new ArrayList<>();
            for (PendingPermissionGrant g : e.getValue()) {
                Map<String,Object> m = new LinkedHashMap<>();
                m.put("rewardId", g.rewardId());
                m.put("node", g.node());
                m.put("expireAt", g.expireAt());
                list.add(m);
            }
            if(!list.isEmpty()) grantOut.put(e.getKey(), list);
        }
        yaml.set("pendingPermissionGrants", grantOut);
        try { yaml.save(file); } catch (IOException e) { e.printStackTrace(); }
    }

    public Instant getLastFetchTimestamp() { return lastFetchTimestamp; }
    public void setLastFetchTimestamp(Instant ts) { this.lastFetchTimestamp = ts; }
    public boolean isRewarded(String id) { return rewardedIds.contains(id); }
    public void markRewarded(String id) { rewardedIds.add(id); }

    public record OfflineItemGrant(String material, int amount, String nbt, long expireAt) {}
    public record PendingPermissionRevoke(String rewardId, String node, long expireAt) {}
    public record PendingPermissionGrant(String rewardId, String node, long expireAt) {}

    public void addOfflineGrant(UUID uuid, OfflineItemGrant grant) {
        offlineItemGrants.computeIfAbsent(uuid, k-> new ArrayList<>()).add(grant);
    }

    public java.util.List<OfflineItemGrant> pollOfflineGrants(UUID uuid) {
        List<OfflineItemGrant> list = offlineItemGrants.remove(uuid);
        return list == null ? Collections.emptyList() : list;
    }

    public void addPermissionRevoke(PendingPermissionRevoke revoke) { pendingPermissionRevokes.add(revoke); }
    public java.util.List<PendingPermissionRevoke> getPendingPermissionRevokes() { return pendingPermissionRevokes; }

    public void addPendingPermissionGrant(String usernameLower, PendingPermissionGrant grant) {
        pendingPermissionGrants.computeIfAbsent(usernameLower, k -> new ArrayList<>()).add(grant);
    }

    public java.util.List<PendingPermissionGrant> pollPendingPermissionGrants(String usernameLower) {
        List<PendingPermissionGrant> list = pendingPermissionGrants.remove(usernameLower);
        return list == null ? Collections.emptyList() : list;
    }
}
