package studio.timeandtime.worldgen.migrate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import studio.timeandtime.worldgen.kernel.KernelEvaluator;

/**
 * Evaluates two bundles at once and returns the blended column.
 *
 * <p>This is the only place a migration touches terrain math. It is deliberately
 * a thin wrapper around two {@link KernelEvaluator}s rather than a third kernel:
 * the frozen kernel stays the single definition of what a bundle means, and the
 * blend is just a weighted average of two honest answers.
 *
 * <p>Three rules keep the seam from looking artificial:
 *
 * <ul>
 *   <li><b>Both columns are always fully evaluated</b>, even at weight 0 or 1.
 *       Short-circuiting would make the band edge discontinuous if the skipped
 *       evaluation had any side effect, and it would hide a broken bundle until
 *       the operator was already committed.
 *   <li><b>Height and density are mixed, climate is mixed, biome is not.</b>
 *       Biomes are discrete: a half-and-half biome does not exist. The blend
 *       uses the biome of whichever bundle dominates (weight &ge; 0.5), which
 *       flips exactly once in the middle of the band.
 *   <li><b>Structures belong to the new bundle only when w == 1.</b> A structure
 *       half-placed from either side would sit in terrain that was built for the
 *       other one.
 * </ul>
 *
 * <p>Pure Java: no Minecraft types, so the seam contract is testable offline and
 * the same code runs at generate time.
 */
public final class BlendKernel {
    private final KernelEvaluator from;
    private final KernelEvaluator to;

    public BlendKernel(KernelEvaluator from, KernelEvaluator to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("a blend needs both the old and new bundle");
        }
        this.from = from;
        this.to = to;
    }

    public KernelEvaluator from() {
        return from;
    }

    public KernelEvaluator to() {
        return to;
    }

    /** A column that came from two bundles, with the weight that produced it. */
    public record BlendedColumn(
        double x,
        double z,
        double weight,
        int height,
        String biome,
        double fromHeight,
        double toHeight,
        /** Which bundle supplied the biome; {@code false} means the old one. */
        boolean biomeFromNew
    ) {
        /** Fraction of the height that came from the new bundle, for logs. */
        public double lean() {
            return weight;
        }
    }

    /**
     * Blends both bundles at a point.
     *
     * @param weight 0 for pure old terrain, 1 for pure new terrain
     */
    public BlendedColumn column(double x, double z, double weight) {
        double w = clampUnit(weight);
        KernelEvaluator.Column a = from.column(x, z);
        KernelEvaluator.Column b = to.column(x, z);

        double mixed = BlendWeight.mix(a.height(), b.height(), w);
        int height = BlendWeight.mixHeight(a.height(), b.height(), w);

        boolean newBiome = w >= 0.5;
        String biome = newBiome ? b.biome() : a.biome();
        return new BlendedColumn(x, z, w, height, biome, a.height(), b.height(), newBiome);
    }

    /** Blended density at a height, used by the 3D density pass. */
    public double density(BlendedColumn column, double y) {
        double w = clampUnit(column.weight());
        KernelEvaluator.Column a = from.column(column.x(), column.z());
        KernelEvaluator.Column b = to.column(column.x(), column.z());
        return BlendWeight.mix(from.density(a, y), to.density(b, y), w);
    }

    /**
     * Whether a new-bundle structure may be placed in this column.
     *
     * <p>Structures are never blended. On existing terrain the old bundle already
     * decided what was there, so a new structure would be an intrusion; past the
     * band the world is fully new and structures are normal again.
     */
    public boolean acceptsNewStructures(BlendedColumn column) {
        return column.weight() >= 1.0;
    }

    /** Blended column variables, for adapters that need the raw numbers. */
    public Map<String, Double> variables(BlendedColumn column) {
        KernelEvaluator.Column a = from.column(column.x(), column.z());
        KernelEvaluator.Column b = to.column(column.x(), column.z());
        double w = clampUnit(column.weight());
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Double> entry : a.ctx().entrySet()) {
            Double other = b.ctx().get(entry.getKey());
            double value = other == null ? entry.getValue() : BlendWeight.mix(entry.getValue(), other, w);
            out.put(entry.getKey(), value);
        }
        for (Map.Entry<String, Double> entry : b.ctx().entrySet()) {
            out.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(out);
    }

    private static double clampUnit(double value) {
        if (Double.isNaN(value)) {
            return 0.0;
        }
        return value < 0.0 ? 0.0 : Math.min(value, 1.0);
    }

    @Override
    public String toString() {
        return "BlendKernel[" + from.spec().id() + " -> " + to.spec().id() + "]";
    }
}
