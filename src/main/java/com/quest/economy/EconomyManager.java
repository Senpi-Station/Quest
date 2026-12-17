package com.quest.economy;

import com.quest.QuestPlugin;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.UUID;

/**
 * Thin bridge to the server's existing Vault economy. Quest never owns a balance
 * and never stores money in SQLite: every reward goes through the same economy
 * provider the shop uses.
 */
public final class EconomyManager {

    private final QuestPlugin plugin;
    private Economy economy;

    public EconomyManager(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    /** Called once during startup. Returns false (with a clear error) when unusable. */
    public boolean setup() {
        if (plugin.getServer().getPluginManager().getPlugin("Vault") == null) {
            plugin.getLogger().severe("Vault is not installed. Quest rewards cannot be paid. "
                    + "Install Vault and an economy provider, then restart.");
            return false;
        }
        RegisteredServiceProvider<Economy> registration =
                plugin.getServer().getServicesManager().getRegistration(Economy.class);
        if (registration == null || registration.getProvider() == null) {
            plugin.getLogger().severe("Vault is installed but no economy provider is registered. "
                    + "Quest rewards cannot be paid until an economy plugin is installed.");
            return false;
        }
        economy = registration.getProvider();
        plugin.getLogger().info("Hooked into Vault economy provider: " + economy.getName());
        return true;
    }

    public boolean isAvailable() {
        return economy != null;
    }

    public String providerName() {
        return economy == null ? "none" : economy.getName();
    }

    /** Must be called on the main thread. */
    public double balance(UUID playerUuid) {
        requireMainThread();
        if (economy == null) {
            return 0;
        }
        return economy.getBalance(Bukkit.getOfflinePlayer(playerUuid));
    }

    /** Must be called on the main thread; Vault providers are not thread safe. */
    public EconomyResponse deposit(UUID playerUuid, double amount) {
        requireMainThread();
        if (economy == null) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE,
                    "No Vault economy provider is available");
        }
        if (!(amount >= 0) || Double.isNaN(amount) || Double.isInfinite(amount)) {
            return new EconomyResponse(0, 0, EconomyResponse.ResponseType.FAILURE,
                    "Invalid reward amount " + amount);
        }
        OfflinePlayer player = Bukkit.getOfflinePlayer(playerUuid);
        return economy.depositPlayer(player, amount);
    }

    public String format(double amount) {
        if (economy != null) {
            try {
                return economy.format(amount);
            } catch (RuntimeException ignored) {
                // fall through to a plain format
            }
        }
        return String.format(java.util.Locale.ROOT, "%.2f", amount);
    }

    private void requireMainThread() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Vault economy calls must run on the main server thread");
        }
    }
}
