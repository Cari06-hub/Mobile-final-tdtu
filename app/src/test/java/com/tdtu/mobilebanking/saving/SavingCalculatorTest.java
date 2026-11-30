package com.tdtu.mobilebanking.saving;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

public class SavingCalculatorTest {

    @Test
    public void profitCalculations_matchSimpleInterest() {
        // 12,000,000 * 6% / 12 = 60,000 per month
        assertEquals(60_000L, SavingCalculator.monthlyProfit(12_000_000L, 6.0));
        // 12,000,000 * 6% * 6 / 12 = 360,000 for 6 months
        assertEquals(360_000L, SavingCalculator.totalProfit(12_000_000L, 6.0, 6));
    }

    @Test
    public void schedule_matchesTotalProfitAtLastRow() {
        long principal = 10_000_000L;
        double rate = 5.5;
        int term = 7;
        long total = SavingCalculator.totalProfit(principal, rate, term);
        List<SavingCalculator.ProfitRow> rows = SavingCalculator.schedule(principal, rate, term, 1_700_000_000_000L);

        assertEquals(term, rows.size());
        assertEquals(total, rows.get(rows.size() - 1).cumulative);
    }

    @Test
    public void schedule_flexibleTermDefaultsTo12Rows() {
        List<SavingCalculator.ProfitRow> rows = SavingCalculator.schedule(5_000_000L, 0.5, 0, 1_700_000_000_000L);
        assertEquals(12, rows.size());
    }
}
