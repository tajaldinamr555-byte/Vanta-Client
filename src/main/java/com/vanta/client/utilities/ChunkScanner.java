package com.vanta.client.utilities;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Scans loaded chunks for matching blocks a few at a time so a large radius never stalls a tick. */
public final class ChunkScanner {
    private static final int LIMIT = 2000;
    private final ArrayDeque<ChunkPos> queue = new ArrayDeque<>();
    private List<BlockPos> building = new ArrayList<>();
    private List<BlockPos> results = List.of();
    private int cooldown;

    public List<BlockPos> results() { return results; }

    public void clear() {
        queue.clear();
        building = new ArrayList<>();
        results = List.of();
        cooldown = 0;
    }

    public void tick(int radius, Predicate<BlockState> match) {
        Minecraft mc = Minecraft.getInstance();
        if (queue.isEmpty()) {
            if (cooldown-- > 0) return;
            ChunkPos center = mc.player.chunkPosition();
            // Nearest rings first, so the result limit keeps the closest matches.
            for (int r = 0; r <= radius; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) == r) queue.add(new ChunkPos(center.x + dx, center.z + dz));
                    }
                }
            }
            building = new ArrayList<>();
        }
        for (int i = 0; i < 4 && !queue.isEmpty(); i++) {
            ChunkPos pos = queue.poll();
            LevelChunk chunk = mc.level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk != null) scan(chunk, match);
        }
        if (queue.isEmpty()) {
            results = building;
            cooldown = 40;
        }
    }

    private void scan(LevelChunk chunk, Predicate<BlockState> match) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection section = sections[s];
            if (section.hasOnlyAir() || !section.maybeHas(match)) continue;
            int baseY = chunk.getSectionYFromSectionIndex(s) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (building.size() >= LIMIT) return;
                        if (match.test(section.getBlockState(x, y, z))) {
                            building.add(new BlockPos(chunk.getPos().getMinBlockX() + x, baseY + y,
                                    chunk.getPos().getMinBlockZ() + z));
                        }
                    }
                }
            }
        }
    }
}
