package dev.twilightwonderland.isolation;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

class IsolationStorageJobsTest {
    @Test void nextBatchWaitsForEveryOperationInTheCurrentBatch() {
        List<CompletableFuture<Void>> submitted = new ArrayList<>();
        var completion = IsolationStorageJobs.batches(IntStream.range(0, 40).boxed().toList(), value -> {
            var future = new CompletableFuture<Void>(); submitted.add(future); return future;
        });
        assertEquals(16, submitted.size());
        for (int i = 0; i < 15; i++) submitted.get(i).complete(null);
        assertEquals(16, submitted.size());
        submitted.get(15).complete(null);
        assertEquals(32, submitted.size());
        for (int i = 16; i < 32; i++) submitted.get(i).complete(null);
        assertEquals(40, submitted.size());
        assertFalse(completion.isDone());
        for (int i = 32; i < 40; i++) submitted.get(i).complete(null);
        assertDoesNotThrow(completion::join);
    }
    @Test void failedBatchDoesNotStartLaterDestructiveWork() {
        List<CompletableFuture<Void>> submitted = new ArrayList<>();
        var completion = IsolationStorageJobs.batches(IntStream.range(0, 40).boxed().toList(), value -> {
            var future = new CompletableFuture<Void>(); submitted.add(future); return future;
        });
        submitted.get(0).completeExceptionally(new IllegalStateException("storage failure"));
        for (int i = 1; i < 16; i++) submitted.get(i).complete(null);
        assertTrue(completion.isCompletedExceptionally());
        assertEquals(16, submitted.size());
    }
}
