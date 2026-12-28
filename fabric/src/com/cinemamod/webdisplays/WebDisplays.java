package com.cinemamod.webdisplays;

import java.net.URI;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

public final class WebDisplays implements ModInitializer {
    static final Identifier ID = Identifier.fromNamespaceAndPath("webdisplays", "screen");
    static final Block SCREEN = new ScreenBlock();
    static final Identifier PAD_ID = Identifier.fromNamespaceAndPath("webdisplays", "minepad");
    public static final Item PAD = new Item(new Item.Properties()
            .setId(ResourceKey.create(Registries.ITEM, PAD_ID)).stacksTo(1));
    static BlockEntityType<Panel> type;

    @Override public void onInitialize() {
        Registry.register(BuiltInRegistries.BLOCK, ID, SCREEN);
        var item = new BlockItem(SCREEN, new Item.Properties()
                .setId(ResourceKey.create(Registries.ITEM, ID)).useBlockDescriptionPrefix());
        Registry.register(BuiltInRegistries.ITEM, ID, item);
        Registry.register(BuiltInRegistries.ITEM, PAD_ID, PAD);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ID,
                FabricBlockEntityTypeBuilder.create(Panel::new, SCREEN).build());
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                Identifier.withDefaultNamespace("redstone_blocks"))).register(output -> {
            output.accept(item);
            output.accept(PAD);
        });

        PayloadTypeRegistry.serverboundPlay().register(Edit.TYPE, StreamCodec.composite(
                BlockPos.STREAM_CODEC, Edit::hit, Direction.STREAM_CODEC, Edit::face,
                ByteBufCodecs.stringUtf8(2048), Edit::url, Edit::new));
        ServerPlayNetworking.registerGlobalReceiver(Edit.TYPE, (edit, context) -> {
            var player = context.player();
            var level = player.level();
            if (!player.mayBuild() || player.isSpectator() || !player.isWithinBlockInteractionRange(edit.hit, 0)
                    || (!edit.url.isEmpty() && !valid(edit.url))) return;
            Wall wall = Wall.find(level, edit.hit, edit.face);
            if (wall == null || !(level.getBlockEntity(wall.origin) instanceof Panel panel)) return;
            for (int x = 0; x < wall.width; x++) {
                for (int y = 0; y < wall.height; y++) {
                    if (!level.mayInteract(player, wall.origin.relative(wall.right(), x).above(y))) return;
                }
            }
            panel.url = edit.url;
            panel.face = edit.face;
            panel.setChanged();
            var state = panel.getBlockState();
            level.sendBlockUpdated(wall.origin, state, state, Block.UPDATE_CLIENTS);
        });
    }

    static boolean valid(String url) {
        try {
            URI uri = URI.create(url);
            return url.length() <= 2048 && uri.getHost() != null && uri.getUserInfo() == null
                    && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    record Edit(BlockPos hit, Direction face, String url) implements CustomPacketPayload {
        static final Type<Edit> TYPE = new Type<>(ID);
        public Type<Edit> type() { return TYPE; }
    }

    record Wall(BlockPos origin, Direction face, int width, int height) {
        Direction right() { return face.getCounterClockWise(); }

        static Wall find(Level level, BlockPos hit, Direction face) {
            if (!face.getAxis().isHorizontal() || !screen(level, hit)) return null;
            Direction right = face.getCounterClockWise();
            BlockPos base = hit;
            int limit = 16;
            while (screen(level, base.below())) {
                if (--limit == 0) return null;
                base = base.below();
            }
            limit = 16;
            while (screen(level, base.relative(right.getOpposite()))) {
                if (--limit == 0) return null;
                base = base.relative(right.getOpposite());
            }
            int width = 0, height = 0;
            while (screen(level, base.relative(right, width))) if (++width > 16) return null;
            while (screen(level, base.above(height))) if (++height > 16) return null;
            for (int x = -1; x <= width; x++) {
                for (int y = -1; y <= height; y++) {
                    boolean inX = x >= 0 && x < width, inY = y >= 0 && y < height;
                    if ((inX || inY) && screen(level, base.relative(right, x).above(y)) != (inX && inY)) return null;
                }
            }
            return new Wall(base, face, width, height);
        }

        private static boolean screen(Level level, BlockPos pos) {
            return level.hasChunkAt(pos) && level.getBlockState(pos).is(SCREEN);
        }
    }

    static final class ScreenBlock extends Block implements EntityBlock {
        ScreenBlock() { super(Properties.of().strength(1.5f).setId(ResourceKey.create(Registries.BLOCK, ID))); }
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Panel(pos, state); }
    }

    static final class Panel extends BlockEntity {
        String url = "";
        Direction face = Direction.SOUTH;

        Panel(BlockPos pos, BlockState state) { super(type, pos, state); }

        @Override protected void saveAdditional(ValueOutput out) {
            super.saveAdditional(out);
            out.putString("url", url);
            out.putString("face", face.getSerializedName());
        }

        @Override protected void loadAdditional(ValueInput in) {
            super.loadAdditional(in);
            String value = in.getStringOr("url", "");
            url = valid(value) ? value : "";
            Direction dir = Direction.byName(in.getStringOr("face", "south"));
            face = dir == null || !dir.getAxis().isHorizontal() ? Direction.SOUTH : dir;
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
            return saveWithoutMetadata(registries);
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
