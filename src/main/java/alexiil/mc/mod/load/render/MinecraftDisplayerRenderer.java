package alexiil.mc.mod.load.render;

import java.util.HashSet;
import java.util.Map;

import com.google.common.collect.Maps;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.opengl.KHRDebug;
import org.lwjgl.opengl.SharedDrawable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.ResourceLocation;

import alexiil.mc.mod.load.CLSLog;
import alexiil.mc.mod.load.ClsManager;
import alexiil.mc.mod.load.ClsManager.Resolution;
import alexiil.mc.mod.load.baked.BakedAction;
import alexiil.mc.mod.load.baked.BakedConfig;
import alexiil.mc.mod.load.baked.BakedFactory;
import alexiil.mc.mod.load.baked.BakedRenderingPart;
import alexiil.mc.mod.load.baked.BakedVariable;

public class MinecraftDisplayerRenderer {

    public final TextureAnimator animator;
    private final BakedVariable[] variables;
    private final BakedRenderingPart[] renderingParts;
    private final BakedAction[] actions;
    private final BakedFactory[] factories;
    private long lastTime;
    private Minecraft mc;
    private final Map<ResourceLocation, FontRendererSeparate> fontRenderers = Maps.newHashMap();
    private final FontRendererSeparate defaultFont;
    public TextureManagerCLS textureManager;
    private boolean first = true;
    private SharedDrawable drawable;

    public MinecraftDisplayerRenderer(BakedConfig config) {
        this.animator = new TextureAnimator(config);
        mc = Minecraft.getMinecraft();

        textureManager = new TextureManagerCLS(mc.getResourceManager());
        defaultFont = new FontRendererSeparate(mc.gameSettings, FontRendererSeparate.DEFAULT_FONT, textureManager, false);
        mc.refreshResources();
        textureManager.onResourceManagerReload(mc.getResourceManager());
        defaultFont.onResourceManagerReload(mc.getResourceManager());
        fontRenderers.put(FontRendererSeparate.DEFAULT_FONT, defaultFont);

        variables = config.variables;
        renderingParts = config.renderingParts;
        actions = config.actions;
        factories = config.factories;

        lastTime = System.currentTimeMillis();

        config.preLoad(this);
    }

    public void render() {
        if (GLContext.getCapabilities().GL_KHR_debug) {
            KHRDebug.glPushDebugGroup(KHRDebug.GL_DEBUG_SOURCE_APPLICATION, 10, "CLS_Render");
        }

        Resolution resolution = ClsManager.RESOLUTION;

        // Pre render stuffs
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0D, resolution.getWidth(), resolution.getHeight(), 0.0D, -1, 1);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);

        GL11.glClearColor(1, 1, 1, 1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);

        GL11.glEnable(GL11.GL_BLEND);
        GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);

        GL11.glColor4f(1, 1, 1, 1);

        animator.tick();

        for (BakedVariable variable : variables) {
            variable.tick(this);
        }

        for (BakedRenderingPart brp : renderingParts) {
            if (brp != null) {

                if (GLContext.getCapabilities().GL_KHR_debug) {
                    KHRDebug.glPushDebugGroup(KHRDebug.GL_DEBUG_SOURCE_APPLICATION, 10, "" + brp.getOrigin());
                }

                brp.tick(this);

                if (GLContext.getCapabilities().GL_KHR_debug) {
                    KHRDebug.glPopDebugGroup();
                }
            }
        }

        for (BakedFactory bf : factories) {
            bf.tick(this);
        }

        for (BakedAction ba : actions) {
            ba.tick(this);
        }

        // Post render stuffs
        GL11.glEnable(GL11.GL_BLEND);
        GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 0, 0);

        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GL11.glColor4f(1, 1, 1, 1);

        textureManager.onFrame();

        if (GLContext.getCapabilities().GL_KHR_debug) {
            KHRDebug.glPopDebugGroup();
        }
    }

    static ResourceLocation fontLocation(String fontTexture) {
        ResourceLocation location = new ResourceLocation(fontTexture);
        String path = location.getResourcePath();

        if (path.endsWith(".png")) {
            return location;
        }

        String directory = path.endsWith("/") ? path : path + "/";
        return new ResourceLocation(location.getResourceDomain(), directory + "ascii.png");
    }

    public FontRenderer fontRenderer(String fontTexture) {
        if ("missingno".equals(fontTexture)) {
            return defaultFont;
        }

        return fontRenderers.computeIfAbsent(fontLocation(fontTexture), this::loadFont);
    }

    private FontRendererSeparate loadFont(ResourceLocation location) {
        try {
            FontRendererSeparate font = new FontRendererSeparate(mc.gameSettings, location, textureManager, false);
            font.onResourceManagerReload(mc.getResourceManager());
            return font;
        } catch (RuntimeException e) {
            CLSLog.warn("Cannot load font " + location + ", using the default font", e);
            return defaultFont;
        }
    }

    public void close() {
        for (FontRendererSeparate font : new HashSet<>(fontRenderers.values())) {
            font.destroy();
        }
        fontRenderers.clear();
        animator.close();
        textureManager.deleteAll();
    }
}
