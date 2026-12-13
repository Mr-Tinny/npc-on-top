package io.npcforeground;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.Arrays;
import java.util.Comparator;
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
    private int[] x = new int[0];
    private int[] y = new int[0];
    private double[] depth = new double[0];
    private final int[] xs = new int[3];
    private final int[] ys = new int[3];
    private Face[] faces = new Face[0];
    // Sort references separately so each reusable face stays in its original slot.
    private Face[] orderedFaces = new Face[0];

    ModelOverlay(Client client)
    {
        this.client = client;
    }

    Rectangle draw(Graphics2D graphics, WorldView view, NPC npc, LocalPoint point, Rectangle clip)
    {
        Model model = npc.getModel();
        if (model == null)
        {
            return null;
        }

        int height = Perspective.getFootprintTileHeight(client, point, view.getPlane(),
            npc.getFootprintSize()) - npc.getAnimationHeightOffset();
        int orientation = npc.getCurrentOrientation();
        int count = model.getVerticesCount();
        if (x.length < count)
        {
            x = new int[count];
            y = new int[count];
            depth = new double[count];
        }
        float[] modelX = model.getVerticesX();
        float[] modelY = model.getVerticesZ();
        float[] modelZ = model.getVerticesY();
        Perspective.modelToCanvas(client, view, count, point.getX(), point.getY(), height,
            orientation, modelX, modelY, modelZ, x, y);

        double yaw = (client.getCameraYaw() + orientation) * ANGLE_UNIT;
        double pitch = client.getCameraPitch() * ANGLE_UNIT;
        double pitchCos = Math.cos(pitch);
        double depthX = -Math.sin(yaw) * pitchCos;
        double depthY = Math.cos(yaw) * pitchCos;
        double depthZ = Math.sin(pitch);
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
        int right = clip.x + clip.width;
        int bottom = clip.y + clip.height;
        int drawLeft = right;
        int drawTop = bottom;
        int drawRight = clip.x;
        int drawBottom = clip.y;
        int visibleFaces = 0;
        int faceCount = model.getFaceCount();
        for (int i = 0; i < faceCount; i++)
        {
            int opacity = transparency == null ? 255 : 255 - Byte.toUnsignedInt(transparency[i]);
            int firstVertex = a[i];
            int secondVertex = b[i];
            int thirdVertex = c[i];
            if (third[i] == -2 || opacity <= 1 || !frontFacing(x, y, firstVertex, secondVertex, thirdVertex))
            {
                continue;
            }
            int left = Math.min(x[firstVertex], Math.min(x[secondVertex], x[thirdVertex]));
            int top = Math.min(y[firstVertex], Math.min(y[secondVertex], y[thirdVertex]));
            int maxX = Math.max(x[firstVertex], Math.max(x[secondVertex], x[thirdVertex]));
            int maxY = Math.max(y[firstVertex], Math.max(y[secondVertex], y[thirdVertex]));
            if (maxX < clip.x || left >= right || maxY < clip.y || top >= bottom)
            {
                continue;
            }
            drawLeft = Math.min(drawLeft, left);
            drawTop = Math.min(drawTop, top);
            drawRight = Math.max(drawRight, maxX);
            drawBottom = Math.max(drawBottom, maxY);

            int color = PALETTE[first[i] & 0xffff];
            if (third[i] >= 0)
            {
                color = average(color, PALETTE[second[i] & 0xffff], PALETTE[third[i] & 0xffff]);
            }
            if (visibleFaces == faces.length)
            {
                int capacity = Math.max(64, faces.length * 2);
                faces = Arrays.copyOf(faces, capacity);
                orderedFaces = Arrays.copyOf(orderedFaces, capacity);
            }
            Face face = faces[visibleFaces];
            if (face == null)
            {
                face = new Face();
                faces[visibleFaces] = face;
            }
            face.index = i;
            face.depth = depth[firstVertex] + depth[secondVertex] + depth[thirdVertex];
            int argb = (opacity << 24) | color;
            if (face.color == null || face.color.getRGB() != argb)
            {
                face.color = new Color(argb, true);
            }
            orderedFaces[visibleFaces++] = face;
        }

        if (visibleFaces == 0)
        {
            return null;
        }
        Arrays.sort(orderedFaces, 0, visibleFaces, BACK_TO_FRONT);
        for (int faceIndex = 0; faceIndex < visibleFaces; faceIndex++)
        {
            Face face = orderedFaces[faceIndex];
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
        drawLeft = Math.max(drawLeft, clip.x);
        drawTop = Math.max(drawTop, clip.y);
        drawRight = Math.min(drawRight, right - 1);
        drawBottom = Math.min(drawBottom, bottom - 1);
        return new Rectangle(drawLeft, drawTop, drawRight - drawLeft + 1, drawBottom - drawTop + 1);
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
        private int index;
        private double depth;
        private Color color;
    }
}
