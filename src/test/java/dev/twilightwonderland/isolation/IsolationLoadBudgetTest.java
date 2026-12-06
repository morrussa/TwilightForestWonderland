package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class IsolationLoadBudgetTest {
    private static final IsolationLoadBudget.Limits LIMITS = new IsolationLoadBudget.Limits(4096, 2048, 1024, 2, 45);
    @Test void independentResourceLimitsCanDeferAdmissionBelowSceneCountLimit() {
        assertTrue(IsolationLoadBudget.allows(new IsolationLoadBudget.Load(100, 20, 5, 0, 50, 10), LIMITS));
        assertFalse(IsolationLoadBudget.allows(new IsolationLoadBudget.Load(4096, 20, 5, 0, 50, 10), LIMITS));
        assertFalse(IsolationLoadBudget.allows(new IsolationLoadBudget.Load(100, 2048, 5, 0, 50, 10), LIMITS));
        assertFalse(IsolationLoadBudget.allows(new IsolationLoadBudget.Load(100, 20, 1024, 0, 50, 10), LIMITS));
        assertFalse(IsolationLoadBudget.allows(new IsolationLoadBudget.Load(100, 20, 5, 2, 50, 10), LIMITS));
        assertFalse(IsolationLoadBudget.allows(new IsolationLoadBudget.Load(100, 20, 5, 0, 50, 45), LIMITS));
    }
    @Test void tinyTimingSamplesDoNotPreventInitialAdmission() {
        assertTrue(IsolationLoadBudget.allows(new IsolationLoadBudget.Load(0, 0, 0, 0, 1, 100), LIMITS));
    }
}
