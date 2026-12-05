package it.dtt.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReminderTest {
    @Test
    public void roundTripAndDueWindow() {
        Reminder r = Reminder.parse(new Reminder("#1", 1_000_000, 2_000_000, "Film | parte 1").toString());
        assertEquals("#1", r.channelKey);
        assertEquals("Film | parte 1", r.title);
        assertFalse(r.due(1_000_000 - Reminder.LEAD - 1));
        assertTrue(r.due(1_000_000 - Reminder.LEAD));
        assertTrue(r.due(1_500_000));
        assertFalse(r.due(2_000_000));
        assertNull(Reminder.parse("garbage"));
    }
}
