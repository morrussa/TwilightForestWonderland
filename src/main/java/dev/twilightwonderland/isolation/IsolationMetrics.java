package dev.twilightwonderland.isolation;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Bounded server-thread samples. Sorting and formatting happen only on an administrator's request. */
public final class IsolationMetrics {
    private static final int WINDOW = 512;
    private final Map<String, Samples> stages = new LinkedHashMap<>();
    private final Map<String, Long> counters = new LinkedHashMap<>();

    public record Summary(int samples, double meanMs, double p95Ms, double p99Ms, double maxMs) {}
    private static final class Samples {
        final long[] values = new long[WINDOW];
        int count, cursor;
        void add(long nanos) {
            values[cursor] = Math.max(0, nanos);
            cursor = (cursor + 1) % WINDOW;
            count = Math.min(count + 1, WINDOW);
        }
        Summary summary() {
            if (count == 0) return new Summary(0, 0, 0, 0, 0);
            long[] sorted = Arrays.copyOf(values, count);
            Arrays.sort(sorted);
            double mean = Arrays.stream(sorted).average().orElse(0) / 1_000_000;
            return new Summary(count, mean, sorted[(int) Math.ceil(count * .95) - 1] / 1_000_000d,
                    sorted[(int) Math.ceil(count * .99) - 1] / 1_000_000d, sorted[count - 1] / 1_000_000d);
        }
    }
    public void record(String stage, long nanos) { stages.computeIfAbsent(stage, ignored -> new Samples()).add(nanos); }
    public void count(String name, long amount) { counters.merge(name, amount, Long::sum); }
    public Summary summary(String stage) {
        Samples samples = stages.get(stage);
        return samples == null ? new Summary(0, 0, 0, 0, 0) : samples.summary();
    }
    public long counter(String name) { return counters.getOrDefault(name, 0L); }
    public String describe() {
        StringBuilder text = new StringBuilder();
        stages.forEach((name, samples) -> {
            Summary s = samples.summary();
            text.append(String.format(Locale.ROOT, "%s[n=%d mean=%.2f p95=%.2f p99=%.2f max=%.2f ms] ",
                    name, s.samples, s.meanMs, s.p95Ms, s.p99Ms, s.maxMs));
        });
        return text.append(counters).toString();
    }
}
