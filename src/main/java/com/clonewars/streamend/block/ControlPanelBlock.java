package com.clonewars.streamend.block;

import java.util.Optional;

import javax.annotation.Nullable;

import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.blockentity.ControlPanelBlockEntity;
import com.clonewars.streamend.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The control panel: how you use a clone tank. It is two blocks tall, a console below and a monitor above that shows the stats of the clone
 * in the tank, and it works for a tank that is next to either half (any side). Right-clicking it opens the tank screen; with a filled sampler
 * or an embryo in hand it starts growing a clone. The tank itself cannot be used directly any more.
 *
 * Like a door, the two halves belong together: breaking either one removes both and drops one item (the loot table only pays out for the
 * lower half). The panel does not store a link to the tank, it looks for one next to it every time, so moving either of them just works.
 */
public class ControlPanelBlock extends Block implements EntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

    /** The monitor's glass sticks out 12/16 from the back wall; its body fills the back 13/16 of the block and is 15/16 tall. */
    private static final VoxelShape MONITOR_NORTH = Block.box(0, 0, 3, 16, 15, 16);
    private static final VoxelShape MONITOR_SOUTH = Block.box(0, 0, 0, 16, 15, 13);
    private static final VoxelShape MONITOR_EAST = Block.box(0, 0, 0, 13, 15, 16);
    private static final VoxelShape MONITOR_WEST = Block.box(3, 0, 0, 16, 15, 16);

    public ControlPanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) {
            return Shapes.block();
        }
        return switch (state.getValue(FACING)) {
            case SOUTH -> MONITOR_SOUTH;
            case EAST -> MONITOR_EAST;
            case WEST -> MONITOR_WEST;
            default -> MONITOR_NORTH;
        };
    }

    // ---- placing and breaking (the two halves live and die together) ----

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(context)) {
            return null;
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(HALF, DoubleBlockHalf.LOWER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    /** If the other half is gone, this one goes too (and the lower half drops the item, exactly like a door). */
    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level, BlockPos pos,
                                  BlockPos neighborPos) {
        DoubleBlockHalf half = state.getValue(HALF);
        if (direction.getAxis() == Direction.Axis.Y && (half == DoubleBlockHalf.LOWER) == (direction == Direction.UP)) {
            boolean intact = neighborState.is(this) && neighborState.getValue(HALF) != half;
            return intact ? state : Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    /** In creative, breaking the monitor must not also drop the item from the console below it. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockPos below = pos.below();
            BlockState belowState = level.getBlockState(below);
            if (belowState.is(this) && belowState.getValue(HALF) == DoubleBlockHalf.LOWER) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
                level.levelEvent(player, 2001, below, Block.getId(belowState));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    // ---- the monitor has a block entity so that it can draw the stats ----

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? new ControlPanelBlockEntity(pos, state) : null;
    }

    // ---- finding the tank ----

    /**
     * The clone tank next to this panel, if any: looks at the four sides of both halves and takes the first tank part it finds. Works on
     * either side of the network (the monitor uses it on the client, with the tank's synced view).
     */
    public static Optional<CloneTankBlockEntity> findTank(Level level, BlockPos panelPos, BlockState panelState) {
        BlockPos lower = panelState.getValue(HALF) == DoubleBlockHalf.LOWER ? panelPos : panelPos.below();
        for (BlockPos row : new BlockPos[] {lower, lower.above()}) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos neighbour = row.relative(side);
                BlockState neighbourState = level.getBlockState(neighbour);
                if (neighbourState.is(ModBlocks.CLONE_TANK.get())) {
                    BlockPos master = CloneTankBlock.masterPos(neighbour, neighbourState);
                    if (level.getBlockEntity(master) instanceof CloneTankBlockEntity tank) {
                        return Optional.of(tank);
                    }
                }
            }
        }
        return Optional.empty();
    }

    // ---- using it ----

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!CloneTankBlock.isInsertable(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
            Optional<CloneTankBlockEntity> tank = findTank(level, pos, state);
            if (tank.isEmpty()) {
                serverPlayer.displayClientMessage(Component.translatable("message.clonewars.panel.no_tank"), true);
            } else {
                CloneTankBlock.insertFromHand(serverLevel, serverPlayer, tank.get(), stack);
            }
        }
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            Optional<CloneTankBlockEntity> tank = findTank(level, pos, state);
            if (tank.isEmpty()) {
                serverPlayer.displayClientMessage(Component.translatable("message.clonewars.panel.no_tank"), true);
            } else {
                CloneTankBlock.openMenu(serverPlayer, tank.get());
            }
        }
        return InteractionResult.CONSUME;
    }
}
