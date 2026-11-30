package com.tdtu.mobilebanking.mortgage;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class MortgageCalculatorTest {

    @Test
    public void frequencyParse_defaultsToMonthly() {
        assertEquals(MortgageCalculator.Frequency.BIWEEKLY, MortgageCalculator.Frequency.parse("biweekly"));
        assertEquals(MortgageCalculator.Frequency.MONTHLY, MortgageCalculator.Frequency.parse("MONTHLY"));
        assertEquals(MortgageCalculator.Frequency.MONTHLY, MortgageCalculator.Frequency.parse(null));
    }

    @Test
    public void schedule_paysOffExactPrincipalAndTracksPaidCount() {
        long principal = 120_000_000L;
        List<MortgageCalculator.Installment> schedule = MortgageCalculator.schedule(
                principal, 9.0, 12, MortgageCalculator.Frequency.MONTHLY, 1_700_000_000_000L);

        assertEquals(12, schedule.size());
        long sumPrincipal = 0;
        for (MortgageCalculator.Installment it : schedule) {
            sumPrincipal += it.principalPart;
        }
        assertEquals(principal, sumPrincipal);
        assertEquals(0L, schedule.get(schedule.size() - 1).remainingAfter);
        assertTrue(MortgageCalculator.totalInterest(schedule) > 0);

        // Unpaid initially
        assertEquals(0, MortgageCalculator.paidCount(schedule, principal));
        // After paying 3 installments
        long afterThird = schedule.get(2).remainingAfter;
        assertEquals(3, MortgageCalculator.paidCount(schedule, afterThird));
        // Fully paid off
        assertEquals(12, MortgageCalculator.paidCount(schedule, 0L));
    }

    @Test
    public void installment_zeroInterestDividesEvenlyRoundedUp() {
        assertEquals(1_000_000L, MortgageCalculator.installment(12_000_000L, 0.0, 12, MortgageCalculator.Frequency.MONTHLY));
    }
}
