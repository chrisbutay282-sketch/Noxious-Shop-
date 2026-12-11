package dev.noxious.shop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ShopPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private Eco eco;
    private final Map<Integer, ShopItem> items = new HashMap<>();
    private String title;
    private int rows;
    private boolean filler;

    record ShopItem(Material material, String name, double buy, double sell) {}

    static class ShopHolder implements InventoryHolder {
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadShop();
        getServer().getPluginManager().registerEvents(this, this);
        for (String c : new String[]{"shop", "balance", "pay", "eco", "shopreload"}) {
            getCommand(c).setExecutor(this);
        }
        // Wait one tick so Vault economy providers have finished loading.
        getServer().getScheduler().runTask(this, this::initEconomy);
    }

    private void initEconomy() {
        if (getConfig().getBoolean("economy.use-vault", true)
                && getServer().getPluginManager().getPlugin("Vault") != null) {
            var rsp = getServer().getServicesManager().getRegistration(net.milkbowl.vault.economy.Economy.class);
            if (rsp != null) {
                eco = new VaultEco(rsp.getProvider());
                getLogger().info("Using Vault economy: " + rsp.getProvider().getName());
                return;
            }
        }
        eco = new LocalEco(this, getConfig().getDouble("economy.starting-balance", 1000));
        getLogger().info("Using built-in economy (balances.yml).");
    }

    private void loadShop() {
        reloadConfig();
        items.clear();
        title = getConfig().getString("title", "&8Shop");
        rows = Math.max(1, Math.min(6, getConfig().getInt("rows", 3)));
        filler = getConfig().getBoolean("filler", true);
        ConfigurationSection sec = getConfig().getConfigurationSection("items");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            Material mat = Material.matchMaterial(s.getString("material", ""));
            int slot = s.getInt("slot", -1);
            if (mat == null || slot < 0 || slot >= rows * 9) {
                getLogger().warning("Skipping shop item '" + key + "' (bad material or slot).");
                continue;
            }
            items.put(slot, new ShopItem(mat, s.getString("name", key),
                    s.getDouble("buy", 0), s.getDouble("sell", 0)));
        }
    }

    // ---------- Commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (eco == null) { sender.sendMessage("Shop is still starting, try again."); return true; }
        switch (cmd.getName().toLowerCase()) {
            case "shopreload" -> { loadShop(); sender.sendMessage("Shop reloaded."); }
            case "shop" -> {
                if (sender instanceof Player p) openShop(p); else sender.sendMessage("Players only.");
            }
            case "balance" -> {
                if (sender instanceof Player p) msg(p, "&7Balance: &a$" + fmt(eco.balance(p)));
                else sender.sendMessage("Players only.");
            }
            case "pay" -> pay(sender, args);
            case "eco" -> ecoAdmin(sender, args);
        }
        return true;
    }

    private void pay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player from)) { sender.sendMessage("Players only."); return; }
        if (args.length != 2) { msg(from, "&cUsage: /pay <player> <amount>"); return; }
        Player to = Bukkit.getPlayerExact(args[0]);
        double amt = parseAmount(args[1]);
        if (to == null) { msg(from, "&cThat player is not online."); return; }
        if (to.equals(from)) { msg(from, "&cYou can't pay yourself."); return; }
        if (amt <= 0) { msg(from, "&cEnter an amount above 0, like 500 or 2.5K."); return; }
        if (!eco.has(from, amt)) { msg(from, "&cYou don't have $" + fmt(amt) + "."); return; }
        eco.withdraw(from, amt);
        eco.deposit(to, amt);
        msg(from, "&aPaid $" + fmt(amt) + " to " + to.getName() + ".");
        msg(to, "&a" + from.getName() + " paid you $" + fmt(amt) + ".");
    }

    private void ecoAdmin(CommandSender sender, String[] args) {
        if (args.length != 3) { sender.sendMessage("Usage: /eco <give|take|set> <player> <amount>"); return; }
        OfflinePlayer target = Bukkit.getPlayerExact(args[1]);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(args[1]);
        double amt = parseAmount(args[2]);
        if (target == null) { sender.sendMessage("Unknown player: " + args[1]); return; }
        if (amt < 0) { sender.sendMessage("Invalid amount."); return; }
        switch (args[0].toLowerCase()) {
            case "give" -> eco.deposit(target, amt);
            case "take" -> eco.withdraw(target, amt);
            case "set" -> eco.set(target, amt);
            default -> { sender.sendMessage("Use give, take or set."); return; }
        }
        sender.sendMessage(target.getName() + " now has $" + fmt(eco.balance(target)));
    }

    // ---------- GUI ----------

    private void openShop(Player player) {
        ShopHolder holder = new ShopHolder();
        Inventory inv = Bukkit.createInventory(holder, rows * 9, LEGACY.deserialize(title));
        holder.inventory = inv;

        if (filler) {
            ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
            ItemMeta m = pane.getItemMeta();
            m.displayName(Component.empty());
            pane.setItemMeta(m);
            for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
        }

        for (Map.Entry<Integer, ShopItem> e : items.entrySet()) {
            ShopItem si = e.getValue();
            ItemStack stack = new ItemStack(si.material());
            ItemMeta meta = stack.getItemMeta();
            meta.displayName(line(si.name()));
            List<Component> lore = new ArrayList<>();
            lore.add(line("&7Buy: &a$" + fmt(si.buy()) + " &7each"));
            if (si.sell() > 0) lore.add(line("&7Sell: &c$" + fmt(si.sell()) + " &7each"));
            lore.add(Component.empty());
            lore.add(line("&eLeft-click &7buy 1  &8|  &eShift &7buy 64"));
            if (si.sell() > 0) lore.add(line("&eRight-click &7sell 1  &8|  &eShift &7sell 64"));
            meta.lore(lore);
            stack.setItemMeta(meta);
            inv.setItem(e.getKey(), stack);
        }
        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof ShopHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        ShopItem si = items.get(e.getSlot());
        if (si == null || eco == null) return;

        int qty = e.isShiftClick() ? 64 : 1;
        if (e.isLeftClick()) buy(player, si, qty);
        else if (e.isRightClick()) sell(player, si, qty);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof ShopHolder) e.setCancelled(true);
    }

    // ---------- Buy / sell ----------

    private void buy(Player p, ShopItem si, int qty) {
        if (si.buy() <= 0) { msg(p, "&cThis item can't be bought."); return; }
        double cost = si.buy() * qty;
        if (!eco.has(p, cost)) { msg(p, "&cYou need $" + fmt(cost) + " (you have $" + fmt(eco.balance(p)) + ")."); return; }
        eco.withdraw(p, cost);
        int notFit = p.getInventory().addItem(new ItemStack(si.material(), qty))
                .values().stream().mapToInt(ItemStack::getAmount).sum();
        if (notFit > 0) {
            eco.deposit(p, si.buy() * notFit);
            qty -= notFit;
            msg(p, "&cInventory full, refunded " + notFit + " item(s).");
        }
        if (qty > 0) msg(p, "&aBought " + qty + "x " + nice(si.material()) + " for $" + fmt(si.buy() * qty));
    }

    private void sell(Player p, ShopItem si, int qty) {
        if (si.sell() <= 0) { msg(p, "&cThis item can't be sold."); return; }
        int have = 0;
        for (ItemStack s : p.getInventory().getStorageContents()) {
            if (s != null && s.getType() == si.material()) have += s.getAmount();
        }
        int sold = Math.min(have, qty);
        if (sold == 0) { msg(p, "&cYou have no " + nice(si.material()) + " to sell."); return; }
        p.getInventory().removeItem(new ItemStack(si.material(), sold));
        eco.deposit(p, si.sell() * sold);
        msg(p, "&aSold " + sold + "x " + nice(si.material()) + " for $" + fmt(si.sell() * sold));
    }

    // ---------- Helpers ----------

    private void msg(Player p, String s) { p.sendMessage(LEGACY.deserialize(s)); }
    private Component line(String s) { return LEGACY.deserialize(s).decoration(TextDecoration.ITALIC, false); }
    private static String nice(Material m) { return m.name().toLowerCase().replace('_', ' '); }

    /** Accepts 500, 2.5K, 1.5M, 3B. Returns -1 if invalid. */
    static double parseAmount(String s) {
        try {
            s = s.trim().toUpperCase();
            double mult = 1;
            if (s.endsWith("K")) mult = 1e3; else if (s.endsWith("M")) mult = 1e6;
            else if (s.endsWith("B")) mult = 1e9; else if (s.endsWith("T")) mult = 1e12;
            if (mult != 1) s = s.substring(0, s.length() - 1);
            double v = Double.parseDouble(s) * mult;
            return Double.isFinite(v) ? v : -1;
        } catch (NumberFormatException ex) { return -1; }
    }

    /** 1500 -> 1.5K, 2000000 -> 2M */
    static String fmt(double v) {
        String[] suffix = {"", "K", "M", "B", "T"};
        int i = 0;
        while (v >= 1000 && i < suffix.length - 1) { v /= 1000; i++; }
        String n = (v == Math.floor(v)) ? String.valueOf((long) v) : String.format("%.2f", v);
        return n + suffix[i];
    }
}
