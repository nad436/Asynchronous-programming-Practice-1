import java.util.LinkedList;
import java.util.Queue;
import java.util.concurrent.ThreadLocalRandom;

public class PostOfficeSimulation {

    public static void main(String[] args) {
        System.out.println("=== Post office simulation started ===");
        System.out.println("The post office is open for a short simulated workday (6 seconds).");
        System.out.println("Once it closes, no new mail is accepted, but already accepted items can still be sent and delivered.\n");

        // Working hours duration in milliseconds (e.g., 6 seconds)
        long workingHoursDurationMs = 6000L;
        PostOffice office = new PostOffice(10, workingHoursDurationMs);

        // Create 3 senders
        Thread sender1 = new Thread(new Sender(office, "Anna"), "Sender-Anna");
        Thread sender2 = new Thread(new Sender(office, "Oleh"), "Sender-Oleh");
        Thread sender3 = new Thread(new Sender(office, "Max"), "Sender-Max");

        // Create 3 recipients
        Thread recipient1 = new Thread(new Recipient(office, "Sophia"), "Recipient-Sophia");
        Thread recipient2 = new Thread(new Recipient(office, "Danylo"), "Recipient-Danylo");
        Thread recipient3 = new Thread(new Recipient(office, "Iryna"), "Recipient-Iryna");

        // Create 1 post office clerk
        Thread clerk = new Thread(new PostClerk(office, "Viktor"), "Clerk-Viktor");

        Thread[] allThreads = {sender1, sender2, sender3, clerk, recipient1, recipient2, recipient3};

        // Start all participants and report their initial status
        for (Thread t : allThreads) {
            t.start();
            System.out.println("[Status] " + t.getName() + " has arrived (" + describeStateForHuman(t.getState()) + ").");
        }

        // Periodically print a human-friendly status summary while the simulation runs
        try {
            while (office.isAnyActivityRemaining(allThreads)) {
                Thread.sleep(1500L);
                printHumanStatusSummary(allThreads);
            }

            // Wait until everyone finishes their tasks and leaves
            for (Thread t : allThreads) {
                t.join();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[Notice] The simulation was unexpectedly interrupted: " + e.getMessage());
        }

        printHumanStatusSummary(allThreads);
        System.out.println("\n=== Post office simulation finished. Everyone has completed their day ===");
    }

    /**
     * Translates technical thread states into plain, non-programmer language.
     */
    private static String describeStateForHuman(Thread.State state) {
        return switch (state) {
            case NEW -> "not started yet";
            case RUNNABLE -> "active or ready to act";
            case BLOCKED -> "waiting for the counter/desk to become free";
            case WAITING -> "waiting for updates or new mail";
            case TIMED_WAITING -> "taking a short pause or waiting briefly";
            case TERMINATED -> "finished and left";
        };
    }

    private static void printHumanStatusSummary(Thread[] threads) {
        StringBuilder sb = new StringBuilder("\n--- Current people status: ");
        for (int i = 0; i < threads.length; i++) {
            sb.append(threads[i].getName())
              .append(" is ")
              .append(describeStateForHuman(threads[i].getState()));
            if (i < threads.length - 1) {
                sb.append("; ");
            }
        }
        sb.append(" ---\n");
        System.out.println(sb.toString());
    }
}

/**
 * Represents a letter or parcel handled by the post office.
 */
class MailItem {
    private final int id;
    private final String type;
    private final String senderName;
    private final String recipientName;

    public MailItem(int id, String type, String senderName, String recipientName) {
        if (senderName == null || senderName.isBlank()) {
            throw new IllegalArgumentException("Sender name cannot be empty.");
        }
        if (recipientName == null || recipientName.isBlank()) {
            throw new IllegalArgumentException("Recipient name cannot be empty.");
        }
        this.id = id;
        this.type = type;
        this.senderName = senderName;
        this.recipientName = recipientName;
    }

    @Override
    public String toString() {
        return "a " + type + " (#" + id + ") from " + senderName + " to " + recipientName;
    }
}

/**
 * Shared post office space managing incoming mail, outgoing deliveries, and opening hours.
 */
class PostOffice {
    private final Queue<MailItem> incomingMail = new LinkedList<>();
    private final Queue<MailItem> readyForPickup = new LinkedList<>();
    private final int maxCounterCapacity;
    private final long closingTimeMillis;
    private volatile boolean isOpen = true;
    private boolean closingAnnounced = false;
    private int mailIdCounter = 1;

    public PostOffice(int maxCounterCapacity, long workingDurationMs) {
        if (maxCounterCapacity <= 0) {
            throw new IllegalArgumentException("Counter capacity must be greater than zero.");
        }
        this.maxCounterCapacity = maxCounterCapacity;
        this.closingTimeMillis = System.currentTimeMillis() + workingDurationMs;
    }

    /**
     * Checks if the post office is still within working hours.
     * Announces closure once when working hours end.
     */
    public synchronized boolean isOfficeOpen() {
        if (isOpen && System.currentTimeMillis() >= closingTimeMillis) {
            isOpen = false;
            if (!closingAnnounced) {
                closingAnnounced = true;
                System.out.println("\n==========================================================");
                System.out.println(" The post office is now CLOSED for accepting new mail.");
                System.out.println(" Already accepted items can still be sent and picked up.");
                System.out.println("==========================================================\n");
            }
            notifyAll();
        }
        return isOpen;
    }

