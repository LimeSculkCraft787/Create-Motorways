package com.sculkcrafterthefirst.motorways;

import com.mojang.logging.LogUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

public class RoadBumpItem extends Item {
    private static final Logger LOGGER = LogUtils.getLogger();

    public RoadBumpItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        return place(context.getLevel(), player);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        return new InteractionResultHolder<>(place(level, player), stack);
    }

    private InteractionResult place(Level level, Player player) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        try {
            RoadLocator.Hit hit = MarkingTools.pick(level, player);
            if (hit == null) {
                return InteractionResult.SUCCESS;
            }
            double halfLength = Config.ROAD_BUMP_LENGTH.get() / 2.0;
            double s = hit.s();
            double roadLength = hit.road().curve(hit.node().getBlockPos()).length;
            if (s < halfLength || s > roadLength - halfLength) {
                MarkingTools.msg(player, "Temposchweller braucht Abstand zum Straßenende");
                return InteractionResult.SUCCESS;
            }
            if (MarkingTools.addRoadBump(hit.road().bumps, s)) {
                hit.node().markingsChanged();
                MarkingTools.msg(player, "Temposchweller gesetzt");
            } else {
                MarkingTools.msg(player, "Hier liegt bereits ein Temposchweller");
            }
        } catch (Exception e) {
            LOGGER.error("Fehler beim Setzen eines Temposchwellers", e);
            MarkingTools.msg(player, "Fehler beim Setzen des Temposchwellers: " + e.getMessage());
        }
        return InteractionResult.SUCCESS;
    }
}
