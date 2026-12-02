package com.sculkcrafterthefirst.motorways;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

// Bordstein: zwei Klicks wie bei den Randlinien; das Material kommt vom Block in der Nebenhand
public class CurbItem extends Item {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DEFAULT_MATERIAL = "minecraft:stone";

    public CurbItem(Properties properties) {
        super(properties);
    }

    // Seitenmodus: 0 = beide Seiten, 1 = nur links, 2 = nur rechts (aus Sicht der Zeichenrichtung)
    private static int getSide(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt("Side");
    }

    private static String sideName(int side) {
        if (side == 1) {
            return "nur links";
        }
        if (side == 2) {
            return "nur rechts";
        }
        return "beide Seiten";
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip,
                                TooltipFlag flag) {
        tooltip.add(Component.literal("Seite: " + sideName(getSide(stack))));
        tooltip.add(Component.literal("Material: voller Block in der Nebenhand (sonst Stein)"));
        tooltip.add(Component.literal("In den Himmel schauen + Rechtsklick: Seite wechseln"));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        return handle(context.getLevel(), player, context.getItemInHand());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        // Zielt man auf keine Straße, wechselt der Rechtsklick die Seite
        if (!roadInReach(level, player)) {
            int side = (getSide(stack) + 1) % 3;
            CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            tag.putInt("Side", side);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            MarkingTools.msg(player, "Seite: " + sideName(side));
            return InteractionResultHolder.sidedSuccess(stack, false);
        }
        return new InteractionResultHolder<>(handle(level, player, stack), stack);
    }

    private static boolean roadInReach(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(6.0));
        BlockHitResult hit = level.clip(new ClipContext(eye, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() != HitResult.Type.MISS && RoadLocator.find(level, hit.getLocation()) != null;
    }

    private InteractionResult handle(Level level, Player player, ItemStack stack) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        try {
            run(level, player, stack);
        } catch (Exception e) {
            LOGGER.error("Fehler beim Setzen eines Bordsteins", e);
            MarkingTools.msg(player, "Fehler: " + e);
        }
        return InteractionResult.SUCCESS;
    }

