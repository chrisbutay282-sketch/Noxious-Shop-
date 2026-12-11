package dev.noxious.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.OfflinePlayer;

/** Wraps a Vault economy. Only loaded when Vault is installed. */
public class VaultEco implements Eco {
    private final Economy econ;
    public VaultEco(Economy econ) { this.econ = econ; }

    @Override public double balance(OfflinePlayer p) { return econ.getBalance(p); }

    @Override public void set(OfflinePlayer p, double amount) {
        double diff = amount - econ.getBalance(p);
        if (diff > 0) econ.depositPlayer(p, diff);
        else if (diff < 0) econ.withdrawPlayer(p, -diff);
    }
    @Override public void deposit(OfflinePlayer p, double amount) { econ.depositPlayer(p, amount); }
    @Override public void withdraw(OfflinePlayer p, double amount) { econ.withdrawPlayer(p, amount); }
}
