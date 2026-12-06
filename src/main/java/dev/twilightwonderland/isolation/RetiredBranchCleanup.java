package dev.twilightwonderland.isolation;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** No live world state on the worker; only already-closed, unreferenced UUID directories are admitted. */
public final class RetiredBranchCleanup implements AutoCloseable {
    private final Path base;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "wonderland-retired-storage"); thread.setDaemon(true); return thread;
    });
    private final Set<UUID> queued = new HashSet<>();
    private CompletableFuture<Void> tail = CompletableFuture.completedFuture(null);
    public RetiredBranchCleanup(Path base) { this.base = base.toAbsolutePath().normalize(); }
    public void enqueue(UUID id) {
        if (!queued.add(id)) return;
        Path target = base.resolve(id.toString()).normalize();
        if (!Objects.equals(target.getParent(), base)) throw new IllegalArgumentException("Invalid branch cleanup");
        tail = tail.handle((ignored, error) -> null).thenRunAsync(() -> {
            try {
                if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return;
                // Do not follow symlinks/junctions into another world or directory.
                Files.walkFileTree(target, new SimpleFileVisitor<>() {
                    @Override public FileVisitResult preVisitDirectory(Path dir, java.nio.file.attribute.BasicFileAttributes attrs) throws IOException {
                        if (!dir.toAbsolutePath().normalize().startsWith(target) || Files.isSymbolicLink(dir))
                            throw new IOException("Unexpected cleanup directory");
                        return FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) throws IOException {
                        Files.delete(file); return FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult postVisitDirectory(Path dir, IOException failure) throws IOException {
                        if (failure != null) throw failure;
                        Files.delete(dir); return FileVisitResult.CONTINUE;
                    }
                });
            } catch (IOException e) { throw new CompletionException(e); }
        }, worker);
        tail.exceptionally(error -> {
            com.mojang.logging.LogUtils.getLogger().warn("Closed branch cleanup deferred for {}", id, error); return null;
        });
    }
    public void await() { tail.handle((ignored, error) -> null).join(); }
    @Override public void close() { await(); worker.shutdown(); }
}
