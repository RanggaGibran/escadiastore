package com.escadia.storebridge.listener;

import com.escadia.storebridge.state.StateStore;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

public class PlayerJoinListener implements Listener {
    private final StateStore state;
    public PlayerJoinListener(StateStore state) { this.state = state; }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // Deliver offline items
        var grants = state.pollOfflineGrants(p.getUniqueId());
        int delivered = 0;
        long now = System.currentTimeMillis();
        for (StateStore.OfflineItemGrant g : grants) {
            if (g.expireAt() > 0 && g.expireAt() < now) continue; // expired
            Material mat = Material.matchMaterial(g.material());
            if (mat == null) continue;
            ItemStack stack = new ItemStack(mat, Math.max(1, g.amount()));
            p.getInventory().addItem(stack).forEach((k,v)-> p.getWorld().dropItemNaturally(p.getLocation(), v));
            delivered++;
        }
        if (delivered > 0) p.sendMessage("§dEscadia§7: You received " + delivered + " stored reward item(s). Enjoy!");
        // Clean up expired permission revokes (actual revokes handled by scheduled tasks created at grant time)
        long cutoff = Instant.now().minusSeconds(60L * 60L * 24L * 180L).toEpochMilli(); // prune ancient
        Iterator<StateStore.PendingPermissionRevoke> it = state.getPendingPermissionRevokes().iterator();
        while (it.hasNext()) {
            StateStore.PendingPermissionRevoke r = it.next();
            if (r.expireAt() < cutoff) it.remove();
        }
        // Apply pending permission grants stored while player offline
    List<StateStore.PendingPermissionGrant> permGrants = state.pollPendingPermissionGrants(p.getName().toLowerCase(Locale.ROOT));
        int permApplied = 0;
        for (StateStore.PendingPermissionGrant g : permGrants) {
            if (g.expireAt() > 0 && g.expireAt() < now) continue; // already expired
            p.addAttachment(com.escadia.storebridge.EscadiaStoreBridge.getInstance(), g.node(), true);
            permApplied++;
        }
        if (permApplied > 0) p.sendMessage("§dEscadia§7: " + permApplied + " permission(s) applied.");
    }
}
