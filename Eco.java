package dev.noxious.shop;

import org.bukkit.OfflinePlayer;

/** Minimal economy interface so the shop works with or without Vault. */
public interface Eco {
    double balance(OfflinePlayer p);
    void set(OfflinePlayer p, double amount);

    default boolean has(OfflinePlayer p, double amount) { return balance(p) + 1e-9 >= amount; }
    default void deposit(OfflinePlayer p, double amount) { set(p, balance(p) + amount); }
    default void withdraw(OfflinePlayer p, double amount) { set(p, Math.max(0, balance(p) - amount)); }
}
