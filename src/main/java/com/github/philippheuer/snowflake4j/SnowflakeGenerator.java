package com.github.philippheuer.snowflake4j;

import com.github.philippheuer.snowflake4j.util.NodeIdGenerator;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.Optional;

/**
 * Snowflake ID Generator
 */
@ToString
public class SnowflakeGenerator {

    @Setter
    @Getter
    private static volatile SnowflakeGenerator instance = SnowflakeGenerator.builder().epochOffset(1601510400000L).build();

    private final int nodeId;

    private final long epochOffset;

    private Instant lastTimestamp;

    private Integer sequence;

    @Builder
    public SnowflakeGenerator(@Nullable Integer nodeId, @Nullable Long epochOffset) {
        if (nodeId != null && nodeId < 0) {
            throw new IllegalArgumentException("NodeID must not be negative");
        }
        this.nodeId = Optional.ofNullable(nodeId).orElseGet(() -> Math.floorMod(NodeIdGenerator.getNodeId().hashCode(), Snowflake.NODEID_BITFIELD.getMaxValue() + 1));
        this.epochOffset = Optional.ofNullable(epochOffset).orElse(420070400000L);
        lastTimestamp = Instant.ofEpochMilli(System.currentTimeMillis() - 1000);
        sequence = 0;
    }

    public synchronized Snowflake nextSnowflake() {
        Instant timestamp = Instant.ofEpochMilli(System.currentTimeMillis());

        // verify that the clock wasn't running backwards
        if (timestamp.isBefore(lastTimestamp)) {
            throw new IllegalStateException("The System Clock is running backwards! [Current Timestamp:" + timestamp + "/Last Timestamp:" + lastTimestamp + "]");
        }

        if (timestamp.equals(lastTimestamp)) {
            // 2+ executions in the current millisecond / increase sequence by one
            sequence = (sequence + 1) & Snowflake.SEQUENCE_BITFIELD.getMaxValue();
            if (sequence == 0) {
                // Sequence Exhausted, wait till next millisecond.
                timestamp = waitNextMillis(timestamp);
            }
        } else {
            // next millisecond / reset sequence to zero
            sequence = 0;
        }

        lastTimestamp = timestamp;

        return Snowflake.builder().epochOffset(epochOffset).timestamp(timestamp).nodeId(nodeId).sequenceId(sequence).build();
    }

    /**
     * Helper method in case the block for the current millisecond is exhausted
     *
     * @param currentTimestamp Current Timestamp
     * @return timestamp
     */
    private Instant waitNextMillis(Instant currentTimestamp) {
        while (currentTimestamp.equals(lastTimestamp)) {
            currentTimestamp = Instant.ofEpochMilli(System.currentTimeMillis());
        }

        return currentTimestamp;
    }

}
