package com.rgbeans.bullshit.bullshitadditions;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.HashSet;
import java.util.Set;

public final class PlayerData {

    private BigDecimal emc;
    private ItemStack[] pouch;

    ItemStack[] pouch() {
        return pouch;
    }

    void setPouch(ItemStack[] contents) {
        pouch = contents;
    }
    private final Set<Material> learned = new HashSet<>();
    private final Set<String> learnedCustom = new HashSet<>();

    public PlayerData(double emc) {
        this(BigDecimal.valueOf(Double.isFinite(emc) ? emc : 0));
    }

    PlayerData(BigDecimal emc) {
        this.emc = emc.max(BigDecimal.ZERO);
    }

    public double emc() {
        return emc.doubleValue();
    }

    String serializedEmc() {
        return emc.stripTrailingZeros().toPlainString();
    }

    long wholeEmcUpTo(long cap) {
        return emc.min(BigDecimal.valueOf(cap)).longValue();
    }

    public void addEmc(BigInteger amount) {
        if (amount.signum() > 0) emc = emc.add(new BigDecimal(amount));
    }

    public void addEmc(long amount) {
        if (amount > 0) emc = emc.add(BigDecimal.valueOf(amount));
    }

    public void addEmc(double amount) {
        if (Double.isFinite(amount) && amount > 0) emc = emc.add(BigDecimal.valueOf(amount));
    }

    public boolean spendEmc(long amount) {
        return amount >= 0 && spendEmc(BigDecimal.valueOf(amount));
    }

    public boolean spendEmc(double amount) {
        return Double.isFinite(amount) && amount >= 0 && spendEmc(BigDecimal.valueOf(amount));
    }

    private boolean spendEmc(BigDecimal amount) {
        if (emc.compareTo(amount) < 0) return false;
        emc = emc.subtract(amount);
        return true;
    }

    public Set<Material> learned() {
        return learned;
    }

    public void learn(Material mat) {
        learned.add(mat);
    }

    public boolean knows(Material mat) {
        return learned.contains(mat);
    }

    public Set<String> learnedCustom() {
        return learnedCustom;
    }

    public void learnCustom(String key) {
        learnedCustom.add(key);
    }

    public boolean knowsCustom(String key) {
        return learnedCustom.contains(key);
    }
}
