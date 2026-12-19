package alexiil.mc.mod.load.render;

import static org.junit.Assert.*;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.After;
import org.junit.Test;

public class ClientThreadSplashTest {
    @After
    public void stop() {
        ClientThreadSplash.stop();
    }

    @Test
    public void onlyWindowThreadCanRenderAndNestedProgressDoesNotReenter() throws Exception {
        AtomicInteger frames = new AtomicInteger();
        ClientThreadSplash.start(new Thread(() -> {
            assertTrue(ClientThreadSplash.isOwner());
            ClientThreadSplash.tick(); // progress during Forge initialization
            ClientThreadSplash.schedule(() -> {
                if (frames.incrementAndGet() == 1) ClientThreadSplash.tick();
            }, Integer.MAX_VALUE); // zero interval so the frame limiter cannot hide re-entry
        }));
        Thread worker = new Thread(ClientThreadSplash::tick);
        worker.start();
        worker.join();
        assertEquals(0, frames.get());
        ClientThreadSplash.tick();
        assertEquals(1, frames.get());
        ClientThreadSplash.tick();
        assertEquals(2, frames.get());
        ClientThreadSplash.stop();
        ClientThreadSplash.tick();
        assertEquals(2, frames.get());
    }

    @Test
    public void failedInitializationDoesNotLeaveAnActiveSplash() {
        try {
            ClientThreadSplash.start(new Thread(() -> { throw new IllegalStateException(); }));
            fail("Expected the setup failure to propagate");
        } catch (IllegalStateException expected) {
            assertFalse(ClientThreadSplash.isOwner());
        }
    }
}
