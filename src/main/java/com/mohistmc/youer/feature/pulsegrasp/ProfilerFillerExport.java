package com.mohistmc.youer.feature.pulsegrasp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.util.profiling.ProfileResults;
import net.minecraft.util.profiling.ResultField;

/**
 * Exports the vanilla {@link ProfileResults} tree captured by PulseGrasp's own
 * {@code ActiveProfiler} into the report sections the service consumes.
 *
 * <p>The vanilla profiler records a path per push/pop, joined by {@code \u001e}. {@link
 * ProfileResults#getTimes(String)} returns the direct children of a path as {@link ResultField}s
 * with the duration expressed as a percentage of the parent and of the whole root. We walk that
 * tree once and flatten it into the same {@code meridians} shape the old hand-written feelPulse
 * hooks produced, so the diagnosis rules keep working without changes.</p>
 *
 * @author Mgazul
 */
public final class ProfilerFillerExport {

    private ProfilerFillerExport() {
    }

    private static final class Node {
        final String name;
        final String path;
        final double globalPercent;
        final long count;
        final long durationNanos;
        final List<Node> children = new ArrayList<>();

        Node(String name, String path, double globalPercent, long count, long durationNanos) {
            this.name = name;
            this.path = path;
            this.globalPercent = globalPercent;
            this.count = count;
            this.durationNanos = durationNanos;
        }
    }

    /**
     * @return the flattened meridians, one entry per profiler path, sorted by total time desc
     */
    public static JsonArray meridians(ProfileResults results) {
        JsonArray out = new JsonArray();
        if (results == null) {
            return out;
        }
        long rootNanos = results.getNanoDuration();
        if (rootNanos <= 0) {
            return out;
        }
        Node root = build(results, "root", rootNanos);
        List<Node> flat = new ArrayList<>();
        flatten(root, flat);
        // root itself is not a phase; skip it
        for (Node node : flat) {
            if ("root".equals(node.path)) {
                continue;
            }
            JsonObject entry = new JsonObject();
            String display = ProfileResults.demanglePath(node.path);
            entry.addProperty("name", display);
            entry.addProperty("totalMs", round(node.durationNanos / 1_000_000.0));
            entry.addProperty("count", node.count);
            entry.addProperty("avgMs", node.count == 0 ? 0 : round(node.durationNanos / 1_000_000.0 / node.count));
            entry.addProperty("percentage", round(node.globalPercent));
            out.add(entry);
        }
        return out;
    }

    /**
     * @return the full nested tree, useful for diagnosis rules that need parent-child context
     */
    public static JsonObject tree(ProfileResults results) {
        JsonObject out = new JsonObject();
        if (results == null) {
            return out;
        }
        Node root = build(results, "root", results.getNanoDuration());
        out.add("root", toJson(root));
        return out;
    }

    private static Node build(ProfileResults results, String parentPath, long rootNanos) {
        List<ResultField> fields = results.getTimes(parentPath);
        String name = lastSegment(parentPath);
        long total = 0;
        double global = 0;
        long count = 0;
        if (!fields.isEmpty()) {
            ResultField self = fields.get(0);
            global = self.globalPercentage;
            count = self.count;
            total = Math.round(rootNanos * global / 100.0);
        }
        if ("root".equals(parentPath)) {
            global = 100.0;
            total = rootNanos;
        }
        Node node = new Node(name, parentPath, global, count, total);
        for (int i = 1; i < fields.size(); i++) {
            ResultField field = fields.get(i);
            // "unspecified" has no children and no profiler path of its own
            if ("unspecified".equals(field.name)) {
                continue;
            }
            String childPath = parentPath + '\u001e' + field.name;
            node.children.add(build(results, childPath, rootNanos));
        }
        node.children.sort(Comparator.comparingLong((Node n) -> n.durationNanos).reversed());
        return node;
    }

    private static void flatten(Node node, List<Node> out) {
        out.add(node);
        for (Node child : node.children) {
            flatten(child, out);
        }
    }

    private static JsonObject toJson(Node node) {
        JsonObject out = new JsonObject();
        out.addProperty("name", node.name);
        out.addProperty("totalMs", round(node.durationNanos / 1_000_000.0));
        out.addProperty("percentage", round(node.globalPercent));
        out.addProperty("count", node.count);
        if (!node.children.isEmpty()) {
            JsonArray children = new JsonArray();
            for (Node child : node.children) {
                children.add(toJson(child));
            }
            out.add("children", children);
        }
        return out;
    }

    private static String lastSegment(String path) {
        int idx = path.lastIndexOf('\u001e');
        return idx < 0 ? path : path.substring(idx + 1);
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
