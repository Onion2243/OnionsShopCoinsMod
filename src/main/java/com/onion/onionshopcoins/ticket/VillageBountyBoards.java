package com.onion.onionshopcoins.ticket;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public final class VillageBountyBoards {
    private static final int SEARCH_RADIUS = 48;
    private static final int CHECKS_PER_SECOND = 4;
    private static final Map<ServerLevel, SequencedMap<Long, StructureStart>> PENDING = new WeakHashMap<>();
    private static final List<BlockPos> SEARCH_OFFSETS = searchOffsets();

    private VillageBountyBoards() {}

    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getChunk().getAllStarts().isEmpty()) {
            return;
        }

        // Wait until the chunk is fully available before looking at blocks.
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var entry : event.getChunk().getAllStarts().entrySet()) {
            StructureStart start = entry.getValue();
            if (start.isValid() && structures.getResourceKey(entry.getKey())
                    .flatMap(structures::getHolder)
                    .filter(holder -> isVillage(holder.key().location(), holder.is(StructureTags.VILLAGE))).isPresent()) {
                long key = start.getChunkPos().toLong();
                if (!PlacementData.get(level).placed.contains(key)) {
                    PENDING.computeIfAbsent(level, ignored -> new LinkedHashMap<>()).putIfAbsent(key, start);
                }
            }
        }
    }

    static boolean isVillage(ResourceLocation id, boolean taggedVillage) {
        String path = id.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        // CTOV registers separate village and outpost variants. Epic replaces vanilla villages.
        return taggedVillage || (id.getNamespace().equals("ctov") && name.startsWith("village_"))
                || (id.getNamespace().equals("minecraft") && path.startsWith("village_"));
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 20 != 0) {
            return;
        }
        var pending = PENDING.get(level);
        if (pending == null || pending.isEmpty()) {
            return;
        }
        int checks = Math.min(CHECKS_PER_SECOND, pending.size());
        for (int i = 0; i < checks; i++) {
            var next = pending.pollFirstEntry();
            StructureStart village = next.getValue();
            ChunkPos start = village.getChunkPos();
            if (!loaded(level, start.x, start.z)) {
                continue;
            }
            BlockPos center = village.getPieces().getFirst().getBoundingBox().getCenter();
            Placement result = place(level, village, center);
            if (result == Placement.PLACED) {
                PlacementData data = PlacementData.get(level);
                data.placed.add(next.getKey());
                data.setDirty();
            } else if (result == Placement.WAITING) {
                pending.put(next.getKey(), village);
            }
        }
    }

    private enum Placement { PLACED, WAITING, NO_SITE }

    private static Placement place(ServerLevel level, StructureStart village, BlockPos center) {
        List<BoundingBox> buildings = village.getPieces().stream().map(piece -> piece.getBoundingBox()).toList();
        boolean waiting = false;
        for (BlockPos offset : SEARCH_OFFSETS) {
            BlockPos horizontal = center.offset(offset);
            if (!areaLoaded(level, horizontal, 2)) {
                waiting = true;
                continue;
            }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, horizontal.getX(), horizontal.getZ());
            BlockPos base = horizontal.atY(y);
            if (level.getBlockState(base.below()).is(Blocks.SNOW)) {
                base = base.below();
            }
            Direction facing = Direction.getNearest(center.getX() - base.getX(), 0, center.getZ() - base.getZ());
            if (!facing.getAxis().isHorizontal()) {
                facing = Direction.NORTH;
            }
            if (canPlace(level, buildings, base, facing)) {
                assemble(level, base, facing);
                return Placement.PLACED;
            }
        }
        return waiting ? Placement.WAITING : Placement.NO_SITE;
    }

    private static boolean canPlace(ServerLevel level, List<BoundingBox> buildings, BlockPos base, Direction facing) {
        if (level.isOutsideBuildHeight(base.above(2))) {
            return false;
        }
        Direction side = facing.getCounterClockWise();
        for (int column = -1; column <= 1; column++) {
            BlockPos foot = base.relative(side, column);
            for (int depth = 0; depth <= 1; depth++) {
                BlockPos spot = foot.relative(facing, depth);
                BlockPos ground = spot.below();
                BlockState foundation = level.getBlockState(ground);
                if ((depth == 0 && !naturalGround(foundation))
                        || (!foundation.isFaceSturdy(level, ground, Direction.UP)
                            && !(depth == 1 && foundation.is(Blocks.DIRT_PATH)))
                        || !clear(level.getBlockState(spot)) || !clear(level.getBlockState(spot.above()))
                        || (depth == 0 && !clear(level.getBlockState(spot.above(2))))) {
                    return false;
                }
                for (BoundingBox building : buildings) {
                    // Large templates can include outdoor courtyards in their bounding boxes.
                    // Only accept outdoor ground inside those boxes, while keeping the footprint clear.
                    if (depth == 0 && (building.isInside(spot) || building.isInside(spot.above())
                            || building.isInside(spot.above(2))) && !courtyardGround(foundation)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean clear(BlockState state) {
        return state.isAir() || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.SNOW);
    }

    private static boolean naturalGround(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.SNOW_BLOCK)
                || state.is(Blocks.GRAVEL) || state.is(Blocks.STONE);
    }

    private static boolean courtyardGround(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(BlockTags.SAND)
                || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.PODZOL);
    }

    private static void assemble(ServerLevel level, BlockPos base, Direction facing) {
        BlockState board = TicketBlocks.BOUNTY_BOARD.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        for (int column = -1; column <= 1; column++) {
            BlockPos foot = base.relative(facing.getCounterClockWise(), column);
            if (column != 0) {
                level.setBlock(foot, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
            }
            level.setBlock(foot.above(), board, Block.UPDATE_ALL);
            level.setBlock(foot.above(2), board, Block.UPDATE_ALL);
        }
    }

    private static boolean areaLoaded(ServerLevel level, BlockPos center, int padding) {
        for (int x = (center.getX() - padding) >> 4; x <= (center.getX() + padding) >> 4; x++) {
            for (int z = (center.getZ() - padding) >> 4; z <= (center.getZ() + padding) >> 4; z++) {
                if (!loaded(level, x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean loaded(ServerLevel level, int x, int z) {
        return level.getChunkSource().getChunkNow(x, z) != null;
    }

    private static List<BlockPos> searchOffsets() {
        List<BlockPos> offsets = new ArrayList<>();
        for (int x = -SEARCH_RADIUS; x <= SEARCH_RADIUS; x++) {
            for (int z = -SEARCH_RADIUS; z <= SEARCH_RADIUS; z++) {
                if (x * x + z * z <= SEARCH_RADIUS * SEARCH_RADIUS) {
                    offsets.add(new BlockPos(x, 0, z));
                }
            }
        }
        offsets.sort(Comparator.comparingInt(pos -> pos.getX() * pos.getX() + pos.getZ() * pos.getZ()));
        return List.copyOf(offsets);
    }

    private static final class PlacementData extends SavedData {
        private static final Factory<PlacementData> FACTORY = new Factory<>(PlacementData::new, (tag, registries) -> {
            PlacementData data = new PlacementData();
            for (long village : tag.getLongArray("villages")) {
                data.placed.add(village);
            }
            return data;
        });

        private final Set<Long> placed = new HashSet<>();

        static PlacementData get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(FACTORY, "onionsshopcoins_village_boards");
        }

        @Override
        public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            tag.putLongArray("villages", placed.stream().mapToLong(Long::longValue).toArray());
            return tag;
        }
    }
}
