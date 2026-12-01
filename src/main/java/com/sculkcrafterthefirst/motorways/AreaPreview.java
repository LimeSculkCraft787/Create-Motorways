package com.sculkcrafterthefirst.motorways;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

// Vorschau für Haltelinien und Zebrastreifen
@EventBusSubscriber(modid = Motorways.MODID, value = Dist.CLIENT)
public class AreaPreview {
    private static final ResourceLocation WHITE =
            ResourceLocation.withDefaultNamespace("block/white_concrete");
    private static final float HEIGHT = 5f / 16f;

    private static boolean hasStart(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().contains("AreaNode");
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }

        ItemStack stack = null;
        for (ItemStack s : new ItemStack[] { player.getMainHandItem(), player.getOffhandItem() }) {
            if (s.getItem() instanceof AreaItem && hasStart(s)) {
                stack = s;
                break;
            }
        }
        if (stack == null) {
            return;
        }
        AreaType type = ((AreaItem) stack.getItem()).getType();
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();

        // Straße der ersten Ecke suchen
        BlockPos sp = BlockPos.of(tag.getLong("AreaNode"));
        BlockPos st = BlockPos.of(tag.getLong("AreaTarget"));
        if (!mc.level.hasChunkAt(sp)) {
            return;
        }
        if (!(mc.level.getBlockEntity(sp) instanceof RoadNodeBlockEntity startNode)) {
            return;
        }
        RoadNodeBlockEntity.Road startRoad = null;
        for (RoadNodeBlockEntity.Road r : startNode.getRoads()) {
            if (r.target.equals(st)) {
                startRoad = r;
            }
        }
        if (startRoad == null) {
            return;
        }
        RoadCurve curve = startRoad.curve(sp);
        double s0 = tag.getDouble("AreaS");
        double l0 = tag.getDouble("AreaL");

        // zweite Ecke aus dem Blick
        double snap = Config.AREA_SNAP_PIXELS.get() / (double) Config.PIXELS_PER_BLOCK.get();
        double s1 = s0;
        double l1 = l0;
        boolean aiming = false;
        RoadLocator.Hit hit = MarkingTools.pick(mc.level, player, true);
        if (hit != null && hit.road() == startRoad) {
            double half = startRoad.width / 2.0;
            s1 = Math.max(0.0, Math.min(curve.length, Math.round(hit.s() / snap) * snap));
            l1 = Math.max(-half, Math.min(half, Math.round(hit.lat() / snap) * snap));
            aiming = true;
        }

        PoseStack poseStack = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer c = buffers.getBuffer(RenderType.translucent());
        TextureAtlasSprite sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(WHITE);
        float u = (sprite.getU0() + sprite.getU1()) / 2f;
        float v = (sprite.getV0() + sprite.getV1()) / 2f;

        poseStack.pushPose();
        poseStack.translate(sp.getX() - cam.x, sp.getY() - cam.y, sp.getZ() - cam.z);
        PoseStack.Pose pose = poseStack.last();

        // Gelbe Marke an der ersten Ecke
        drawBand(c, pose, curve, s0 - 0.07, s0 + 0.07, (float) l0 - 0.07f, (float) l0 + 0.07f,
                u, v, 255, 220, 40, 220);

        // Grünes Band: so wird die Fläche aussehen
        if (aiming) {
            double minS = Math.min(s0, s1);
            double maxS = Math.max(s0, s1);
            double minL = Math.min(l0, l1);
            double maxL = Math.max(l0, l1);
            if (maxS - minS > 1e-6 && maxL - minL > 1e-6) {
                for (double[] iv : type.latIntervals(minL, maxL)) {
                    drawBand(c, pose, curve, minS, maxS, (float) iv[0], (float) iv[1],
                            u, v, 80, 255, 80, 150);
                }
            }
        }

        poseStack.popPose();
        buffers.endBatch(RenderType.translucent());
    }

    private static void drawBand(VertexConsumer c, PoseStack.Pose pose, RoadCurve curve, double sA, double sB,
                                 float latA, float latB, float u, float v, int r, int g, int b, int a) {
        double from = Math.max(0.0, sA);
        double to = Math.min(curve.length, sB);
        if (to - from < 1e-6 || latB - latA < 1e-6) {
            return;
        }
        int slices = Math.max(1, (int) Math.ceil((to - from) / 0.25));
        float lift = HEIGHT + 0.03f;

        float[] p = new float[5];
        float prevLx = 0;
        float prevLz = 0;
        float prevRx = 0;
        float prevRz = 0;
        float prevY = 0;
        for (int k = 0; k <= slices; k++) {
            double s = from + (to - from) * k / slices;
            curve.at(s, p);
            float px = -p[4];
            float pz = p[3];
            float lx = p[0] + px * latB;
            float lz = p[2] + pz * latB;
            float rx = p[0] + px * latA;
            float rz = p[2] + pz * latA;
            float y = p[1] + lift;
            if (k > 0) {
                ghostQuad(c, pose, u, v, r, g, b, a,
                        prevLx, prevY, prevLz,
                        prevRx, prevY, prevRz,
                        rx, y, rz,
                        lx, y, lz);
            }
            prevLx = lx;
            prevLz = lz;
            prevRx = rx;
            prevRz = rz;
            prevY = y;
        }
    }

    private static void ghostQuad(VertexConsumer c, PoseStack.Pose pose, float u, float v,
                                  int r, int g, int b, int a,
                                  float x0, float y0, float z0, float x1, float y1, float z1,
                                  float x2, float y2, float z2, float x3, float y3, float z3) {
        vtx(c, pose, x0, y0, z0, u, v, r, g, b, a);
        vtx(c, pose, x1, y1, z1, u, v, r, g, b, a);
        vtx(c, pose, x2, y2, z2, u, v, r, g, b, a);
        vtx(c, pose, x3, y3, z3, u, v, r, g, b, a);
        vtx(c, pose, x3, y3, z3, u, v, r, g, b, a);
        vtx(c, pose, x2, y2, z2, u, v, r, g, b, a);
        vtx(c, pose, x1, y1, z1, u, v, r, g, b, a);
        vtx(c, pose, x0, y0, z0, u, v, r, g, b, a);
    }

    private static void vtx(VertexConsumer c, PoseStack.Pose pose, float x, float y, float z,
                            float u, float v, int r, int g, int b, int a) {
        c.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 1, 0);
    }
}
