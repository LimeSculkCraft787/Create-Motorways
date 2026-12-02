package com.sculkcrafterthefirst.motorways;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// Zeichnet Bordsteine mit dem Aussehen des gewählten Blocks
public class CurbRenderer {
    private static final float ROAD_HEIGHT = 5f / 16f;

    public static void draw(VertexConsumer c, PoseStack.Pose pose, int light, BlockPos node,
                            RoadNodeBlockEntity.Road road, RoadNodeBlockEntity.Curb curb) {
        BlockState state = materialState(curb.material);
        TextureAtlasSprite top = spriteFor(state, Direction.UP);
        TextureAtlasSprite side = spriteFor(state, Direction.NORTH);
        CurbMesh mesh = curb.mesh(node, road);
        float h = ROAD_HEIGHT + Config.CURB_HEIGHT_PIXELS.get() / 16f;
        float inv = 1f / CurbMesh.N;

        // Oberseiten: die Textur liegt wie bei einem echten Block am Blockraster
        for (float[] t : mesh.tops) {
            float y = t[4] + h;
            float fx0 = t[5];
            float fz0 = t[6];
            float fx1 = fx0 + (t[2] - t[0]);
            float fz1 = fz0 + (t[3] - t[1]);
            quad(c, pose, light, 0, 1, 0,
                    lerp(top.getU0(), top.getU1(), fx0), lerp(top.getU0(), top.getU1(), fx1),
                    lerp(top.getV0(), top.getV1(), fz0), lerp(top.getV0(), top.getV1(), fz1),
                    t[0], y, t[1], t[2], y, t[1], t[2], y, t[3], t[0], y, t[3]);
        }

        // Wände: der obere Teil der Seitentextur
        float vBottom = lerp(side.getV0(), side.getV1(), Math.min(1f, h));
        for (float[] w : mesh.walls) {
            float y0 = w[4];
            float y1 = w[4] + h;
            float fa = w[5];
            quad(c, pose, light, w[6], 0, w[7],
                    lerp(side.getU0(), side.getU1(), fa), lerp(side.getU0(), side.getU1(), fa + inv),
                    vBottom, side.getV0(),
                    w[0], y0, w[1], w[2], y0, w[3], w[2], y1, w[3], w[0], y1, w[1]);
        }
    }

    private static BlockState materialState(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null) {
            return BuiltInRegistries.BLOCK.getOptional(rl).orElse(Blocks.STONE).defaultBlockState();
        }
        return Blocks.STONE.defaultBlockState();
    }

    // Textur einer Seite des Blocks (zum Beispiel Oberseite eines Baumstamms)
    private static TextureAtlasSprite spriteFor(BlockState state, Direction dir) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        List<BakedQuad> quads = model.getQuads(state, dir, RandomSource.create());
        if (!quads.isEmpty()) {
            return quads.get(0).getSprite();
        }
        return model.getParticleIcon();
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // Zeichnet ein Viereck von vorn und von hinten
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
