package com.github.philippheuer.snowflake4j;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

class SnowflakeTest {

    @Test
    @DisplayName("Tests all Snowflake parser and render methods")
    void snowflakeParser() {
        Snowflake snowflake = Snowflake.fromSnowflake(1420070400000L, 143000477531897856L);

        assertEquals(Instant.ofEpochMilli(1454164370664L), snowflake.getTimestamp());
        assertEquals(1420070400000L, snowflake.getEpochOffset());
        assertEquals(0, snowflake.getNodeId());
        assertEquals(0, snowflake.getSequenceId());
        assertEquals(143000477531897856L, snowflake.getId());
    }

    @Test
    @DisplayName("Decodes Discord snowflakes")
    void snowflakeDiscord() {
        // example from the discord api docs: worker 1, process 0, increment 7
        long discordEpoch = 1420070400000L;
        Snowflake snowflake = Snowflake.fromSnowflake(discordEpoch, 175928847299117063L);

        assertEquals(Instant.parse("2016-04-30T11:18:25.796Z"), snowflake.getTimestamp());
        assertEquals(1, snowflake.getNodeId() >> 5); // internal worker id
        assertEquals(0, snowflake.getNodeId() & 0x1F); // internal process id
        assertEquals(32, snowflake.getNodeId());
        assertEquals(7, snowflake.getSequenceId());
        assertEquals(175928847299117063L, snowflake.getId());
    }

    @Test
    @DisplayName("Tests the Snowflake generator")
    void snowflakeGenerator() {
        long offset = Instant.now().toEpochMilli();
        SnowflakeGenerator.setInstance(SnowflakeGenerator.builder().epochOffset(offset).nodeId(1023).build());
        Snowflake snowflake = SnowflakeGenerator.getInstance().nextSnowflake();

        assertEquals(offset, snowflake.getEpochOffset());
        assertEquals(1023, snowflake.getNodeId());
        assertEquals(0, snowflake.getSequenceId());
    }

    @Test
    @DisplayName("Generates unique, increasing ids within the same millisecond")
    void snowflakeGeneratorBurst() {
        long offset = 1601510400000L;
        SnowflakeGenerator generator = SnowflakeGenerator.builder().epochOffset(offset).nodeId(42).build();
        Set<Long> ids = new HashSet<>();
        long previous = -1;
        for (int i = 0; i < 20_000; i++) {
            Snowflake snowflake = generator.nextSnowflake();
            assertTrue(snowflake.getId() > previous);
            assertTrue(ids.add(snowflake.getId()));
            previous = snowflake.getId();

            // round trip
            Snowflake parsed = Snowflake.fromSnowflake(offset, snowflake.getId());
            assertEquals(snowflake.getTimestamp(), parsed.getTimestamp());
            assertEquals(42, parsed.getNodeId());
            assertEquals(snowflake.getSequenceId(), parsed.getSequenceId());
        }
    }

    @Test
    @DisplayName("Snowflakes are equal by epoch offset and id")
    void snowflakeEquality() {
        Snowflake a = Snowflake.fromSnowflake(1420070400000L, 143000477531897856L);
        Snowflake b = Snowflake.fromSnowflake(1420070400000L, 143000477531897856L);
        Snowflake otherEpoch = Snowflake.fromSnowflake(1601510400000L, 143000477531897856L);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, otherEpoch);
    }

    @Test
    @DisplayName("Default node id is within range")
    void snowflakeGeneratorDefaultNodeId() {
        Snowflake snowflake = SnowflakeGenerator.builder().epochOffset(1601510400000L).build().nextSnowflake();
        assertTrue(snowflake.getNodeId() >= 0 && snowflake.getNodeId() <= 1023);
    }

    @Test
    @DisplayName("Truncates oversized node ids and rejects invalid ids")
    void snowflakeValidation() {
        assertEquals(1023, Snowflake.NODEID_BITFIELD.getMaxValue());
        assertEquals(4095, Snowflake.SEQUENCE_BITFIELD.getMaxValue());
        assertEquals(0x1FFFFFFFFFFL, Snowflake.EPOCH_BITFIELD.getMaxLongValue());
        assertThrows(ArithmeticException.class, Snowflake.EPOCH_BITFIELD::getMaxValue);
        assertEquals(0, Snowflake.builder().timestamp(Instant.now()).nodeId(1024).build().getNodeId());
        assertEquals(5, Snowflake.builder().timestamp(Instant.now()).nodeId(1029).build().getNodeId());
        assertThrows(IllegalArgumentException.class, () -> Snowflake.builder().timestamp(Instant.now()).nodeId(-1).build());
        assertThrows(IllegalArgumentException.class, () -> Snowflake.builder().timestamp(Instant.now()).sequenceId(4096).build());
        assertThrows(IllegalArgumentException.class, () -> SnowflakeGenerator.builder().nodeId(-1).build());
        assertThrows(IllegalArgumentException.class, () -> Snowflake.fromSnowflake(0L, -1L));
    }

    @Test
    @DisplayName("Rejects timestamps outside the 41-bit range after the epoch offset")
    void snowflakeTimestampRange() {
        long offset = 1420070400000L;
        long max = Snowflake.EPOCH_BITFIELD.getMaxLongValue();

        assertEquals(0, Snowflake.builder().epochOffset(offset).timestamp(Instant.ofEpochMilli(offset)).build().getId() >> 22);
        assertEquals(max, Snowflake.builder().epochOffset(offset).timestamp(Instant.ofEpochMilli(offset + max)).build().getId() >> 22);
        assertThrows(IllegalArgumentException.class, () -> Snowflake.builder().epochOffset(offset).timestamp(Instant.ofEpochMilli(offset - 1)).build());
        assertThrows(IllegalArgumentException.class, () -> Snowflake.builder().epochOffset(offset).timestamp(Instant.ofEpochMilli(offset + max + 1)).build());
    }

}
