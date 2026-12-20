package alexiil.mc.mod.load.render;

import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.SimpleResource;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.ResourceLocation;

import alexiil.mc.mod.load.CLSLog;
import alexiil.mc.mod.load.json.ConfigManager;

import javax.annotation.Nonnull;

public class FontRendererSeparate extends FontRenderer {

    static final ResourceLocation DEFAULT_FONT = new ResourceLocation("textures/font/ascii.png");

    private enum PageSource { MINECRAFT, CUSTOM }

    private final String directory;
    private final PageSource[] pageSources = new PageSource[256];
    private byte[] customWidths;

    private final Map<ResourceLocation, BufferedImage> textureData = new HashMap<>();
    private final Map<ResourceLocation, Integer> textureLocations = new HashMap<>();

    private boolean __cls__replaced__underline;
    private boolean __cls__replaced__strikethrough;

    public FontRendererSeparate(
        GameSettings settings, ResourceLocation location, TextureManager textureManagerIn, boolean unicode
    ) {
        super(settings, location, textureManagerIn, unicode);

        String path = location.getResourcePath();
        directory = path.substring(0, path.lastIndexOf('/') + 1);
    }

    private ResourceLocation fontFile(String name) {
        return new ResourceLocation(locationFontTexture.getResourceDomain(), directory + name);
    }

    @Override
    public void onResourceManagerReload(@Nonnull IResourceManager manager) {
        destroy();
        super.onResourceManagerReload(manager);
        try {
            textureData.put(locationFontTexture, readSheet(locationFontTexture));
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid font texture " + locationFontTexture, e);
        }
        if (DEFAULT_FONT.equals(locationFontTexture)) return;

        ResourceLocation sizes = fontFile("glyph_sizes.bin");
        try (IResource resource = getResource(sizes)) {
            DataInputStream input = new DataInputStream(resource.getInputStream());
            byte[] widths = new byte[glyphWidth.length];
            input.readFully(widths);
            if (input.read() != -1) throw new IOException("Expected " + widths.length + " bytes");
            customWidths = widths;
        } catch (IOException e) {
            CLSLog.warn("Cannot read " + sizes + ", using Minecraft Unicode pages: " + e);
        }
    }

    private BufferedImage readSheet(ResourceLocation location) throws IOException {
        try (IResource resource = getResource(location)) {
            BufferedImage image = TextureUtil.readBufferedImage(resource.getInputStream());
            if (image == null || image.getWidth() != image.getHeight() || image.getWidth() % 16 != 0) {
                throw new IOException("Expected a square 16 x 16 glyph grid at " + location);
            }
            return image;
        }
    }

    private void prepareGlyph(char character) {
        if (customWidths == null) {
            return;
        }

        int page = character >>> 8;
        if (pageSources[page] == null) {
            pageSources[page] = loadPage(page);
        }
        if (pageSources[page] == PageSource.CUSTOM) {
            // Other mods can reload Forge's glyphWidth without reloading our cached textures.
            glyphWidth[character] = customWidths[character];
        }
    }

    private PageSource loadPage(int page) {
        String name = String.format(Locale.ROOT, "unicode_page_%02x.png", page);
        ResourceLocation location = fontFile(name);

        try {
            BufferedImage image = readSheet(location);
            // Forge binds its own page name. Only this renderer maps that name to the custom sheet.
            textureData.put(new ResourceLocation("textures/font/" + name), image);
            return PageSource.CUSTOM;
        } catch (FileNotFoundException ignored) {
            // A partial font inherits the original page and its original widths together.
        } catch (IOException | RuntimeException e) {
            CLSLog.warn("Invalid font page " + location + ", using Minecraft's page: " + e);
        }
        return PageSource.MINECRAFT;
    }

    @Override
    public int getCharWidth(char character) {
        if (character >= 128 || getUnicodeFlag()) {
            prepareGlyph(character);
        }
        return super.getCharWidth(character);
    }

    @Override
    protected float renderUnicodeChar(char ch, boolean italic) {
        // Drawing can bypass getStringWidth, and Forge checks glyphWidth before binding the page.
        prepareGlyph(ch);
        float advance = super.renderUnicodeChar(ch, italic);
        // Forge returns half-pixel advances, but getStringWidth truncates each glyph separately.
        return customWidths == null ? advance : (int) advance;
    }

    @Override
    protected void bindTexture(ResourceLocation location) {
        if (textureLocations == null) {
            // During init, so we don't care
            return;
        }
        Integer value = textureLocations.get(location);
        if (value == null) {
            BufferedImage img = textureData.remove(location);
            if (img == null) {
                try {
                    img = readSheet(location);
                } catch (IOException | RuntimeException e) {
                    CLSLog.warn("Cannot read font texture " + location + ": " + e);
                    img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
                }
            }
            int next = GL11.glGenTextures();
            TextureUtil.uploadTextureImage(next, img);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, next);

            // Custom Unicode pages also use Minecraft's texture paths when bound.
            int filter = DEFAULT_FONT.equals(locationFontTexture) ? GL11.GL_NEAREST : GL11.GL_LINEAR;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);

            textureLocations.put(location, next);
            value = next;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, value);
    }

    @Override
    protected IResource getResource(ResourceLocation location) throws IOException {
        if ("config".equals(location.getResourceDomain())) {
            InputStream stream = ConfigManager.getInputStream(location);
            InputStream metaStream = null;
            try {
                metaStream = ConfigManager.getInputStream(
                    new ResourceLocation(location.getResourceDomain(), location.getResourcePath() + ".mcmeta")
                );
            } catch (IOException e) {
                // Ignored
            }
            return new SimpleResource(
                "cls config", location, stream, metaStream,
                Minecraft.getMinecraft().getResourcePackRepository().rprMetadataSerializer
            );
        }
        return super.getResource(location);
    }

    public void destroy() {
        for (Integer value : textureLocations.values()) {
            GL11.glDeleteTextures(value);
        }
        textureLocations.clear();
        textureData.clear();
        Arrays.fill(pageSources, null);
        customWidths = null;
    }

    @Override
    protected void setColor(float r, float g, float b, float a) {
        GL11.glColor4f(r, g, b, a);
    }

    @Override
    protected void enableAlpha() {
        GL11.glEnable(GL11.GL_ALPHA_TEST);
    }

    @Override
    protected void doDraw(float width) {

        if (__cls__replaced__strikethrough || __cls__replaced__underline) {
            Tessellator tess = Tessellator.getInstance();
            BufferBuilder bb = tess.getBuffer();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            bb.begin(7, DefaultVertexFormats.POSITION);
            if (__cls__replaced__strikethrough) {
                int halfHeight = FONT_HEIGHT / 2;
                bb.pos(posX, posY + halfHeight, 0).endVertex();
                bb.pos(posX + width, posY + halfHeight, 0).endVertex();
                bb.pos(posX + width, posY + halfHeight - 1, 0).endVertex();
                bb.pos(posX, posY + halfHeight - 1, 0).endVertex();
            }
            if (__cls__replaced__underline) {
                bb.pos(posX - 1, posY + FONT_HEIGHT, 0).endVertex();
                bb.pos(posX + width, posY + FONT_HEIGHT, 0).endVertex();
                bb.pos(posX + width, posY + FONT_HEIGHT - 1, 0).endVertex();
                bb.pos(posX - 1, posY + FONT_HEIGHT - 1, 0).endVertex();
            }
            tess.draw();
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }

        posX += width;
    }
}
