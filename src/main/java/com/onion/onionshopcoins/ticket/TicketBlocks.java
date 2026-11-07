package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.OnionsShopCoins;
import com.onion.onionshopcoins.item.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class TicketBlocks {
    // Block register for the six parts of the Kiosk Machine.
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(OnionsShopCoins.MODID);
    public static final DeferredBlock<Block> BASE = BLOCKS.registerSimpleBlock("ticket_machine_base",
            BlockBehaviour.Properties.of().strength(3));
    public static final DeferredBlock<Block> TERMINAL = BLOCKS.register("ticket_machine",
            () -> new Terminal(BlockBehaviour.Properties.of().strength(3)));

    public static final DeferredBlock<Block> CHUTE = BLOCKS.register("ticket_machine_chute",
            () -> new Chute(BlockBehaviour.Properties.of().strength(3)));

    public static final DeferredBlock<Block> BOUNTY_BOARD = BLOCKS.register("bounty_board",
            () -> new Board(BlockBehaviour.Properties.of().strength(2)
                    .sound(net.minecraft.world.level.block.SoundType.WOOD)));

    // Registers the blocks and their matching inventory items.
    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        bus.addListener(TicketBlocks::registerInputCapability);
        ModItems.ITEMS.registerSimpleBlockItem(BASE);
        ModItems.ITEMS.registerSimpleBlockItem(TERMINAL);
        ModItems.ITEMS.registerSimpleBlockItem(CHUTE);
        ModItems.ITEMS.registerSimpleBlockItem(BOUNTY_BOARD);
    }

    private static void registerInputCapability(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, entity, side) ->
                level instanceof ServerLevel server ? new BountyBoardInput(server, pos.immutable()) : null,
                BOUNTY_BOARD.get());
    }

    static boolean assembled(Level level, BlockPos pos) {
        if (!isBlock(level, pos, TERMINAL.get())) {
            return false;
        }
        Direction front = level.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING);
        BlockPos chute = outputPos(level, pos);
        return isBlock(level, chute, CHUTE.get())
                && isBlock(level, pos.above(), BASE.get())
                && isBlock(level, chute.above(), BASE.get())
                && isBlock(level, pos.below(), BASE.get())
                && isBlock(level, chute.below(), BASE.get());
    }

    static BlockPos outputPos(Level level, BlockPos terminal) {
        Direction front = level.getBlockState(terminal).getValue(BlockStateProperties.HORIZONTAL_FACING);
        return terminal.relative(front.getCounterClockWise());
    }

    private static boolean isBlock(Level level, BlockPos pos, Block block) {
        return level.isLoaded(pos) && level.getBlockState(pos).is(block);
    }

    // Finds the middle of the lower row from any of the six board faces.
    static BlockPos boardCenter(Level level, BlockPos clicked, Direction facing) {
        Direction right = facing.getCounterClockWise();
        for (int height = 0; height < 2; height++) {
            for (int column = -1; column <= 1; column++) {
                BlockPos center = clicked.below(height).relative(right, column);
                if (boardAssembled(level, center, facing)) {
                    return center;
                }
            }
        }
        return null;
    }

    static boolean boardAssembled(Level level, BlockPos center, Direction facing) {
        Direction right = facing.getCounterClockWise();
        for (int column = -1; column <= 1; column++) {
            BlockPos lower = center.relative(right, column);
            for (int height = 0; height < 2; height++) {
                BlockPos pos = lower.above(height);
                if (!isBlock(level, pos, BOUNTY_BOARD.get())
                        || level.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING) != facing) {
                    return false;
                }
            }
            BlockPos support = lower.below();
            if (column != 0 && (!level.isLoaded(support)
                    || !level.getBlockState(support).is(net.minecraft.tags.BlockTags.WOODEN_FENCES))) {
                return false;
            }
        }
        return true;
    }

    private static final class Board extends FacingBlock {
        private Board(Properties properties) {
            super(properties);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                    BlockHitResult hit) {
            if (player instanceof ServerPlayer serverPlayer) {
                Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                BlockPos center = boardCenter(level, pos, facing);
                if (center == null) {
                    player.displayClientMessage(BountyBoard.message("incomplete"), true);
                } else {
                    BountyBoard.open(serverPlayer, center, facing);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    private static final class Chute extends FacingBlock {
        private Chute(Properties properties) {
            super(properties);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                    BlockHitResult hit) {
            if (player instanceof ServerPlayer serverPlayer) {
                TicketMachine.collect(serverPlayer, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    private abstract static class FacingBlock extends Block {
        private FacingBlock(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.HORIZONTAL_FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,
                    context.getHorizontalDirection().getOpposite());
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
        }

        @Override
        protected BlockState mirror(BlockState state, Mirror mirror) {
            return rotate(state, mirror.getRotation(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
        }

    }

    private static final class Terminal extends FacingBlock {
        private Terminal(Properties properties) {
            super(properties);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                                   BlockHitResult hit) {
            if (player instanceof ServerPlayer serverPlayer) {
                if (assembled(level, pos)) {
                    TicketMachine.open(serverPlayer, pos);
                } else {
                    player.sendSystemMessage(Component.translatable("ticket.onionsshopcoins.incomplete"));
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
