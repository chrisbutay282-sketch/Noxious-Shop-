package dev.noxious.shop;

import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/** Built-in economy. Balances are saved in plugins/NoxiousShop/balances.yml. */
public class LocalEco implements Eco {
    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    private final double start;

    public LocalEco(JavaPlugin plugin, double startBalance) {
        this.plugin = plugin;
        this.start = startBalance;
        this.file = new File(plugin.getDataFolder(), "balances.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    @Override public synchronized double balance(OfflinePlayer p) {
        return data.getDouble("balances." + p.getUniqueId(), start);
    }

    @Override public synchronized void set(OfflinePlayer p, double amount) {
        data.set("balances." + p.getUniqueId(), amount);
        try { data.save(file); }
        catch (IOException e) { plugin.getLogger().severe("Could not save balances.yml: " + e.getMessage()); }
    }
}
