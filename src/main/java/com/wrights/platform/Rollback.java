package com.wrights.platform;

import java.util.function.Consumer;
import java.util.function.Supplier;
//? if >=26.1 {
/*import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
*///?}

/**
 * Lets a store take back what a pipe or cable did to it. Newer game versions move things in transfers that can still be called
 * off after the store has changed. So a store calls {@link #before} each time it is about to change.
 *
 * @param <S> what the store remembers of itself. Nothing in it may change with the store: stacks have to be copies
 */
public final class Rollback<S> {
    //? if >=26.1 {
    /*private final SnapshotJournal<S> journal;
    private Runnable later;

    public Rollback(Supplier<S> remember, Consumer<S> putBack) {
        journal = new SnapshotJournal<>() {
            @Override
            protected S createSnapshot() { return remember.get(); }

            @Override
            protected void revertToSnapshot(S state) {
                later = null;
                putBack.accept(state);
            }

            @Override
            protected void onRootCommit(S before) {
                Runnable run = later;
                later = null;
                if (run != null) {
                    run.run();
                }
            }
        };
    }

    @SuppressWarnings("deprecation") // The stores are called through interfaces that do not hand the transfer on.
    public void before() {
        if (moving()) {
            journal.updateSnapshots(Transaction.getCurrentOpenedTransaction());
        }
    }

    public void after(Runnable run) {
        if (moving()) {
            later = run;
        } else {
            run.run();
        }
    }

    private static boolean moving() { return Transaction.getLifecycle() == Transaction.Lifecycle.OPEN; }
    *///?} else {
    public Rollback(Supplier<S> remember, Consumer<S> putBack) { }

    /** The store is about to change. */
    public void before() { }

    /** Runs this when the change is final, for what cannot be taken back. Call it after {@link #before}. Only the last one is run. */
    public void after(Runnable run) { run.run(); }
    //?}
}
