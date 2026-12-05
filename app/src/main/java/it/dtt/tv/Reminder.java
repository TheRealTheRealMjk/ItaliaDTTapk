package it.dtt.tv;

/** A programme the user asked to be reminded of; stored as one string in SharedPreferences. */
final class Reminder {
    static final long LEAD = 3 * 60_000L; // alert 3 minutes before the start

    final String channelKey, title;
    final long start, stop;

    Reminder(String channelKey, long start, long stop, String title) {
        this.channelKey = channelKey;
        this.start = start;
        this.stop = stop;
        this.title = title;
    }

    /** Time to alert: from 3 minutes before the start until the programme ends (app may have been closed). */
    boolean due(long now) {
        return now >= start - LEAD && now < stop;
    }

    @Override
    public String toString() {
        return start + "|" + stop + "|" + channelKey + "|" + title;
    }

    /** null if the string is damaged. Title goes last because it may contain '|'; keys never do. */
    static Reminder parse(String s) {
        String[] p = s.split("\\|", 4);
        try {
            return new Reminder(p[2], Long.parseLong(p[0]), Long.parseLong(p[1]), p[3]);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
