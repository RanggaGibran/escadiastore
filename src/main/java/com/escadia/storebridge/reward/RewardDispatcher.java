package com.escadia.storebridge.reward;

import com.escadia.storebridge.config.ConfigManager;
import com.escadia.storebridge.poll.PollService;
import com.escadia.storebridge.state.StateStore;
import com.escadia.storebridge.EscadiaStoreBridge;
import com.google.gson.Gson;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachment;

import java.time.Instant;
import java.util.UUID;
import java.util.Locale;

import java.util.logging.Logger;

public class RewardDispatcher {
    private final EscadiaStoreBridge plugin;
    private final StateStore state;
    // ConfigManager reserved for future configurable behavior (currently unused)
    private final Logger log;

    public RewardDispatcher(EscadiaStoreBridge plugin, StateStore state, ConfigManager config, Gson gson) {
        this.plugin = plugin; this.state = state; this.log = plugin.getLogger();
    }

    public void dispatch(PollService.PendingReward reward, Runnable onSuccess, java.util.function.Consumer<Exception> onFailure) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                OfflinePlayer off = Bukkit.getOfflinePlayer(reward.username);
                Player player = off.getPlayer();
                if (reward.actions != null) {
                    for (PollService.Action a : reward.actions) {
                        switch (a.type) {
                            case "command" -> executeCommandAction(a, reward, player);
                            case "item" -> giveItemAction(a, reward, player);
                            case "permission" -> grantPermissionAction(a, reward, player);
                            default -> log.warning("Unknown action type: " + a.type);
                        }
                    }
                }
                state.markRewarded(reward.rewardId);
                log.info("Reward delivered: " + reward.rewardId);
                if (onSuccess != null) onSuccess.run();
            } catch (Exception e) {
                log.warning("Failed reward " + reward.rewardId + ": " + e.getMessage());
                if (onFailure != null) onFailure.accept(e);
            }
        });
    }

    private void executeCommandAction(PollService.Action a, PollService.PendingReward reward, Player player) {
        if (a.cmd == null) return;
        if (a.cmd.contains("\n") || a.cmd.length() > 256) { log.warning("Command rejected (unsafe)"); return; }
        // Placeholder expansion:
        // %player% or {player} -> username
        // %perk% or {perk} -> perk slug
        // %pricing% or {pricing} -> pricing label (or empty)
        // %uuid% -> player UUID if online else offline UUID lookup
        String base = a.cmd;
        String username = reward.username;
        String perk = reward.perkSlug != null ? reward.perkSlug : "";
        String pricing = reward.pricingLabel != null ? reward.pricingLabel : "";
        String uuid = "";
        try {
            java.util.UUID u = java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes());
            if (player != null) { u = player.getUniqueId(); }
            uuid = u.toString();
        } catch (Exception ignored) {}
        String cmd = base
                .replace("%player%", username).replace("{player}", username)
                .replace("%perk%", perk).replace("{perk}", perk)
                .replace("%pricing%", pricing).replace("{pricing}", pricing)
                .replace("%uuid%", uuid);
        // Verbose log
        try {
            java.lang.reflect.Field f = plugin.getClass().getDeclaredField("configManager");
            f.setAccessible(true);
            Object cfg = f.get(plugin);
            if (cfg instanceof com.escadia.storebridge.config.ConfigManager cm && cm.isLogVerbose()) {
                log.info("[StoreBridge] Executing command: /" + cmd);
            }
        } catch (Exception ignored) {}
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
    }

    private void giveItemAction(PollService.Action a, PollService.PendingReward reward, Player player) {
        if (a.material == null || a.amount == null) return;
        Material mat = Material.matchMaterial(a.material);
        if (mat == null) { log.warning("Unknown material: " + a.material); return; }
        if (player != null && player.isOnline()) {
            ItemStack stack = new ItemStack(mat, a.amount);
            player.getInventory().addItem(stack).forEach((k,v)-> player.getWorld().dropItemNaturally(player.getLocation(), v));
        } else {
            OfflinePlayer off = Bukkit.getOfflinePlayer(reward.username);
            UUID uuid = off.getUniqueId();
            long expireAt = Instant.now().plusSeconds(60L * 60L * 24L * 30L).toEpochMilli(); // default 30d
            state.addOfflineGrant(uuid, new StateStore.OfflineItemGrant(mat.name(), a.amount, a.nbt, expireAt));
        }
    }

    private void grantPermissionAction(PollService.Action a, PollService.PendingReward reward, Player player) {
        if (a.node == null) return;
        long now = System.currentTimeMillis();
        Long dur = a.durationSeconds;
        if (player != null && player.isOnline()) {
            PermissionAttachment att = player.addAttachment(plugin, a.node, true);
            if (dur != null && dur > 0) {
                long expireAt = now + dur * 1000L;
                state.addPermissionRevoke(new StateStore.PendingPermissionRevoke(reward.rewardId, a.node, expireAt));
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        att.unsetPermission(a.node);
                        player.recalculatePermissions();
                    }
                }, dur * 20L);
            }
            // Persist also so if server restarts we can reapply until revocation (for simplicity treat like pending grant)
            long expireAtStore = (dur != null && dur > 0) ? now + dur * 1000L : 0L;
            state.addPendingPermissionGrant(reward.username.toLowerCase(Locale.ROOT), new StateStore.PendingPermissionGrant(reward.rewardId, a.node, expireAtStore));
        } else if (dur != null && dur > 0) {
            long expireAt = now + dur * 1000L;
            state.addPermissionRevoke(new StateStore.PendingPermissionRevoke(reward.rewardId, a.node, expireAt));
            // Will attempt grant when player joins
            state.addPendingPermissionGrant(reward.username.toLowerCase(Locale.ROOT), new StateStore.PendingPermissionGrant(reward.rewardId, a.node, expireAt));
        } else {
            // permanent permission but player offline: store grant with 0 expireAt
            state.addPendingPermissionGrant(reward.username.toLowerCase(Locale.ROOT), new StateStore.PendingPermissionGrant(reward.rewardId, a.node, 0L));
        }
    }
}
