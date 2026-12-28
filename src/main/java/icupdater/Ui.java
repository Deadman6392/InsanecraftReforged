package icupdater;

/** What the updater shows the player. The game side uses a small window, tests use the console. */
interface Ui {
    /** One line saying what is happening now. */
    void status(String text);

    /** Bytes fetched so far of the total. */
    void progress(long done, long total);

    /** True once the player has asked to skip the update. */
    boolean cancelled();

    /** The patch notes of the release being installed; shown from then on. */
    void notes(String text);

    /** A message the player has to acknowledge. */
    void message(String text);

    void close();

    /** Prints to the console; used when there is no screen and in tests. */
    final class Console implements Ui {
        @Override
        public void status(String text) {
            System.out.println("[icupdater] " + text);
        }

        @Override
        public void progress(long done, long total) {
        }

        @Override
        public boolean cancelled() {
            return false;
        }

        @Override
        public void notes(String text) {
        }

        @Override
        public void message(String text) {
            System.out.println("[icupdater] " + text);
        }

        @Override
        public void close() {
        }
    }
}
