package alexiil.mc.mod.load.render;

/** Present Cleanroom SDL frames on the thread that owns the window. */
public final class ClientThreadSplash {
    private static volatile Thread owner;
    private static Runnable frame;
    private static long interval;
    private static long lastFrameEnd;

    private ClientThreadSplash() {}

    // Called instead of Thread.start(). Keep Forge's texture setup and its initial setGL().
    // The unstarted Thread remains NEW, so Forge's state check and join() are both safe.
    public static void start(Thread initializer) {
        owner = Thread.currentThread();
        try {
            initializer.run();
        } finally {
            if (frame == null) owner = null;
        }
    }

    static boolean isOwner() {
        return Thread.currentThread() == owner;
    }

    static void schedule(Runnable draw, int fps) {
        interval = 1_000_000_000L / fps;
        lastFrameEnd = System.nanoTime();
        frame = draw;
    }

    public static void tick() {
        if (!isOwner() || frame == null) return;
        if (System.nanoTime() - lastFrameEnd < interval) return;
        // Rendering can itself trigger progress notifications.
        Runnable draw = frame;
        frame = null;
        try {
            draw.run();
        } finally {
            // A vsync wait can exceed the frame interval. Always leave time for loading.
            lastFrameEnd = System.nanoTime();
            if (isOwner()) frame = draw;
        }
    }

    static void stop() {
        frame = null;
        owner = null;
    }
}
