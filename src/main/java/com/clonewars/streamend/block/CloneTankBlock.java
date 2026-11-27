package com.clonewars.streamend.block;

import javax.annotation.Nullable;

import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.clone.CloneTemplate;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.clone.storage.StorageResult;
import com.clonewars.streamend.item.CloneEmbryoItem;
import com.clonewars.streamend.item.GeneticSamplerItem;
import com.clonewars.streamend.registry.ModDataComponents;
import com.clonewars.streamend.menu.CloneTankMenu;
import com.clonewars.streamend.registry.ModBlockEntities;
import com.clonewars.streamend.registry.ModItems;
import com.clonewars.streamend.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The clone tank is a 2 x 3 x 2 multiblock (2 wide, 3 tall, 2 deep), about 2.85 blocks tall.
 * Every block stores its own cell coordinates (px, py, pz) inside the structure. The cell
 * (0,0,0) is the master: it is the block the player places, it owns the loot drop, and in
 * Stage 3 it will own the block entity. The tank extends +X, +Y and +Z from the placed block.
 * Breaking any part removes the whole tank and drops exactly one item.
 */
public class CloneTankBlock extends Block implements EntityBlock {
    public static final int SIZE_X = 2;
    public static final int SIZE_Y = 3;
    public static final int SIZE_Z = 2;

    public static final IntegerProperty PX = IntegerProperty.create("px", 0, SIZE_X - 1);
    public static final IntegerProperty PY = IntegerProperty.create("py", 0, SIZE_Y - 1);
    public static final IntegerProperty PZ = IntegerProperty.create("pz", 0, SIZE_Z - 1);

    /** The top layer only reaches 45.6 / 16 = 2.85 blocks, i.e. 13.6 pixels into the third block. */
    private static final VoxelShape TOP_LAYER_SHAPE = Block.box(0, 0, 0, 16, 13.6, 16);

