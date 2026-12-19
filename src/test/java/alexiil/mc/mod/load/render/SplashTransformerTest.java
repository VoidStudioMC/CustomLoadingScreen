package alexiil.mc.mod.load.render;

import static org.junit.Assert.*;

import com.google.common.io.Resources;
import org.junit.Test;
import alexiil.mc.mod.load.coremod.ClsTransformer;

public class SplashTransformerTest {
    // Match the relevant part of SplashProgress.start without needing a GL window.
    public static class Splash {
        public static void start(Thread thread, boolean enabled) {
            if (enabled) thread.start();
        }
    }

    public static class Handler {
        public static int messages;

        public static void processWindowMessages() {
            messages++;
        }
    }

    private Class<?> transform(String name, Class<?> type) throws Exception {
        byte[] fixture = Resources.toByteArray(type.getResource("/" + type.getName().replace('.', '/') + ".class"));
        byte[] bytes = new ClsTransformer().transform(name, name, fixture);
        return new ClassLoader(getClass().getClassLoader()) {
            Class<?> defineFixture() {
                return defineClass(null, bytes, 0, bytes.length);
            }
        }.defineFixture();
    }

    private Thread start(boolean enabled) throws Exception {
        Class<?> splash = transform("net.minecraftforge.fml.client.SplashProgress", Splash.class);
        Thread[] renderer = new Thread[1];
        Thread thread = new Thread(() -> renderer[0] = Thread.currentThread());
        splash.getMethod("start", Thread.class, boolean.class).invoke(null, thread, enabled);
        thread.join(2000);
        return renderer[0];
    }

    @Test
    public void cleanroomInitializesOnWindowThread() throws Exception {
        assertSame(Thread.currentThread(), start(true));
    }

    @Test
    public void disabledSplashStaysDisabled() throws Exception {
        assertNull(start(false));
    }

    @Test
    public void progressPresentsFrameAndPreservesWindowMessages() throws Exception {
        Class<?> handler = transform("net.minecraftforge.fml.client.FMLClientHandler", Handler.class);
        int[] frames = { 0 };
        ClientThreadSplash.start(new Thread(() ->
            ClientThreadSplash.schedule(() -> frames[0]++, Integer.MAX_VALUE)));
        try {
            handler.getMethod("processWindowMessages").invoke(null);
            assertEquals(1, frames[0]);
            assertEquals(1, handler.getField("messages").getInt(null));
        } finally {
            ClientThreadSplash.stop();
        }
    }
}
