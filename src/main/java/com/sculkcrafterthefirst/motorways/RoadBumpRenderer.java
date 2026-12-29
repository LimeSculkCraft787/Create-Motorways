package com.sculkcrafterthefirst.motorways;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

public final class RoadBumpRenderer {
    private static final float ROAD_HEIGHT = 5f / 16f;
    private static final ResourceLocation YELLOW =
            ResourceLocation.withDefaultNamespace("block/yellow_concrete");
    private static final ResourceLocation BLACK =
            ResourceLocation.withDefaultNamespace("block/black_concrete");

    private RoadBumpRenderer() {
    }

    public static void draw(VertexConsumer consumer, PoseStack.Pose pose, int light,
                            RoadCurve curve, int roadWidth, RoadNodeBlockEntity.RoadBump bump) {
        var atlas = net.minecraft.client.Minecraft.getInstance()
                .getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite yellow = atlas.apply(YELLOW);
        TextureAtlasSprite black = atlas.apply(BLACK);
        double length = Config.ROAD_BUMP_LENGTH.get();
        double halfLength = length / 2.0;
        double center = bump.s();
        if (center - halfLength < 0 || center + halfLength > curve.length) {
            return;
        }

        double ramp = Math.min(0.25, length / 3.0);
        float height = Config.ROAD_BUMP_HEIGHT_PIXELS.get() / 16f;
        float halfWidth = roadWidth / 2f;
        float[] a = new float[5];
        float[] b = new float[5];
        int stripes = 8;
        for (int i = 0; i < stripes; i++) {
            double s0 = center - halfLength + length * i / stripes;
            double s1 = center - halfLength + length * (i + 1) / stripes;
            curve.at(s0, a);
            curve.at(s1, b);
            float h0 = profile(s0 - center, halfLength, ramp) * height;
            float h1 = profile(s1 - center, halfLength, ramp) * height;
            TextureAtlasSprite sprite = (i % 2 == 0) ? yellow : black;
            float u0 = sprite.getU0();
            float u1 = sprite.getU1();
            float v0 = sprite.getV0();
            float v1 = sprite.getV1();
            float lift = ROAD_HEIGHT;

            float lx0 = a[0] - a[4] * halfWidth;
            float lz0 = a[2] + a[3] * halfWidth;
            float rx0 = a[0] + a[4] * halfWidth;
            float rz0 = a[2] - a[3] * halfWidth;
            float lx1 = b[0] - b[4] * halfWidth;
            float lz1 = b[2] + b[3] * halfWidth;
            float rx1 = b[0] + b[4] * halfWidth;
            float rz1 = b[2] - b[3] * halfWidth;
            float y0 = a[1] + lift + h0;
            float y1 = b[1] + lift + h1;
            quad(consumer, pose, light, 0, 1, 0, u0, u1, v0, v1,
                    lx0, y0, lz0, rx0, y0, rz0, rx1, y1, rz1, lx1, y1, lz1);

            float base0 = a[1] + lift;
            float base1 = b[1] + lift;
            if (h0 > 0 || h1 > 0) {
                float nx = -(a[4] + b[4]) / 2f;
                float nz = (a[3] + b[3]) / 2f;
                quad(consumer, pose, light, nx, 0, nz, u0, u1, v0, v1,
                        lx0, base0, lz0, lx1, base1, lz1, lx1, y1, lz1, lx0, y0, lz0);
                quad(consumer, pose, light, -nx, 0, -nz, u0, u1, v0, v1,
                        rx0, base0, rz0, rx1, base1, rz1, rx1, y1, rz1, rx0, y0, rz0);
            }
        }
    }

    private static float profile(double offset, double halfLength, double ramp) {
        double distance = Math.abs(offset);
        if (distance >= halfLength) {
            return 0;
        }
        if (distance < ramp) {
            return 1f;
        }
        return (float) ((halfLength - distance) / (halfLength - ramp));
    }

    private static void quad(VertexConsumer c, PoseStack.Pose pose, int light,
                             float nx, float ny, float nz,
                             float u0, float u1, float v0, float v1,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3) {
        vertex(c, pose, x0, y0, z0, u0, v0, light, nx, ny, nz);
        vertex(c, pose, x1, y1, z1, u1, v0, light, nx, ny, nz);
        vertex(c, pose, x2, y2, z2, u1, v1, light, nx, ny, nz);
        vertex(c, pose, x3, y3, z3, u0, v1, light, nx, ny, nz);
        vertex(c, pose, x3, y3, z3, u0, v1, light, -nx, -ny, -nz);
        vertex(c, pose, x2, y2, z2, u1, v1, light, -nx, -ny, -nz);
        vertex(c, pose, x1, y1, z1, u1, v0, light, -nx, -ny, -nz);
        vertex(c, pose, x0, y0, z0, u0, v0, light, -nx, -ny, -nz);
    }

    private static void vertex(VertexConsumer c, PoseStack.Pose pose, float x, float y, float z,
                               float u, float v, int light, float nx, float ny, float nz) {
        c.addVertex(pose, x, y, z)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
    }
}
