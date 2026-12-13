package io.npcforeground;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.Model;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

final class ModelOverlay
{
    private static final double ANGLE_UNIT = Math.PI / 1024.0;
    private static final Comparator<Face> BACK_TO_FRONT =
        Comparator.comparingDouble((Face face) -> face.depth).reversed();
    private static final int[] PALETTE = buildPalette();
    private final Client client;

    ModelOverlay(Client client)
    {
        this.client = client;
    }

    void draw(Graphics2D graphics, WorldView view, NPC npc)
    {
        Model model = npc.getModel();
        if (model == null)
        {
            return;
        }

        LocalPoint point = npc.getLocalLocation();
        int height = Perspective.getFootprintTileHeight(client, point, view.getPlane(),
            npc.getFootprintSize()) - npc.getAnimationHeightOffset();
        int orientation = npc.getCurrentOrientation();
        int count = model.getVerticesCount();
        int[] x = new int[count];
        int[] y = new int[count];
        float[] modelX = model.getVerticesX();
        float[] modelY = model.getVerticesZ();
        float[] modelZ = model.getVerticesY();
        Perspective.modelToCanvas(client, view, count, point.getX(), point.getY(), height,
            orientation, modelX, modelY, modelZ, x, y);

        double yaw = (client.getCameraYaw() + orientation) * ANGLE_UNIT;
        double pitch = client.getCameraPitch() * ANGLE_UNIT;
        double depthX = -Math.sin(yaw) * Math.cos(pitch);
        double depthY = Math.cos(yaw) * Math.cos(pitch);
        double depthZ = Math.sin(pitch);
        double[] depth = new double[count];
        for (int i = 0; i < count; i++)
        {
            depth[i] = modelX[i] * depthX + modelY[i] * depthY + modelZ[i] * depthZ;
        }

        int[] a = model.getFaceIndices1();
        int[] b = model.getFaceIndices2();
        int[] c = model.getFaceIndices3();
        int[] first = model.getFaceColors1();
        int[] second = model.getFaceColors2();
        int[] third = model.getFaceColors3();
        byte[] transparency = model.getFaceTransparencies();
        Rectangle clip = graphics.getClipBounds();
        List<Face> faces = new ArrayList<>();
        for (int i = 0; i < model.getFaceCount(); i++)
        {
            int opacity = transparency == null ? 255 : 255 - Byte.toUnsignedInt(transparency[i]);
            if (third[i] == -2 || opacity <= 1 || !frontFacing(x, y, a[i], b[i], c[i])
                || !intersectsClip(clip, x, y, a[i], b[i], c[i]))
            {
                continue;
            }

            int color = PALETTE[first[i] & 0xffff];
            if (third[i] >= 0)
            {
                color = average(color, PALETTE[second[i] & 0xffff], PALETTE[third[i] & 0xffff]);
            }
            faces.add(new Face(i, depth[a[i]] + depth[b[i]] + depth[c[i]],
                new Color((opacity << 24) | color, true)));
        }

        faces.sort(BACK_TO_FRONT);
        int[] xs = new int[3];
        int[] ys = new int[3];
        for (Face face : faces)
        {
            int i = face.index;
            xs[0] = x[a[i]];
            xs[1] = x[b[i]];
            xs[2] = x[c[i]];
            ys[0] = y[a[i]];
            ys[1] = y[b[i]];
            ys[2] = y[c[i]];
            graphics.setColor(face.color);
            graphics.fillPolygon(xs, ys, 3);
        }
    }

    static boolean intersectsClip(Rectangle clip, int[] x, int[] y, int a, int b, int c)
    {
        return clip == null
            || (Math.max(x[a], Math.max(x[b], x[c])) >= clip.x
                && Math.min(x[a], Math.min(x[b], x[c])) < clip.x + clip.width
                && Math.max(y[a], Math.max(y[b], y[c])) >= clip.y
                && Math.min(y[a], Math.min(y[b], y[c])) < clip.y + clip.height);
    }

    private static int[] buildPalette()
    {
        int[] palette = new int[1 << 16];
        for (int i = 0; i < palette.length; i++)
        {
            palette[i] = toRgb(i);
        }
        return palette;
    }

    static boolean frontFacing(int[] x, int[] y, int a, int b, int c)
    {
        if (y[a] == Integer.MIN_VALUE || y[b] == Integer.MIN_VALUE || y[c] == Integer.MIN_VALUE)
        {
            return false;
        }
        return ((long) y[b] - y[a]) * ((long) x[c] - x[b])
            - ((long) x[b] - x[a]) * ((long) y[c] - y[b]) > 0;
    }

    private static int toRgb(int hsl)
    {
        double hue = ((hsl >>> 10 & 63) + 0.5) / 64.0;
        double saturation = ((hsl >>> 7 & 7) + 0.5) / 8.0;
        double lightness = (hsl & 127) / 128.0;
        double chroma = (1.0 - Math.abs(2.0 * lightness - 1.0)) * saturation;
        double offset = lightness - chroma / 2.0;
        return channel(hue, chroma, offset, 0) << 16
            | channel(hue, chroma, offset, 8) << 8
            | channel(hue, chroma, offset, 4);
    }

    private static int channel(double hue, double chroma, double offset, int shift)
    {
        double phase = (hue * 12.0 + shift) % 12.0;
        double ramp = Math.max(-1.0, Math.min(1.0, Math.min(phase - 3.0, 9.0 - phase)));
        return (int) Math.round(255.0 * (offset + chroma * (1.0 - ramp) / 2.0));
    }

    private static int average(int a, int b, int c)
    {
        int r = ((a >>> 16) + (b >>> 16) + (c >>> 16)) / 3;
        int g = ((a >>> 8 & 255) + (b >>> 8 & 255) + (c >>> 8 & 255)) / 3;
        int blue = ((a & 255) + (b & 255) + (c & 255)) / 3;
        return r << 16 | g << 8 | blue;
    }

    private static final class Face
    {
        private final int index;
        private final double depth;
        private final Color color;

        Face(int index, double depth, Color color)
        {
            this.index = index;
            this.depth = depth;
            this.color = color;
        }
    }
}