    /**
     * A sender tries to leave a letter or parcel at the counter before closing time.
     */
    public synchronized boolean submitMail(String type, String senderName, String recipientName) throws InterruptedException {
        while (incomingMail.size() >= maxCounterCapacity && isOfficeOpen()) {
            System.out.println("[Waiting] The counter is full right now, so " + senderName + " is waiting to hand over a " + type + ".");
            wait(500L);
        }

        if (!isOfficeOpen()) {
            System.out.println("[Closed] " + senderName + " came with a " + type + ", but the post office is already closed for new items.");
            return false;
        }

        MailItem item = new MailItem(mailIdCounter++, type, senderName, recipientName);
        incomingMail.add(item);
        System.out.println("[Accepted] " + senderName + " handed " + item + " to the post office.");
        notifyAll();
        return true;
    }

    /**
     * The clerk picks up the next accepted item to prepare and send it.
     * Returns null only after closing when no more incoming items remain.
     */
    public synchronized MailItem takeNextForDispatch() throws InterruptedException {
        while (incomingMail.isEmpty()) {
            if (!isOfficeOpen()) {
                return null;
            }
            wait(500L);
        }

        MailItem item = incomingMail.poll();
        System.out.println("[Preparing] The clerk picked up " + item + " and started sending it out.");
        notifyAll();
        return item;
    }

    /**
     * Marks an item as sent and ready for the recipient.
     */
    public synchronized void dispatchMail(MailItem item) {
        if (item == null) {
            return;
        }
        readyForPickup.add(item);
        System.out.println("[Sent] " + item + " has been sent and is ready for delivery.");
        notifyAll();
    }

    /**
     * A recipient collects a delivered item.
     * Returns null when the post office is closed and no items are left to process or collect.
     */
    public synchronized MailItem collectMail(String recipientName) throws InterruptedException {
        while (readyForPickup.isEmpty()) {
            if (!isOfficeOpen() && incomingMail.isEmpty()) {
                return null;
            }
            wait(500L);
        }

        MailItem item = readyForPickup.poll();
        System.out.println("[Received] " + recipientName + " picked up " + item + ".");
        notifyAll();
        return item;
    }

    public boolean isAnyActivityRemaining(Thread[] threads) {
        isOfficeOpen();
        for (Thread t : threads) {
            if (t.getState() != Thread.State.TERMINATED) {
                return true;
            }
        }
        return false;
    }
}

/**
 * Sender task: brings letters or parcels while the post office is open.
 */
class Sender implements Runnable {
    private final PostOffice office;
    private final String name;
    private static final String[] RECIPIENTS = {"Sophia", "Danylo", "Iryna"};
    private static final String[] MAIL_TYPES = {"letter", "parcel"};

    public Sender(PostOffice office, String name) {
        this.office = office;
        this.name = name;
    }

    @Override
    public void run() {
        try {
            while (office.isOfficeOpen()) {
                String type = MAIL_TYPES[ThreadLocalRandom.current().nextInt(MAIL_TYPES.length)];
                String recipient = RECIPIENTS[ThreadLocalRandom.current().nextInt(RECIPIENTS.length)];

                boolean accepted = office.submitMail(type, name, recipient);
                if (!accepted) {
                    break;
                }

                // Pause before bringing another item
                Thread.sleep(ThreadLocalRandom.current().nextInt(700, 1500));
            }
            System.out.println("[Finished] " + name + " will not bring any more mail today.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[Notice] " + name + " was interrupted while visiting the post office.");
        } catch (IllegalArgumentException e) {
            System.err.println("[Error] Could not create mail from " + name + ": " + e.getMessage());
        }
    }
}

/**
 * Single post clerk task: processes and dispatches accepted mail, even after closing hours.
 */
class PostClerk implements Runnable {
    private final PostOffice office;
    private final String clerkName;

    public PostClerk(PostOffice office, String clerkName) {
        this.office = office;
        this.clerkName = clerkName;
    }

    @Override
    public void run() {
        try {
            while (true) {
                MailItem item = office.takeNextForDispatch();
                if (item == null) {
                    break;
                }

                // Time spent sorting and dispatching the item
                Thread.sleep(ThreadLocalRandom.current().nextInt(500, 1000));
                office.dispatchMail(item);
            }
            System.out.println("[Finished] Clerk " + clerkName + " sent all accepted mail and ended the shift.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[Notice] Clerk " + clerkName + " was interrupted during work.");
        }
    }
}

/**
 * Recipient task: picks up delivered mail until all mail is collected after closing.
 */
class Recipient implements Runnable {
    private final PostOffice office;
    private final String name;

    public Recipient(PostOffice office, String name) {
        this.office = office;
        this.name = name;
    }

    @Override
    public void run() {
        try {
            while (true) {
                MailItem item = office.collectMail(name);
                if (item == null) {
                    break;
                }

                // Time spent picking up and checking the item
                Thread.sleep(ThreadLocalRandom.current().nextInt(600, 1200));
            }
            System.out.println("[Finished] " + name + " has collected all available mail and left.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[Notice] " + name + " was interrupted while collecting mail.");
        }
    }
}
