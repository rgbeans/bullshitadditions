package com.rgbeans.bullshit.bullshitadditions;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerDataTest {
    @Test
    void starTransfersPreserveSingleEmcBeyondDoublePrecision() {
        long starting = 9_007_199_254_740_993L;
        long capacity = AlchemyItems.Item.COLOSSAL_OMEGA.capacity;
        PlayerData balance = new PlayerData(BigDecimal.valueOf(starting));

        assertEquals(capacity, balance.wholeEmcUpTo(capacity));
        assertTrue(balance.spendEmc(capacity));
        assertEquals(starting - capacity, balance.wholeEmcUpTo(Long.MAX_VALUE));
        balance.addEmc(capacity);
        assertEquals(Long.toString(starting), balance.serializedEmc());

        assertTrue(balance.spendEmc(1L));
        assertEquals(starting - 1, balance.wholeEmcUpTo(Long.MAX_VALUE));
        assertFalse(balance.spendEmc(starting));
    }

    @Test
    void chargingAStarSpendsOnlyWholeEmc() {
        PlayerData balance = new PlayerData(42.5);
        assertEquals(42, balance.wholeEmcUpTo(100));
        assertTrue(balance.spendEmc(42L));
        assertEquals("0.5", balance.serializedEmc());
    }
}
