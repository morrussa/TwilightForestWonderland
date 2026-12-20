package dev.twilightwonderland.lake;

import dev.twilightwonderland.lake.PastRabbitNetwork.RewindCue;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PastWatchPacketTest {
    @Test
    void packedPathAndStopUseTheOriginalV2CollectionEncoding() {
        UUID target = UUID.randomUUID(), owner = UUID.randomUUID();
        var points = List.of(new Vec3(29_999_900.25, -63.75, -0.125), new Vec3(29_999_901.5, -64, 2));
        for (int count : new int[]{0, points.size()}) {
            FriendlyByteBuf legacy = new FriendlyByteBuf(Unpooled.buffer());
            FriendlyByteBuf packed = new FriendlyByteBuf(Unpooled.buffer());
            try {
                legacy.writeVarInt(256);
                legacy.writeUUID(target);
                legacy.writeUUID(owner);
                legacy.writeCollection(points.subList(0, count), (buf, p) -> {
                    buf.writeDouble(p.x);
                    buf.writeDouble(p.y);
                    buf.writeDouble(p.z);
                });
                legacy.markReaderIndex();
                var cue = RewindCue.decode(legacy);
                assertEquals(0, legacy.readableBytes());
                assertEquals(count * 3, cue.path().length);
                if (count != 0) assertArrayEquals(new double[]{29_999_900.25, -63.75, -0.125,
                        29_999_901.5, -64, 2}, cue.path());
                cue.encode(packed);
                legacy.resetReaderIndex();
                assertEquals(legacy, packed);
            } finally {
                legacy.release();
                packed.release();
            }
        }
    }

    @Test
    void rejectsOutOfWindowPointCountsBeforeAllocating() {
        for (int count : new int[]{-1, WatchTrail.TICKS + 1}) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                buf.writeVarInt(1);
                buf.writeUUID(UUID.randomUUID());
                buf.writeUUID(UUID.randomUUID());
                buf.writeVarInt(count);
                assertThrows(DecoderException.class, () -> RewindCue.decode(buf));
            } finally {
                buf.release();
            }
        }
    }
}