    public CloneTankBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PX, 0).setValue(PY, 0).setValue(PZ, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PX, PY, PZ);
    }

    public static boolean isMaster(BlockState state) {
        return state.getValue(PX) == 0 && state.getValue(PY) == 0 && state.getValue(PZ) == 0;
    }

    /** Position of the master block, given any part of the tank. */
    public static BlockPos masterPos(BlockPos pos, BlockState state) {
        return pos.offset(-state.getValue(PX), -state.getValue(PY), -state.getValue(PZ));
    }

    private static boolean inStructure(int x, int y, int z) {
        return x >= 0 && x < SIZE_X && y >= 0 && y < SIZE_Y && z >= 0 && z < SIZE_Z;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(PY) == SIZE_Y - 1 ? TOP_LAYER_SHAPE : Shapes.block();
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos origin = context.getClickedPos();
        Level level = context.getLevel();
        if (origin.getY() + SIZE_Y > level.getMaxBuildHeight()) {
            return null;
        }
        for (int x = 0; x < SIZE_X; x++) {
            for (int y = 0; y < SIZE_Y; y++) {
                for (int z = 0; z < SIZE_Z; z++) {
                    if ((x | y | z) != 0 && !level.getBlockState(origin.offset(x, y, z)).canBeReplaced(context)) {
                        return null;
                    }
                }
            }
        }
        return defaultBlockState();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (!level.isClientSide && placer instanceof Player player && level.getBlockEntity(pos) instanceof CloneTankBlockEntity tank) {
            tank.setOwner(player.getUUID());
        }
        for (int x = 0; x < SIZE_X; x++) {
            for (int y = 0; y < SIZE_Y; y++) {
                for (int z = 0; z < SIZE_Z; z++) {
                    if ((x | y | z) != 0) {
                        level.setBlock(pos.offset(x, y, z),
                                defaultBlockState().setValue(PX, x).setValue(PY, y).setValue(PZ, z),
                                Block.UPDATE_ALL);
                    }
                }
            }
        }
    }

    /** If any neighbouring cell of the structure is missing or wrong, this part (and so the whole tank) collapses. */
    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        int nx = state.getValue(PX) + direction.getStepX();
        int ny = state.getValue(PY) + direction.getStepY();
        int nz = state.getValue(PZ) + direction.getStepZ();
        if (inStructure(nx, ny, nz)) {
            boolean intact = neighborState.is(this)
                    && neighborState.getValue(PX) == nx
                    && neighborState.getValue(PY) == ny
                    && neighborState.getValue(PZ) == nz;
            return intact ? state : Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        // Only the master cell has a drop in its loot table. Breaking another cell in survival drops from the master.
        if (!level.isClientSide && !player.isCreative() && !isMaster(state)) {
            BlockPos master = masterPos(pos, state);
            BlockState masterState = level.getBlockState(master);
            if (masterState.is(this) && isMaster(masterState) && player.hasCorrectToolForDrops(masterState)) {
                Block.dropResources(masterState, level, master, null, player, player.getMainHandItem());
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    // ---- block entity (master cell only) ----

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isMaster(state) ? new CloneTankBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != ModBlockEntities.CLONE_TANK.get()) {
            return null;
        }
        return (l, p, s, be) -> CloneTankBlockEntity.serverTick(l, p, s, (CloneTankBlockEntity) be);
    }

    /** Whether this item starts a clone when used on a tank: a filled Genetic Sampler or a Clone Embryo. */
    public static boolean isInsertable(ItemStack stack) {
        return (stack.getItem() instanceof GeneticSamplerItem && stack.has(ModDataComponents.CLONE_TEMPLATE.get()))
                || stack.getItem() instanceof CloneEmbryoItem;
    }

    /** Starts growing a clone from the sample or embryo in hand. Called by the control panel; the sample is used up only once the clone exists. */
    public static void insertFromHand(ServerLevel level, ServerPlayer player, CloneTankBlockEntity tank, ItemStack stack) {
        boolean sampler = stack.getItem() instanceof GeneticSamplerItem;
        if (!tank.checkAccess(player)) {
            return;
        }
        tank.claimIfUnowned(player);
        CloneTemplate template = sampler ? stack.get(ModDataComponents.CLONE_TEMPLATE.get()) : CloneEmbryoItem.template(stack);
        StorageResult result = CloneStorage.insertEmbryo(level, tank, player, template);
        if (result.ok() && !player.getAbilities().instabuild) {
            if (sampler) {
                stack.remove(ModDataComponents.CLONE_TEMPLATE.get());
            } else {
                stack.shrink(1);
            }
        }
        player.displayClientMessage(Component.translatable(result.ok()
                ? (sampler ? "message.clonewars.tank.sample_inserted" : "message.clonewars.tank.embryo_inserted")
                : result.translationKey()), true);
    }

    /** Opens the tank screen for its owner (a tank placed by a command is claimed by the first player to use it). Called by the control panel. */
    public static void openMenu(ServerPlayer player, CloneTankBlockEntity tank) {
        if (!tank.checkAccess(player)) {
            return;
        }
        tank.claimIfUnowned(player);
        BlockPos master = tank.getBlockPos();
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new CloneTankMenu(id, inventory, tank),
                Component.translatable("block.clonewars.clone_tank")), buf -> buf.writeBlockPos(master));
    }

    /** The tank cannot be used directly: all of it goes through a control panel placed next to it. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.displayClientMessage(Component.translatable("message.clonewars.tank.needs_panel"), true);
        }
        return InteractionResult.CONSUME;
    }

    /** The tank is going away (broken, replaced, or collapsed): apply the destroyed-tank rules before its block entity is removed. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && isMaster(state) && level instanceof ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof CloneTankBlockEntity tank) {
            tank.onDestroyed(serverLevel);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    // ---- integrity ----

    public enum Integrity { INTACT, BROKEN, UNKNOWN }

    /**
     * Checks that all 12 cells of the tank at {@code master} are there. Block changes that skip neighbour updates (such as
     * /fill, WorldEdit or another mod) can leave half a tank standing; the tank checks itself with this. UNKNOWN means part
     * of it is in an unloaded chunk, so nothing can be concluded.
     */
    public static Integrity integrity(Level level, BlockPos master) {
        for (int x = 0; x < SIZE_X; x++) {
            for (int y = 0; y < SIZE_Y; y++) {
                for (int z = 0; z < SIZE_Z; z++) {
                    if (!level.isLoaded(master.offset(x, y, z))) {
                        return Integrity.UNKNOWN;
                    }
                }
            }
        }
        for (int x = 0; x < SIZE_X; x++) {
            for (int y = 0; y < SIZE_Y; y++) {
                for (int z = 0; z < SIZE_Z; z++) {
                    BlockState cell = level.getBlockState(master.offset(x, y, z));
                    if (!cell.is(ModBlocks.CLONE_TANK.get()) || cell.getValue(PX) != x || cell.getValue(PY) != y || cell.getValue(PZ) != z) {
                        return Integrity.BROKEN;
                    }
                }
            }
        }
        return Integrity.INTACT;
    }

    /**
     * Takes a damaged tank apart without losing anything: the master goes first, so the destroyed-tank rules release or keep the
     * clone and return an embryo, then any parts left over are removed, and the tank item is dropped.
     */
    public static void collapse(ServerLevel level, BlockPos master) {
        if (level.getBlockState(master).is(ModBlocks.CLONE_TANK.get())) {
            level.removeBlock(master, false);
        }
        for (int x = 0; x < SIZE_X; x++) {
            for (int y = 0; y < SIZE_Y; y++) {
                for (int z = 0; z < SIZE_Z; z++) {
                    BlockPos part = master.offset(x, y, z);
                    if (level.isLoaded(part) && level.getBlockState(part).is(ModBlocks.CLONE_TANK.get())) {
                        level.removeBlock(part, false);
                    }
                }
            }
        }
        Block.popResource(level, master, new ItemStack(ModItems.CLONE_TANK.get()));
    }
}