    private static void setStart(ItemStack stack, BlockPos nodePos, BlockPos target, double s) {
        CompoundTag t = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        t.putLong("CurbNode", nodePos.asLong());
        t.putLong("CurbTarget", target.asLong());
        t.putDouble("CurbS", s);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    // Löscht nur den gemerkten Anfang, der Seitenmodus bleibt erhalten
    private static void clearStart(ItemStack stack) {
        CompoundTag t = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        t.remove("CurbNode");
        t.remove("CurbTarget");
        t.remove("CurbS");
        if (t.isEmpty()) {
            stack.remove(DataComponents.CUSTOM_DATA);
        } else {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        }
    }

    // Material aus dem Block in der Nebenhand (nur volle Blöcke ohne Block-Entity), sonst null
    private static String offhandMaterial(Player player) {
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof BlockItem bi) {
            BlockState st = bi.getBlock().defaultBlockState();
            boolean full = Block.isShapeFullBlock(st.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
            if (full && !st.hasBlockEntity() && !(bi.getBlock() instanceof RoadSegmentBlock)) {
                return BuiltInRegistries.BLOCK.getKey(bi.getBlock()).toString();
            }
        }
        return null;
    }

    private void run(Level level, Player player, ItemStack stack) {
        if (player.isShiftKeyDown()) {
            clearStart(stack);
            MarkingTools.msg(player, "Bordstein-Anfang gelöscht");
            return;
        }

        RoadLocator.Hit road = MarkingTools.pick(level, player);
        if (road == null) {
            return;
        }

        double ppb = Config.PIXELS_PER_BLOCK.get();
        BlockPos nodePos = road.node().getBlockPos();
        BlockPos target = road.road().target;
        double roadLen = road.road().curve(nodePos).length;
        double s = Math.max(0.0, Math.min(roadLen, Math.round(road.s() * ppb) / ppb));

        // Gespeicherten Anfang suchen
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        RoadNodeBlockEntity startNode = null;
        RoadNodeBlockEntity.Road startRoad = null;
        if (tag.contains("CurbNode")) {
            BlockPos sp = BlockPos.of(tag.getLong("CurbNode"));
            BlockPos st = BlockPos.of(tag.getLong("CurbTarget"));
            if (level.hasChunkAt(sp) && level.getBlockEntity(sp) instanceof RoadNodeBlockEntity sn) {
                for (RoadNodeBlockEntity.Road r : sn.getRoads()) {
                    if (r.target.equals(st)) {
                        startNode = sn;
                        startRoad = r;
                    }
                }
            }
        }

        String offhand = offhandMaterial(player);

        // Material eines bestehenden Bordsteins ändern (kein Anfang gesetzt, anderer Block in der Nebenhand)
        if (startRoad == null && offhand != null) {
            int hitSide = road.lat() >= 0 ? 1 : -1;
            List<RoadNodeBlockEntity.Curb> curbs = road.road().curbs;
            for (int i = 0; i < curbs.size(); i++) {
                RoadNodeBlockEntity.Curb cb = curbs.get(i);
                if (cb.side == hitSide && road.s() >= cb.s0 && road.s() <= cb.s1
                        && !cb.material.equals(offhand)) {
                    curbs.set(i, new RoadNodeBlockEntity.Curb(cb.s0, cb.s1, cb.side, offhand));
                    road.node().markingsChanged();
                    MarkingTools.msg(player, "Bordstein-Material geändert: " + offhand);
                    return;
                }
            }
        }

        String material = offhand != null ? offhand : DEFAULT_MATERIAL;
        if (startRoad == null) {
            setStart(stack, nodePos, target, s);
            MarkingTools.msg(player, "Bordstein-Anfang gesetzt (" + material + ")");
            return;
        }
        double s0 = tag.getDouble("CurbS");

        int mode = tag.getInt("Side");
        int[] travelSides = mode == 1 ? new int[] { -1 } : mode == 2 ? new int[] { 1 } : new int[] { 1, -1 };
        String info = " (" + sideName(mode) + ", " + material + ")";

        // Ende auf derselben Straße
        if (startRoad == road.road()) {
            double a = Math.min(s0, s);
            double b = Math.max(s0, s);
            if (b - a < 1.0 / ppb) {
                MarkingTools.msg(player, "Zu kurz");
                return;
            }
            boolean backwards = s < s0;
            for (int ts : travelSides) {
                int roadSide = backwards ? -ts : ts;
                MarkingTools.addCurb(road.road().curbs,
                        new RoadNodeBlockEntity.Curb(a, b, roadSide, material));
            }
            road.node().markingsChanged();
            clearStart(stack);
            MarkingTools.msg(player, "Bordstein gesetzt" + info);
            return;
        }

        // Ende auf einer anderen Straße: Weg über verbundene Stücke suchen
        RoadGraph.Route route = RoadGraph.find(level, startNode, startRoad, s0, road.node(), road.road(), s);
        if (route == null) {
            setStart(stack, nodePos, target, s);
            MarkingTools.msg(player, "Nicht verbunden - neuer Bordstein-Anfang gesetzt");
            return;
        }
        int count = 0;
        for (int ts : travelSides) {
            for (RoadGraph.Piece p : RoadGraph.pieces(route, startNode, startRoad, s0,
                    road.node(), road.road(), s, ts)) {
                if (p.s1() - p.s0() < 1e-6) {
                    continue;
                }
                int roadSide = p.lat() >= 0 ? 1 : -1;
                MarkingTools.addCurb(p.road().curbs,
                        new RoadNodeBlockEntity.Curb(p.s0(), p.s1(), roadSide, material));
                p.node().markingsChanged();
                count++;
            }
        }
        clearStart(stack);
        MarkingTools.msg(player, "Bordstein gesetzt" + info + " über " + (route.legs().size() + 2)
                + " Straßenstücke");
    }
}
