package com.sculkcrafterthefirst.motorways;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

// Haltelinie und Zebrastreifen: zwei Klicks spannen ein Rechteck auf der Straße auf
public class AreaItem extends Item {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final AreaType type;

    public AreaItem(Properties properties, AreaType type) {
        super(properties);
        this.type = type;
    }

    public AreaType getType() {
        return type;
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
        return new InteractionResultHolder<>(handle(level, player, stack), stack);
    }

    private InteractionResult handle(Level level, Player player, ItemStack stack) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        try {
            run(level, player, stack);
        } catch (Exception e) {
            LOGGER.error("Fehler beim Setzen einer Fläche", e);
            MarkingTools.msg(player, "Fehler: " + e);
        }
        return InteractionResult.SUCCESS;
    }

    private static void setStart(ItemStack stack, BlockPos nodePos, BlockPos target, double s, double l) {
        CompoundTag t = new CompoundTag();
        t.putLong("AreaNode", nodePos.asLong());
        t.putLong("AreaTarget", target.asLong());
        t.putDouble("AreaS", s);
        t.putDouble("AreaL", l);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }

    private static void clearStart(ItemStack stack) {
        stack.remove(DataComponents.CUSTOM_DATA);
    }

    private void run(Level level, Player player, ItemStack stack) {
        String name = type == AreaType.STOP_LINE ? "Haltelinie" : "Zebrastreifen";
        if (player.isShiftKeyDown()) {
            clearStart(stack);
            MarkingTools.msg(player, name + ": Ecke gelöscht");
            return;
        }

        RoadLocator.Hit road = MarkingTools.pick(level, player);
        if (road == null) {
            return;
        }

        // Ecke auf das Raster legen und auf der Straße halten
        double snap = Config.AREA_SNAP_PIXELS.get() / (double) Config.PIXELS_PER_BLOCK.get();
        BlockPos nodePos = road.node().getBlockPos();
        BlockPos target = road.road().target;
        double roadLen = road.road().curve(nodePos).length;
        double half = road.road().width / 2.0;
        double s = Math.max(0.0, Math.min(roadLen, Math.round(road.s() / snap) * snap));
        double l = Math.max(-half, Math.min(half, Math.round(road.lat() / snap) * snap));

        // Gespeicherte erste Ecke suchen
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        RoadNodeBlockEntity.Road startRoad = null;
        if (tag.contains("AreaNode")) {
            BlockPos sp = BlockPos.of(tag.getLong("AreaNode"));
            BlockPos st = BlockPos.of(tag.getLong("AreaTarget"));
            if (level.hasChunkAt(sp) && level.getBlockEntity(sp) instanceof RoadNodeBlockEntity sn) {
                for (RoadNodeBlockEntity.Road r : sn.getRoads()) {
                    if (r.target.equals(st)) {
                        startRoad = r;
                    }
                }
            }
        }

        if (startRoad == null) {
            setStart(stack, nodePos, target, s, l);
            MarkingTools.msg(player, name + ": erste Ecke gesetzt");
            return;
        }
        if (startRoad != road.road()) {
            setStart(stack, nodePos, target, s, l);
            MarkingTools.msg(player, name + ": neue erste Ecke auf dieser Straße gesetzt");
            return;
        }

        double s0 = Math.min(tag.getDouble("AreaS"), s);
        double s1 = Math.max(tag.getDouble("AreaS"), s);
        double l0 = Math.min(tag.getDouble("AreaL"), l);
        double l1 = Math.max(tag.getDouble("AreaL"), l);
        if (s1 - s0 < snap * 0.5 || l1 - l0 < snap * 0.5) {
            MarkingTools.msg(player, "Zu klein");
            return;
        }
        road.road().areas.add(new RoadNodeBlockEntity.Area(type, s0, s1, l0, l1));
        road.node().markingsChanged();
        clearStart(stack);
        MarkingTools.msg(player, name + " gesetzt (" + String.format("%.2f", s1 - s0) + " x "
                + String.format("%.2f", l1 - l0) + " Blöcke)");
    }
}
