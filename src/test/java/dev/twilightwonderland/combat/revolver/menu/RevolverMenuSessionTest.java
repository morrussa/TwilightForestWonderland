package dev.twilightwonderland.combat.revolver.menu;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

final class RevolverMenuSessionTest {
    private static final Predicate<Object> VALID = gun -> true;
    private static final Object GUN = new Object();

    @Test
    void choosingCartridgeConsumesWheelWithoutAnAuthorization() {
        var session = new RevolverMenuSession<Object>();
        assertTrue(session.begin(1, 0, GUN));
        var choice = session.choose(1, 1, false, VALID);
        assertSame(GUN, choice.binding());
        assertNull(choice.token());
        assertNull(session.choose(1, 2, true, VALID));
        assertFalse(session.begin(1, 3, GUN));
    }

    @Test
    void onlyMatchingAuthorizationCanSettleAndOnlyOnce() {
        var session = new RevolverMenuSession<Object>();
        session.begin(1, 0, GUN);
        assertNull(session.confirm(1, UUID.randomUUID(), 0, VALID));
        var first = session.choose(1, 1, true, VALID);
        assertNotNull(first.token());
        assertNull(session.choose(1, 2, true, VALID));
        assertNull(session.confirm(1, UUID.randomUUID(), 2, VALID));
        assertNull(session.confirm(2, first.token(), 2, VALID));
        assertSame(GUN, session.confirm(1, first.token(), 3, VALID));
        assertNull(session.confirm(1, first.token(), 4, VALID));
        assertFalse(session.begin(1, 5, GUN));
    }

    @Test
    void cancellationAndLateTrafficCannotResurrectOrReplaceAnAuthorization() {
        var session = new RevolverMenuSession<Object>();
        session.begin(1, 0, GUN);
        UUID old = session.choose(1, 1, true, VALID).token();
        session.cancel(1);
        assertFalse(session.begin(1, 2, GUN));
        assertNull(session.confirm(1, old, 3, VALID));

        assertTrue(session.begin(2, 4, GUN));
        UUID current = session.choose(2, 5, true, VALID).token();
        session.cancel(1);
        assertFalse(session.begin(1, 6, GUN));
        assertNull(session.confirm(2, old, 7, VALID));
        assertSame(GUN, session.confirm(2, current, 8, VALID));
    }

    @Test
    void arrivingAfterItsCancellationCannotReopenTheWheel() {
        var session = new RevolverMenuSession<Object>();
        session.cancel(1);
        assertFalse(session.begin(1, 0, GUN));
        assertNull(session.choose(1, 1, true, VALID));
        assertTrue(session.begin(2, 2, GUN));
    }

    @Test
    void eachLifecycleHasItsOwnDeadlineAndChecksItWithoutATickSweep() {
        var session = new RevolverMenuSession<Object>();
        session.begin(1, 10, GUN);
        assertNull(session.choose(1, 10 + RevolverMenuSession.WHEEL_TICKS, true, VALID));

        session.begin(2, 200, GUN);
        long prepare = 200 + RevolverMenuSession.WHEEL_TICKS - 1;
        UUID expiredToken = session.choose(2, prepare, true, VALID).token();
        assertNull(session.confirm(2, expiredToken, prepare + RevolverMenuSession.PREPARED_TICKS, VALID));
        session.begin(3, 400, GUN);
        UUID token = session.choose(3, 410, true, VALID).token();
        assertSame(GUN, session.confirm(3, token, 410 + RevolverMenuSession.PREPARED_TICKS - 1, VALID));
    }

    @Test
    void replacementOrInvalidPlayerAtChooseOrConfirmNeverSettles() {
        var session = new RevolverMenuSession<Object>();
        Object replacement = new Object();
        session.begin(1, 0, GUN);
        assertNull(session.choose(1, 1, false, gun -> gun == replacement));
        session.begin(2, 2, GUN);
        UUID token = session.choose(2, 3, true, VALID).token();
        assertNull(session.confirm(2, token, 4, gun -> gun == replacement));
        assertNull(session.confirm(2, token, 5, VALID));
    }

    @Test
    void tickRevocationAndNewRequestsInvalidateTheOldToken() {
        var session = new RevolverMenuSession<Object>();
        session.begin(1, 0, GUN);
        UUID token = session.choose(1, 1, true, VALID).token();
        assertEquals(1, session.invalidate(2, VALID, gun -> false));
        assertNull(session.confirm(1, token, 3, VALID));

        session.begin(2, 4, GUN);
        UUID replaced = session.choose(2, 5, true, VALID).token();
        session.begin(3, 6, GUN);
        assertNull(session.confirm(2, replaced, 7, VALID));
        assertEquals(3, session.revoke());
        assertFalse(session.begin(3, 9, GUN));
    }
}
